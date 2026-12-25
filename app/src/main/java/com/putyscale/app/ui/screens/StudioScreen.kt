package com.putyscale.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.putyscale.app.domain.model.ContentType
import com.putyscale.app.domain.model.DenoiseLevel
import com.putyscale.app.domain.model.FpsBoostMultiplier
import com.putyscale.app.domain.model.MediaClipInfo
import com.putyscale.app.domain.model.MediaKind
import com.putyscale.app.domain.model.ModelSpec
import com.putyscale.app.domain.model.ProcessingMode
import com.putyscale.app.domain.model.ProcessingProgress
import com.putyscale.app.domain.model.PutyScaleActions
import com.putyscale.app.domain.model.SceneCutSensitivity
import com.putyscale.app.domain.model.SlowMoSpeed
import com.putyscale.app.domain.model.StudioUiState
import com.putyscale.app.domain.model.TargetScale
import com.putyscale.app.domain.model.TwixtorMode
import com.putyscale.app.ui.components.ModelStatusPill
import com.putyscale.app.ui.components.PutyScaleWordmark
import com.putyscale.app.ui.components.PutySectionCard
import com.putyscale.app.ui.components.SegmentedPillSelector
import com.putyscale.app.ui.components.TierBadge
import com.putyscale.app.ui.components.TwilightHeroIllustration
import com.putyscale.app.ui.components.formatDurationMs
import com.putyscale.app.ui.components.formatEtaSeconds
import com.putyscale.app.ui.components.formatFileSize
import com.putyscale.app.ui.theme.AccentAmber
import com.putyscale.app.ui.theme.AccentLavender
import com.putyscale.app.ui.theme.AccentLavenderSoft
import com.putyscale.app.ui.theme.AccentMint
import com.putyscale.app.ui.theme.AccentPink
import com.putyscale.app.ui.theme.BgDeepPlum
import com.putyscale.app.ui.theme.CtaCream
import com.putyscale.app.ui.theme.OnDarkPill
import com.putyscale.app.ui.theme.SurfaceDarkPill
import com.putyscale.app.ui.theme.SurfacePlum
import com.putyscale.app.ui.theme.SurfacePlumBorder
import com.putyscale.app.ui.theme.SurfacePlumElevated
import com.putyscale.app.ui.theme.TextMuted
import com.putyscale.app.ui.theme.TextPrimary
import com.putyscale.app.ui.theme.TextSecondary
import java.io.File

