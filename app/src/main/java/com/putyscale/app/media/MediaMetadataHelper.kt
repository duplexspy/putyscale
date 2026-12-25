package com.putyscale.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.putyscale.app.domain.model.MediaClipInfo
import com.putyscale.app.domain.model.MediaKind
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Extracts rotation-aware media metadata (resolution, exact FPS, duration, audio presence)
 * and persists compact JPEG thumbnails into `filesDir/thumbnails/`.
 */
object MediaMetadataHelper {
    private const val TAG = "MediaMetadataHelper"
    private const val MAX_THUMB_EDGE = 480

    fun readMediaInfo(context: Context, uri: Uri): MediaClipInfo {
        val resolver = context.contentResolver
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "media_clip"
        var sizeBytes = 0L

        try {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Permission error querying display metadata for $uri", e)
        } catch (e: Exception) {
            Log.w(TAG, "Failed querying OpenableColumns for $uri", e)
        }

        val mimeType = try {
            resolver.getType(uri)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to resolve mimeType for $uri", e)
            null
        } ?: inferMimeFromName(displayName)

        val kind = if (mimeType.startsWith("image/")) MediaKind.IMAGE else MediaKind.VIDEO

        return if (kind == MediaKind.IMAGE) {
            readImageInfo(context, uri, displayName, sizeBytes, mimeType)
        } else {
            readVideoInfo(context, uri, displayName, sizeBytes, mimeType)
        }
    }

    private fun readImageInfo(
        context: Context,
        uri: Uri,
        displayName: String,
        sizeBytes: Long,
        mimeType: String
    ): MediaClipInfo {
        val resolver = context.contentResolver
        var rawWidth = 0
        var rawHeight = 0

        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            rawWidth = bounds.outWidth.coerceAtLeast(0)
            rawHeight = bounds.outHeight.coerceAtLeast(0)
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException decoding image bounds for $uri", e)
        } catch (e: IOException) {
            Log.w(TAG, "IOException decoding image bounds for $uri", e)
        }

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

        val rotated = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE

        val displayWidth = if (rotated) rawHeight else rawWidth
        val displayHeight = if (rotated) rawWidth else rawHeight
        val thumbPath = saveImageThumbnail(context, uri, max(rawWidth, rawHeight))

