package com.putyscale.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.util.Log
import com.putyscale.app.domain.model.CompletedClip
import com.putyscale.app.domain.model.MediaKind
import com.putyscale.app.domain.model.OutputCodec
import com.putyscale.app.domain.model.ProcessingJobRequest
import com.putyscale.app.domain.model.ProcessingMode
import com.putyscale.app.domain.model.ProcessingStage
import com.putyscale.app.domain.model.SlowMoAudioMode
import com.putyscale.app.domain.model.SlowMoSpeed
import com.putyscale.app.domain.model.TwixtorMode
import com.putyscale.app.domain.model.UhdMode
import com.putyscale.app.domain.repository.ModelRepository
import com.putyscale.app.native.NativeEngine
import com.putyscale.app.utils.DeviceCapabilityScanner
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Callback snapshot emitted by [VideoProcessor] as each stage and frame completes.
 */
data class ProcessorUpdate(
    val stage: ProcessingStage,
    val progress: Float,
    val processedFrames: Int,
    val totalFrames: Int,
    val currentFps: Float,
    val etaSeconds: Long,
    val outputLabel: String = ""
)

/**
 * Full mobile-RAM-safe media processing pipeline for PutyScale.
 *
 * Video pipeline order:
 * `MediaExtractor` -> Frame decode -> `FrameAnalyzer` (Anime Dedupe + Scene-Cut guard) ->
 * `RIFE` (native resolution, UHD auto >=1440p) -> `Upscaler` (tiled FP16 ncnn or fast shader) ->
 * `MediaCodec` H.264/HEVC encoder -> `MediaMuxer` (audio passthrough or slow-mo audio handling).
 *
 * Falls back cleanly to Kotlin RGBA helpers whenever the native library or a vendor codec
 * feature is unavailable, ensuring jobs still complete safely on emulators and diverse devices.
 */
