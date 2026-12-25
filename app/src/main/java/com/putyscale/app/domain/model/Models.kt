package com.putyscale.app.domain.model

enum class AppTab(val label: String) {
    STUDIO("Studio"),
    CLIPS("Clips"),
    SETTINGS("Settings")
}

enum class ProcessingMode(val label: String, val helperCaption: String) {
    UPSCALE(
        label = "Upscale",
        helperCaption = "Sharpens details and boosts resolution up to 4K with on-device AI or fast shaders."
    ),
    TWIXTOR(
        label = "Twixtor",
        helperCaption = "RIFE optical flow creates silky-smooth 60fps boosts or dramatic slow-motion ramps."
    ),
    BOTH(
        label = "Both",
        helperCaption = "Dedupes & runs RIFE flow at native res first, then tiled AI upscale for peak quality."
    )
}

enum class TargetScale(val factor: Int, val label: String) {
    X2(2, "2x"),
    X4(4, "4x")
}

enum class DenoiseLevel(val level: Int, val label: String) {
    OFF(0, "Off"),
    LOW(1, "Low"),
    MEDIUM(2, "Medium"),
    HIGH(3, "High")
}

enum class ContentType(val label: String) {
    ANIME("Anime"),
    REAL_LIFE("Real-Life")
}

enum class TwixtorMode(val label: String) {
    FPS_BOOST("FPS Boost"),
    SLOW_MO("Slow-Mo")
}

enum class FpsBoostMultiplier(
    val label: String,
    val factor: Int,
    val targetFps: Int? = null
) {
    X2("2x", 2),
    X3("3x", 3),
    X4("4x", 4),
    FPS_60("60fps", 2, targetFps = 60),
    FPS_120("120fps", 4, targetFps = 120),
    X8("8x", 8),
    X12("12x", 12),
    X16("16x", 16);

    val isTarget60: Boolean get() = targetFps == 60
}

enum class SlowMoSpeed(val label: String, val speedMultiplier: Float) {
    X0_25("0.25x", 0.25f),
    X0_5("0.5x", 0.5f),
    X0_75("0.75x", 0.75f),
    CURVE("Curve", 0.5f)
}

enum class SceneCutSensitivity(val label: String, val threshold: Float) {
    LOW("Low", 0.42f),
    MEDIUM("Medium", 0.30f),
    HIGH("High", 0.20f),
    EXTREME("Extreme", 0.12f)
}

enum class ModelTier(val label: String) {
    INSTANT("Instant"),
    FAST("Fast AI"),
    BALANCED("Balanced"),
    HIGH_QUALITY("HQ"),
    ULTRA_SMOOTH("Ultra Smooth")
}

enum class ModelCategory {
    UPSCALER,
    RIFE
}

enum class ModelInstallStatus {
    BUILT_IN,
    NOT_DOWNLOADED,
    DOWNLOADING,
    VERIFYING,
    INSTALLED,
    ERROR
}

enum class UhdMode(val code: Int, val label: String) {
    AUTO(0, "Auto"),
    ON(1, "On"),
    OFF(2, "Off")
}

enum class TileSizeOption(val pixels: Int, val label: String) {
    AUTO(0, "Auto"),
    S128(128, "128"),
    S192(192, "192"),
    S256(256, "256")
}

enum class OutputCodec(val mimeType: String, val label: String) {
    H264("video/avc", "H.264"),
    HEVC("video/hevc", "HEVC")
}

enum class BitratePreset(val label: String, val bitsPerPixelPerFrame: Float) {
    STANDARD("Standard", 0.10f),
    HIGH("High", 0.18f),
    LOSSLESS_ISH("Lossless-ish", 0.35f)
}

enum class SlowMoAudioMode(val label: String) {
    MUTE("Mute"),
    TIME_STRETCH("Time-Stretch")
}

enum class ProcessingStage(val label: String) {
    IDLE("Idle"),
    PREPARING("Preparing"),
    DEDUPE("Dedupe"),
    RIFE("RIFE"),
    UPSCALE("Upscale"),
    ENCODE("Encode"),
    MUX("Finalizing"),
    COMPLETED("Completed"),
    PAUSED("Paused"),
    CANCELLED("Cancelled"),
    FAILED("Failed")
}

enum class ThermalLevel(val label: String) {
    NORMAL("Cool"),
    MODERATE("Warm"),
    SEVERE("Throttling"),
    CRITICAL("Paused (Hot)")
}

enum class MediaKind {
    VIDEO,
    IMAGE
}

data class CurvePoint(
    val timeFraction: Float,   // 0f..1f
    val speedMultiplier: Float // 0.15f..2.5f
) {
    companion object {
        val DEFAULT_RAMP: List<CurvePoint> = listOf(
            CurvePoint(0.00f, 1.0f),
            CurvePoint(0.25f, 1.25f),
            CurvePoint(0.50f, 0.25f),
            CurvePoint(0.75f, 1.50f),
            CurvePoint(1.00f, 1.0f)
        )
    }
}

data class MediaClipInfo(
    val uriString: String,
    val displayName: String,
    val kind: MediaKind,
    val width: Int,
    val height: Int,
    val fps: Float,
    val durationMs: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val thumbnailPath: String? = null,
    val hasAudio: Boolean = true
) {
    val resolutionLabel: String get() = "${width}×${height}"
    val fpsLabel: String get() = if (kind == MediaKind.IMAGE) "Still" else "${fps.toInt()}fps"
}

