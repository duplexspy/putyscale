package com.putyscale.app.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.putyscale.app.data.models.ModelRegistry
import com.putyscale.app.di.AppContainer
import com.putyscale.app.domain.model.AppTab
import com.putyscale.app.domain.model.CompletedClip
import com.putyscale.app.domain.model.ContentType
import com.putyscale.app.domain.model.CurvePoint
import com.putyscale.app.domain.model.DenoiseLevel
import com.putyscale.app.domain.model.EngineSettings
import com.putyscale.app.domain.model.FpsBoostMultiplier
import com.putyscale.app.domain.model.GpuDeviceInfo
import com.putyscale.app.domain.model.MediaKind
import com.putyscale.app.domain.model.OutputEstimate
import com.putyscale.app.domain.model.ProcessingJobRequest
import com.putyscale.app.domain.model.ProcessingMode
import com.putyscale.app.domain.model.ProcessingPreset
import com.putyscale.app.domain.model.PutyScaleActions
import com.putyscale.app.domain.model.PutyScaleUiState
import com.putyscale.app.domain.model.SceneCutSensitivity
import com.putyscale.app.domain.model.SlowMoSpeed
import com.putyscale.app.domain.model.TargetScale
import com.putyscale.app.domain.model.TwixtorMode
import com.putyscale.app.media.GalleryExporter
import com.putyscale.app.media.MediaMetadataHelper
import com.putyscale.app.media.SpeedRampMath
import com.putyscale.app.native.NativeEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainViewModel(
    application: Application,
    private val container: AppContainer
) : AndroidViewModel(application), PutyScaleActions {

    private val tag = "MainViewModel"

    private val _uiState = MutableStateFlow(PutyScaleUiState())
    val uiState: StateFlow<PutyScaleUiState> = _uiState.asStateFlow()

    private val gpuInfo: GpuDeviceInfo by lazy {
        NativeEngine.getGpuInfo()
    }

    init {
        val profile = com.putyscale.app.utils.DeviceCapabilityScanner.scan(application)
        _uiState.update { state ->
            state.copy(
                studio = state.studio.copy(gpuInfo = gpuInfo),
                settings = state.settings.copy(gpuInfo = gpuInfo),
                deviceSummary = profile.summaryLine
            )
        }
        checkForAppUpdate(manual = false)

        // Observe model registry & download statuses
        viewModelScope.launch {
            container.modelRepository.models.collect { modelList ->
                _uiState.update { state ->
                    state.copy(
                        studio = state.studio.copy(models = modelList),
                        settings = state.settings.copy(models = modelList)
                    )
                }
            }
        }

        viewModelScope.launch {
            container.modelRepository.totalStorageUsedBytes.collect { bytes ->
                _uiState.update { state ->
                    state.copy(settings = state.settings.copy(totalModelsSizeBytes = bytes))
                }
            }
        }

        // Observe completed clips Room database
        viewModelScope.launch {
            container.clipRepository.observeCompletedClips().collect { clipList ->
                _uiState.update { state ->
                    state.copy(clips = state.clips.copy(completedClips = clipList))
                }
            }
        }

        // Observe engine settings DataStore
        viewModelScope.launch {
            container.settingsRepository.engineSettings.collect { settings ->
                _uiState.update { state ->
                    val syncedTwixtor = state.studio.twixtorConfig.copy(
                        slowMoAudioMode = settings.slowMoAudioMode
                    )
                    state.copy(
                        studio = state.studio.copy(twixtorConfig = syncedTwixtor),
                        settings = state.settings.copy(engineSettings = settings)
                    )
                }
            }
        }

        // Observe active foreground service processing progress
        viewModelScope.launch {
            container.processingController.progress.collect { progress ->
                _uiState.update { state ->
                    state.copy(
                        studio = state.studio.copy(activeProgress = progress),
                        clips = state.clips.copy(activeProgress = progress)
                    )
                }
            }
        }
    }

    override fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    override fun onMediaPicked(uriString: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(studio = it.studio.copy(isImporting = true)) }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    MediaMetadataHelper.readMediaInfo(getApplication(), Uri.parse(uriString))
                }
            }
            result.onSuccess { info ->
                _uiState.update { state ->
                    val adjustedMode = if (info.kind == MediaKind.IMAGE && state.studio.processingMode == ProcessingMode.TWIXTOR) {
                        ProcessingMode.UPSCALE
                    } else {
                        state.studio.processingMode
                    }
                    val updatedStudio = state.studio.copy(
                        selectedMedia = info,
                        processingMode = adjustedMode,
                        isImporting = false,
                        statusBanner = if (info.kind == MediaKind.IMAGE) {
                            "Still image loaded · Ready to upscale"
                        } else {
                            null
                        }
                    )
                    state.copy(
                        studio = updatedStudio.copy(
                            estimatedOutput = computeEstimate(updatedStudio)
                        )
                    )
                }
            }.onFailure { err ->
                Log.e(tag, "Failed to read media info for $uriString", err)
                _uiState.update { state ->
                    state.copy(
                        studio = state.studio.copy(isImporting = false),
                        toastMessage = "Couldn't read clip: ${err.message ?: "unsupported format"}"
                    )
                }
            }
        }
    }

    override fun clearMedia() {
        _uiState.update { state ->
            state.copy(
                studio = state.studio.copy(
                    selectedMedia = null,
                    estimatedOutput = null,
                    statusBanner = null
                )
            )
        }
    }

    override fun selectProcessingMode(mode: ProcessingMode) {
        updateStudio { it.copy(processingMode = mode, activePresetId = null) }
    }

    override fun applyPreset(preset: ProcessingPreset) {
        updateStudio { studio ->
            studio.copy(
                processingMode = preset.mode,
                upscaleConfig = preset.upscaleConfig,
                twixtorConfig = preset.twixtorConfig.copy(
                    slowMoAudioMode = _uiState.value.settings.engineSettings.slowMoAudioMode
                ),
                activePresetId = preset.id
            )
        }
        _uiState.update {
            it.copy(
                showPresetsSheet = false,
                toastMessage = "Applied preset: ${preset.name}"
            )
        }
    }

    override fun selectUpscaleModel(modelId: String) {
        val spec = container.modelRepository.getModelSpec(modelId)
        updateStudio { studio ->
            studio.copy(
                upscaleConfig = studio.upscaleConfig.copy(
                    modelId = modelId,
                    contentType = spec?.contentType ?: studio.upscaleConfig.contentType
                ),
                activePresetId = null
            )
        }
    }

    override fun selectTargetScale(scale: TargetScale) {
        updateStudio { studio ->
            studio.copy(
                upscaleConfig = studio.upscaleConfig.copy(targetScale = scale),
                activePresetId = null
            )
        }
    }

    override fun selectDenoiseLevel(level: DenoiseLevel) {
        updateStudio { studio ->
            studio.copy(
                upscaleConfig = studio.upscaleConfig.copy(denoiseLevel = level),
                activePresetId = null
            )
        }
    }

    override fun selectContentType(contentType: ContentType) {
        updateStudio { studio ->
            studio.copy(
                upscaleConfig = studio.upscaleConfig.copy(contentType = contentType),
                activePresetId = null
            )
        }
    }

    override fun selectTwixtorMode(mode: TwixtorMode) {
        updateStudio { studio ->
            studio.copy(
                twixtorConfig = studio.twixtorConfig.copy(mode = mode),
                activePresetId = null
            )
        }
    }

    override fun selectFpsBoostMultiplier(multiplier: FpsBoostMultiplier) {
        updateStudio { studio ->
            studio.copy(
                twixtorConfig = studio.twixtorConfig.copy(fpsBoostMultiplier = multiplier),
                activePresetId = null
            )
        }
    }

    override fun selectSlowMoSpeed(speed: SlowMoSpeed) {
        updateStudio { studio ->
            studio.copy(
                twixtorConfig = studio.twixtorConfig.copy(slowMoSpeed = speed),
                activePresetId = null
            )
        }
        if (speed == SlowMoSpeed.CURVE) {
            _uiState.update { it.copy(showSpeedRampSheet = true) }
        }
    }

    override fun updateSpeedRampCurve(points: List<CurvePoint>) {
        if (points.size < 2) return
        val sorted = points.sortedBy { it.timeFraction }
        updateStudio { studio ->
            studio.copy(
                twixtorConfig = studio.twixtorConfig.copy(
                    slowMoSpeed = SlowMoSpeed.CURVE,
                    speedRampCurve = sorted
                ),
                activePresetId = null
            )
        }
        _uiState.update {
            it.copy(
                showSpeedRampSheet = false,
                toastMessage = "Speed ramp curve updated"
            )
        }
    }

    override fun selectRifeModel(modelId: String) {
        updateStudio { studio ->
            studio.copy(
                twixtorConfig = studio.twixtorConfig.copy(rifeModelId = modelId),
                activePresetId = null
            )
        }
    }

    override fun toggleAnimeDedupe(enabled: Boolean) {
        updateStudio { studio ->
            studio.copy(
                twixtorConfig = studio.twixtorConfig.copy(animeDedupe = enabled),
                activePresetId = null
            )
        }
    }

    override fun toggleMotionBlur(enabled: Boolean) {
        updateStudio { studio ->
            studio.copy(
                twixtorConfig = studio.twixtorConfig.copy(motionBlur = enabled),
                activePresetId = null
            )
        }
    }

    override fun selectSceneCutSensitivity(sensitivity: SceneCutSensitivity) {
        updateStudio { studio ->
            studio.copy(
                twixtorConfig = studio.twixtorConfig.copy(sceneCutSensitivity = sensitivity),
                activePresetId = null
            )
        }
    }

    override fun startProcessing() {
        val state = _uiState.value
        val media = state.studio.selectedMedia
        if (media == null) {
            _uiState.update { it.copy(toastMessage = "Import a video or image first") }
            return
        }

        val needsUpscale = state.studio.processingMode == ProcessingMode.UPSCALE ||
            state.studio.processingMode == ProcessingMode.BOTH
        if (needsUpscale) {
            val upscaleSpec = container.modelRepository.getModelSpec(state.studio.upscaleConfig.modelId)
            if (upscaleSpec != null && !upscaleSpec.isReady) {
                _uiState.update {
                    it.copy(studio = it.studio.copy(missingModelPrompt = upscaleSpec))
                }
                return
            }
        }

        enqueueProcessingJob(state, media)
    }

    override fun fallbackToInstantAndStart() {
        val state = _uiState.value
        val media = state.studio.selectedMedia ?: run {
            dismissMissingModelPrompt()
            return
        }

        val nextMode = if (state.studio.processingMode == ProcessingMode.TWIXTOR) {
            ProcessingMode.UPSCALE
        } else {
            state.studio.processingMode
        }

        updateStudio { studio ->
            studio.copy(
                processingMode = nextMode,
                upscaleConfig = studio.upscaleConfig.copy(modelId = ModelRegistry.INSTANT_MODEL_ID),
                missingModelPrompt = null
            )
        }

        enqueueProcessingJob(_uiState.value, media)
    }

    override fun dismissMissingModelPrompt() {
        _uiState.update { it.copy(studio = it.studio.copy(missingModelPrompt = null)) }
    }

    private fun enqueueProcessingJob(
        state: PutyScaleUiState,
        media: com.putyscale.app.domain.model.MediaClipInfo
    ) {
        val ext = if (media.kind == MediaKind.IMAGE) "png" else "mp4"
        val baseName = media.displayName
            .substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifBlank { "putyscale_clip" }
        val outputFileName = "${baseName}_${System.currentTimeMillis()}.$ext"

        val request = ProcessingJobRequest(
            jobId = UUID.randomUUID().toString(),
            input = media,
            mode = state.studio.processingMode,
            upscaleConfig = state.studio.upscaleConfig,
            twixtorConfig = state.studio.twixtorConfig.copy(
                slowMoAudioMode = state.settings.engineSettings.slowMoAudioMode
            ),
            engineSettings = state.settings.engineSettings,
            outputFileName = outputFileName
        )

        container.processingController.enqueueJob(request)
        _uiState.update {
            it.copy(
                activeTab = AppTab.CLIPS,
                toastMessage = "Started processing ${media.displayName}"
            )
        }
    }

    override fun pauseOrResumeJob() {
        container.processingController.pauseOrResume()
    }

    override fun cancelJob() {
        container.processingController.cancel()
        _uiState.update { it.copy(toastMessage = "Processing cancelled") }
    }

    override fun openCompareClip(clip: CompletedClip) {
        _uiState.update {
            it.copy(
                clips = it.clips.copy(compareClip = clip),
                showComparePlayer = true
            )
        }
    }

    override fun closeComparePlayer() {
        _uiState.update { it.copy(showComparePlayer = false) }
    }

    override fun shareClip(clip: CompletedClip) {
        runCatching {
            val intent = GalleryExporter.buildShareIntent(getApplication(), clip).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            getApplication<Application>().startActivity(intent)
        }.onFailure { err ->
            Log.e(tag, "Failed sharing clip ${clip.id}", err)
            _uiState.update { it.copy(toastMessage = "Unable to share clip: ${err.message}") }
        }
    }

    override fun saveClipToGallery(clip: CompletedClip) {
        viewModelScope.launch {
            val result = GalleryExporter.saveToGallery(getApplication(), clip)
            _uiState.update {
                it.copy(
                    toastMessage = result.fold(
                        onSuccess = { "Saved to Gallery/PutyScale!" },
                        onFailure = { err -> "Save failed: ${err.message}" }
                    )
                )
            }
        }
    }

    override fun deleteClip(clip: CompletedClip) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                File(clip.outputPath).takeIf { it.exists() }?.delete()
                clip.thumbnailPath?.let { path -> File(path).takeIf { it.exists() }?.delete() }
            }
            container.clipRepository.deleteClip(clip.id)
            _uiState.update { state ->
                val closeOverlay = state.clips.compareClip?.id == clip.id
                state.copy(
                    clips = state.clips.copy(compareClip = if (closeOverlay) null else state.clips.compareClip),
                    showComparePlayer = if (closeOverlay) false else state.showComparePlayer,
                    toastMessage = "Clip deleted"
                )
            }
        }
    }

    override fun downloadModel(modelId: String) {
        dismissMissingModelPrompt()
        viewModelScope.launch {
            container.modelRepository.downloadModel(modelId)
            val updated = container.modelRepository.getModelSpec(modelId)
            if (updated?.isReady == true) {
                _uiState.update { it.copy(toastMessage = "${updated.shortName} ready!") }
            } else if (!updated?.errorMessage.isNullOrBlank()) {
                _uiState.update { it.copy(toastMessage = "${updated?.shortName}: ${updated?.errorMessage}") }
            }
        }
    }

    override fun cancelModelDownload(modelId: String) {
        container.modelRepository.cancelDownload(modelId)
    }

    override fun deleteModel(modelId: String) {
        viewModelScope.launch {
            container.modelRepository.deleteModel(modelId)
            _uiState.update { it.copy(toastMessage = "Model removed from storage") }
        }
    }

    override fun updateEngineSettings(transform: (EngineSettings) -> EngineSettings) {
        viewModelScope.launch {
            container.settingsRepository.updateEngineSettings(transform)
        }
    }

    override fun setShowPresetsSheet(visible: Boolean) {
        _uiState.update { it.copy(showPresetsSheet = visible) }
    }

    override fun setShowHowItWorksSheet(visible: Boolean) {
        _uiState.update { it.copy(showHowItWorksSheet = visible) }
    }

    override fun setShowModelManagerSheet(visible: Boolean) {
        _uiState.update { it.copy(showModelManagerSheet = visible) }
    }

    override fun setShowSpeedRampSheet(visible: Boolean) {
        _uiState.update { it.copy(showSpeedRampSheet = visible) }
    }

    override fun checkForAppUpdate(manual: Boolean) {
        viewModelScope.launch {
            if (manual) {
                _uiState.update {
                    it.copy(
                        updateState = com.putyscale.app.data.update.AppUpdateState.Checking,
                        toastMessage = "Checking GitHub Releases…"
                    )
                }
            }
            val result = com.putyscale.app.data.update.AppUpdateChecker.checkForUpdate()
            result.onSuccess { info ->
                if (info != null) {
                    _uiState.update {
                        it.copy(
                            updateState = com.putyscale.app.data.update.AppUpdateState.Available(info),
                            showUpdateDialog = true
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            updateState = com.putyscale.app.data.update.AppUpdateState.UpToDate,
                            toastMessage = if (manual) "You're on the latest version!" else it.toastMessage
                        )
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        updateState = com.putyscale.app.data.update.AppUpdateState.Error(err.message ?: "Update check failed"),
                        toastMessage = if (manual) "Update check failed: ${err.message}" else it.toastMessage
                    )
                }
            }
        }
    }

    override fun downloadAndInstallUpdate() {
        val current = _uiState.value.updateState
        if (current is com.putyscale.app.data.update.AppUpdateState.ReadyToInstall) {
            val launched = com.putyscale.app.data.update.AppUpdateChecker.launchInstaller(getApplication(), current.apkFile)
            if (!launched) {
                _uiState.update { it.copy(toastMessage = "Allow 'Install unknown apps', then tap Install again") }
            }
            return
        }
        val info = (current as? com.putyscale.app.data.update.AppUpdateState.Available)?.info ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(updateState = com.putyscale.app.data.update.AppUpdateState.Downloading(info, 0f))
            }
            val result = com.putyscale.app.data.update.AppUpdateChecker.downloadApk(
                context = getApplication(),
                info = info,
                onProgress = { pct ->
                    _uiState.update {
                        it.copy(updateState = com.putyscale.app.data.update.AppUpdateState.Downloading(info, pct))
                    }
                }
            )
            result.onSuccess { file ->
                _uiState.update {
                    it.copy(
                        updateState = com.putyscale.app.data.update.AppUpdateState.ReadyToInstall(info, file),
                        showUpdateDialog = true
                    )
                }
                val launched = com.putyscale.app.data.update.AppUpdateChecker.launchInstaller(getApplication(), file)
                if (!launched) {
                    _uiState.update { it.copy(toastMessage = "Allow 'Install unknown apps', then tap Install") }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        updateState = com.putyscale.app.data.update.AppUpdateState.Error(err.message ?: "Download failed"),
                        toastMessage = "Update download failed: ${err.message}"
                    )
                }
            }
        }
    }

    override fun dismissUpdateDialog() {
        _uiState.update { it.copy(showUpdateDialog = false) }
    }

    override fun dismissToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun updateStudio(
        transform: (com.putyscale.app.domain.model.StudioUiState) -> com.putyscale.app.domain.model.StudioUiState
    ) {
        _uiState.update { state ->
            val updated = transform(state.studio)
            state.copy(studio = updated.copy(estimatedOutput = computeEstimate(updated)))
        }
    }

    private fun computeEstimate(studio: com.putyscale.app.domain.model.StudioUiState): OutputEstimate? {
        val media = studio.selectedMedia ?: return null
        return SpeedRampMath.estimateOutput(
            input = media,
            mode = studio.processingMode,
            upscaleConfig = studio.upscaleConfig,
            twixtorConfig = studio.twixtorConfig
        )
    }

    class Factory(
        private val application: Application,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(application, container) as T
        }
    }
}