class VideoProcessor(
    private val context: Context,
    private val modelRepository: ModelRepository
) {
    companion object {
        private const val TAG = "VideoProcessor"
        private const val CODEC_TIMEOUT_US = 15_000L
        private const val DUPE_SSIM_THRESHOLD = 0.992f
        private const val MAX_IMAGE_OUTPUT_EDGE = 7680
        private const val FALLBACK_MAX_VIDEO_EDGE = 3840
        private const val I_FRAME_INTERVAL_SEC = 1
        private const val AUDIO_BUFFER_SIZE = 256 * 1024
    }

    suspend fun process(
        request: ProcessingJobRequest,
        onUpdate: (ProcessorUpdate) -> Unit,
        waitIfPaused: suspend () -> Unit,
        throttleDelayMs: () -> Long
    ): CompletedClip {
        val outputDir = File(context.filesDir, "outputs").apply { mkdirs() }
        val safeFileName = request.outputFileName
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifBlank { "putyscale_${request.jobId}" }
        val isImage = request.input.kind == MediaKind.IMAGE
        val finalName = ensureExtension(safeFileName, isImage)
        val outputFile = File(outputDir, finalName)
        if (outputFile.exists()) {
            outputFile.delete()
        }

        return try {
            if (isImage) {
                processImage(request, outputFile, onUpdate, waitIfPaused)
            } else {
                processVideo(request, outputFile, onUpdate, waitIfPaused, throttleDelayMs)
            }
        } catch (t: Throwable) {
            if (outputFile.exists()) {
                outputFile.delete()
            }
            throw t
        }
    }

    // -------------------------------------------------------------------------
    // Image fast path
    // -------------------------------------------------------------------------

    private suspend fun processImage(
        request: ProcessingJobRequest,
        outputFile: File,
        onUpdate: (ProcessorUpdate) -> Unit,
        waitIfPaused: suspend () -> Unit
    ): CompletedClip {
        val startMs = System.currentTimeMillis()
        onUpdate(
            ProcessorUpdate(
                stage = ProcessingStage.PREPARING,
                progress = 0.05f,
                processedFrames = 0,
                totalFrames = 1,
                currentFps = 0f,
                etaSeconds = 0L
            )
        )
        coroutineContext.ensureActive()
        waitIfPaused()

        val uri = Uri.parse(request.input.uriString)
        val sourceBitmap = decodeOrientedBitmap(uri)
            ?: throw IllegalStateException("Unable to decode image from ${request.input.uriString}")

        val scale = if (request.mode == ProcessingMode.TWIXTOR) 1 else request.upscaleConfig.targetScale.factor
        val inW = sourceBitmap.width
        val inH = sourceBitmap.height
        val targetMax = max(inW * scale, inH * scale)
        val effectiveScale = if (targetMax > MAX_IMAGE_OUTPUT_EDGE) {
            max(1, MAX_IMAGE_OUTPUT_EDGE / max(inW, inH))
        } else {
            scale
        }
        val outW = SpeedRampMath.makeEven(inW * effectiveScale)
        val outH = SpeedRampMath.makeEven(inH * effectiveScale)

        val engineReady = NativeEngine.initEngine(
            useVulkan = true,
            useFp16 = request.engineSettings.fp16Enabled
        )
        try {
            val useUpscale = request.mode == ProcessingMode.UPSCALE || request.mode == ProcessingMode.BOTH
            val modelFiles = modelRepository.getModelFiles(request.upscaleConfig.modelId)
            val useFastShader = request.upscaleConfig.modelId == "anime4k_fsr_fast" || modelFiles == null
            val upscalerLoaded = if (engineReady && useUpscale) {
                NativeEngine.loadUpscaler(
                    modelId = request.upscaleConfig.modelId,
                    paramPath = modelFiles?.first.orEmpty(),
                    binPath = modelFiles?.second.orEmpty(),
                    scale = effectiveScale,
                    denoiseLevel = request.upscaleConfig.denoiseLevel.level,
                    tileSize = request.engineSettings.tileSize.pixels,
                    useFp16 = request.engineSettings.fp16Enabled
                )
            } else {
                false
            }

            onUpdate(
                ProcessorUpdate(
                    stage = ProcessingStage.UPSCALE,
                    progress = 0.35f,
                    processedFrames = 0,
                    totalFrames = 1,
                    currentFps = 0f,
                    etaSeconds = 2L,
                    outputLabel = "${outW}×${outH}"
                )
            )
            coroutineContext.ensureActive()
            waitIfPaused()

            val inBuffer = ByteBuffer.allocateDirect(inW * inH * 4).order(ByteOrder.nativeOrder())
            sourceBitmap.copyPixelsToBuffer(inBuffer)
            inBuffer.rewind()
            sourceBitmap.recycle()

            val outScaledW = inW * effectiveScale
            val outScaledH = inH * effectiveScale
            val outBuffer = ByteBuffer.allocateDirect(outScaledW * outScaledH * 4).order(ByteOrder.nativeOrder())

            val nativeOk = if (useUpscale && effectiveScale > 1 && upscalerLoaded) {
                NativeEngine.upscaleFrame(
                    inRgba = inBuffer,
                    outRgba = outBuffer,
                    width = inW,
                    height = inH,
                    scale = effectiveScale,
                    denoiseLevel = request.upscaleConfig.denoiseLevel.level,
                    useFastShader = useFastShader
                )
            } else {
                false
            }

            if (!nativeOk) {
                if (effectiveScale > 1 && useUpscale) {
                    kotlinUpscaleRgba(
                        inRgba = inBuffer,
                        outRgba = outBuffer,
                        inW = inW,
                        inH = inH,
                        outW = outScaledW,
                        outH = outScaledH,
                        denoiseLevel = request.upscaleConfig.denoiseLevel.level
                    )
                } else {
                    inBuffer.rewind()
                    outBuffer.rewind()
                    outBuffer.put(inBuffer)
                }
            }

            coroutineContext.ensureActive()
            onUpdate(
                ProcessorUpdate(
                    stage = ProcessingStage.MUX,
                    progress = 0.85f,
                    processedFrames = 1,
                    totalFrames = 1,
                    currentFps = 1f / max(0.1f, (System.currentTimeMillis() - startMs) / 1000f),
                    etaSeconds = 0L,
                    outputLabel = "${outW}×${outH}"
                )
            )

            outBuffer.rewind()
            val outBitmap = Bitmap.createBitmap(outScaledW, outScaledH, Bitmap.Config.ARGB_8888)
            outBitmap.copyPixelsFromBuffer(outBuffer)
            val finalBitmap = if (outScaledW != outW || outScaledH != outH) {
                Bitmap.createScaledBitmap(outBitmap, outW, outH, true).also {
                    outBitmap.recycle()
                }
            } else {
                outBitmap
            }

            val isJpeg = outputFile.extension.lowercase() in setOf("jpg", "jpeg")
            FileOutputStream(outputFile).use { fos ->
                if (isJpeg) {
                    finalBitmap.compress(Bitmap.CompressFormat.JPEG, 95, fos)
                } else {
                    finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
            }
            val thumbPath = MediaMetadataHelper.saveBitmapThumbnail(context, finalBitmap)
            finalBitmap.recycle()

            val modelSummary = buildModelSummary(request)
            onUpdate(
                ProcessorUpdate(
                    stage = ProcessingStage.COMPLETED,
                    progress = 1f,
                    processedFrames = 1,
                    totalFrames = 1,
                    currentFps = 1f,
                    etaSeconds = 0L,
                    outputLabel = "${outW}×${outH}"
                )
            )

            return CompletedClip(
                id = request.jobId,
                title = request.outputFileName.ifBlank { request.input.displayName },
                sourceUri = request.input.uriString,
                outputPath = outputFile.absolutePath,
                thumbnailPath = thumbPath ?: request.input.thumbnailPath,
                mediaKind = MediaKind.IMAGE,
                processingMode = request.mode,
                inputWidth = inW,
                inputHeight = inH,
                inputFps = 0f,
                outputWidth = outW,
                outputHeight = outH,
                outputFps = 0f,
                durationMs = 0L,
                outputSizeBytes = outputFile.length(),
                modelSummary = modelSummary,
                createdAtEpochMs = System.currentTimeMillis()
            )
        } finally {
            if (engineReady) {
                NativeEngine.releaseEngine()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Video full pipeline
    // -------------------------------------------------------------------------

    private suspend fun processVideo(
        request: ProcessingJobRequest,
        outputFile: File,
        onUpdate: (ProcessorUpdate) -> Unit,
        waitIfPaused: suspend () -> Unit,
        throttleDelayMs: () -> Long
    ): CompletedClip {
        val uri = Uri.parse(request.input.uriString)
        val applyUpscale = request.mode == ProcessingMode.UPSCALE || request.mode == ProcessingMode.BOTH
        val applyTwixtor = request.mode == ProcessingMode.TWIXTOR || request.mode == ProcessingMode.BOTH
        val upscaleScale = if (applyUpscale) request.upscaleConfig.targetScale.factor else 1
        val inputFps = if (request.input.fps > 1f) request.input.fps else 30f

        val estimate = SpeedRampMath.estimateOutput(
            input = request.input,
            mode = request.mode,
            upscaleConfig = request.upscaleConfig,
            twixtorConfig = request.twixtorConfig
        )
        val outputFps = if (estimate.fps > 1f) estimate.fps else inputFps
        val durationMs = request.input.durationMs.coerceAtLeast(1000L)
        val estimatedInputFrames = max(2, ((durationMs / 1000.0) * inputFps).roundToInt())

        onUpdate(
            ProcessorUpdate(
                stage = ProcessingStage.PREPARING,
                progress = 0.02f,
                processedFrames = 0,
                totalFrames = estimatedInputFrames,
                currentFps = 0f,
                etaSeconds = 0L,
                outputLabel = estimate.summaryLabel
            )
        )
        coroutineContext.ensureActive()
        waitIfPaused()

        // Prepare native engine and models.
        val engineReady = NativeEngine.initEngine(
            useVulkan = true,
            useFp16 = request.engineSettings.fp16Enabled
        )

        var decoder: VideoFrameDecoder? = null
        var encoderSession: VideoEncoderSession? = null
        var audioExtractor: MediaExtractor? = null
        var tempVideoOnlyFile: File? = null

        try {
            decoder = VideoFrameDecoder.open(context, uri, inputFps, durationMs)
            val nativeW = SpeedRampMath.makeEven(decoder.width)
            val nativeH = SpeedRampMath.makeEven(decoder.height)

            val rawOutW = SpeedRampMath.makeEven(nativeW * upscaleScale)
            val rawOutH = SpeedRampMath.makeEven(nativeH * upscaleScale)

            val encoderSpec = selectVideoEncoder(
                preferredCodec = request.engineSettings.outputCodec,
                desiredW = rawOutW,
                desiredH = rawOutH,
                fps = outputFps,
                request = request
            )
            val encW = encoderSpec.width
            val encH = encoderSpec.height
            val outLabel = "${encW}×${encH} · ${outputFps.roundToInt()}fps"

            // Configure RIFE with auto UHD mode for >= 1440p sources.
            val effectiveUhdMode = when (request.engineSettings.uhdMode) {
                UhdMode.AUTO -> if (max(nativeW, nativeH) >= 1440) 1 else 2
                UhdMode.ON -> 1
                UhdMode.OFF -> 2
            }
            val rifeFiles = modelRepository.getModelFiles(request.twixtorConfig.rifeModelId)
            val rifeLoaded = if (engineReady && applyTwixtor) {
                NativeEngine.loadRife(
                    modelId = request.twixtorConfig.rifeModelId,
                    paramPath = rifeFiles?.first.orEmpty(),
                    binPath = rifeFiles?.second.orEmpty(),
                    uhdMode = effectiveUhdMode,
                    useFp16 = request.engineSettings.fp16Enabled
                )
            } else {
                false
            }

            // Configure Upscaler (tiled FP16 ncnn or built-in Instant Anime4K/FSR).
            val upscaleFiles = modelRepository.getModelFiles(request.upscaleConfig.modelId)
            val useFastShader = request.upscaleConfig.modelId == "anime4k_fsr_fast" || upscaleFiles == null
            val upscalerLoaded = if (engineReady && applyUpscale) {
                NativeEngine.loadUpscaler(
                    modelId = request.upscaleConfig.modelId,
                    paramPath = upscaleFiles?.first.orEmpty(),
                    binPath = upscaleFiles?.second.orEmpty(),
                    scale = upscaleScale,
                    denoiseLevel = request.upscaleConfig.denoiseLevel.level,
                    tileSize = request.engineSettings.tileSize.pixels,
                    useFp16 = request.engineSettings.fp16Enabled
                )
            } else {
                false
            }

            // Decide audio mode.
            val isSlowMo = applyTwixtor && request.twixtorConfig.mode == TwixtorMode.SLOW_MO
            val desiredAudioMode = if (isSlowMo) {
                if (request.twixtorConfig.slowMoAudioMode == SlowMoAudioMode.TIME_STRETCH ||
                    request.engineSettings.slowMoAudioMode == SlowMoAudioMode.TIME_STRETCH
                ) {
                    SlowMoAudioMode.TIME_STRETCH
                } else {
                    SlowMoAudioMode.MUTE
                }
            } else {
                SlowMoAudioMode.TIME_STRETCH // dummy non-mute flag; uses raw passthrough below
            }

            val wantsAudioPassthrough = request.input.hasAudio && !isSlowMo
            val wantsSlowMoStretch = request.input.hasAudio && isSlowMo &&
                desiredAudioMode == SlowMoAudioMode.TIME_STRETCH

            var audioFormat: MediaFormat? = null
            if (wantsAudioPassthrough) {
                audioExtractor = openAudioExtractor(context, uri)
                audioFormat = audioExtractor?.let { ext ->
                    val idx = findTrackIndex(ext, "audio/")
                    if (idx >= 0) {
                        ext.selectTrack(idx)
                        ext.getTrackFormat(idx)
                    } else {
                        null
                    }
                }
            }

            val muxTargetFile = if (wantsSlowMoStretch) {
                File(outputFile.parentFile, "${outputFile.nameWithoutExtension}_vidtmp.mp4").also {
                    tempVideoOnlyFile = it
                }
            } else {
                outputFile
            }

            encoderSession = VideoEncoderSession(
                outputFile = muxTargetFile,
                encoderSpec = encoderSpec,
                fps = outputFps,
                orientationHint = decoder.outputOrientationHint,
                audioFormat = audioFormat
            )

            // Hardware-aware concurrent multi-frame batch setup (inspired by Abug).
            val deviceProfile = DeviceCapabilityScanner.scan(context)
            val requestedParallel = request.engineSettings.parallelFrames.resolve(deviceProfile.cpuCores)
            // Note: on Vulkan ncnn neural models, keep batch modest if VRAM is tight; Instant/CPU scales up cleanly.
            val batchCapacity = requestedParallel.coerceIn(1, deviceProfile.maxParallelFrames)
            val nativeByteCount = nativeW * nativeH * 4
            val scaledW = nativeW * upscaleScale
            val scaledH = nativeH * upscaleScale
            val poolCapacity = (batchCapacity + 6).coerceAtLeast(8)
            val inputPool = Array(poolCapacity) {
                ByteBuffer.allocateDirect(nativeByteCount).order(ByteOrder.nativeOrder())
            }
            var poolCursor = 0

            data class BatchJob(
                val frameNo: Long,
                val primaryBuf: ByteBuffer,
                val secondaryBuf: ByteBuffer?,
                val timestep: Float,
                val isIntermediate: Boolean,
                val stage: ProcessingStage
            )

            class WorkerSlot(
                val interpRgba: ByteBuffer? = if (applyTwixtor) {
                    ByteBuffer.allocateDirect(nativeByteCount).order(ByteOrder.nativeOrder())
                } else null,
                val upscaledRgba: ByteBuffer? = if (applyUpscale) {
                    ByteBuffer.allocateDirect(scaledW * scaledH * 4).order(ByteOrder.nativeOrder())
                } else null,
                val encoderRgba: ByteBuffer? = if (scaledW != encW || scaledH != encH) {
                    ByteBuffer.allocateDirect(encW * encH * 4).order(ByteOrder.nativeOrder())
                } else null
            )

            val workerSlots = Array(batchCapacity) { WorkerSlot() }
            val workerIdCounter = AtomicInteger(1)
            val workerExecutor: ExecutorService = Executors.newFixedThreadPool(batchCapacity) { runnable ->
                Thread(runnable, "PutyScaleWorker-${workerIdCounter.getAndIncrement()}").apply {
                    priority = (Thread.NORM_PRIORITY + 1).coerceAtMost(Thread.MAX_PRIORITY)
                }
            }
            val workerDispatcher: ExecutorCoroutineDispatcher = workerExecutor.asCoroutineDispatcher()

            val fpsBoostFactor = if (applyTwixtor && request.twixtorConfig.mode == TwixtorMode.FPS_BOOST) {
                SpeedRampMath.resolveFpsBoostFactor(inputFps, request.twixtorConfig)
            } else {
                1
            }
            val fpsBoostTimesteps = SpeedRampMath.computeInterpolationTimesteps(fpsBoostFactor)
            val sceneCutThreshold = request.twixtorConfig.sceneCutSensitivity.threshold

            val startWallMs = System.currentTimeMillis()
            var inputFrameIndex = 0
            var outputFrameIndex = 0L
            var pendingSlowMoFrames = 0f
            var prevInputBuf: ByteBuffer? = null
            var outputThumbPath: String? = null
            var lastVideoPtsUs = 0L
            var dedupedFrames = 0
            var sceneCutsDetected = 0

            val activeEncoder = encoderSession
            val activeAudioExtractor = audioExtractor
            val audioBuffer = if (audioFormat != null) ByteBuffer.allocate(AUDIO_BUFFER_SIZE) else null
            val audioInfo = if (audioFormat != null) MediaCodec.BufferInfo() else null
            var audioDone = audioFormat == null

            fun pumpAudioUpTo(targetPtsUs: Long) {
                val ext = activeAudioExtractor ?: return
                val buf = audioBuffer ?: return
                val info = audioInfo ?: return
                if (audioDone || !activeEncoder.isAudioReady) return
                while (!audioDone) {
                    val sampleTime = ext.sampleTime
                    if (sampleTime < 0L || sampleTime > targetPtsUs) break
                    buf.clear()
                    val size = ext.readSampleData(buf, 0)
                    if (size < 0) {
                        audioDone = true
                        break
                    }
                    info.offset = 0
                    info.size = size
                    info.presentationTimeUs = sampleTime
                    info.flags = if ((ext.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    activeEncoder.writeAudioSample(buf, info)
                    if (!ext.advance()) {
                        audioDone = true
                    }
                }
            }

            fun runJobOnSlot(job: BatchJob, slot: WorkerSlot): ByteBuffer {
                val nativeSource: ByteBuffer = if (job.isIntermediate && job.secondaryBuf != null) {
                    val outBuf = slot.interpRgba ?: job.primaryBuf
                    val f0 = job.primaryBuf.duplicate().apply { rewind() }
                    val f1 = job.secondaryBuf.duplicate().apply { rewind() }
                    outBuf.clear()
                    val ok = if (rifeLoaded) {
                        NativeEngine.interpolateFrame(
                            frame0Rgba = f0,
                            frame1Rgba = f1,
                            outRgba = outBuf,
                            width = nativeW,
                            height = nativeH,
                            timestep = job.timestep,
                            motionBlur = request.twixtorConfig.motionBlur
                        )
                    } else {
                        false
                    }
                    if (!ok) {
                        kotlinBlendRgba(
                            frame0 = f0,
                            frame1 = f1,
                            out = outBuf,
                            t = job.timestep,
                            motionBlur = request.twixtorConfig.motionBlur
                        )
                    }
                    outBuf
                } else {
                    job.primaryBuf.duplicate().apply { rewind() }
                }

                return if (applyUpscale && slot.upscaledRgba != null) {
                    val srcDup = nativeSource.duplicate().apply { rewind() }
                    slot.upscaledRgba.clear()
                    val ok = if (upscalerLoaded) {
                        NativeEngine.upscaleFrame(
                            inRgba = srcDup,
                            outRgba = slot.upscaledRgba,
                            width = nativeW,
                            height = nativeH,
                            scale = upscaleScale,
                            denoiseLevel = request.upscaleConfig.denoiseLevel.level,
                            useFastShader = useFastShader
                        )
                    } else {
                        false
                    }
                    if (!ok) {
                        kotlinUpscaleRgba(
                            inRgba = srcDup,
                            outRgba = slot.upscaledRgba,
                            inW = nativeW,
                            inH = nativeH,
                            outW = scaledW,
                            outH = scaledH,
                            denoiseLevel = request.upscaleConfig.denoiseLevel.level
                        )
                    }
                    if (slot.encoderRgba != null) {
                        kotlinDownsampleRgba(slot.upscaledRgba, scaledW, scaledH, slot.encoderRgba, encW, encH)
                        slot.encoderRgba
                    } else {
                        slot.upscaledRgba
                    }
                } else {
                    if (slot.encoderRgba != null) {
                        kotlinDownsampleRgba(nativeSource, nativeW, nativeH, slot.encoderRgba, encW, encH)
                        slot.encoderRgba
                    } else {
                        nativeSource
                    }
                }
            }

            val totalExpectedOut = max(
                2,
                ((estimate.durationMs.coerceAtLeast(1000L) / 1000.0) * outputFps).roundToInt()
            )
            var nextJobFrameNo = 0L
            val pendingJobs = ArrayList<BatchJob>(batchCapacity)
            val batchOutLabel = if (batchCapacity > 1) "$outLabel · ${batchCapacity}× parallel" else outLabel

            suspend fun flushBatch() {
                if (pendingJobs.isEmpty()) return
                val jobsSnapshot = ArrayList(pendingJobs)
                pendingJobs.clear()

                val completedPairs = if (jobsSnapshot.size == 1) {
                    val buf = runJobOnSlot(jobsSnapshot[0], workerSlots[0])
                    listOf(jobsSnapshot[0] to buf)
                } else {
                    coroutineScope {
                        jobsSnapshot.mapIndexed { idx, job ->
                            val slot = workerSlots[idx]
                            async(workerDispatcher) {
                                job to runJobOnSlot(job, slot)
                            }
                        }.awaitAll()
                    }
                }

                // Strictly preserve monotonic frame order before feeding MediaCodec encoder.
                val sorted = completedPairs.sortedBy { it.first.frameNo }
                for ((job, readyBuffer) in sorted) {
                    coroutineContext.ensureActive()
                    val ptsUs = (outputFrameIndex * 1_000_000.0 / outputFps.toDouble()).toLong()
                    lastVideoPtsUs = ptsUs
                    if (outputThumbPath == null) {
                        outputThumbPath = saveRgbaThumbnail(context, readyBuffer, encW, encH)
                    }
                    activeEncoder.encodeFrame(readyBuffer, encW, encH, ptsUs)
                    pumpAudioUpTo(ptsUs)
                    outputFrameIndex++

                    val elapsedSec = max(0.05f, (System.currentTimeMillis() - startWallMs) / 1000f)
                    val currentFps = outputFrameIndex / elapsedSec
                    val remainingOut = (totalExpectedOut - outputFrameIndex.toInt()).coerceAtLeast(0)
                    val etaSec = if (currentFps > 0.05f) (remainingOut / currentFps).toLong() else 0L
                    val progressFraction = (inputFrameIndex.toFloat() / estimatedInputFrames.toFloat())
                        .coerceIn(0.03f, 0.94f)
                    onUpdate(
                        ProcessorUpdate(
                            stage = job.stage,
                            progress = progressFraction,
                            processedFrames = outputFrameIndex.toInt(),
                            totalFrames = totalExpectedOut,
                            currentFps = currentFps,
                            etaSeconds = etaSec,
                            outputLabel = batchOutLabel
                        )
                    )
                }
            }

            try {
                // Main decode -> analyze -> batch queue -> concurrent worker pool -> ordered encode loop.
                while (true) {
                    coroutineContext.ensureActive()
                    waitIfPaused()

                    val delayMs = throttleDelayMs()
                    if (delayMs > 0L) {
                        delay(delayMs)
                    }

                    val currBuf = inputPool[poolCursor % poolCapacity]
                    poolCursor++
                    val decoded = decoder.nextFrameInto(currBuf, nativeW, nativeH)
                    if (!decoded) break

                    val prevBuf = prevInputBuf
                    if (prevBuf == null) {
                        pendingJobs.add(
                            BatchJob(
                                frameNo = nextJobFrameNo++,
                                primaryBuf = currBuf,
                                secondaryBuf = null,
                                timestep = 0f,
                                isIntermediate = false,
                                stage = if (applyUpscale) ProcessingStage.UPSCALE else ProcessingStage.ENCODE
                            )
                        )
                        if (pendingJobs.size >= batchCapacity) flushBatch()
                        prevInputBuf = currBuf
                        inputFrameIndex++
                        continue
                    }

                    if (!applyTwixtor) {
                        pendingJobs.add(
                            BatchJob(
                                frameNo = nextJobFrameNo++,
                                primaryBuf = currBuf,
                                secondaryBuf = null,
                                timestep = 0f,
                                isIntermediate = false,
                                stage = ProcessingStage.UPSCALE
                            )
                        )
                        if (pendingJobs.size >= batchCapacity) flushBatch()
                    } else {
                        // Frame analysis (Anime Dedupe + Scene-Cut Guard).
                        val prevDup = prevBuf.duplicate().apply { rewind() }
                        val currDup = currBuf.duplicate().apply { rewind() }
                        val (ssim, histDiff) = if (NativeEngine.isLibraryLoaded) {
                            NativeEngine.analyzeFramePair(prevDup, currDup, nativeW, nativeH)
                        } else {
                            kotlinAnalyzeFramePair(prevDup, currDup, nativeW, nativeH)
                        }
                        val isSceneCut = histDiff >= sceneCutThreshold
                        val isDuplicate = request.twixtorConfig.animeDedupe && ssim >= DUPE_SSIM_THRESHOLD && !isSceneCut
                        if (isSceneCut) sceneCutsDetected++
                        if (isDuplicate) dedupedFrames++

                        val stage = when {
                            isDuplicate -> ProcessingStage.DEDUPE
                            applyUpscale && (inputFrameIndex % 2 == 1) -> ProcessingStage.UPSCALE
                            else -> ProcessingStage.RIFE
                        }

                        var emitCurrent = true
                        val timesteps: List<Float> = when (request.twixtorConfig.mode) {
                            TwixtorMode.FPS_BOOST -> fpsBoostTimesteps
                            TwixtorMode.SLOW_MO -> {
                                val normT = (inputFrameIndex.toFloat() / estimatedInputFrames.toFloat()).coerceIn(0f, 1f)
                                val speed = when (request.twixtorConfig.slowMoSpeed) {
                                    SlowMoSpeed.CURVE -> SpeedRampMath.evaluateSpeedAt(
                                        request.twixtorConfig.speedRampCurve,
                                        normT
                                    )
                                    else -> request.twixtorConfig.slowMoSpeed.speedMultiplier
                                }.coerceIn(SpeedRampMath.MIN_SPEED, SpeedRampMath.MAX_SPEED)

                                pendingSlowMoFrames += (1f / speed)
                                val totalEmit = pendingSlowMoFrames.toInt().coerceAtLeast(0)
                                pendingSlowMoFrames -= totalEmit
                                if (totalEmit == 0) {
                                    emitCurrent = false
                                    emptyList()
                                } else {
                                    (1 until totalEmit).map { k -> k.toFloat() / totalEmit.toFloat() }
                                }
                            }
                        }

                        for (t in timesteps) {
                            coroutineContext.ensureActive()
                            if (isSceneCut) {
                                pendingJobs.add(
                                    BatchJob(
                                        frameNo = nextJobFrameNo++,
                                        primaryBuf = if (t < 0.5f) prevBuf else currBuf,
                                        secondaryBuf = null,
                                        timestep = 0f,
                                        isIntermediate = false,
                                        stage = stage
                                    )
                                )
                            } else if (isDuplicate) {
                                pendingJobs.add(
                                    BatchJob(
                                        frameNo = nextJobFrameNo++,
                                        primaryBuf = prevBuf,
                                        secondaryBuf = null,
                                        timestep = 0f,
                                        isIntermediate = false,
                                        stage = ProcessingStage.DEDUPE
                                    )
                                )
                            } else {
                                pendingJobs.add(
                                    BatchJob(
                                        frameNo = nextJobFrameNo++,
                                        primaryBuf = prevBuf,
                                        secondaryBuf = currBuf,
                                        timestep = t,
                                        isIntermediate = true,
                                        stage = stage
                                    )
                                )
                            }
                            if (pendingJobs.size >= batchCapacity) flushBatch()
                        }

                        if (emitCurrent) {
                            pendingJobs.add(
                                BatchJob(
                                    frameNo = nextJobFrameNo++,
                                    primaryBuf = currBuf,
                                    secondaryBuf = null,
                                    timestep = 0f,
                                    isIntermediate = false,
                                    stage = if (applyUpscale) ProcessingStage.UPSCALE else stage
                                )
                            )
                            if (pendingJobs.size >= batchCapacity) flushBatch()
                        }
                    }

                    prevInputBuf = currBuf
                    inputFrameIndex++
                }

                // Flush any remaining queued frames.
                flushBatch()
            } finally {
                try {
                    workerDispatcher.close()
                } catch (_: Throwable) {
                }
                try {
                    workerExecutor.shutdownNow()
                } catch (_: Throwable) {
                }
            }

            if (outputFrameIndex == 0L) {
                throw IllegalStateException("No video frames could be decoded from ${request.input.displayName}")
            }

            onUpdate(
                ProcessorUpdate(
                    stage = ProcessingStage.MUX,
                    progress = 0.96f,
                    processedFrames = outputFrameIndex.toInt(),
                    totalFrames = outputFrameIndex.toInt(),
                    currentFps = outputFrameIndex / max(0.1f, (System.currentTimeMillis() - startWallMs) / 1000f),
                    etaSeconds = 0L,
                    outputLabel = outLabel
                )
            )

            // Flush remaining audio passthrough samples up to video end.
            pumpAudioUpTo(lastVideoPtsUs + 50_000L)
            encoderSession.finish()
            encoderSession = null

            val actualDurationMs = max(1L, ((outputFrameIndex * 1000.0) / outputFps.toDouble()).toLong())

            // Optional Slow-Mo PCM time-stretch audio remux (gracefully falls back to mute on error).
            if (wantsSlowMoStretch && tempVideoOnlyFile != null) {
                val speedFactor = when (request.twixtorConfig.slowMoSpeed) {
                    SlowMoSpeed.CURVE -> 1f / SpeedRampMath.computeCurveDurationScale(request.twixtorConfig.speedRampCurve)
                    else -> request.twixtorConfig.slowMoSpeed.speedMultiplier
                }
                val stretched = tryRemuxWithTimeStretchedAudio(
                    context = context,
                    sourceUri = uri,
                    videoOnlyFile = tempVideoOnlyFile!!,
                    finalOutputFile = outputFile,
                    speedMultiplier = speedFactor,
                    videoDurationUs = actualDurationMs * 1000L
                )
                if (!stretched) {
                    Log.w(TAG, "Time-stretch audio unsupported on device codec; keeping muted video output")
                    if (!tempVideoOnlyFile!!.renameTo(outputFile)) {
                        tempVideoOnlyFile!!.copyTo(outputFile, overwrite = true)
                        tempVideoOnlyFile!!.delete()
                    }
                } else {
                    tempVideoOnlyFile?.delete()
                }
                tempVideoOnlyFile = null
            }

            Log.i(
                TAG,
                "Finished ${request.jobId}: ${encW}x$encH @ ${outputFps}fps, frames=$outputFrameIndex, deduped=$dedupedFrames, cuts=$sceneCutsDetected"
            )

            onUpdate(
                ProcessorUpdate(
                    stage = ProcessingStage.COMPLETED,
                    progress = 1f,
                    processedFrames = outputFrameIndex.toInt(),
                    totalFrames = outputFrameIndex.toInt(),
                    currentFps = outputFrameIndex / max(0.1f, (System.currentTimeMillis() - startWallMs) / 1000f),
                    etaSeconds = 0L,
                    outputLabel = outLabel
                )
            )

            return CompletedClip(
                id = request.jobId,
                title = request.outputFileName.ifBlank { request.input.displayName },
                sourceUri = request.input.uriString,
                outputPath = outputFile.absolutePath,
                thumbnailPath = outputThumbPath ?: request.input.thumbnailPath,
                mediaKind = MediaKind.VIDEO,
                processingMode = request.mode,
                inputWidth = request.input.width,
                inputHeight = request.input.height,
                inputFps = inputFps,
                outputWidth = encW,
                outputHeight = encH,
                outputFps = outputFps,
                durationMs = actualDurationMs,
                outputSizeBytes = outputFile.length(),
                modelSummary = buildModelSummary(request),
                createdAtEpochMs = System.currentTimeMillis()
            )
        } finally {
            try {
                audioExtractor?.release()
            } catch (_: Exception) {
            }
            try {
                encoderSession?.abort()
            } catch (_: Exception) {
            }
            try {
                decoder?.release()
            } catch (_: Exception) {
            }
            if (tempVideoOnlyFile?.exists() == true) {
                tempVideoOnlyFile?.delete()
            }
            if (engineReady) {
                NativeEngine.releaseEngine()
            }
        }
    }

    // -------------------------------------------------------------------------
    // Encoder selection & capability guard
    // -------------------------------------------------------------------------

    private data class EncoderSpec(
        val codecName: String,
        val mimeType: String,
        val width: Int,
        val height: Int,
        val colorFormat: Int,
        val bitrate: Int
    )

    private fun selectVideoEncoder(
        preferredCodec: OutputCodec,
        desiredW: Int,
        desiredH: Int,
        fps: Float,
        request: ProcessingJobRequest
    ): EncoderSpec {
        val candidates = if (preferredCodec == OutputCodec.HEVC) {
            listOf(OutputCodec.HEVC.mimeType, OutputCodec.H264.mimeType)
        } else {
            listOf(OutputCodec.H264.mimeType)
        }

        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        for (mime in candidates) {
            val match = codecList.codecInfos.firstOrNull { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            } ?: continue

            val caps = try {
                match.getCapabilitiesForType(mime)
            } catch (_: Exception) {
                continue
            }
            val videoCaps = caps.videoCapabilities ?: continue
            val (fitW, fitH) = fitWithinCapabilities(videoCaps, desiredW, desiredH)
            val colorFormat = pickColorFormat(caps.colorFormats)
            val bitrate = SpeedRampMath.computeTargetBitrate(
                width = fitW,
                height = fitH,
                fps = fps,
                preset = request.engineSettings.bitratePreset
            )
            return EncoderSpec(
                codecName = match.name,
                mimeType = mime,
                width = fitW,
                height = fitH,
                colorFormat = colorFormat,
                bitrate = bitrate
            )
        }

        // Last-resort generic AVC defaults.
        val scale = if (max(desiredW, desiredH) > FALLBACK_MAX_VIDEO_EDGE) {
            FALLBACK_MAX_VIDEO_EDGE.toFloat() / max(desiredW, desiredH).toFloat()
        } else {
            1f
        }
        val fitW = SpeedRampMath.makeEven((desiredW * scale).roundToInt())
        val fitH = SpeedRampMath.makeEven((desiredH * scale).roundToInt())
        return EncoderSpec(
            codecName = "",
            mimeType = OutputCodec.H264.mimeType,
            width = fitW,
            height = fitH,
            colorFormat = MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            bitrate = SpeedRampMath.computeTargetBitrate(fitW, fitH, fps, request.engineSettings.bitratePreset)
        )
    }

    private fun fitWithinCapabilities(
        videoCaps: MediaCodecInfo.VideoCapabilities,
        desiredW: Int,
        desiredH: Int
    ): Pair<Int, Int> {
        // Align to at least 16px macroblock boundaries to avoid MediaTek/Qualcomm/Exynos stride glitches
        // on widths like 810 (which becomes 800 -> 50 macroblocks cleanly).
        val alignW = max(16, videoCaps.widthAlignment)
        val alignH = max(16, videoCaps.heightAlignment)
        val alignedW = ((desiredW.coerceAtLeast(alignW)) / alignW) * alignW
        val alignedH = ((desiredH.coerceAtLeast(alignH)) / alignH) * alignH
        if (videoCaps.isSizeSupported(alignedW, alignedH)) {
            return alignedW to alignedH
        }

        val maxDim = max(alignedW, alignedH)
        val capMaxW = videoCaps.supportedWidths.upper
        val capMaxH = videoCaps.supportedHeights.upper
        val widthScale = if (alignedW > capMaxW) capMaxW.toFloat() / alignedW.toFloat() else 1f
        val heightScale = if (alignedH > capMaxH) capMaxH.toFloat() / alignedH.toFloat() else 1f
        var factor = min(widthScale, heightScale).coerceAtMost(1f)

        repeat(10) {
            val candW = (((alignedW * factor).toInt()) / alignW) * alignW
            val candH = (((alignedH * factor).toInt()) / alignH) * alignH
            if (candW >= alignW && candH >= alignH && videoCaps.isSizeSupported(candW, candH)) {
                return candW to candH
            }
            factor *= 0.85f
        }

        // Fallback cap if codec still refuses unusual aspect ratio.
        val fallbackScale = if (maxDim > 1920) 1920f / maxDim else 1f
        val w = (((desiredW * fallbackScale).roundToInt().coerceAtLeast(alignW)) / alignW) * alignW
        val h = (((desiredH * fallbackScale).roundToInt().coerceAtLeast(alignH)) / alignH) * alignH
        return SpeedRampMath.makeEven(w) to SpeedRampMath.makeEven(h)
    }

    @Suppress("DEPRECATION")
    private fun pickColorFormat(formats: IntArray): Int {
        val qcomNv21 = 0x7FA30C00
        return when {
            formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar) ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar
            formats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar) ->
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar
            formats.contains(qcomNv21) ->
                qcomNv21
            else -> MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
        }
    }

    // -------------------------------------------------------------------------
    // Video encoder + MediaMuxer wrapper
    // -------------------------------------------------------------------------

    private class VideoEncoderSession(
        outputFile: File,
        private val encoderSpec: EncoderSpec,
        fps: Float,
        orientationHint: Int,
        private val audioFormat: MediaFormat?
    ) {
        private val codec: MediaCodec = if (encoderSpec.codecName.isNotEmpty()) {
            MediaCodec.createByCodecName(encoderSpec.codecName)
        } else {
            MediaCodec.createEncoderByType(encoderSpec.mimeType)
        }
        private val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        private val bufferInfo = MediaCodec.BufferInfo()

        private var videoTrackIndex = -1
        private var audioTrackIndex = -1
        private var muxerStarted = false
        private var finished = false
        @Suppress("DEPRECATION")
        private val isSemiPlanarPreferred =
            encoderSpec.colorFormat == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420SemiPlanar

        private var inputStride = encoderSpec.width
        private var inputSliceHeight = encoderSpec.height
        private var negotiatedFormatMode = 0 // 0=NV12, 1=NV21, 2=I420
        private var lastMuxedVideoPtsUs = -1L

        val isAudioReady: Boolean
            get() = muxerStarted && audioTrackIndex >= 0

        init {
            if (orientationHint != 0) {
                muxer.setOrientationHint(orientationHint)
            }
            val hintFps = fps.coerceIn(1f, 120f)
            val format = MediaFormat.createVideoFormat(
                encoderSpec.mimeType,
                encoderSpec.width,
                encoderSpec.height
            ).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, encoderSpec.colorFormat)
                setInteger(MediaFormat.KEY_BIT_RATE, encoderSpec.bitrate)
                setFloat(MediaFormat.KEY_FRAME_RATE, hintFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, I_FRAME_INTERVAL_SEC)
                setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                )
                // Match color_convert.cpp BT.601 limited-range matrix exactly so players decode true colors.
                setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT601_NTSC)
                setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                }
            }
            try {
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } catch (e: Exception) {
                // Retry cleanly without optional B-frame/color/high-fps keys if a legacy vendor encoder rejects them.
                Log.w(TAG, "Encoder rejected extended params (${hintFps}fps); retrying safe defaults", e)
                if (hintFps > 60f) {
                    format.setFloat(MediaFormat.KEY_FRAME_RATE, 60f)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    format.removeKey(MediaFormat.KEY_MAX_B_FRAMES)
                }
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            codec.start()

            // Read actual negotiated stride, sliceHeight, and colorFormat from MediaCodec inputFormat.
            try {
                val inFmt = codec.inputFormat
                inputStride = if (inFmt.containsKey(MediaFormat.KEY_STRIDE)) {
                    max(encoderSpec.width, inFmt.getInteger(MediaFormat.KEY_STRIDE))
                } else {
                    encoderSpec.width
                }
                inputSliceHeight = if (inFmt.containsKey(MediaFormat.KEY_SLICE_HEIGHT)) {
                    max(encoderSpec.height, inFmt.getInteger(MediaFormat.KEY_SLICE_HEIGHT))
                } else {
                    encoderSpec.height
                }
                @Suppress("DEPRECATION")
                val actualColor = if (inFmt.containsKey(MediaFormat.KEY_COLOR_FORMAT)) {
                    inFmt.getInteger(MediaFormat.KEY_COLOR_FORMAT)
                } else {
                    encoderSpec.colorFormat
                }
                @Suppress("DEPRECATION")
                negotiatedFormatMode = when (actualColor) {
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Planar -> 2 // I420
                    0x7FA30C00 -> 1 // QCOM NV21
                    else -> 0 // NV12 (default for SemiPlanar & modern Flexible encoders)
                }
                Log.i(
                    TAG,
                    "Encoder negotiated ${encoderSpec.width}x${encoderSpec.height} " +
                        "stride=$inputStride sliceH=$inputSliceHeight color=$actualColor mode=$negotiatedFormatMode"
                )
            } catch (e: Exception) {
                Log.w(TAG, "Unable to read encoder inputFormat stride; using packed dims", e)
                inputStride = encoderSpec.width
                inputSliceHeight = encoderSpec.height
                negotiatedFormatMode = if (isSemiPlanarPreferred) 0 else 2
            }
        }

        fun encodeFrame(rgbaBuffer: ByteBuffer, width: Int, height: Int, ptsUs: Long) {
            drain(endOfStream = false)

            var inputIndex = -1
            for (attempt in 0 until 20) {
                inputIndex = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                if (inputIndex >= 0) break
                drain(endOfStream = false)
            }
            if (inputIndex < 0) {
                throw IllegalStateException("Video encoder input buffer timeout at ptsUs=$ptsUs")
            }

            val stridedYBytes = inputStride * inputSliceHeight
            val stridedUvBytes = ((inputStride + 1) shr 1) * ((inputSliceHeight + 1) shr 1) * 2
            val stridedTotalBytes = stridedYBytes + stridedUvBytes

            val inputImage = try {
                codec.getInputImage(inputIndex)
            } catch (_: Exception) {
                null
            }

            if (inputImage != null) {
                val imgPlaneStride = inputImage.planes[0].rowStride.coerceAtLeast(width)
                val candidateBytes = max(stridedTotalBytes, imgPlaneStride * inputSliceHeight * 3 / 2)
                val imgCap = inputImage.planes[0].buffer.capacity()
                val imgTotalBytes = if (imgCap >= width * height * 3 / 2) {
                    min(candidateBytes, imgCap)
                } else {
                    candidateBytes
                }
                try {
                    writeRgbaToYuvImage(rgbaBuffer, width, height, inputImage)
                } finally {
                    inputImage.close()
                }
                codec.queueInputBuffer(inputIndex, 0, imgTotalBytes, ptsUs, 0)
            } else {
                val inputBuf = codec.getInputBuffer(inputIndex)
                    ?: throw IllegalStateException("Encoder returned null input buffer")
                inputBuf.clear()
                writeRgbaToYuvBufferStrided(
                    rgba = rgbaBuffer,
                    width = width,
                    height = height,
                    destYuv = inputBuf,
                    stride = inputStride,
                    sliceHeight = inputSliceHeight,
                    formatMode = negotiatedFormatMode
                )
                codec.queueInputBuffer(inputIndex, 0, min(stridedTotalBytes, inputBuf.capacity()), ptsUs, 0)
            }

            drain(endOfStream = false)
        }

        fun writeAudioSample(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
            if (!muxerStarted || audioTrackIndex < 0) return
            muxer.writeSampleData(audioTrackIndex, buffer, info)
        }

        fun finish() {
            if (finished) return
            var inputIndex = -1
            for (attempt in 0 until 30) {
                inputIndex = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                if (inputIndex >= 0) break
                drain(endOfStream = false)
            }
            if (inputIndex >= 0) {
                codec.queueInputBuffer(
                    inputIndex,
                    0,
                    0,
                    0L,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                )
            }
            drain(endOfStream = true)
            finished = true
            releaseInternal()
        }

        fun abort() {
            if (!finished) {
                releaseInternal()
                finished = true
            }
        }

        private fun drain(endOfStream: Boolean) {
            var spinCount = 0
            while (true) {
                val outIndex = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) CODEC_TIMEOUT_US else 0L)
                when {
                    outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream || ++spinCount > 60) break
                    }

                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (muxerStarted) {
                            continue
                        }
                        videoTrackIndex = muxer.addTrack(codec.outputFormat)
                        if (audioFormat != null) {
                            audioTrackIndex = try {
                                muxer.addTrack(audioFormat)
                            } catch (e: Exception) {
                                Log.w(TAG, "Unable to add audio passthrough track; muting output", e)
                                -1
                            }
                        }
                        muxer.start()
                        muxerStarted = true
                    }

                    outIndex >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIndex)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                            bufferInfo.size = 0
                        }
                        if (bufferInfo.size > 0 && outBuf != null && muxerStarted) {
                            // Enforce strictly non-decreasing PTS so gallery decoders never glitch on frame reorder.
                            if (bufferInfo.presentationTimeUs <= lastMuxedVideoPtsUs) {
                                bufferInfo.presentationTimeUs = lastMuxedVideoPtsUs + 1L
                            }
                            lastMuxedVideoPtsUs = bufferInfo.presentationTimeUs
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(videoTrackIndex, outBuf, bufferInfo)
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            break
                        }
                    }
                }
            }
        }

        private fun releaseInternal() {
            try {
                codec.stop()
            } catch (_: Exception) {
            }
            try {
                codec.release()
            } catch (_: Exception) {
            }
            if (muxerStarted) {
                try {
                    muxer.stop()
                } catch (_: Exception) {
                }
            }
            try {
                muxer.release()
            } catch (_: Exception) {
            }
        }
    }

    // -------------------------------------------------------------------------
    // Video frame decoder (MediaCodec with MediaMetadataRetriever fallback)
    // -------------------------------------------------------------------------

    private class VideoFrameDecoder private constructor(
        val width: Int,
        val height: Int,
        val outputOrientationHint: Int,
        private val extractor: MediaExtractor?,
        private val codec: MediaCodec?,
        private val retriever: MediaMetadataRetriever?,
        private val inputFps: Float,
        private val durationMs: Long
    ) {
        private val bufferInfo = MediaCodec.BufferInfo()
        private var inputEos = false
        private var outputEos = false
        private var retrieverFrameIndex = 0
        private val totalRetrieverFrames = max(1, ((durationMs / 1000.0) * inputFps).roundToInt())

        fun nextFrameInto(destRgba: ByteBuffer, targetW: Int, targetH: Int): Boolean {
            if (codec != null && extractor != null) {
                return nextFromMediaCodec(destRgba, targetW, targetH)
            }
            return nextFromRetriever(destRgba, targetW, targetH)
        }

        private fun nextFromMediaCodec(destRgba: ByteBuffer, targetW: Int, targetH: Int): Boolean {
            val dec = codec ?: return false
            val ext = extractor ?: return false

            var idleTicks = 0
            while (!outputEos) {
                if (!inputEos) {
                    val inIdx = dec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = dec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val sampleSize = ext.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                dec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputEos = true
                            } else {
                                dec.queueInputBuffer(inIdx, 0, sampleSize, ext.sampleTime, 0)
                                ext.advance()
                            }
                        }
                    }
                }

                val outIdx = dec.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)
                when {
                    outIdx >= 0 -> {
                        val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        var gotFrame = false
                        if (bufferInfo.size > 0) {
                            val img = try {
                                dec.getOutputImage(outIdx)
                            } catch (_: Exception) {
                                null
                            }
                            if (img != null) {
                                try {
                                    yuvImageToRgba(img, destRgba, targetW, targetH)
                                    gotFrame = true
                                } finally {
                                    img.close()
                                }
                            }
                        }
                        dec.releaseOutputBuffer(outIdx, false)
                        if (isEos) {
                            outputEos = true
                        }
                        if (gotFrame) return true
                    }

                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (++idleTicks > 120) return false
                    }

                    else -> Unit
                }
            }
            return false
        }

        private fun nextFromRetriever(destRgba: ByteBuffer, targetW: Int, targetH: Int): Boolean {
            val ret = retriever ?: return false
            if (retrieverFrameIndex >= totalRetrieverFrames) return false
            val timeUs = (retrieverFrameIndex * 1_000_000.0 / inputFps.toDouble()).toLong()
            retrieverFrameIndex++

            val bmp = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    ret.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, targetW, targetH)
                } else {
                    ret.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                }
            } catch (_: Exception) {
                ret.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: return false

            val argb = if (bmp.config != Bitmap.Config.ARGB_8888 || bmp.width != targetW || bmp.height != targetH) {
                val scaled = Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
                val converted = scaled.copy(Bitmap.Config.ARGB_8888, false)
                if (scaled !== bmp) scaled.recycle()
                bmp.recycle()
                converted
            } else {
                bmp
            }
            destRgba.clear()
            argb.copyPixelsToBuffer(destRgba)
            destRgba.rewind()
            argb.recycle()
            return true
        }

        fun release() {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            try {
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor?.release()
            } catch (_: Exception) {
            }
            try {
                retriever?.release()
            } catch (_: Exception) {
            }
        }

        companion object {
            fun open(
                context: Context,
                uri: Uri,
                inputFps: Float,
                durationMs: Long
            ): VideoFrameDecoder {
                // First try hardware/software MediaCodec decoding to YUV_420_888 Image.
                try {
                    val extractor = MediaExtractor()
                    extractor.setDataSource(context, uri, null)
                    val videoTrack = findTrackIndex(extractor, "video/")
                    if (videoTrack >= 0) {
                        extractor.selectTrack(videoTrack)
                        val format = extractor.getTrackFormat(videoTrack)
                        val mime = format.getString(MediaFormat.KEY_MIME) ?: "video/avc"
                        val w = format.getInteger(MediaFormat.KEY_WIDTH)
                        val h = format.getInteger(MediaFormat.KEY_HEIGHT)
                        val rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) {
                            format.getInteger(MediaFormat.KEY_ROTATION)
                        } else {
                            0
                        }
                        format.setInteger(
                            MediaFormat.KEY_COLOR_FORMAT,
                            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
                        )
                        val decoder = MediaCodec.createDecoderByType(mime)
                        decoder.configure(format, null, null, 0)
                        decoder.start()

                        return VideoFrameDecoder(
                            width = w,
                            height = h,
                            outputOrientationHint = rotation,
                            extractor = extractor,
                            codec = decoder,
                            retriever = null,
                            inputFps = inputFps,
                            durationMs = durationMs
                        )
                    } else {
                        extractor.release()
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "MediaCodec decoder init failed, falling back to MediaMetadataRetriever", e)
                }

                // Fallback: MediaMetadataRetriever (returns rotation-corrected bitmaps).
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(context, uri)
                val firstFrame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                val w = firstFrame?.width
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                    ?: 1280
                val h = firstFrame?.height
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                    ?: 720
                firstFrame?.recycle()

                return VideoFrameDecoder(
                    width = w,
                    height = h,
                    outputOrientationHint = 0,
                    extractor = null,
                    codec = null,
                    retriever = retriever,
                    inputFps = inputFps,
                    durationMs = durationMs
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Optional Slow-Mo audio time-stretch remux (PCM linear resample -> AAC)
    // -------------------------------------------------------------------------

    private fun tryRemuxWithTimeStretchedAudio(
        context: Context,
        sourceUri: Uri,
        videoOnlyFile: File,
        finalOutputFile: File,
        speedMultiplier: Float,
        videoDurationUs: Long
    ): Boolean {
        val safeSpeed = speedMultiplier.coerceIn(0.25f, 2.5f)
        var audioExt: MediaExtractor? = null
        var audioDec: MediaCodec? = null
        var audioEnc: MediaCodec? = null
        var videoExt: MediaExtractor? = null
        var muxer: MediaMuxer? = null

        return try {
            audioExt = openAudioExtractor(context, sourceUri) ?: return false
            val audioTrackIdx = findTrackIndex(audioExt, "audio/")
            if (audioTrackIdx < 0) return false
            audioExt.selectTrack(audioTrackIdx)
            val srcAudioFormat = audioExt.getTrackFormat(audioTrackIdx)
            val srcMime = srcAudioFormat.getString(MediaFormat.KEY_MIME) ?: return false
            val sampleRate = srcAudioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channels = srcAudioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)

            videoExt = MediaExtractor().apply { setDataSource(videoOnlyFile.absolutePath) }
            val videoTrackIdx = findTrackIndex(videoExt, "video/")
            if (videoTrackIdx < 0) return false
            videoExt.selectTrack(videoTrackIdx)
            val videoFormat = videoExt.getTrackFormat(videoTrackIdx)

            val encFormat = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC,
                sampleRate,
                channels
            ).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, if (channels == 1) 96_000 else 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
            }

            val localDec = MediaCodec.createDecoderByType(srcMime).apply {
                configure(srcAudioFormat, null, null, 0)
                start()
            }
            audioDec = localDec
            val localEnc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            audioEnc = localEnc

            val localMuxer = MediaMuxer(finalOutputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = localMuxer
            val outVideoTrack = localMuxer.addTrack(videoFormat)
            var outAudioTrack = -1
            var muxerStarted = false

            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            var decInEos = false
            var decOutEos = false
            var encInEos = false
            var encOutEos = false
            var srcSampleCursor = 0.0
            var totalOutFrames = 0L

            // Helper to start muxer once AAC encoder emits output format.
            fun drainEnc(eos: Boolean) {
                while (true) {
                    val idx = localEnc.dequeueOutputBuffer(encInfo, if (eos) CODEC_TIMEOUT_US else 0L)
                    when {
                        idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                outAudioTrack = localMuxer.addTrack(localEnc.outputFormat)
                                localMuxer.start()
                                muxerStarted = true
                            }
                        }
                        idx >= 0 -> {
                            if ((encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                encInfo.size = 0
                            }
                            if (encInfo.size > 0 && muxerStarted && encInfo.presentationTimeUs <= videoDurationUs) {
                                val outBuf = localEnc.getOutputBuffer(idx)
                                if (outBuf != null) {
                                    outBuf.position(encInfo.offset)
                                    outBuf.limit(encInfo.offset + encInfo.size)
                                    localMuxer.writeSampleData(outAudioTrack, outBuf, encInfo)
                                }
                            }
                            val gotEos = (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            localEnc.releaseOutputBuffer(idx, false)
                            if (gotEos) {
                                encOutEos = true
                                break
                            }
                        }
                        else -> break
                    }
                }
            }

            // Resample PCM chunk into encoder input buffers.
            fun queueResampledPcm(srcShorts: ShortArray, frameCount: Int) {
                if (frameCount <= 0) return
                val step = safeSpeed.toDouble()
                var outShortsList = ShortArray(
                    ((frameCount / step).toInt() + 4).coerceAtLeast(channels) * channels
                )
                var outFrames = 0
                while (srcSampleCursor < frameCount - 1) {
                    val base = srcSampleCursor.toInt()
                    val frac = (srcSampleCursor - base).toFloat()
                    if ((outFrames + 1) * channels > outShortsList.size) {
                        outShortsList = outShortsList.copyOf(outShortsList.size * 2)
                    }
                    for (c in 0 until channels) {
                        val s0 = srcShorts[base * channels + c]
                        val s1 = srcShorts[(base + 1) * channels + c]
                        val valFloat = s0 + (s1 - s0) * frac
                        outShortsList[outFrames * channels + c] =
                            valFloat.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    outFrames++
                    srcSampleCursor += step
                }
                srcSampleCursor = (srcSampleCursor - frameCount).coerceAtLeast(0.0)

                var offsetShorts = 0
                val totalShorts = outFrames * channels
                while (offsetShorts < totalShorts) {
                    val inIdx = localEnc.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIdx < 0) {
                        drainEnc(eos = false)
                        continue
                    }
                    val inBuf = localEnc.getInputBuffer(inIdx) ?: break
                    inBuf.clear()
                    inBuf.order(ByteOrder.LITTLE_ENDIAN)
                    val maxShorts = (inBuf.capacity() / 2)
                    val copyShorts = min(maxShorts, totalShorts - offsetShorts)
                    val asShort = inBuf.asShortBuffer()
                    asShort.put(outShortsList, offsetShorts, copyShorts)
                    val ptsUs = (totalOutFrames * 1_000_000L) / sampleRate
                    localEnc.queueInputBuffer(inIdx, 0, copyShorts * 2, ptsUs, 0)
                    offsetShorts += copyShorts
                    totalOutFrames += (copyShorts / channels)
                    drainEnc(eos = false)
                }
            }

            // Pump audio decode -> resample -> encode first until muxer starts (or finishes).
            var guardTicks = 0
            while (!encOutEos && guardTicks++ < 50_000) {
                if (!decInEos) {
                    val inIdx = localDec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = localDec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            val n = audioExt.readSampleData(inBuf, 0)
                            if (n < 0) {
                                localDec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                decInEos = true
                            } else {
                                localDec.queueInputBuffer(inIdx, 0, n, audioExt.sampleTime, 0)
                                audioExt.advance()
                            }
                        }
                    }
                }
                if (!decOutEos) {
                    val outIdx = localDec.dequeueOutputBuffer(decInfo, CODEC_TIMEOUT_US)
                    if (outIdx >= 0) {
                        if (decInfo.size > 0) {
                            val outBuf = localDec.getOutputBuffer(outIdx)
                            if (outBuf != null) {
                                outBuf.position(decInfo.offset)
                                outBuf.limit(decInfo.offset + decInfo.size)
                                outBuf.order(ByteOrder.LITTLE_ENDIAN)
                                val shortBuf = outBuf.asShortBuffer()
                                val shorts = ShortArray(shortBuf.remaining())
                                shortBuf.get(shorts)
                                queueResampledPcm(shorts, shorts.size / channels)
                            }
                        }
                        val eos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        localDec.releaseOutputBuffer(outIdx, false)
                        if (eos) {
                            decOutEos = true
                            if (!encInEos) {
                                val encInIdx = localEnc.dequeueInputBuffer(CODEC_TIMEOUT_US)
                                if (encInIdx >= 0) {
                                    val ptsUs = (totalOutFrames * 1_000_000L) / sampleRate
                                    localEnc.queueInputBuffer(encInIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    encInEos = true
                                }
                            }
                        }
                    }
                }
                drainEnc(eos = decOutEos)
                if ((totalOutFrames * 1_000_000L) / sampleRate > videoDurationUs + 200_000L && !encInEos) {
                    val encInIdx = localEnc.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (encInIdx >= 0) {
                        val ptsUs = (totalOutFrames * 1_000_000L) / sampleRate
                        localEnc.queueInputBuffer(encInIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        encInEos = true
                    }
                }
            }

            if (!muxerStarted) return false

            // Copy all encoded video frames verbatim into the combined muxer.
            val copyBuf = ByteBuffer.allocate(AUDIO_BUFFER_SIZE * 4)
            val vidInfo = MediaCodec.BufferInfo()
            while (true) {
                copyBuf.clear()
                val size = videoExt.readSampleData(copyBuf, 0)
                if (size < 0) break
                vidInfo.offset = 0
                vidInfo.size = size
                vidInfo.presentationTimeUs = videoExt.sampleTime
                vidInfo.flags = if ((videoExt.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }
                localMuxer.writeSampleData(outVideoTrack, copyBuf, vidInfo)
                if (!videoExt.advance()) break
            }

            true
        } catch (e: Exception) {
            Log.w(TAG, "PCM slow-mo audio time-stretch failed", e)
            false
        } finally {
            try { audioDec?.stop() } catch (_: Exception) {}
            try { audioDec?.release() } catch (_: Exception) {}
            try { audioEnc?.stop() } catch (_: Exception) {}
            try { audioEnc?.release() } catch (_: Exception) {}
            try { audioExt?.release() } catch (_: Exception) {}
            try { videoExt?.release() } catch (_: Exception) {}
            try { muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
        }
    }

    // -------------------------------------------------------------------------
    // Helpers: image decode, colorspace conversion, Kotlin fallbacks
    // -------------------------------------------------------------------------

    private fun decodeOrientedBitmap(uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val orientation = try {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val raw = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, opts)
        } ?: return null

        val angle = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        return if (angle != 0f) {
            val matrix = Matrix().apply { postRotate(angle) }
            Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also {
                if (it !== raw) raw.recycle()
            }
        } else {
            raw
        }
    }

    private fun saveRgbaThumbnail(context: Context, rgba: ByteBuffer, w: Int, h: Int): String? {
        return try {
            rgba.rewind()
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            bmp.copyPixelsFromBuffer(rgba)
            val path = MediaMetadataHelper.saveBitmapThumbnail(context, bmp)
            bmp.recycle()
            path
        } catch (_: Exception) {
            null
        }
    }

    private fun buildModelSummary(request: ProcessingJobRequest): String {
        val upscaleName = modelRepository.getModelSpec(request.upscaleConfig.modelId)?.shortName
            ?: request.upscaleConfig.modelId
        val rifeName = modelRepository.getModelSpec(request.twixtorConfig.rifeModelId)?.shortName
            ?: request.twixtorConfig.rifeModelId
        return when (request.mode) {
            ProcessingMode.UPSCALE -> "$upscaleName ${request.upscaleConfig.targetScale.label}"
            ProcessingMode.TWIXTOR -> when (request.twixtorConfig.mode) {
                TwixtorMode.FPS_BOOST -> "$rifeName ${request.twixtorConfig.fpsBoostMultiplier.label}"
                TwixtorMode.SLOW_MO -> "$rifeName ${request.twixtorConfig.slowMoSpeed.label}"
            }
            ProcessingMode.BOTH -> "$rifeName + $upscaleName ${request.upscaleConfig.targetScale.label}"
        }
    }

    private fun ensureExtension(name: String, isImage: Boolean): String {
        val lower = name.lowercase()
        return if (isImage) {
            if (lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")) name else "$name.png"
        } else {
            if (lower.endsWith(".mp4")) name else "$name.mp4"
        }
    }

    /** Fast Kotlin luma SSIM + 16-bin histogram diff fallback when native library is absent. */
    private fun kotlinAnalyzeFramePair(
        prev: ByteBuffer,
        curr: ByteBuffer,
        w: Int,
        h: Int
    ): Pair<Float, Float> {
        val histPrev = IntArray(16)
        val histCurr = IntArray(16)
        val strideX = max(1, w / 64)
        val strideY = max(1, h / 64)
        var samples = 0
        var diffSum = 0.0

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val idx = (y * w + x) * 4
                val pR = prev.get(idx).toInt() and 0xFF
                val pG = prev.get(idx + 1).toInt() and 0xFF
                val pB = prev.get(idx + 2).toInt() and 0xFF
                val cR = curr.get(idx).toInt() and 0xFF
                val cG = curr.get(idx + 1).toInt() and 0xFF
                val cB = curr.get(idx + 2).toInt() and 0xFF

                val lP = (pR * 77 + pG * 150 + pB * 29) ushr 8
                val lC = (cR * 77 + cG * 150 + cB * 29) ushr 8
                histPrev[lP ushr 4]++
                histCurr[lC ushr 4]++
                diffSum += abs(lP - lC) / 255.0
                samples++
                x += strideX
            }
            y += strideY
        }
        if (samples == 0) return 0.5f to 0f

        var histDiff = 0.0
        for (i in 0 until 16) {
            histDiff += abs(histPrev[i] - histCurr[i]) / (samples * 2.0)
        }
        val ssimApprox = (1.0 - (diffSum / samples) * 1.4).toFloat().coerceIn(0f, 1f)
        return ssimApprox to histDiff.toFloat().coerceIn(0f, 1f)
    }

    /** Clean Kotlin bilinear + subtle unsharp-mask RGBA upscaler fallback. */
    private fun kotlinUpscaleRgba(
        inRgba: ByteBuffer,
        outRgba: ByteBuffer,
        inW: Int,
        inH: Int,
        outW: Int,
        outH: Int,
        denoiseLevel: Int
    ) {
        inRgba.rewind()
        outRgba.clear()
        val xRatio = (inW - 1).coerceAtLeast(0).toFloat() / (outW - 1).coerceAtLeast(1).toFloat()
        val yRatio = (inH - 1).coerceAtLeast(0).toFloat() / (outH - 1).coerceAtLeast(1).toFloat()
        val sharpen = if (denoiseLevel >= 2) 0.0f else 0.18f

        for (y in 0 until outH) {
            val gy = y * yRatio
            val y0 = gy.toInt()
            val y1 = min(y0 + 1, inH - 1)
            val fy = gy - y0

            for (x in 0 until outW) {
                val gx = x * xRatio
                val x0 = gx.toInt()
                val x1 = min(x0 + 1, inW - 1)
                val fx = gx - x0

                val i00 = (y0 * inW + x0) * 4
                val i10 = (y0 * inW + x1) * 4
                val i01 = (y1 * inW + x0) * 4
                val i11 = (y1 * inW + x1) * 4

                val w00 = (1f - fx) * (1f - fy)
                val w10 = fx * (1f - fy)
                val w01 = (1f - fx) * fy
                val w11 = fx * fy

                val outIdx = (y * outW + x) * 4
                for (c in 0..2) {
                    val v00 = inRgba.get(i00 + c).toInt() and 0xFF
                    val v10 = inRgba.get(i10 + c).toInt() and 0xFF
                    val v01 = inRgba.get(i01 + c).toInt() and 0xFF
                    val v11 = inRgba.get(i11 + c).toInt() and 0xFF
                    var value = v00 * w00 + v10 * w10 + v01 * w01 + v11 * w11
                    if (sharpen > 0f) {
                        val avg = (v00 + v10 + v01 + v11) * 0.25f
                        value += (value - avg) * sharpen
                    }
                    outRgba.put(outIdx + c, value.roundToInt().coerceIn(0, 255).toByte())
                }
                outRgba.put(outIdx + 3, 255.toByte())
            }
        }
        outRgba.position(0)
        outRgba.limit(outW * outH * 4)
    }

    /** Clean Kotlin bilinear RGBA downsampler (used only when hardware encoder caps max resolution). */
    private fun kotlinDownsampleRgba(
        inRgba: ByteBuffer,
        inW: Int,
        inH: Int,
        outRgba: ByteBuffer,
        outW: Int,
        outH: Int
    ) {
        kotlinUpscaleRgba(inRgba, outRgba, inW, inH, outW, outH, denoiseLevel = 0)
    }

    /** Kotlin frame blending fallback when native RIFE is unavailable. */
    private fun kotlinBlendRgba(
        frame0: ByteBuffer,
        frame1: ByteBuffer,
        out: ByteBuffer,
        t: Float,
        motionBlur: Boolean
    ) {
        val alpha = if (motionBlur) (t * 0.85f + 0.075f).coerceIn(0.05f, 0.95f) else t.coerceIn(0f, 1f)
        val inv = 1f - alpha
        val count = min(frame0.capacity(), min(frame1.capacity(), out.capacity()))
        frame0.rewind()
        frame1.rewind()
        out.clear()
        var i = 0
        while (i + 3 < count) {
            val r = ((frame0.get(i).toInt() and 0xFF) * inv + (frame1.get(i).toInt() and 0xFF) * alpha).toInt()
            val g = ((frame0.get(i + 1).toInt() and 0xFF) * inv + (frame1.get(i + 1).toInt() and 0xFF) * alpha).toInt()
            val b = ((frame0.get(i + 2).toInt() and 0xFF) * inv + (frame1.get(i + 2).toInt() and 0xFF) * alpha).toInt()
            out.put(i, r.coerceIn(0, 255).toByte())
            out.put(i + 1, g.coerceIn(0, 255).toByte())
            out.put(i + 2, b.coerceIn(0, 255).toByte())
            out.put(i + 3, 255.toByte())
            i += 4
        }
        out.position(0)
        out.limit(count)
    }
}

