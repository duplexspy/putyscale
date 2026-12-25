package com.putyscale.app.ui.screens

import android.graphics.Rect as AndroidRect
import android.net.Uri
import android.view.Gravity
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.putyscale.app.domain.model.CompletedClip
import com.putyscale.app.domain.model.MediaKind
import com.putyscale.app.ui.components.formatDurationMs
import com.putyscale.app.ui.theme.AccentAmber
import com.putyscale.app.ui.theme.AccentCoral
import com.putyscale.app.ui.theme.AccentLavender
import com.putyscale.app.ui.theme.AccentMint
import com.putyscale.app.ui.theme.AccentPink
import com.putyscale.app.ui.theme.BgDeepPlum
import com.putyscale.app.ui.theme.OnDarkPill
import com.putyscale.app.ui.theme.SurfaceDarkPill
import com.putyscale.app.ui.theme.SurfacePlum
import com.putyscale.app.ui.theme.SurfacePlumBorder
import com.putyscale.app.ui.theme.TextPrimary
import com.putyscale.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.roundToInt

/**
 * Full-screen interactive split-screen Before/After comparison viewer for videos (ExoPlayer)
 * and images (Coil), with a draggable vertical divider knob.
 */
@Composable
fun ComparePlayerScreen(
    clip: CompletedClip,
    onClose: () -> Unit,
    onShare: () -> Unit,
    onSaveToGallery: () -> Unit,
    modifier: Modifier = Modifier
) {
    var splitFraction by remember(clip.id) { mutableFloatStateOf(0.5f) }
    val aspectRatio = remember(clip.outputWidth, clip.outputHeight, clip.inputWidth, clip.inputHeight) {
        val w = clip.outputWidth.takeIf { it > 0 } ?: clip.inputWidth.takeIf { it > 0 } ?: 16
        val h = clip.outputHeight.takeIf { it > 0 } ?: clip.inputHeight.takeIf { it > 0 } ?: 9
        (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.4f)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgDeepPlum)
            .pointerInput(Unit) {}
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(SurfacePlum)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close comparison",
                    tint = TextPrimary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = clip.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = clip.beforeBadge,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1
                    )
                    Text("→", fontSize = 11.sp, color = AccentPink)
                    Text(
                        text = clip.afterBadge,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = onSaveToGallery,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(SurfacePlum)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SaveAlt,
                    contentDescription = "Save to Gallery",
                    tint = AccentMint,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(
                onClick = onShare,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(SurfacePlum)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = "Share clip",
                    tint = AccentPink,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        // Main Split-Screen Stage
        if (clip.mediaKind == MediaKind.VIDEO) {
            VideoSplitCompareStage(
                clip = clip,
                aspectRatio = aspectRatio,
                splitFraction = splitFraction,
                onSplitChange = { splitFraction = it },
                modifier = Modifier.weight(1f)
            )
        } else {
            ImageSplitCompareStage(
                clip = clip,
                aspectRatio = aspectRatio,
                splitFraction = splitFraction,
                onSplitChange = { splitFraction = it },
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun VideoSplitCompareStage(
    clip: CompletedClip,
    aspectRatio: Float,
    splitFraction: Float,
    onSplitChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isPlaying by remember(clip.id) { mutableStateOf(true) }
    var positionMs by remember(clip.id) { mutableLongStateOf(0L) }
    var totalDurationMs by remember(clip.id) { mutableLongStateOf(clip.durationMs.coerceAtLeast(1L)) }
    var playbackError by remember(clip.id) { mutableStateOf<String?>(null) }

    val beforeUri = remember(clip.sourceUri) { parseSafeUri(clip.sourceUri) }
    val afterUri = remember(clip.outputPath) { parseSafeUri(clip.outputPath) }

    val beforePlayer = remember(clip.id, beforeUri) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f // Keep AFTER audio only to prevent echo
            playWhenReady = true
            beforeUri?.let {
                setMediaItem(MediaItem.fromUri(it))
                prepare()
            }
        }
    }
    val afterPlayer = remember(clip.id, afterUri) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 1f
            playWhenReady = true
            afterUri?.let {
                setMediaItem(MediaItem.fromUri(it))
                prepare()
            }
        }
    }

    DisposableEffect(beforePlayer, afterPlayer) {
        val errorListener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                playbackError = "Couldn't load preview stream (${error.errorCodeName})."
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val dur = afterPlayer.duration
                    if (dur > 0L) totalDurationMs = dur
                }
            }
        }
        beforePlayer.addListener(errorListener)
        afterPlayer.addListener(errorListener)
        onDispose {
            beforePlayer.removeListener(errorListener)
            afterPlayer.removeListener(errorListener)
            beforePlayer.release()
            afterPlayer.release()
        }
    }

    LaunchedEffect(beforePlayer, afterPlayer, isPlaying) {
        if (isPlaying) {
            beforePlayer.play()
            afterPlayer.play()
        } else {
            beforePlayer.pause()
            afterPlayer.pause()
        }
        while (isPlaying) {
            val pos = afterPlayer.currentPosition.coerceAtLeast(0L)
            positionMs = pos
            val dur = afterPlayer.duration
            if (dur > 0L) totalDurationMs = dur
            delay(100L)
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            if (playbackError != null) {
                // Graceful fallback banner
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(SurfacePlum)
                        .border(1.dp, AccentCoral.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Preview unavailable",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = playbackError ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            } else {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(aspectRatio)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black)
                        .border(1.dp, SurfacePlumBorder, RoundedCornerShape(20.dp))
                ) {
                    val widthPx = with(LocalDensity.current) { maxWidth.toPx() }.coerceAtLeast(1f)
                    val heightPx = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)

                    // Right layer: AFTER video (full underlying layer)
                    AndroidView(
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                val tv = TextureView(ctx)
                                addView(
                                    tv,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        Gravity.CENTER
                                    )
                                )
                                afterPlayer.setVideoTextureView(tv)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Left layer: BEFORE video clipped natively with View.clipBounds
                    AndroidView(
                        factory = { ctx ->
                            FrameLayout(ctx).apply {
                                clipChildren = true
                                val tv = TextureView(ctx)
                                addView(
                                    tv,
                                    FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        Gravity.CENTER
                                    )
                                )
                                beforePlayer.setVideoTextureView(tv)
                            }
                        },
                        update = { container ->
                            val clipRight = (container.width.takeIf { it > 0 } ?: widthPx.roundToInt()) * splitFraction
                            val h = container.height.takeIf { it > 0 } ?: heightPx.roundToInt()
                            container.clipBounds = AndroidRect(0, 0, clipRight.roundToInt(), h)
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Corner Labels
                    CompareSideLabels(splitFraction = splitFraction)

                    // Draggable Divider Line + Knob
                    SplitDividerHandle(
                        splitFraction = splitFraction,
                        containerWidthPx = widthPx,
                        onSplitChange = onSplitChange
                    )
                }
            }
        }

        // Video transport controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(SurfacePlum)
                .border(1.dp, SurfacePlumBorder.copy(alpha = 0.65f), RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            val fraction = (positionMs.toFloat() / totalDurationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            Slider(
                value = fraction,
                onValueChange = { newFrac ->
                    val afterDur = afterPlayer.duration.takeIf { it > 0L } ?: totalDurationMs
                    val beforeDur = beforePlayer.duration.takeIf { it > 0L } ?: afterDur
                    val targetAfter = (newFrac * afterDur).toLong()
                    val targetBefore = (newFrac * beforeDur).toLong()
                    positionMs = targetAfter
                    afterPlayer.seekTo(targetAfter)
                    beforePlayer.seekTo(targetBefore)
                },
                colors = SliderDefaults.colors(
                    thumbColor = AccentLavender,
                    activeTrackColor = AccentLavender,
                    inactiveTrackColor = SurfaceDarkPill
                ),
                modifier = Modifier.height(28.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatDurationMs(positionMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(
                        onClick = {
                            beforePlayer.seekTo(0L)
                            afterPlayer.seekTo(0L)
                            positionMs = 0L
                            isPlaying = true
                        },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(SurfaceDarkPill)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay,
                            contentDescription = "Replay",
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(AccentLavender)
                            .clickable { isPlaying = !isPlaying },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = OnDarkPill,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(SurfaceDarkPill)
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "${(splitFraction * 100f).roundToInt()}%",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = AccentPink
                        )
                    }
                }
                Text(
                    text = formatDurationMs(totalDurationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }
    }
}

@Composable
private fun ImageSplitCompareStage(
    clip: CompletedClip,
    aspectRatio: Float,
    splitFraction: Float,
    onSplitChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val beforeRequest = remember(clip.sourceUri) {
        ImageRequest.Builder(context)
            .data(parseSafeUri(clip.sourceUri) ?: clip.sourceUri)
            .crossfade(false)
            .build()
    }
    val afterRequest = remember(clip.outputPath) {
        val f = File(clip.outputPath)
        ImageRequest.Builder(context)
            .data(if (f.exists()) f else clip.outputPath)
            .crossfade(false)
            .build()
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black)
                .border(1.dp, SurfacePlumBorder, RoundedCornerShape(20.dp))
        ) {
            val widthPx = with(LocalDensity.current) { maxWidth.toPx() }.coerceAtLeast(1f)

            // AFTER image full background
            AsyncImage(
                model = afterRequest,
                contentDescription = "After upscale",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )

            // BEFORE image clipped to left of divider
            AsyncImage(
                model = beforeRequest,
                contentDescription = "Before upscale",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        val right = (size.width * splitFraction).coerceIn(0f, size.width)
                        clipRect(left = 0f, top = 0f, right = right, bottom = size.height) {
                            this@drawWithContent.drawContent()
                        }
                    }
            )

            CompareSideLabels(splitFraction = splitFraction)

            SplitDividerHandle(
                splitFraction = splitFraction,
                containerWidthPx = widthPx,
                onSplitChange = onSplitChange
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Drag the handle left or right to inspect sharpness",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}

@Composable
private fun CompareSideLabels(splitFraction: Float) {
    Box(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        if (splitFraction > 0.14f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "BEFORE",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.7.sp,
                    color = TextPrimary
                )
            }
        }
        if (splitFraction < 0.86f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(RoundedCornerShape(50))
                    .background(AccentLavender.copy(alpha = 0.9f))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "AFTER",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.7.sp,
                    color = OnDarkPill
                )
            }
        }
    }
}

