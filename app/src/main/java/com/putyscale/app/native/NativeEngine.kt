package com.putyscale.app.native

import android.util.Log
import com.putyscale.app.domain.model.GpuDeviceInfo
import java.nio.ByteBuffer

/**
 * Shared JNI bridge contract between Kotlin media pipeline and C++17 Vulkan/ncnn engine.
 *
 * Native library: libputyscale_engine.so
 * Implemented in: app/src/main/cpp/native_engine.cpp
 *
 * Frame buffers are tightly packed RGBA_8888 (4 bytes per pixel, width * height * 4 bytes).
 */
object NativeEngine {
    private const val TAG = "PutyScaleNative"

    @Volatile
    var isLibraryLoaded: Boolean = false
        private set

    init {
        isLibraryLoaded = try {
            System.loadLibrary("putyscale_engine")
            true
        } catch (t: UnsatisfiedLinkError) {
            Log.w(TAG, "libputyscale_engine not loaded, using Kotlin fallback path", t)
            false
        }
    }

    /** Returns formatted GPU/Vulkan device summary string: "vulkan|deviceName|driverVersion|fp16|vramMb|ncnnLinked" */
    private external fun nativeGetGpuInfoString(): String

    /** Initialize global Vulkan/ncnn context. Returns 0 on success. */
    private external fun nativeInitEngine(useVulkan: Boolean, useFp16: Boolean): Int

    /** Release all native model handles and GPU allocations. */
    private external fun nativeReleaseEngine()

    /**
     * Load an upscaler model (either built-in "anime4k_fsr_fast" shader or ncnn .param/.bin).
     * @param denoiseLevel 0=Off, 1=Low, 2=Medium, 3=High
     * @param tileSize 0=Auto, or 128/192/256
     */
    private external fun nativeLoadUpscaler(
        modelId: String,
        paramPath: String,
        binPath: String,
        scale: Int,
        denoiseLevel: Int,
        tileSize: Int,
        useFp16: Boolean
    ): Boolean

    /**
     * Load a RIFE optical flow interpolation model.
     * @param uhdMode 0=Auto (>=1440p uses 0.5x flow scale), 1=Force On, 2=Force Off
     */
    private external fun nativeLoadRife(
        modelId: String,
        paramPath: String,
        binPath: String,
        uhdMode: Int,
        useFp16: Boolean
    ): Boolean

    /**
     * Analyze two consecutive RGBA_8888 frames for duplicate detection and scene cuts.
     * Returns float[2] = { ssimScore (0..1), histogramDiff (0..1) }.
     */
    private external fun nativeAnalyzeFramePair(
        prevRgba: ByteBuffer,
        currRgba: ByteBuffer,
        width: Int,
        height: Int
    ): FloatArray

    /**
     * Upscale a single RGBA_8888 frame (tiled FP16 inference with 16px feathered overlap, or Anime4K/FSR shader).
     * Output buffer must be sized (width * scale) * (height * scale) * 4 bytes.
     */
    private external fun nativeUpscaleFrame(
        inRgba: ByteBuffer,
        outRgba: ByteBuffer,
        width: Int,
        height: Int,
        scale: Int,
        denoiseLevel: Int,
        useFastShader: Boolean
    ): Int

    /**
     * Interpolate an intermediate frame at timestep t in (0, 1) between frame0 and frame1.
     * Optional motionBlur blends slightly around t.
     */
    private external fun nativeInterpolateFrame(
        frame0Rgba: ByteBuffer,
        frame1Rgba: ByteBuffer,
        outRgba: ByteBuffer,
        width: Int,
        height: Int,
        timestep: Float,
        motionBlur: Boolean
    ): Int

    // -------------------------------------------------------------------------
    // Safe Kotlin wrappers
    // -------------------------------------------------------------------------