// -----------------------------------------------------------------------------
// Package-level YUV <-> RGBA helpers shared by decoder & encoder
// -----------------------------------------------------------------------------

private fun openAudioExtractor(context: Context, uri: Uri): MediaExtractor? {
    return try {
        MediaExtractor().apply { setDataSource(context, uri, null) }
    } catch (_: Exception) {
        null
    }
}

private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int {
    for (i in 0 until extractor.trackCount) {
        val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
        if (mime.startsWith(mimePrefix)) return i
    }
    return -1
}

private fun yuvImageToRgba(image: Image, destRgba: ByteBuffer, targetW: Int, targetH: Int) {
    val crop = image.cropRect
    val imgW = crop.width()
    val imgH = crop.height()
    val yPlane = image.planes[0]
    val uPlane = image.planes[1]
    val vPlane = image.planes[2]

    val yBuf = yPlane.buffer
    val uBuf = uPlane.buffer
    val vBuf = vPlane.buffer

    val yRowStride = yPlane.rowStride
    val yPixStride = yPlane.pixelStride
    val uRowStride = uPlane.rowStride
    val uPixStride = uPlane.pixelStride
    val vRowStride = vPlane.rowStride
    val vPixStride = vPlane.pixelStride

    // Fast path: multi-threaded C++ conversion (preserves non-zero plane buffer positions via slice).
    destRgba.clear()
    if (NativeEngine.yuvPlanesToRgba(
            yBuf, yRowStride, yPixStride,
            uBuf, uRowStride, uPixStride,
            vBuf, vRowStride, vPixStride,
            crop.left, crop.top, imgW, imgH,
            destRgba, targetW, targetH
        )
    ) {
        destRgba.position(0)
        destRgba.limit(targetW * targetH * 4)
        return
    }

    val ySlice = if (yBuf.position() > 0) yBuf.slice() else yBuf
    val uSlice = if (uBuf.position() > 0) uBuf.slice() else uBuf
    val vSlice = if (vBuf.position() > 0) vBuf.slice() else vBuf
    val limitW = min(targetW, imgW)
    val limitH = min(targetH, imgH)

    for (row in 0 until targetH) {
        val srcY = crop.top + min(row, limitH - 1).coerceAtLeast(0)
        val yRowOffset = srcY * yRowStride
        val uvRow = srcY shr 1
        val uRowOffset = uvRow * uRowStride
        val vRowOffset = uvRow * vRowStride

        for (col in 0 until targetW) {
            val srcX = crop.left + min(col, limitW - 1).coerceAtLeast(0)
            val uvCol = srcX shr 1

            val yVal = (ySlice.get(yRowOffset + srcX * yPixStride).toInt() and 0xFF)
            val uVal = (uSlice.get(uRowOffset + uvCol * uPixStride).toInt() and 0xFF) - 128
            val vVal = (vSlice.get(vRowOffset + uvCol * vPixStride).toInt() and 0xFF) - 128

            // BT.601 studio-swing-tolerant YUV -> RGB
            val c = (yVal - 16).coerceAtLeast(0)
            val r = ((298 * c + 409 * vVal + 128) shr 8).coerceIn(0, 255)
            val g = ((298 * c - 100 * uVal - 208 * vVal + 128) shr 8).coerceIn(0, 255)
            val b = ((298 * c + 516 * uVal + 128) shr 8).coerceIn(0, 255)

            destRgba.put(r.toByte())
            destRgba.put(g.toByte())
            destRgba.put(b.toByte())
            destRgba.put(255.toByte())
        }
    }
    destRgba.flip()
}

