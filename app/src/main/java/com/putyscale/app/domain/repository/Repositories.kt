package com.putyscale.app.domain.repository

import com.putyscale.app.domain.model.CompletedClip
import com.putyscale.app.domain.model.EngineSettings
import com.putyscale.app.domain.model.ModelSpec
import com.putyscale.app.domain.model.ProcessingJobRequest
import com.putyscale.app.domain.model.ProcessingProgress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface ModelRepository {
    val models: StateFlow<List<ModelSpec>>
    val totalStorageUsedBytes: StateFlow<Long>
    suspend fun refreshStatuses()
    suspend fun downloadModel(modelId: String)
    fun cancelDownload(modelId: String)
    suspend fun deleteModel(modelId: String)
    fun getModelSpec(modelId: String): ModelSpec?
    fun getModelFiles(modelId: String): Pair<String, String>?
}

interface ClipRepository {
    fun observeCompletedClips(): Flow<List<CompletedClip>>
    suspend fun insertClip(clip: CompletedClip)
    suspend fun deleteClip(clipId: String)
    suspend fun getClipById(clipId: String): CompletedClip?
}

interface SettingsRepository {
    val engineSettings: Flow<EngineSettings>
    suspend fun updateEngineSettings(transform: (EngineSettings) -> EngineSettings)
}

interface ProcessingController {
    val progress: StateFlow<ProcessingProgress>
    fun enqueueJob(request: ProcessingJobRequest)
    fun pauseOrResume()
    fun cancel()
}