    fun getGpuInfo(): GpuDeviceInfo {
        if (!isLibraryLoaded) {
            return GpuDeviceInfo(
                vulkanSupported = false,
                deviceName = "JVM/Software Fallback",
                driverVersion = "N/A",
                fp16Supported = true,
                vramBudgetMb = 0,
                ncnnLinked = false,
                nativeLoaded = false
            )
        }
        return try {
            val parts = nativeGetGpuInfoString().split("|")
            GpuDeviceInfo(
                vulkanSupported = parts.getOrNull(0) == "1",
                deviceName = parts.getOrNull(1) ?: "Unknown GPU",
                driverVersion = parts.getOrNull(2) ?: "N/A",
                fp16Supported = parts.getOrNull(3) != "0",
                vramBudgetMb = parts.getOrNull(4)?.toIntOrNull() ?: 0,
                ncnnLinked = parts.getOrNull(5) == "1",
                nativeLoaded = true
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Failed querying GPU info", t)
            GpuDeviceInfo(nativeLoaded = false, deviceName = "Fallback (${t.javaClass.simpleName})")
        }
    }

    fun initEngine(useVulkan: Boolean = true, useFp16: Boolean = true): Boolean {
        if (!isLibraryLoaded) return false
        return try {
            nativeInitEngine(useVulkan, useFp16) == 0
        } catch (t: Throwable) {
            Log.e(TAG, "nativeInitEngine failed", t)
            false
        }
    }

    fun releaseEngine() {
        if (!isLibraryLoaded) return
        try {
            nativeReleaseEngine()
        } catch (t: Throwable) {
            Log.w(TAG, "nativeReleaseEngine failed", t)
        }
    }

    fun loadUpscaler(
        modelId: String,
        paramPath: String,
        binPath: String,
        scale: Int,
        denoiseLevel: Int,
        tileSize: Int,
        useFp16: Boolean
    ): Boolean {
        if (!isLibraryLoaded) return false
        return try {
            nativeLoadUpscaler(modelId, paramPath, binPath, scale, denoiseLevel, tileSize, useFp16)
        } catch (t: Throwable) {
            Log.e(TAG, "nativeLoadUpscaler failed for $modelId", t)
            false
        }
    }

    fun loadRife(
        modelId: String,
        paramPath: String,
        binPath: String,
        uhdMode: Int,
        useFp16: Boolean
    ): Boolean {
        if (!isLibraryLoaded) return false
        return try {
            nativeLoadRife(modelId, paramPath, binPath, uhdMode, useFp16)
        } catch (t: Throwable) {
            Log.e(TAG, "nativeLoadRife failed for $modelId", t)
            false
        }
    }

    /** Returns Pair(ssimScore, histogramDiff). */
    fun analyzeFramePair(
        prevRgba: ByteBuffer,
        currRgba: ByteBuffer,
        width: Int,
        height: Int
    ): Pair<Float, Float> {
        if (!isLibraryLoaded) return Pair(0.5f, 0.05f)
        return try {
            val result = nativeAnalyzeFramePair(prevRgba, currRgba, width, height)
            Pair(result.getOrElse(0) { 0.5f }, result.getOrElse(1) { 0.05f })
        } catch (t: Throwable) {
            Log.w(TAG, "nativeAnalyzeFramePair failed", t)
            Pair(0.5f, 0.05f)
        }
    }

    fun upscaleFrame(
        inRgba: ByteBuffer,
        outRgba: ByteBuffer,
        width: Int,
        height: Int,
        scale: Int,
        denoiseLevel: Int,
        useFastShader: Boolean
    ): Boolean {
        if (!isLibraryLoaded) return false
        return try {
            nativeUpscaleFrame(inRgba, outRgba, width, height, scale, denoiseLevel, useFastShader) == 0
        } catch (t: Throwable) {
            Log.e(TAG, "nativeUpscaleFrame failed", t)
            false
        }
    }

    fun interpolateFrame(
        frame0Rgba: ByteBuffer,
        frame1Rgba: ByteBuffer,
        outRgba: ByteBuffer,
        width: Int,
        height: Int,
        timestep: Float,
        motionBlur: Boolean
    ): Boolean {
        if (!isLibraryLoaded) return false
        return try {
            nativeInterpolateFrame(
                frame0Rgba,
                frame1Rgba,
                outRgba,
                width,
                height,
                timestep.coerceIn(0.01f, 0.99f),
                motionBlur
            ) == 0
        } catch (t: Throwable) {
            Log.e(TAG, "nativeInterpolateFrame failed", t)
            false
        }
    }
}