data class ModelSpec(
    val id: String,
    val displayName: String,
    val shortName: String,
    val category: ModelCategory,
    val tier: ModelTier,
    val contentType: ContentType?,
    val description: String,
    val fileSizeBytes: Long,
    val downloadUrl: String,
    val sha256: String,
    val supportedScales: List<Int>,
    val supportsDenoise: Boolean = false,
    val builtIn: Boolean = false,
    val paramFilename: String,
    val binFilename: String,
    val status: ModelInstallStatus = if (builtIn) ModelInstallStatus.BUILT_IN else ModelInstallStatus.NOT_DOWNLOADED,
    val downloadProgress: Float = if (builtIn) 1f else 0f,
    val downloadedBytes: Long = 0L,
    val localDirPath: String? = null,
    val errorMessage: String? = null
) {
    val isReady: Boolean
        get() = status == ModelInstallStatus.BUILT_IN || status == ModelInstallStatus.INSTALLED

    val sizeLabel: String
        get() = when {
            builtIn -> "Built-in"
            fileSizeBytes >= 1_000_000L -> String.format("%.1f MB", fileSizeBytes / 1_000_000.0)
            else -> "${fileSizeBytes / 1000L} KB"
        }
}

data class UpscaleConfig(
    val modelId: String = "anime4k_fsr_fast",
    val targetScale: TargetScale = TargetScale.X2,
    val denoiseLevel: DenoiseLevel = DenoiseLevel.LOW,
    val contentType: ContentType = ContentType.ANIME
)

data class TwixtorConfig(
    val mode: TwixtorMode = TwixtorMode.FPS_BOOST,
    val fpsBoostMultiplier: FpsBoostMultiplier = FpsBoostMultiplier.X2,
    val slowMoSpeed: SlowMoSpeed = SlowMoSpeed.X0_5,
    val speedRampCurve: List<CurvePoint> = CurvePoint.DEFAULT_RAMP,
    val rifeModelId: String = "rife_v4_25",
    val animeDedupe: Boolean = true,
    val motionBlur: Boolean = false,
    val sceneCutSensitivity: SceneCutSensitivity = SceneCutSensitivity.MEDIUM,
    val slowMoAudioMode: SlowMoAudioMode = SlowMoAudioMode.MUTE
)

enum class ParallelFramesOption(val count: Int, val label: String) {
    AUTO(0, "Auto"),
    X1(1, "1×"),
    X2(2, "2×"),
    X4(4, "4×"),
    X8(8, "8×"),
    X12(12, "12×"),
    X16(16, "16×"),
    MAX(-1, "Max");

    fun resolve(availableCores: Int = Runtime.getRuntime().availableProcessors()): Int {
        val cores = availableCores.coerceAtLeast(1)
        return when (this) {
            AUTO -> (cores / 2).coerceIn(2, 8)
            X1 -> 1
            X2 -> 2
            X4 -> 4
            X8 -> 8
            X12 -> 12
            X16 -> 16
            MAX -> cores.coerceIn(2, 16)
        }
    }
}

data class EngineSettings(
    val fp16Enabled: Boolean = true,
    val uhdMode: UhdMode = UhdMode.AUTO,
    val tileSize: TileSizeOption = TileSizeOption.AUTO,
    val outputCodec: OutputCodec = OutputCodec.H264,
    val bitratePreset: BitratePreset = BitratePreset.HIGH,
    val thermalGuardEnabled: Boolean = true,
    val slowMoAudioMode: SlowMoAudioMode = SlowMoAudioMode.MUTE,
    val parallelFrames: ParallelFramesOption = ParallelFramesOption.AUTO
)

data class ProcessingJobRequest(
    val jobId: String,
    val input: MediaClipInfo,
    val mode: ProcessingMode,
    val upscaleConfig: UpscaleConfig,
    val twixtorConfig: TwixtorConfig,
    val engineSettings: EngineSettings,
    val outputFileName: String
)

data class ProcessingProgress(
    val jobId: String? = null,
    val isActive: Boolean = false,
    val isPaused: Boolean = false,
    val stage: ProcessingStage = ProcessingStage.IDLE,
    val progress: Float = 0f,
    val processedFrames: Int = 0,
    val totalFrames: Int = 0,
    val currentFps: Float = 0f,
    val etaSeconds: Long = 0L,
    val thermalLevel: ThermalLevel = ThermalLevel.NORMAL,
    val inputLabel: String = "",
    val outputLabel: String = "",
    val errorMessage: String? = null
)

data class CompletedClip(
    val id: String,
    val title: String,
    val sourceUri: String,
    val outputPath: String,
    val thumbnailPath: String?,
    val mediaKind: MediaKind,
    val processingMode: ProcessingMode,
    val inputWidth: Int,
    val inputHeight: Int,
    val inputFps: Float,
    val outputWidth: Int,
    val outputHeight: Int,
    val outputFps: Float,
    val durationMs: Long,
    val outputSizeBytes: Long,
    val modelSummary: String,
    val createdAtEpochMs: Long
) {
    val beforeBadge: String
        get() = if (mediaKind == MediaKind.IMAGE) "${inputWidth}×${inputHeight}" else "${inputWidth}×${inputHeight} · ${inputFps.toInt()}fps"
    val afterBadge: String
        get() = if (mediaKind == MediaKind.IMAGE) "${outputWidth}×${outputHeight}" else "${outputWidth}×${outputHeight} · ${outputFps.toInt()}fps"
}

data class GpuDeviceInfo(
    val vulkanSupported: Boolean = false,
    val deviceName: String = "GLES / CPU Fallback",
    val driverVersion: String = "N/A",
    val fp16Supported: Boolean = true,
    val vramBudgetMb: Int = 0,
    val ncnnLinked: Boolean = false,
    val nativeLoaded: Boolean = false
)