private fun writeRgbaToYuvImage(rgba: ByteBuffer, width: Int, height: Int, image: Image) {
    rgba.rewind()
    val yPlane = image.planes[0]
    val uPlane = image.planes[1]
    val vPlane = image.planes[2]

    val yBuf = yPlane.buffer
    val uBuf = uPlane.buffer
    val vBuf = vPlane.buffer

    val yRowStride = yPlane.rowStride
    val yPixStride = yPlane.pixelStride
    val uRowStride = uPlane.rowStride
    val uPixStride = uPlane.pixelStride
    val vRowStride = vPlane.rowStride
    val vPixStride = vPlane.pixelStride

    // Fast path: multi-threaded C++ conversion directly into MediaCodec input Image planes
    if (NativeEngine.rgbaToYuvPlanes(
            rgba, width, height,
            yBuf, yRowStride, yPixStride,
            uBuf, uRowStride, uPixStride,
            vBuf, vRowStride, vPixStride
        )
    ) {
        return
    }

    val ySlice = if (yBuf.position() > 0) yBuf.slice() else yBuf
    val uSlice = if (uBuf.position() > 0) uBuf.slice() else uBuf
    val vSlice = if (vBuf.position() > 0) vBuf.slice() else vBuf

    for (row in 0 until height) {
        val yRowOffset = row * yRowStride
        val uvRowOffsetU = (row shr 1) * uRowStride
        val uvRowOffsetV = (row shr 1) * vRowStride

        for (col in 0 until width) {
            val px = (row * width + col) * 4
            val r = rgba.get(px).toInt() and 0xFF
            val g = rgba.get(px + 1).toInt() and 0xFF
            val b = rgba.get(px + 2).toInt() and 0xFF

            val y = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(16, 235)
            ySlice.put(yRowOffset + col * yPixStride, y.toByte())

            if ((row and 1) == 0 && (col and 1) == 0) {
                val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(16, 240)
                val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(16, 240)
                val uvCol = col shr 1
                uSlice.put(uvRowOffsetU + uvCol * uPixStride, u.toByte())
                vSlice.put(uvRowOffsetV + uvCol * vPixStride, v.toByte())
            }
        }
    }
}

