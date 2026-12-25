package com.putyscale.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.putyscale.app.domain.model.AppTab
import com.putyscale.app.domain.model.ClipsUiState
import com.putyscale.app.domain.model.CompletedClip
import com.putyscale.app.domain.model.MediaKind
import com.putyscale.app.domain.model.ProcessingProgress
import com.putyscale.app.domain.model.PutyScaleActions
import com.putyscale.app.ui.components.PutyCatEmptyState
import com.putyscale.app.ui.components.PutySectionCard
import com.putyscale.app.ui.components.ThermalBadge
import com.putyscale.app.ui.components.formatDurationMs
import com.putyscale.app.ui.components.formatEtaSeconds
import com.putyscale.app.ui.components.formatFileSize
import com.putyscale.app.ui.theme.AccentAmber
import com.putyscale.app.ui.theme.AccentCoral
import com.putyscale.app.ui.theme.AccentCoralSoft
import com.putyscale.app.ui.theme.AccentLavender
import com.putyscale.app.ui.theme.AccentLavenderSoft
import com.putyscale.app.ui.theme.AccentMint
import com.putyscale.app.ui.theme.AccentPink
import com.putyscale.app.ui.theme.BgDeepPlum
import com.putyscale.app.ui.theme.CtaCream
import com.putyscale.app.ui.theme.OnDarkPill
import com.putyscale.app.ui.theme.SurfaceDarkPill
import com.putyscale.app.ui.theme.SurfacePlumBorder
import com.putyscale.app.ui.theme.SurfacePlumElevated
import com.putyscale.app.ui.theme.TextMuted
import com.putyscale.app.ui.theme.TextPrimary
import com.putyscale.app.ui.theme.TextSecondary
import java.io.File

@Composable
fun ClipsScreen(
    state: ClipsUiState,
    actions: PutyScaleActions,
    modifier: Modifier = Modifier
) {
    val isEmpty = !state.activeProgress.isActive && state.completedClips.isEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BgDeepPlum)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Clips",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = if (state.completedClips.isEmpty()) "Your renders live here"
                    else "${state.completedClips.size} saved output${if (state.completedClips.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            if (state.activeProgress.isActive) {
                ThermalBadge(level = state.activeProgress.thermalLevel)
            }
        }

        if (isEmpty) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 96.dp),
                contentAlignment = Alignment.Center
            ) {
                PutyCatEmptyState(
                    title = "No clips yet",
                    subtitle = "Puty is taking a cozy nap. Import a clip in Studio to upscale or run Twixtor flow!",
                    sleeping = true,
                    action = {
                        Button(
                            onClick = { actions.selectTab(AppTab.STUDIO) },
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CtaCream,
                                contentColor = OnDarkPill
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Go to Studio", fontWeight = FontWeight.Bold)
                        }
                    }
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.activeProgress.isActive) {
                    item(key = "active_render") {
                        ActiveRenderJobCard(
                            progress = state.activeProgress,
                            onPauseOrResume = actions::pauseOrResumeJob,
                            onCancel = actions::cancelJob
                        )
                    }
                }

                if (state.completedClips.isNotEmpty()) {
                    item(key = "completed_header") {
                        Text(
                            text = "Completed",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                            modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                        )
                    }
                }

                items(state.completedClips, key = { it.id }) { clip ->
                    CompletedClipCard(
                        clip = clip,
                        onOpenCompare = { actions.openCompareClip(clip) },
                        onSave = { actions.saveClipToGallery(clip) },
                        onShare = { actions.shareClip(clip) },
                        onDelete = { actions.deleteClip(clip) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveRenderJobCard(
    progress: ProcessingProgress,
    onPauseOrResume: () -> Unit,
    onCancel: () -> Unit
) {
    val pct = (progress.progress * 100f).toInt().coerceIn(0, 100)

    PutySectionCard(
        containerColor = SurfacePlumElevated,
        borderColor = AccentLavender.copy(alpha = 0.6f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(AccentLavenderSoft)
                        .border(1.dp, AccentLavender.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = progress.stage.label.uppercase(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AccentLavender,
                        letterSpacing = 0.5.sp
                    )
                }
                Text(
                    text = if (progress.isPaused) "Paused" else "Active render",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
            }
            Text(
                text = "$pct%",
                style = MaterialTheme.typography.titleMedium,
                color = AccentAmber
            )
        }

        if (progress.inputLabel.isNotBlank() || progress.outputLabel.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "${progress.inputLabel} → ${progress.outputLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { progress.progress.coerceIn(0f, 1f) },
            color = if (progress.isPaused) AccentAmber else AccentLavender,
            trackColor = SurfaceDarkPill,
            strokeCap = StrokeCap.Round,
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50))
        )

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MetricMini(label = "FPS", value = String.format("%.1f", progress.currentFps))
                MetricMini(label = "ETA", value = formatEtaSeconds(progress.etaSeconds))
                MetricMini(
                    label = "FRAMES",
                    value = "${progress.processedFrames}/${if (progress.totalFrames > 0) progress.totalFrames else "—"}"
                )
            }
            ThermalBadge(level = progress.thermalLevel)
        }

        if (!progress.errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = progress.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = AccentCoral
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onPauseOrResume,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentLavender,
                    contentColor = OnDarkPill
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(
                    imageVector = if (progress.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (progress.isPaused) "Resume" else "Pause",
                    fontWeight = FontWeight.Bold
                )
            }
            OutlinedButton(
                onClick = onCancel,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = AccentCoralSoft,
                    contentColor = AccentCoral
                ),
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentCoral.copy(alpha = 0.5f)),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = "Cancel", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MetricMini(label: String, value: String) {
    Column {
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = TextMuted,
            letterSpacing = 0.5.sp
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = TextPrimary
        )
    }
}

@Composable
private fun CompletedClipCard(
    clip: CompletedClip,
    onOpenCompare: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val thumbModel = remember(clip.thumbnailPath, clip.outputPath, clip.sourceUri) {
        val data = clip.thumbnailPath?.takeIf { File(it).exists() }
            ?: clip.outputPath.takeIf { File(it).exists() }
            ?: clip.sourceUri
        ImageRequest.Builder(context)
            .data(data)
            .apply {
                if (clip.mediaKind == MediaKind.VIDEO && clip.thumbnailPath == null) {
                    videoFrameMillis(300)
                }
            }
            .crossfade(true)
            .build()
    }

    PutySectionCard(
        modifier = Modifier.clickable(onClick = onOpenCompare)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 96.dp, height = 74.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceDarkPill)
            ) {
                AsyncImage(
                    model = thumbModel,
                    contentDescription = clip.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Compare,
                        contentDescription = "Compare",
                        tint = TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = if (clip.mediaKind == MediaKind.IMAGE) "IMG" else formatDurationMs(clip.durationMs),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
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
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                    Text(
                        text = "→",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentPink
                    )
                    Text(
                        text = clip.afterBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${clip.modelSummary} · ${formatFileSize(clip.outputSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(SurfaceDarkPill)
                .border(1.dp, SurfacePlumBorder.copy(alpha = 0.45f), RoundedCornerShape(50))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onOpenCompare)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Compare,
                    contentDescription = null,
                    tint = AccentLavender,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Compare",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = onSave, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.SaveAlt,
                        contentDescription = "Save to Gallery",
                        tint = AccentMint,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onShare, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share clip",
                        tint = AccentPink,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete clip",
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
