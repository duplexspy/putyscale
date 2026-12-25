package com.putyscale.app.media

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.putyscale.app.domain.model.CompletedClip
import com.putyscale.app.domain.model.MediaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

/**
 * Exports completed videos/images to the device Gallery (MediaStore on API 29+,
 * public directory fallback on API 26–28) and builds FileProvider share intents.
 */
object GalleryExporter {
    private const val GALLERY_FOLDER = "PutyScale"

    suspend fun saveToGallery(context: Context, clip: CompletedClip): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sourceFile = File(clip.outputPath)
                if (!sourceFile.exists() || sourceFile.length() <= 0L) {
                    throw FileNotFoundException("Output file not found: ${clip.outputPath}")
                }

                val isImage = clip.mediaKind == MediaKind.IMAGE
                val mimeType = resolveMimeType(sourceFile, isImage)
                val displayName = buildExportFileName(clip, sourceFile, isImage)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    saveWithMediaStoreQ(context, sourceFile, displayName, mimeType, isImage)
                } else {
                    saveLegacyExternal(context, sourceFile, displayName, mimeType, isImage)
                }
            }
        }

    fun buildShareIntent(context: Context, clip: CompletedClip): Intent {
        val file = File(clip.outputPath)
        val isImage = clip.mediaKind == MediaKind.IMAGE
        val mimeType = resolveMimeType(file, isImage)
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TITLE, clip.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Share ${clip.title}")
    }

    private fun saveWithMediaStoreQ(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        isImage: Boolean
    ): Uri {
        val resolver = context.contentResolver
        val collection = if (isImage) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val relativeDir = if (isImage) {
            "${Environment.DIRECTORY_PICTURES}/$GALLERY_FOLDER"
        } else {
            "${Environment.DIRECTORY_MOVIES}/$GALLERY_FOLDER"
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(collection, values)
            ?: throw IOException("Failed to create MediaStore entry for $displayName")

        try {
            val outStream = resolver.openOutputStream(itemUri)
                ?: throw IOException("Failed to open output stream for $itemUri")
            outStream.use { dest ->
                FileInputStream(sourceFile).use { src ->
                    src.copyTo(dest, bufferSize = 64 * 1024)
                }
            }
            val finalizeValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(itemUri, finalizeValues, null, null)
            return itemUri
        } catch (t: Throwable) {
            resolver.delete(itemUri, null, null)
            throw t
        }
    }

    @Suppress("DEPRECATION")
    private fun saveLegacyExternal(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String,
        isImage: Boolean
    ): Uri {
        val baseDir = Environment.getExternalStoragePublicDirectory(
            if (isImage) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_MOVIES
        )
        val targetDir = File(baseDir, GALLERY_FOLDER).apply {
            if (!exists() && !mkdirs()) {
                throw IOException("Failed to create directory: $absolutePath")
            }
        }
        val targetFile = File(targetDir, displayName)
        FileInputStream(sourceFile).use { src ->
            FileOutputStream(targetFile).use { dest ->
                src.copyTo(dest, bufferSize = 64 * 1024)
            }
        }
        MediaScannerConnection.scanFile(
            context,
            arrayOf(targetFile.absolutePath),
            arrayOf(mimeType),
            null
        )
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            targetFile
        )
    }

    private fun resolveMimeType(file: File, isImage: Boolean): String {
        val ext = file.extension.lowercase()
        return if (isImage) {
            when (ext) {
                "jpg", "jpeg" -> "image/jpeg"
                "webp" -> "image/webp"
                else -> "image/png"
            }
        } else {
            when (ext) {
                "webm" -> "video/webm"
                "mkv" -> "video/x-matroska"
                else -> "video/mp4"
            }
        }
    }

    private fun buildExportFileName(clip: CompletedClip, sourceFile: File, isImage: Boolean): String {
        val defaultExt = if (isImage) "png" else "mp4"
        val ext = sourceFile.extension.takeIf { it.isNotBlank() } ?: defaultExt
        val safeTitle = clip.title
            .substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .trim('_')
            .ifEmpty { "putyscale_output" }
        return if (safeTitle.lowercase().endsWith(".$ext")) {
            safeTitle
        } else {
            "${safeTitle}_${System.currentTimeMillis()}.$ext"
        }
    }
}