private fun writeRgbaToYuvBufferStrided(
    rgba: ByteBuffer,
    width: Int,
    height: Int,
    destYuv: ByteBuffer,
    stride: Int,
    sliceHeight: Int,
    formatMode: Int
) {
    rgba.rewind()
    val effStride = max(stride, width)
    val effSliceH = max(sliceHeight, height)
    val yPlaneBytes = effStride * effSliceH
    val uvTotalBytes = ((effStride + 1) shr 1) * ((effSliceH + 1) shr 1) * 2
    val totalBytes = min(destYuv.capacity(), yPlaneBytes + uvTotalBytes)

    if (NativeEngine.rgbaToYuvStrided(rgba, width, height, destYuv, effStride, effSliceH, formatMode)) {
        destYuv.position(0)
        destYuv.limit(totalBytes)
        return
    }

    // Kotlin strided fallback (mirrors C++ rgbaToYuvStrided for NV12 / NV21 / I420).
    val uvStride = (effStride + 1) shr 1
    val uvSliceH = (effSliceH + 1) shr 1
    val uPlaneBytes = uvStride * uvSliceH

    for (row in 0 until height) {
        val yRowOff = row * effStride
        for (col in 0 until width) {
            val px = (row * width + col) * 4
            val r = rgba.get(px).toInt() and 0xFF
            val g = rgba.get(px + 1).toInt() and 0xFF
            val b = rgba.get(px + 2).toInt() and 0xFF
            val y = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(16, 235)
            if (yRowOff + col < destYuv.capacity()) {
                destYuv.put(yRowOff + col, y.toByte())
            }
            if ((row and 1) == 0 && (col and 1) == 0) {
                val u = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(16, 240)
                val v = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(16, 240)
                val uvRow = row shr 1
                val uvCol = col shr 1
                when (formatMode) {
                    0 -> { // NV12
                        val idx = yPlaneBytes + uvRow * effStride + uvCol * 2
                        if (idx + 1 < destYuv.capacity()) {
                            destYuv.put(idx, u.toByte())
                            destYuv.put(idx + 1, v.toByte())
                        }
                    }
                    1 -> { // NV21
                        val idx = yPlaneBytes + uvRow * effStride + uvCol * 2
                        if (idx + 1 < destYuv.capacity()) {
                            destYuv.put(idx, v.toByte())
                            destYuv.put(idx + 1, u.toByte())
                        }
                    }
                    else -> { // I420
                        val uIdx = yPlaneBytes + uvRow * uvStride + uvCol
                        val vIdx = yPlaneBytes + uPlaneBytes + uvRow * uvStride + uvCol
                        if (uIdx < destYuv.capacity()) destYuv.put(uIdx, u.toByte())
                        if (vIdx < destYuv.capacity()) destYuv.put(vIdx, v.toByte())
                    }
                }
            }
        }
    }
    destYuv.position(0)
    destYuv.limit(totalBytes)
}
