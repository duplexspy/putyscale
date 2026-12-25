package com.putyscale.app.domain.model

data class ProcessingPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val badge: String,
    val mode: ProcessingMode,
    val upscaleConfig: UpscaleConfig,
    val twixtorConfig: TwixtorConfig
)

object PresetCatalog {
    val presets: List<ProcessingPreset> = listOf(
        ProcessingPreset(
            id = "amv_twixtor_4k",
            name = "AMV Twixtor 0.5x + 4K",
            subtitle = "Dedupe + RIFE v4.25 + RealESRGAN-animevideov3",
            badge = "POPULAR",
            mode = ProcessingMode.BOTH,
            upscaleConfig = UpscaleConfig(
                modelId = "realesrgan_animevideov3",
                targetScale = TargetScale.X4,
                denoiseLevel = DenoiseLevel.LOW,
                contentType = ContentType.ANIME
            ),
            twixtorConfig = TwixtorConfig(
                mode = TwixtorMode.SLOW_MO,
                slowMoSpeed = SlowMoSpeed.X0_5,
                rifeModelId = "rife_v4_25",
                animeDedupe = true,
                motionBlur = true,
                sceneCutSensitivity = SceneCutSensitivity.HIGH
            )
        ),
        ProcessingPreset(
            id = "anime_60fps_crisp",
            name = "Anime 60fps Crisp",
            subtitle = "Dedupe + RIFE v4.15-lite + Real-CUGAN",
            badge = "BALANCED",
            mode = ProcessingMode.BOTH,
            upscaleConfig = UpscaleConfig(
                modelId = "real_cugan_se",
                targetScale = TargetScale.X2,
                denoiseLevel = DenoiseLevel.LOW,
                contentType = ContentType.ANIME
            ),
            twixtorConfig = TwixtorConfig(
                mode = TwixtorMode.FPS_BOOST,
                fpsBoostMultiplier = FpsBoostMultiplier.FPS_60,
                rifeModelId = "rife_v4_15_lite",
                animeDedupe = true,
                motionBlur = false,
                sceneCutSensitivity = SceneCutSensitivity.MEDIUM
            )
        ),
        ProcessingPreset(
            id = "instant_fast_4k",
            name = "Instant Fast 4K",
            subtitle = "Anime4K / FSR Shader · Real-time, zero download",
            badge = "INSTANT",
            mode = ProcessingMode.UPSCALE,
            upscaleConfig = UpscaleConfig(
                modelId = "anime4k_fsr_fast",
                targetScale = TargetScale.X4,
                denoiseLevel = DenoiseLevel.OFF,
                contentType = ContentType.ANIME
            ),
            twixtorConfig = TwixtorConfig()
        ),
        ProcessingPreset(
            id = "live_action_restore_2x",
            name = "Live-Action Restore 2x",
            subtitle = "SPAN / RealESRGAN-x4plus + Medium Denoise",
            badge = "REAL-LIFE",
            mode = ProcessingMode.UPSCALE,
            upscaleConfig = UpscaleConfig(
                modelId = "span_x2_x4",
                targetScale = TargetScale.X2,
                denoiseLevel = DenoiseLevel.MEDIUM,
                contentType = ContentType.REAL_LIFE
            ),
            twixtorConfig = TwixtorConfig()
        )
    )
}
