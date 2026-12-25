package com.putyscale.app.domain.model

data class OutputEstimate(
    val width: Int,
    val height: Int,
    val fps: Float,
    val durationMs: Long,
    val isImage: Boolean = false
) {
    val summaryLabel: String
        get() = if (isImage) {
            "${width}×${height}"
        } else {
            "${width}×${height} · ${fps.toInt()}fps"
        }
}

data class StudioUiState(
    val selectedMedia: MediaClipInfo? = null,
    val processingMode: ProcessingMode = ProcessingMode.UPSCALE,
    val upscaleConfig: UpscaleConfig = UpscaleConfig(),
    val twixtorConfig: TwixtorConfig = TwixtorConfig(),
    val activePresetId: String? = null,
    val models: List<ModelSpec> = emptyList(),
    val gpuInfo: GpuDeviceInfo = GpuDeviceInfo(),
    val estimatedOutput: OutputEstimate? = null,
    val missingModelPrompt: ModelSpec? = null,
    val activeProgress: ProcessingProgress = ProcessingProgress(),
    val isImporting: Boolean = false,
    val statusBanner: String? = null
) {
    val activeUpscaleModel: ModelSpec?
        get() = models.firstOrNull { it.id == upscaleConfig.modelId }

    val activeRifeModel: ModelSpec?
        get() = models.firstOrNull { it.id == twixtorConfig.rifeModelId }

    val upscalerModels: List<ModelSpec>
        get() = models.filter { it.category == ModelCategory.UPSCALER }

    val rifeModels: List<ModelSpec>
        get() = models.filter { it.category == ModelCategory.RIFE }
}

data class ClipsUiState(
    val activeProgress: ProcessingProgress = ProcessingProgress(),
    val completedClips: List<CompletedClip> = emptyList(),
    val compareClip: CompletedClip? = null
)

data class SettingsUiState(
    val models: List<ModelSpec> = emptyList(),
    val engineSettings: EngineSettings = EngineSettings(),
    val gpuInfo: GpuDeviceInfo = GpuDeviceInfo(),
    val totalModelsSizeBytes: Long = 0L
)

data class PutyScaleUiState(
    val activeTab: AppTab = AppTab.STUDIO,
    val studio: StudioUiState = StudioUiState(),
    val clips: ClipsUiState = ClipsUiState(),
    val settings: SettingsUiState = SettingsUiState(),
    val showPresetsSheet: Boolean = false,
    val showHowItWorksSheet: Boolean = false,
    val showModelManagerSheet: Boolean = false,
    val showSpeedRampSheet: Boolean = false,
    val showComparePlayer: Boolean = false,
    val showUpdateDialog: Boolean = false,
    val updateState: com.putyscale.app.data.update.AppUpdateState = com.putyscale.app.data.update.AppUpdateState.Idle,
    val deviceSummary: String = "",
    val toastMessage: String? = null
)

interface PutyScaleActions {
    fun selectTab(tab: AppTab)
    fun onMediaPicked(uriString: String)
    fun clearMedia()
    fun selectProcessingMode(mode: ProcessingMode)
    fun applyPreset(preset: ProcessingPreset)
    fun selectUpscaleModel(modelId: String)
    fun selectTargetScale(scale: TargetScale)
    fun selectDenoiseLevel(level: DenoiseLevel)
    fun selectContentType(contentType: ContentType)
    fun selectTwixtorMode(mode: TwixtorMode)
    fun selectFpsBoostMultiplier(multiplier: FpsBoostMultiplier)
    fun selectSlowMoSpeed(speed: SlowMoSpeed)
    fun updateSpeedRampCurve(points: List<CurvePoint>)
    fun selectRifeModel(modelId: String)
    fun toggleAnimeDedupe(enabled: Boolean)
    fun toggleMotionBlur(enabled: Boolean)
    fun selectSceneCutSensitivity(sensitivity: SceneCutSensitivity)
    fun startProcessing()
    fun fallbackToInstantAndStart()
    fun dismissMissingModelPrompt()
    fun pauseOrResumeJob()
    fun cancelJob()
    fun openCompareClip(clip: CompletedClip)
    fun closeComparePlayer()
    fun shareClip(clip: CompletedClip)
    fun saveClipToGallery(clip: CompletedClip)
    fun deleteClip(clip: CompletedClip)
    fun downloadModel(modelId: String)
    fun cancelModelDownload(modelId: String)
    fun deleteModel(modelId: String)
    fun updateEngineSettings(transform: (EngineSettings) -> EngineSettings)
    fun setShowPresetsSheet(visible: Boolean)
    fun setShowHowItWorksSheet(visible: Boolean)
    fun setShowModelManagerSheet(visible: Boolean)
    fun setShowSpeedRampSheet(visible: Boolean)
    fun checkForAppUpdate(manual: Boolean = true)
    fun downloadAndInstallUpdate()
    fun dismissUpdateDialog()
    fun dismissToast()
}