        return MediaClipInfo(
            uriString = uri.toString(),
            displayName = displayName,
            kind = MediaKind.IMAGE,
            width = if (displayWidth > 0) displayWidth else 1080,
            height = if (displayHeight > 0) displayHeight else 1080,
            fps = 0f,
            durationMs = 0L,
            sizeBytes = sizeBytes,
            mimeType = mimeType,
            thumbnailPath = thumbPath,
            hasAudio = false
        )
    }

    private fun readVideoInfo(
        context: Context,
        uri: Uri,
        displayName: String,
        sizeBytes: Long,
        mimeType: String
    ): MediaClipInfo {
        var width = 0
        var height = 0
        var rotation = 0
        var durationMs = 0L
        var fallbackFps = 0f
        var thumbPath: String? = null

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            fallbackFps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                ?.toFloatOrNull() ?: 0f

            val frameBitmap = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            if (frameBitmap != null) {
                if (width <= 0 || height <= 0) {
                    width = frameBitmap.width
                    height = frameBitmap.height
                }
                thumbPath = saveBitmapThumbnail(context, frameBitmap)
                frameBitmap.recycle()
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException reading video metadata for $uri", e)
        } catch (e: Exception) {
            Log.w(TAG, "Failed extracting MediaMetadataRetriever fields for $uri", e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        val (extractorFps, hasAudio, extractorWidth, extractorHeight) = readExtractorDetails(context, uri)
        if (width <= 0) width = extractorWidth
        if (height <= 0) height = extractorHeight

        val swap = rotation == 90 || rotation == 270
        val displayWidth = if (swap) height else width
        val displayHeight = if (swap) width else height
        val resolvedFps = when {
            extractorFps > 1f -> extractorFps
            fallbackFps > 1f -> fallbackFps
            else -> 30f
        }

        return MediaClipInfo(
            uriString = uri.toString(),
            displayName = displayName,
            kind = MediaKind.VIDEO,
            width = if (displayWidth > 0) displayWidth else 1280,
            height = if (displayHeight > 0) displayHeight else 720,
            fps = resolvedFps,
            durationMs = durationMs.coerceAtLeast(0L),
            sizeBytes = sizeBytes,
            mimeType = mimeType,
            thumbnailPath = thumbPath,
            hasAudio = hasAudio
        )
    }

    private data class ExtractorDetails(
        val fps: Float,
        val hasAudio: Boolean,
        val width: Int,
        val height: Int
    )

    private fun readExtractorDetails(context: Context, uri: Uri): ExtractorDetails {
        val extractor = MediaExtractor()
        var fps = 0f
        var hasAudio = false
        var width = 0
        var height = 0

        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val trackMime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (trackMime.startsWith("video/") && width == 0) {
                    if (format.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = format.getInteger(MediaFormat.KEY_WIDTH)
                    }
                    if (format.containsKey(MediaFormat.KEY_HEIGHT)) {
                        height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                    fps = extractFrameRate(format, extractor, i)
                } else if (trackMime.startsWith("audio/")) {
                    hasAudio = true
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException probing MediaExtractor for $uri", e)
        } catch (e: IOException) {
            Log.w(TAG, "IOException probing MediaExtractor for $uri", e)
        } catch (e: Exception) {
            Log.w(TAG, "Error reading tracks from $uri", e)
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }

        return ExtractorDetails(fps, hasAudio, width, height)
    }

    private fun extractFrameRate(
        format: MediaFormat,
        extractor: MediaExtractor,
        videoTrackIndex: Int
    ): Float {
        if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
            val direct = try {
                format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
            } catch (_: Exception) {
                try {
                    format.getFloat(MediaFormat.KEY_FRAME_RATE)
                } catch (_: Exception) {
                    0f
                }
            }
            if (direct > 1f) return direct
        }

        // Estimate FPS from first few sample timestamps if container omits KEY_FRAME_RATE.
        return try {
            extractor.selectTrack(videoTrackIndex)
            val timestamps = ArrayList<Long>(32)
            repeat(32) {
                val ts = extractor.sampleTime
                if (ts < 0L) return@repeat
                timestamps.add(ts)
                if (!extractor.advance()) return@repeat
            }
            extractor.unselectTrack(videoTrackIndex)
            if (timestamps.size >= 4) {
                val spanUs = timestamps.last() - timestamps.first()
                if (spanUs > 0L) {
                    ((timestamps.size - 1) * 1_000_000.0 / spanUs).toFloat().coerceIn(5f, 240f)
                } else {
                    0f
                }
            } else {
                0f
            }
        } catch (_: Exception) {
            0f
        }
    }

    private fun saveImageThumbnail(context: Context, uri: Uri, maxEdge: Int): String? {
        return try {
            val sampleSize = computeInSampleSize(maxEdge, MAX_THUMB_EDGE)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return null
            val path = saveBitmapThumbnail(context, bitmap)
            bitmap.recycle()
            path
        } catch (e: Exception) {
            Log.w(TAG, "Failed saving image thumbnail for $uri", e)
            null
        }
    }

    fun saveBitmapThumbnail(context: Context, source: Bitmap): String? {
        return try {
            val thumbDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
            val outFile = File(thumbDir, "thumb_${UUID.randomUUID().toString().take(12)}.jpg")
            val scaled = scaleDownToMaxEdge(source, MAX_THUMB_EDGE)
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos)
            }
            if (scaled !== source) {
                scaled.recycle()
            }
            outFile.absolutePath
        } catch (e: Exception) {
            Log.w(TAG, "Failed writing thumbnail file", e)
            null
        }
    }

    private fun scaleDownToMaxEdge(bitmap: Bitmap, maxEdge: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = max(w, h)
        if (longest <= maxEdge || longest <= 0) return bitmap
        val ratio = maxEdge.toFloat() / longest.toFloat()
        val targetW = (w * ratio).roundToInt().coerceAtLeast(1)
        val targetH = (h * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun computeInSampleSize(longestEdge: Int, targetEdge: Int): Int {
        var sample = 1
        while (longestEdge / (sample * 2) >= targetEdge) {
            sample *= 2
        }
        return sample
    }

    private fun inferMimeFromName(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            else -> "video/mp4"
        }
    }
}
