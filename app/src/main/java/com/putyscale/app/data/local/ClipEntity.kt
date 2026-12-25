package com.putyscale.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.putyscale.app.domain.model.CompletedClip
import com.putyscale.app.domain.model.MediaKind
import com.putyscale.app.domain.model.ProcessingMode

@Entity(tableName = "completed_clips")
data class ClipEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val sourceUri: String,
    val outputPath: String,
    val thumbnailPath: String?,
    val mediaKind: String,
    val processingMode: String,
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
    fun toDomain(): CompletedClip = CompletedClip(
        id = id,
        title = title,
        sourceUri = sourceUri,
        outputPath = outputPath,
        thumbnailPath = thumbnailPath,
        mediaKind = MediaKind.entries.firstOrNull { it.name == mediaKind } ?: MediaKind.VIDEO,
        processingMode = ProcessingMode.entries.firstOrNull { it.name == processingMode } ?: ProcessingMode.UPSCALE,
        inputWidth = inputWidth,
        inputHeight = inputHeight,
        inputFps = inputFps,
        outputWidth = outputWidth,
        outputHeight = outputHeight,
        outputFps = outputFps,
        durationMs = durationMs,
        outputSizeBytes = outputSizeBytes,
        modelSummary = modelSummary,
        createdAtEpochMs = createdAtEpochMs
    )

    companion object {
        fun fromDomain(clip: CompletedClip): ClipEntity = ClipEntity(
            id = clip.id,
            title = clip.title,
            sourceUri = clip.sourceUri,
            outputPath = clip.outputPath,
            thumbnailPath = clip.thumbnailPath,
            mediaKind = clip.mediaKind.name,
            processingMode = clip.processingMode.name,
            inputWidth = clip.inputWidth,
            inputHeight = clip.inputHeight,
            inputFps = clip.inputFps,
            outputWidth = clip.outputWidth,
            outputHeight = clip.outputHeight,
            outputFps = clip.outputFps,
            durationMs = clip.durationMs,
            outputSizeBytes = clip.outputSizeBytes,
            modelSummary = clip.modelSummary,
            createdAtEpochMs = clip.createdAtEpochMs
        )
    }
}