@Composable
fun StudioScreen(
    state: StudioUiState,
    actions: PutyScaleActions,
    onLaunchMediaPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val showUpscaler = state.processingMode == ProcessingMode.UPSCALE || state.processingMode == ProcessingMode.BOTH
    val showTwixtor = state.processingMode == ProcessingMode.TWIXTOR || state.processingMode == ProcessingMode.BOTH
    val hasMedia = state.selectedMedia != null

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BgDeepPlum)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = if (hasMedia) 168.dp else 110.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Brand Bar
            item(key = "top_bar") {
                StudioTopBar(
                    vulkanReady = state.gpuInfo.vulkanSupported,
                    installedCount = state.models.count { it.isReady },
                    onOpenModels = { actions.setShowModelManagerSheet(true) }
                )
            }

            // Active background render quick-jump pill
            if (state.activeProgress.isActive) {
                item(key = "active_render_banner") {
                    ActiveRenderCompactBanner(
                        progress = state.activeProgress,
                        onOpenClips = { actions.selectTab(AppTab.CLIPS) }
                    )
                }
            }

            // Status banner if provided
            if (!state.statusBanner.isNullOrBlank()) {
                item(key = "status_banner") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(AccentLavenderSoft)
                            .border(1.dp, AccentLavender.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = state.statusBanner,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }
            }

            // Hero Card (Import or Compact Preview)
            item(key = "hero_card") {
                if (state.selectedMedia == null) {
                    HeroImportCard(
                        isImporting = state.isImporting,
                        onImportClick = onLaunchMediaPicker
                    )
                } else {
                    LoadedMediaPreviewCard(
                        media = state.selectedMedia,
                        estimatedLabel = state.estimatedOutput?.summaryLabel,
                        onChangeClick = onLaunchMediaPicker,
                        onClearClick = actions::clearMedia
                    )
                }
            }

            // Presets Row Pill
            item(key = "presets_row") {
                PresetsPillRow(
                    activePresetSelected = state.activePresetId != null,
                    onClick = { actions.setShowPresetsSheet(true) }
                )
            }

            // Processing Mode Section
            item(key = "processing_mode") {
                ProcessingModeSection(
                    selectedMode = state.processingMode,
                    onSelectMode = actions::selectProcessingMode,
                    onHowItWorks = { actions.setShowHowItWorksSheet(true) }
                )
            }

            // AI Upscaler Dynamic Card
            item(key = "upscaler_card") {
                AnimatedVisibility(
                    visible = showUpscaler,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    UpscalerConfigCard(
                        activeModel = state.activeUpscaleModel,
                        models = state.upscalerModels,
                        targetScale = state.upscaleConfig.targetScale,
                        denoiseLevel = state.upscaleConfig.denoiseLevel,
                        contentType = state.upscaleConfig.contentType,
                        onSelectModel = actions::selectUpscaleModel,
                        onOpenModelManager = { actions.setShowModelManagerSheet(true) },
                        onSelectScale = actions::selectTargetScale,
                        onSelectDenoise = actions::selectDenoiseLevel,
                        onSelectContentType = actions::selectContentType
                    )
                }
            }

            // Twixtor / Optical Flow Dynamic Card
            item(key = "twixtor_card") {
                AnimatedVisibility(
                    visible = showTwixtor,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    TwixtorConfigCard(
                        mode = state.twixtorConfig.mode,
                        fpsMultiplier = state.twixtorConfig.fpsBoostMultiplier,
                        slowMoSpeed = state.twixtorConfig.slowMoSpeed,
                        activeRifeModel = state.activeRifeModel,
                        rifeModels = state.rifeModels,
                        animeDedupe = state.twixtorConfig.animeDedupe,
                        motionBlur = state.twixtorConfig.motionBlur,
                        sceneCutSensitivity = state.twixtorConfig.sceneCutSensitivity,
                        onSelectMode = actions::selectTwixtorMode,
                        onSelectFpsMultiplier = actions::selectFpsBoostMultiplier,
                        onSelectSlowMoSpeed = { speed ->
                            actions.selectSlowMoSpeed(speed)
                            if (speed == SlowMoSpeed.CURVE) {
                                actions.setShowSpeedRampSheet(true)
                            }
                        },
                        onEditCurve = { actions.setShowSpeedRampSheet(true) },
                        onSelectRifeModel = actions::selectRifeModel,
                        onOpenModelManager = { actions.setShowModelManagerSheet(true) },
                        onToggleAnimeDedupe = actions::toggleAnimeDedupe,
                        onToggleMotionBlur = actions::toggleMotionBlur,
                        onSelectSceneCut = actions::selectSceneCutSensitivity
                    )
                }
            }
        }

        // Sticky Export CTA anchored cleanly above floating bottom nav
        AnimatedVisibility(
            visible = hasMedia && !state.activeProgress.isActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 92.dp)
        ) {
            StickyStartProcessingBar(
                summaryLabel = state.estimatedOutput?.summaryLabel,
                isBusy = state.activeProgress.isActive,
                onStart = actions::startProcessing
            )
        }

        // Lock all Studio controls while processing is active so nothing interferes with throughput
        if (state.activeProgress.isActive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BgDeepPlum.copy(alpha = 0.86f))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                contentAlignment = Alignment.Center
            ) {
                PutySectionCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                ) {
                    Text(
                        text = "Processing Locked",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "All Studio controls are locked to give maximum CPU & GPU power to your render.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .background(AccentLavender)
                                .clickable { actions.selectTab(AppTab.CLIPS) }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "View Progress",
                                style = MaterialTheme.typography.labelLarge,
                                color = OnDarkPill
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .background(SurfaceDarkPill)
                                .border(1.dp, SurfacePlumBorder, RoundedCornerShape(50))
                                .clickable { actions.cancelJob() }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelLarge,
                                color = AccentPink
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioTopBar(
    vulkanReady: Boolean,
    installedCount: Int,
    onOpenModels: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        PutyScaleWordmark()

        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(SurfacePlum)
                .border(1.dp, SurfacePlumBorder.copy(alpha = 0.7f), RoundedCornerShape(50))
                .clickable(onClick = onOpenModels)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Memory,
                contentDescription = "Models & GPU",
                tint = if (vulkanReady) AccentMint else AccentAmber,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (vulkanReady) "GPU · $installedCount" else "Models · $installedCount",
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary
            )
        }
    }
}

