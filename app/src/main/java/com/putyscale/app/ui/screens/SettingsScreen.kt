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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.putyscale.app.domain.model.BitratePreset
import com.putyscale.app.domain.model.GpuDeviceInfo
import com.putyscale.app.domain.model.ModelCategory
import com.putyscale.app.domain.model.ModelInstallStatus
import com.putyscale.app.domain.model.ModelSpec
import com.putyscale.app.domain.model.OutputCodec
import com.putyscale.app.domain.model.ParallelFramesOption
import com.putyscale.app.domain.model.PutyScaleActions
import com.putyscale.app.domain.model.SettingsUiState
import com.putyscale.app.domain.model.SlowMoAudioMode
import com.putyscale.app.domain.model.TileSizeOption
import com.putyscale.app.domain.model.UhdMode
import com.putyscale.app.ui.components.ModelStatusPill
import com.putyscale.app.ui.components.PutySectionCard
import com.putyscale.app.ui.components.SegmentedPillSelector
import com.putyscale.app.ui.components.TierBadge
import com.putyscale.app.ui.components.formatFileSize
import com.putyscale.app.ui.theme.AccentAmber
import com.putyscale.app.ui.theme.AccentAmberSoft
import com.putyscale.app.ui.theme.AccentCoral
import com.putyscale.app.ui.theme.AccentCoralSoft
import com.putyscale.app.ui.theme.AccentLavender
import com.putyscale.app.ui.theme.AccentLavenderSoft
import com.putyscale.app.ui.theme.AccentMint
import com.putyscale.app.ui.theme.AccentMintSoft
import com.putyscale.app.ui.theme.AccentPink
import com.putyscale.app.ui.theme.BgDeepPlum
import com.putyscale.app.ui.theme.OnDarkPill
import com.putyscale.app.ui.theme.SurfaceDarkPill
import com.putyscale.app.ui.theme.SurfacePlum
import com.putyscale.app.ui.theme.SurfacePlumBorder
import com.putyscale.app.ui.theme.SurfacePlumElevated
import com.putyscale.app.ui.theme.TextMuted
import com.putyscale.app.ui.theme.TextPrimary
import com.putyscale.app.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    actions: PutyScaleActions,
    modifier: Modifier = Modifier
) {
    val upscalers = state.models.filter { it.category == ModelCategory.UPSCALER }
    val rifeModels = state.models.filter { it.category == ModelCategory.RIFE }
    val engine = state.engineSettings

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(BgDeepPlum)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header") {
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = "On-device AI models, Vulkan & encoding",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }

        // GPU / Vulkan Device Info Card
        item(key = "gpu_card") {
            GpuDeviceCard(info = state.gpuInfo)
        }

        // AI Model Manager Header + Storage summary
        item(key = "models_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AI Model Manager",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(SurfacePlumElevated)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = null,
                        tint = AccentAmber,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = formatFileSize(state.totalModelsSizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary
                    )
                }
            }
        }

        if (upscalers.isNotEmpty()) {
            item(key = "upscalers_sub") {
                Text(
                    text = "UPSCALERS",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentLavender,
                    modifier = Modifier.padding(start = 2.dp)
                )
            }
            items(upscalers, key = { "set_model_${it.id}" }) { model ->
                ModelManagerRowCard(
                    model = model,
                    onDownload = { actions.downloadModel(model.id) },
                    onCancel = { actions.cancelModelDownload(model.id) },
                    onDelete = { actions.deleteModel(model.id) }
                )
            }
        }

        if (rifeModels.isNotEmpty()) {
            item(key = "rife_sub") {
                Text(
                    text = "RIFE OPTICAL FLOW",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentPink,
                    modifier = Modifier.padding(start = 2.dp, top = 4.dp)
                )
            }
            items(rifeModels, key = { "set_model_${it.id}" }) { model ->
                ModelManagerRowCard(
                    model = model,
                    onDownload = { actions.downloadModel(model.id) },
                    onCancel = { actions.cancelModelDownload(model.id) },
                    onDelete = { actions.deleteModel(model.id) }
                )
            }
        }

        // Engine & Performance Card
        item(key = "engine_header") {
            Text(
                text = "Engine & Performance",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        item(key = "engine_card") {
            PutySectionCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Speed,
                        contentDescription = null,
                        tint = AccentLavender,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Inference & Export",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                SettingsSwitchItem(
                    title = "FP16 Precision",
                    subtitle = "2× faster Vulkan inference & half VRAM usage",
                    checked = engine.fp16Enabled,
                    onCheckedChange = { enabled ->
                        actions.updateEngineSettings { it.copy(fp16Enabled = enabled) }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))
                SettingsControlLabel("RIFE UHD Mode")
                Spacer(modifier = Modifier.height(6.dp))
                SegmentedPillSelector(
                    options = UhdMode.entries,
                    selectedOption = engine.uhdMode,
                    labelProvider = { it.label },
                    onSelect = { mode ->
                        actions.updateEngineSettings { it.copy(uhdMode = mode) }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))
                val resolvedFrames = engine.parallelFrames.resolve()
                val cpuCores = Runtime.getRuntime().availableProcessors()
                SettingsControlLabel("Simultaneous Frames (${resolvedFrames} at once · ${cpuCores} cores)")
                Spacer(modifier = Modifier.height(6.dp))
                SegmentedPillSelector(
                    options = ParallelFramesOption.entries,
                    selectedOption = engine.parallelFrames,
                    labelProvider = { it.label },
                    onSelect = { opt ->
                        actions.updateEngineSettings { it.copy(parallelFrames = opt) }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))
                SettingsControlLabel("Tile Size (VRAM safety)")
                Spacer(modifier = Modifier.height(6.dp))
                SegmentedPillSelector(
                    options = TileSizeOption.entries,
                    selectedOption = engine.tileSize,
                    labelProvider = { it.label },
                    onSelect = { tile ->
                        actions.updateEngineSettings { it.copy(tileSize = tile) }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))
                SettingsControlLabel("Output Codec")
                Spacer(modifier = Modifier.height(6.dp))
                SegmentedPillSelector(
                    options = OutputCodec.entries,
                    selectedOption = engine.outputCodec,
                    labelProvider = { it.label },
                    onSelect = { codec ->
                        actions.updateEngineSettings { it.copy(outputCodec = codec) }
                    },
                    useSoftThumb = true
                )

                Spacer(modifier = Modifier.height(12.dp))
                SettingsControlLabel("Bitrate Preset")
                Spacer(modifier = Modifier.height(6.dp))
                SegmentedPillSelector(
                    options = BitratePreset.entries,
                    selectedOption = engine.bitratePreset,
                    labelProvider = { it.label },
                    onSelect = { preset ->
                        actions.updateEngineSettings { it.copy(bitratePreset = preset) }
                    }
                )

                Spacer(modifier = Modifier.height(12.dp))
                SettingsControlLabel("Slow-Mo Audio")
                Spacer(modifier = Modifier.height(6.dp))
                SegmentedPillSelector(
                    options = SlowMoAudioMode.entries,
                    selectedOption = engine.slowMoAudioMode,
                    labelProvider = { it.label },
                    onSelect = { audioMode ->
                        actions.updateEngineSettings { it.copy(slowMoAudioMode = audioMode) }
                    },
                    useSoftThumb = true
                )

                Spacer(modifier = Modifier.height(12.dp))
                SettingsSwitchItem(
                    title = "Thermal Throttle Guard",
                    subtitle = "Auto-paces renders when SoC heats up to protect battery",
                    checked = engine.thermalGuardEnabled,
                    onCheckedChange = { enabled ->
                        actions.updateEngineSettings { it.copy(thermalGuardEnabled = enabled) }
                    }
                )
            }
        }

        item(key = "updates_header") {
            Text(
                text = "App Updates",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        item(key = "updates_card") {
            PutySectionCard {
                Text(
                    text = "PutyScale v${com.putyscale.app.BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Checks GitHub Releases automatically for faster builds and fixes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(AccentLavenderSoft)
                        .border(1.dp, AccentLavender.copy(alpha = 0.6f), RoundedCornerShape(50))
                        .clickable { actions.checkForAppUpdate(manual = true) }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Check for Updates",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun GpuDeviceCard(info: GpuDeviceInfo) {
    PutySectionCard(
        containerColor = SurfacePlumElevated,
        borderColor = if (info.vulkanSupported) AccentMint.copy(alpha = 0.45f) else SurfacePlumBorder
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (info.vulkanSupported) AccentMintSoft else AccentAmberSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = if (info.vulkanSupported) AccentMint else AccentAmber,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = info.deviceName,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Driver: ${info.driverVersion}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (info.vulkanSupported) AccentMintSoft else AccentAmberSoft)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (info.vulkanSupported) "VULKAN" else "FALLBACK",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (info.vulkanSupported) AccentMint else AccentAmber
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoChip(
                text = if (info.fp16Supported) "FP16 OK" else "FP32",
                color = if (info.fp16Supported) AccentLavender else TextSecondary
            )
            InfoChip(
                text = if (info.ncnnLinked) "ncnn linked" else "Shader fallback",
                color = if (info.ncnnLinked) AccentMint else AccentAmber
            )
            if (info.vramBudgetMb > 0) {
                InfoChip(text = "${info.vramBudgetMb} MB", color = AccentPink)
            }
        }
    }
}

@Composable
private fun InfoChip(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(SurfaceDarkPill)
            .border(0.75.dp, color.copy(alpha = 0.4f), RoundedCornerShape(50))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

@Composable
fun ModelManagerRowCard(
    model: ModelSpec,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onSelect: (() -> Unit)? = null,
    isSelected: Boolean = false
) {
    val checksumPreview = if (model.sha256.length > 14) {
        "${model.sha256.take(8)}…${model.sha256.takeLast(6)}"
    } else {
        model.sha256.ifBlank { "built-in" }
    }

    PutySectionCard(
        borderColor = if (isSelected) AccentLavender else SurfacePlumBorder.copy(alpha = 0.55f),
        containerColor = if (isSelected) AccentLavenderSoft.copy(alpha = 0.65f) else SurfacePlum,
        modifier = if (onSelect != null) Modifier.clickable(onClick = onSelect) else Modifier
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = model.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TierBadge(tier = model.tier)
                    ModelStatusPill(status = model.status)
                    Text(
                        text = model.sizeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            // Action button depending on install status
            when (model.status) {
                ModelInstallStatus.BUILT_IN -> {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = "Built-in model",
                        tint = AccentMint,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .size(20.dp)
                    )
                }
                ModelInstallStatus.NOT_DOWNLOADED -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AccentLavender)
                            .clickable(onClick = onDownload)
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Download",
                                tint = OnDarkPill,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Get",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = OnDarkPill
                            )
                        }
                    }
                }
                ModelInstallStatus.ERROR -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AccentCoralSoft)
                            .border(1.dp, AccentCoral.copy(alpha = 0.5f), RoundedCornerShape(50))
                            .clickable(onClick = onDownload)
                            .padding(horizontal = 11.dp, vertical = 7.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Retry download",
                                tint = AccentCoral,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = AccentCoral
                            )
                        }
                    }
                }
                ModelInstallStatus.DOWNLOADING, ModelInstallStatus.VERIFYING -> {
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cancel download",
                            tint = AccentCoral,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                ModelInstallStatus.INSTALLED -> {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete model",
                            tint = TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = model.description,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )

        if (model.status == ModelInstallStatus.DOWNLOADING || model.status == ModelInstallStatus.VERIFYING) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { model.downloadProgress.coerceIn(0f, 1f) },
                color = if (model.status == ModelInstallStatus.VERIFYING) AccentAmber else AccentLavender,
                trackColor = SurfaceDarkPill,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (model.status == ModelInstallStatus.VERIFYING) {
                    "Verifying SHA-256 checksum…"
                } else {
                    "${(model.downloadProgress * 100f).toInt()}% · ${formatFileSize(model.downloadedBytes)} / ${model.sizeLabel}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = AccentPink
            )
        }

        if (!model.errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = model.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = AccentCoral
            )
        }

        if (!model.builtIn) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "SHA-256: $checksumPreview",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                color = TextMuted
            )
        }
    }
}

@Composable
private fun SettingsControlLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = TextSecondary
    )
}

@Composable
private fun SettingsSwitchItem(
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
