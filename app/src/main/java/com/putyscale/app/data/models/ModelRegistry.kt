package com.putyscale.app.data.models

import com.putyscale.app.domain.model.ContentType
import com.putyscale.app.domain.model.ModelCategory
import com.putyscale.app.domain.model.ModelInstallStatus
import com.putyscale.app.domain.model.ModelSpec
import com.putyscale.app.domain.model.ModelTier

/**
 * Complete on-device model registry for PutyScale.
 *
 * All downloadable model archives point to real, verified FP16 ncnn releases from
 * `TNTwise/real-video-enhancer-models` with pinned SHA-256 checksums and exact
 * archive `.param`/`.bin` paths.
 */
object ModelRegistry {

    const val INSTANT_MODEL_ID = "anime4k_fsr_fast"
    const val DEFAULT_RIFE_MODEL_ID = "rife_v4_25"

    private const val RVE_BASE =
        "https://github.com/TNTwise/real-video-enhancer-models/releases/download/models"

    val defaultModels: List<ModelSpec> = listOf(
        // -----------------------------------------------------------------
        // Upscalers (7)
        // -----------------------------------------------------------------
        ModelSpec(
            id = INSTANT_MODEL_ID,
            displayName = "Anime4K + FSR Fast",
            shortName = "Instant Shader",
            category = ModelCategory.UPSCALER,
            tier = ModelTier.INSTANT,
            contentType = ContentType.ANIME,
            description = "Built-in Anime4K line clamp and AMD FSR 1.0 (EASU + RCAS) sharpening. Zero download, runs immediately.",
            fileSizeBytes = 0L,
            downloadUrl = "",
            sha256 = "builtin-shader-v1",
            supportedScales = listOf(2, 4),
            supportsDenoise = true,
            builtIn = true,
            paramFilename = "builtin.param",
            binFilename = "builtin.bin",
            status = ModelInstallStatus.BUILT_IN,
            downloadProgress = 1f
        ),
        ModelSpec(
            id = "realesrgan_animevideov3",
            displayName = "RealESRGAN AnimeVideo v3",
            shortName = "AnimeVideo v3",
            category = ModelCategory.UPSCALER,
            tier = ModelTier.FAST,
            contentType = ContentType.ANIME,
            description = "Compact anime video restoration ncnn FP16 model tuned for crisp line art and low flicker.",
            fileSizeBytes = 1_167_143L,
            downloadUrl = "$RVE_BASE/realesr-animevideov3-x4.tar.gz",
            sha256 = "6f78411c3a012c2789e4aa971441ca0aa366b76449cdc35c730f945aa2f4f362",
            supportedScales = listOf(2, 4),
            supportsDenoise = false,
            builtIn = false,
            paramFilename = "realesr-animevideov3-x4/realesr-animevideov3-x4.param",
            binFilename = "realesr-animevideov3-x4/realesr-animevideov3-x4.bin"
        ),
        ModelSpec(
            id = "span_x2_x4",
            displayName = "Nomos8K SPAN (General)",
            shortName = "SPAN x4",
            category = ModelCategory.UPSCALER,
            tier = ModelTier.FAST,
            contentType = ContentType.REAL_LIFE,
            description = "Swift Parameter-free Attention Network (Nomos8K OTF Medium) for live-action and general video with tiny footprint.",
            fileSizeBytes = 805_018L,
            downloadUrl = "$RVE_BASE/4xNomos8k_span_otf_medium.tar.gz",
            sha256 = "1169d5a4d69ab11198ba1fc0b336b1aa65c6bcd5c95b166a05dc82fecaa2d609",
            supportedScales = listOf(2, 4),
            supportsDenoise = false,
            builtIn = false,
            paramFilename = "4xNomos8k_span_otf_medium/4xNomos8k_span_otf_medium.param",
            binFilename = "4xNomos8k_span_otf_medium/4xNomos8k_span_otf_medium.bin"
        ),
        ModelSpec(
            id = "real_cugan_se",
            displayName = "Real-CUGAN Conservative 2x",
            shortName = "Real-CUGAN",
            category = ModelCategory.UPSCALER,
            tier = ModelTier.BALANCED,
            contentType = ContentType.ANIME,
            description = "Balanced anime super-resolution (Real-CUGAN SE conservative) preserving subtle textures without oversharpening.",
            fileSizeBytes = 2_398_104L,
            downloadUrl = "$RVE_BASE/up2x-conservative.tar.gz",
            sha256 = "d23cf0235b8b0208d5c042044aec386cf9fe9a4d9ecc3f8d1ddf97c23b54262b",
            supportedScales = listOf(2, 4),
            supportsDenoise = true,
            builtIn = false,
            paramFilename = "up2x-conservative/up2x-conservative.param",
            binFilename = "up2x-conservative/up2x-conservative.bin"
        ),
        ModelSpec(
            id = "ultrasharp_compact",
            displayName = "OpenProteus Compact 2x",
            shortName = "Proteus Compact",
            category = ModelCategory.UPSCALER,
            tier = ModelTier.BALANCED,
            contentType = ContentType.REAL_LIFE,
            description = "Crisp compact enhancer tuned for real-life footage, game captures, and social edits.",
            fileSizeBytes = 1_123_490L,
            downloadUrl = "$RVE_BASE/2x_OpenProteus_Compact_i2_70K.tar.gz",
            sha256 = "0d96689273650613726ebae4482cdc56943f46e819f99109054d0ca325d6a7c7",
            supportedScales = listOf(2, 4),
            supportsDenoise = true,
            builtIn = false,
            paramFilename = "2x_OpenProteus_Compact_i2_70K/2x_OpenProteus_Compact_i2_70K.param",
            binFilename = "2x_OpenProteus_Compact_i2_70K/2x_OpenProteus_Compact_i2_70K.bin"
        ),
        ModelSpec(
            id = "realesrgan_x4plus_anime",
            displayName = "RealESRGAN x4plus Anime",
            shortName = "ESRGAN Anime HQ",
            category = ModelCategory.UPSCALER,
            tier = ModelTier.HIGH_QUALITY,
            contentType = ContentType.ANIME,
            description = "High-detail tiled RRDB anime model for crisp 4K illustrations, posters, and hero AMV shots.",
            fileSizeBytes = 8_280_323L,
            downloadUrl = "$RVE_BASE/realesrgan-x4plus-anime.tar.gz",
            sha256 = "beb8628ff0b56573741709ce93bcf60f8f29bd3a3850bff07afbabb2f3a5864f",
            supportedScales = listOf(2, 4),
            supportsDenoise = false,
            builtIn = false,
            paramFilename = "realesrgan-x4plus-anime/realesrgan-x4plus-anime.param",
            binFilename = "realesrgan-x4plus-anime/realesrgan-x4plus-anime.bin"
        ),
        ModelSpec(
            id = "realesrgan_x4plus",
            displayName = "RealESRGAN x4plus",
            shortName = "ESRGAN HQ",
            category = ModelCategory.UPSCALER,
            tier = ModelTier.HIGH_QUALITY,
            contentType = ContentType.REAL_LIFE,
            description = "Flagship real-life restoration network with tiled FP16 inference and 16px feathered overlap blending.",
            fileSizeBytes = 30_939_090L,
            downloadUrl = "$RVE_BASE/realesrgan-x4plus.tar.gz",
            sha256 = "0f71f89d8eec1ad7cd3dc09e8b0d3a75d81c90a033c9c707395e5d18c302a7eb",
            supportedScales = listOf(2, 4),
            supportsDenoise = true,
            builtIn = false,
            paramFilename = "realesrgan-x4plus/realesrgan-x4plus.param",
            binFilename = "realesrgan-x4plus/realesrgan-x4plus.bin"
        ),

        // -----------------------------------------------------------------
        // RIFE Optical Flow Interpolation Models (3)
        // -----------------------------------------------------------------
        ModelSpec(
            id = "rife_v4_15_lite",
            displayName = "RIFE v4.15",
            shortName = "v4.15",
            category = ModelCategory.RIFE,
            tier = ModelTier.FAST,
            contentType = null,
            description = "Fast RIFE optical flow tuned for 60fps boosting and low VRAM pressure.",
            fileSizeBytes = 10_022_043L,
            downloadUrl = "$RVE_BASE/rife-v4.15.tar.gz",
            sha256 = "cdbc341ceeb5972ac4a4bfe2c309cdc7375545ef69a6187a16859b2ca0637f55",
            supportedScales = listOf(1),
            supportsDenoise = false,
            builtIn = false,
            paramFilename = "rife-v4.15/flownet.param",
            binFilename = "rife-v4.15/flownet.bin"
        ),
        ModelSpec(
            id = DEFAULT_RIFE_MODEL_ID,
            displayName = "RIFE v4.25",
            shortName = "v4.25",
            category = ModelCategory.RIFE,
            tier = ModelTier.BALANCED,
            contentType = null,
            description = "Default balanced optical-flow model for both anime and live-action Twixtor with UHD 0.5x flow mode.",
            fileSizeBytes = 10_553_990L,
            downloadUrl = "$RVE_BASE/rife-v4.25.tar.gz",
            sha256 = "1eb37a4719ea193e80709aeb219049a72c2692923632aa82dff6d2aae6d97b9c",
            supportedScales = listOf(1),
            supportsDenoise = false,
            builtIn = false,
            paramFilename = "rife-v4.25/flownet.param",
            binFilename = "rife-v4.25/flownet.bin"
        ),
        ModelSpec(
            id = "rife_v4_25_heavy",
            displayName = "RIFE v4.26-heavy",
            shortName = "v4.26-heavy",
            category = ModelCategory.RIFE,
            tier = ModelTier.ULTRA_SMOOTH,
            contentType = null,
            description = "Maximum accuracy optical flow for dramatic 0.25x–0.5x slow-motion Twixtor ramps with minimal warping.",
            fileSizeBytes = 10_663_238L,
            downloadUrl = "$RVE_BASE/rife-v4.26-heavy.tar.gz",
            sha256 = "921284325b678e7e8fd36b6efd181475a7b8926761b38870be8f8ff2bf8882ce",
            supportedScales = listOf(1),
            supportsDenoise = false,
            builtIn = false,
            paramFilename = "rife-v4.26-heavy/flownet.param",
            binFilename = "rife-v4.26-heavy/flownet.bin"
        )
    )
}