@Composable
private fun SplitDividerHandle(
    splitFraction: Float,
    containerWidthPx: Float,
    onSplitChange: (Float) -> Unit
) {
    val handleSize = 40.dp
    val handleHalfPx = with(LocalDensity.current) { (handleSize / 2).toPx() }
    val dividerX = (containerWidthPx * splitFraction).coerceIn(0f, containerWidthPx)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(containerWidthPx) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val next = (change.position.x / containerWidthPx).coerceIn(0.04f, 0.96f)
                    onSplitChange(next)
                }
            }
    ) {
        // Crisp vertical line
        Box(
            modifier = Modifier
                .offset { IntOffset((dividerX - 1.dp.toPx()).roundToInt(), 0) }
                .width(2.dp)
                .fillMaxHeight()
                .background(Color.White.copy(alpha = 0.92f))
        )

        // Draggable circular knob
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((dividerX - handleHalfPx).roundToInt(), 0) }
                .size(handleSize)
                .clip(CircleShape)
                .background(AccentLavender)
                .border(2.dp, Color.White, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.UnfoldMore,
                contentDescription = "Drag to compare before and after",
                tint = OnDarkPill,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(90f)
            )
        }
    }
}

private fun parseSafeUri(raw: String): Uri? {
    if (raw.isBlank()) return null
    return try {
        when {
            raw.startsWith("content://") || raw.startsWith("file://") || raw.startsWith("http://") || raw.startsWith("https://") ->
                Uri.parse(raw)
            else -> Uri.fromFile(File(raw))
        }
    } catch (_: Exception) {
        null
    }
}