@Composable
private fun ActiveRenderCompactBanner(
    progress: ProcessingProgress,
    onOpenClips: () -> Unit
) {
    val pct = (progress.progress * 100f).toInt().coerceIn(0, 100)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfacePlumElevated)
            .border(1.dp, AccentLavender.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenClips)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(AccentLavenderSoft),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                progress = { progress.progress.coerceIn(0f, 1f) },
                color = AccentLavender,
                trackColor = SurfaceDarkPill,
                strokeWidth = 3.dp,
                modifier = Modifier.size(22.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (progress.isPaused) "Render paused" else "Rendering · ${progress.stage.label}",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary
                )
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentAmber
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { progress.progress.coerceIn(0f, 1f) },
                color = AccentLavender,
                trackColor = SurfaceDarkPill,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(50))
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = "ETA ${formatEtaSeconds(progress.etaSeconds)} · Tap to monitor",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = "Open Clips",
            tint = AccentPink
        )
    }
}

@Composable
private fun HeroImportCard(
    isImporting: Boolean,
    onImportClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(232.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, SurfacePlumBorder.copy(alpha = 0.65f), RoundedCornerShape(24.dp))
            .clickable(enabled = !isImporting, onClick = onImportClick)
    ) {
        TwilightHeroIllustration(modifier = Modifier.fillMaxSize())

        // Left-side text & cream pill CTA
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF1A102B).copy(alpha = 0.72f))
                    .border(0.75.dp, AccentAmber.copy(alpha = 0.5f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "NEW PROJECT",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentAmber
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(0.66f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Add a clip",
                    style = MaterialTheme.typography.displaySmall,
                    color = TextPrimary
                )
                Text(
                    text = "Upscale anime & edits to 4K or smooth them with RIFE flow.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFE7DCF5),
                    maxLines = 2
                )
                Spacer(modifier = Modifier.height(2.dp))
                Button(
                    onClick = onImportClick,
                    enabled = !isImporting,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CtaCream,
                        contentColor = OnDarkPill
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier.height(42.dp)
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(
                            color = OnDarkPill,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Importing…", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Import video", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadedMediaPreviewCard(
    media: MediaClipInfo,
    estimatedLabel: String?,
    onChangeClick: () -> Unit,
    onClearClick: () -> Unit
) {
    val context = LocalContext.current
    val thumbModel = remember(media.thumbnailPath, media.uriString) {
        val data = media.thumbnailPath?.takeIf { File(it).exists() } ?: media.uriString
        ImageRequest.Builder(context)
            .data(data)
            .apply {
                if (media.kind == MediaKind.VIDEO && media.thumbnailPath == null) {
                    videoFrameMillis(500)
                }
            }
            .crossfade(true)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(SurfacePlum)
            .border(1.dp, AccentLavender.copy(alpha = 0.45f), RoundedCornerShape(24.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 86.dp, height = 72.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SurfaceDarkPill)
            ) {
                AsyncImage(
                    model = thumbModel,
                    contentDescription = media.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (media.kind == MediaKind.IMAGE) "IMG" else formatDurationMs(media.durationMs),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = media.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MiniInfoBadge(text = "${media.resolutionLabel} · ${media.fpsLabel}", accent = TextSecondary)
                    MiniInfoBadge(text = formatFileSize(media.sizeBytes), accent = AccentAmber)
                }
                if (!estimatedLabel.isNullOrBlank()) {
                    Text(
                        text = "Output → $estimatedLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentPink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onClearClick,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove clip",
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(SurfacePlumElevated)
                        .border(1.dp, SurfacePlumBorder, RoundedCornerShape(50))
                        .clickable(onClick = onChangeClick)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            tint = AccentLavender,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Change",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniInfoBadge(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(SurfaceDarkPill)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = accent,
            maxLines = 1
        )
    }
}

@Composable
private fun PresetsPillRow(
    activePresetSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(SurfacePlum)
            .border(
                width = 1.dp,
                color = if (activePresetSelected) AccentPink.copy(alpha = 0.55f) else SurfacePlumBorder.copy(alpha = 0.6f),
                shape = RoundedCornerShape(50)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(AccentLavenderSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = null,
                    tint = AccentPink,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = "Upscale & Twixtor presets",
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Choose",
                style = MaterialTheme.typography.labelLarge,
                color = AccentPink
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Choose preset",
                tint = AccentPink,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ProcessingModeSection(
    selectedMode: ProcessingMode,
    onSelectMode: (ProcessingMode) -> Unit,
    onHowItWorks: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Processing mode",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = "How it works",
                style = MaterialTheme.typography.labelMedium,
                color = AccentPink,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onHowItWorks)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProcessingModeTile(
                mode = ProcessingMode.UPSCALE,
                icon = Icons.Rounded.Hd,
                selected = selectedMode == ProcessingMode.UPSCALE,
                onClick = { onSelectMode(ProcessingMode.UPSCALE) },
                modifier = Modifier.weight(1f)
            )
            ProcessingModeTile(
                mode = ProcessingMode.TWIXTOR,
                icon = Icons.Rounded.SlowMotionVideo,
                selected = selectedMode == ProcessingMode.TWIXTOR,
                onClick = { onSelectMode(ProcessingMode.TWIXTOR) },
                modifier = Modifier.weight(1f)
            )
            ProcessingModeTile(
                mode = ProcessingMode.BOTH,
                icon = Icons.Rounded.Layers,
                selected = selectedMode == ProcessingMode.BOTH,
                onClick = { onSelectMode(ProcessingMode.BOTH) },
                modifier = Modifier.weight(1f)
            )
        }

        AnimatedContent(
            targetState = selectedMode.helperCaption,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "mode_caption"
        ) { caption ->
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = AccentPink.copy(alpha = 0.9f),
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun ProcessingModeTile(
    mode: ProcessingMode,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) AccentLavenderSoft else SurfacePlum,
        label = "tile_bg"
    )
    val border by animateColorAsState(
        targetValue = if (selected) AccentLavender else SurfacePlumBorder.copy(alpha = 0.55f),
        label = "tile_border"
    )

    Box(
        modifier = modifier
            .height(86.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(width = if (selected) 1.5.dp else 1.dp, color = border, shape = RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .align(Alignment.TopEnd)
                    .clip(CircleShape)
                    .background(AccentLavender),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = OnDarkPill,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
        Column(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = mode.label,
                tint = if (selected) AccentLavender else TextSecondary,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = mode.label,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = if (selected) TextPrimary else TextSecondary
            )
        }
    }
}

@Composable
private fun UpscalerConfigCard(
    activeModel: ModelSpec?,
    models: List<ModelSpec>,
    targetScale: TargetScale,
    denoiseLevel: DenoiseLevel,
    contentType: ContentType,
    onSelectModel: (String) -> Unit,
    onOpenModelManager: () -> Unit,
    onSelectScale: (TargetScale) -> Unit,
    onSelectDenoise: (DenoiseLevel) -> Unit,
    onSelectContentType: (ContentType) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    PutySectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = AccentLavender,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "AI Upscaler",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }
            Text(
                text = "Manage models",
                style = MaterialTheme.typography.labelMedium,
                color = AccentPink,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onOpenModelManager)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Active model selector pill with inline dropdown
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceDarkPill)
                    .border(1.dp, SurfacePlumBorder.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                    .clickable { menuExpanded = true }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = activeModel?.displayName ?: "Select upscaler model",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (activeModel != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TierBadge(tier = activeModel.tier)
                            ModelStatusPill(status = activeModel.status)
                        }
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = "Choose upscaler",
                    tint = TextSecondary
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                modifier = Modifier.background(SurfacePlumElevated)
            ) {
                models.forEach { model ->
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = model.shortName,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = model.sizeLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                                TierBadge(tier = model.tier)
                                if (!model.isReady) {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = "Needs download",
                                        tint = AccentPink,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        },
                        onClick = {
                            menuExpanded = false
                            onSelectModel(model.id)
                        }
                    )
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Open Model Manager…",
                            style = MaterialTheme.typography.labelLarge,
                            color = AccentLavender
                        )
                    },
                    onClick = {
                        menuExpanded = false
                        onOpenModelManager()
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        ControlLabel("Target scale")
        Spacer(modifier = Modifier.height(6.dp))
        SegmentedPillSelector(
            options = TargetScale.entries,
            selectedOption = targetScale,
            labelProvider = { it.label },
            onSelect = onSelectScale
        )

        Spacer(modifier = Modifier.height(12.dp))
        ControlLabel("Denoise / Detail")
        Spacer(modifier = Modifier.height(6.dp))
        SegmentedPillSelector(
            options = DenoiseLevel.entries,
            selectedOption = denoiseLevel,
            labelProvider = { it.label },
            onSelect = onSelectDenoise
        )

        Spacer(modifier = Modifier.height(12.dp))
        ControlLabel("Content type")
        Spacer(modifier = Modifier.height(6.dp))
        SegmentedPillSelector(
            options = ContentType.entries,
            selectedOption = contentType,
            labelProvider = { it.label },
            onSelect = onSelectContentType,
            useSoftThumb = true
        )
    }
}

@Composable
private fun TwixtorConfigCard(
    mode: TwixtorMode,
    fpsMultiplier: FpsBoostMultiplier,
    slowMoSpeed: SlowMoSpeed,
    activeRifeModel: ModelSpec?,
    rifeModels: List<ModelSpec>,
    animeDedupe: Boolean,
    motionBlur: Boolean,
    sceneCutSensitivity: SceneCutSensitivity,
    onSelectMode: (TwixtorMode) -> Unit,
    onSelectFpsMultiplier: (FpsBoostMultiplier) -> Unit,
    onSelectSlowMoSpeed: (SlowMoSpeed) -> Unit,
    onEditCurve: () -> Unit,
    onSelectRifeModel: (String) -> Unit,
    onOpenModelManager: () -> Unit,
    onToggleAnimeDedupe: (Boolean) -> Unit,
    onToggleMotionBlur: (Boolean) -> Unit,
    onSelectSceneCut: (SceneCutSensitivity) -> Unit
) {
    PutySectionCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SlowMotionVideo,
                    contentDescription = null,
                    tint = AccentPink,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Twixtor / Optical Flow",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            }
            if (activeRifeModel != null) {
                ModelStatusPill(status = activeRifeModel.status)
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        SegmentedPillSelector(
            options = TwixtorMode.entries,
            selectedOption = mode,
            labelProvider = { it.label },
            onSelect = onSelectMode
        )

        Spacer(modifier = Modifier.height(12.dp))
        if (mode == TwixtorMode.FPS_BOOST) {
            ControlLabel("Frame rate multiplier")
            Spacer(modifier = Modifier.height(6.dp))
            SegmentedPillSelector(
                options = FpsBoostMultiplier.entries,
                selectedOption = fpsMultiplier,
                labelProvider = { it.label },
                onSelect = onSelectFpsMultiplier
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ControlLabel("Slow-motion speed")
                if (slowMoSpeed == SlowMoSpeed.CURVE) {
                    Text(
                        text = "Edit curve",
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentAmber,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onEditCurve)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            SegmentedPillSelector(
                options = SlowMoSpeed.entries,
                selectedOption = slowMoSpeed,
                labelProvider = { it.label },
                onSelect = onSelectSlowMoSpeed
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ControlLabel("RIFE model")
            Text(
                text = "Downloads",
                style = MaterialTheme.typography.labelMedium,
                color = AccentPink,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onOpenModelManager)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        if (rifeModels.isNotEmpty()) {
            SegmentedPillSelector(
                options = rifeModels,
                selectedOption = activeRifeModel ?: rifeModels.first(),
                labelProvider = { it.shortName.removePrefix("RIFE ").trim() },
                onSelect = { onSelectRifeModel(it.id) },
                useSoftThumb = true,
                badgeProvider = { model -> if (model.isReady) null else "DL" }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        SwitchSettingRow(
            title = "Anime Dedupe",
            subtitle = "Merges duplicate 12fps frames before interpolation",
            checked = animeDedupe,
            onCheckedChange = onToggleAnimeDedupe
        )
        Spacer(modifier = Modifier.height(8.dp))
        SwitchSettingRow(
            title = "Motion Blur",
            subtitle = "Adds subtle frame-blend shutter feel in slow-mo",
            checked = motionBlur,
            onCheckedChange = onToggleMotionBlur
        )

        Spacer(modifier = Modifier.height(14.dp))
        ControlLabel("Scene-cut sensitivity")
        Spacer(modifier = Modifier.height(6.dp))
        SegmentedPillSelector(
            options = SceneCutSensitivity.entries,
            selectedOption = sceneCutSensitivity,
            labelProvider = { it.label },
            onSelect = onSelectSceneCut
        )
    }
}

@Composable
private fun ControlLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = TextSecondary
    )
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceDarkPill)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnDarkPill,
                checkedTrackColor = AccentLavender,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = SurfacePlumElevated,
                uncheckedBorderColor = SurfacePlumBorder
            )
        )
    }
}

@Composable
private fun StickyStartProcessingBar(
    summaryLabel: String?,
    isBusy: Boolean,
    onStart: () -> Unit
) {
    Button(
        onClick = onStart,
        enabled = !isBusy,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = AccentLavender,
            contentColor = OnDarkPill,
            disabledContainerColor = SurfacePlumElevated,
            disabledContentColor = TextSecondary
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, BgDeepPlum.copy(alpha = 0.6f))
                ),
                shape = RoundedCornerShape(50)
            )
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = if (isBusy) "Processing in progress…" else "Start Processing",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
            color = if (isBusy) TextSecondary else OnDarkPill
        )
        if (!summaryLabel.isNullOrBlank() && !isBusy) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(OnDarkPill.copy(alpha = 0.16f))
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "→ $summaryLabel",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = OnDarkPill,
                    maxLines = 1
                )
            }
        }
    }
}
