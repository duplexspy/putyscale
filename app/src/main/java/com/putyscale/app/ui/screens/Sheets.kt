package com.putyscale.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.putyscale.app.domain.model.CurvePoint
import com.putyscale.app.domain.model.ModelCategory
import com.putyscale.app.domain.model.ModelSpec
import com.putyscale.app.domain.model.PresetCatalog
import com.putyscale.app.domain.model.ProcessingPreset
import com.putyscale.app.ui.components.SegmentedPillSelector
import com.putyscale.app.ui.theme.AccentAmber
import com.putyscale.app.ui.theme.AccentAmberSoft
import com.putyscale.app.ui.theme.AccentLavender
import com.putyscale.app.ui.theme.AccentLavenderSoft
import com.putyscale.app.ui.theme.AccentMint
import com.putyscale.app.ui.theme.AccentPink
import com.putyscale.app.ui.theme.AccentPinkSoft
import com.putyscale.app.ui.theme.OnDarkPill
import com.putyscale.app.ui.theme.SurfaceDarkPill
import com.putyscale.app.ui.theme.SurfacePlum
import com.putyscale.app.ui.theme.SurfacePlumBorder
import com.putyscale.app.ui.theme.SurfacePlumElevated
import com.putyscale.app.ui.theme.TextMuted
import com.putyscale.app.ui.theme.TextPrimary
import com.putyscale.app.ui.theme.TextSecondary
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresetsBottomSheet(
    activePresetId: String?,
    onApplyPreset: (ProcessingPreset) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfacePlum,
        contentColor = TextPrimary,
        dragHandle = { SheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoFixHigh,
                    contentDescription = null,
                    tint = AccentPink,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text(
                        text = "Upscale & Twixtor Presets",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = "One-tap recipes tuned for anime AMVs & crisp edits",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            PresetCatalog.presets.forEach { preset ->
                val selected = preset.id == activePresetId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selected) AccentLavenderSoft else SurfaceDarkPill)
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) AccentLavender else SurfacePlumBorder.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(18.dp)
                        )
                        .clickable { onApplyPreset(preset) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (preset.badge == "INSTANT") AccentAmberSoft else AccentPinkSoft)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = preset.badge,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (preset.badge == "INSTANT") AccentAmber else AccentPink
                                )
                            }
                        }
                        Text(
                            text = preset.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (selected) AccentLavender else SurfacePlumElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Apply preset",
                            tint = if (selected) OnDarkPill else TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HowItWorksBottomSheet(
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfacePlum,
        contentColor = TextPrimary,
        dragHandle = { SheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Mobile-RAM-Safe Pipeline",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            Text(
                text = "PutyScale orders stages carefully so 4K & 60fps jobs stay fast without crashing your phone's memory.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )

            PipelineStepRow(
                step = "1",
                icon = Icons.Rounded.VideoFile,
                title = "Decode",
                desc = "Hardware MediaCodec streams frames one by one — never loads the full clip in RAM.",
                accent = AccentLavender
            )
            PipelineStepRow(
                step = "2",
                icon = Icons.Rounded.FilterNone,
                title = "Anime Dedupe",
                desc = "Detects repeated 12fps anime holds so RIFE doesn't waste time or warp still frames.",
                accent = AccentPink
            )
            PipelineStepRow(
                step = "3",
                icon = Icons.Rounded.SlowMotionVideo,
                title = "RIFE @ native res",
                desc = "Optical flow runs at the smaller original resolution first for 4× faster interpolation.",
                accent = AccentAmber
            )
            PipelineStepRow(
                step = "4",
                icon = Icons.Rounded.Hd,
                title = "Tiled AI Upscale",
                desc = "Overlapping Vulkan FP16 tiles eliminate seams and keep peak VRAM tiny.",
                accent = AccentMint
            )
            PipelineStepRow(
                step = "5",
                icon = Icons.Rounded.MovieCreation,
                title = "Encode & Mux",
                desc = "Hardware H.264/HEVC encoder writes directly to MP4 with thermal pacing.",
                accent = AccentLavender
            )

            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentLavender,
                    contentColor = OnDarkPill
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Got it", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PipelineStepRow(
    step: String,
    icon: ImageVector,
    title: String,
    desc: String,
    accent: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceDarkPill)
            .border(1.dp, SurfacePlumBorder.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = step,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = accent
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
            }
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelManagerBottomSheet(
    models: List<ModelSpec>,
    activeUpscaleModelId: String,
    activeRifeModelId: String,
    onSelectUpscaler: (String) -> Unit,
    onSelectRife: (String) -> Unit,
    onDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var category by remember { mutableStateOf(ModelCategory.UPSCALER) }
    val filtered = remember(models, category) { models.filter { it.category == category } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfacePlum,
        contentColor = TextPrimary,
        dragHandle = { SheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Models & Downloads",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            SegmentedPillSelector(
                options = ModelCategory.entries,
                selectedOption = category,
                labelProvider = { if (it == ModelCategory.UPSCALER) "Upscalers" else "RIFE Flow" },
                onSelect = { category = it }
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { "sheet_${it.id}" }) { model ->
                    val isSelected = if (model.category == ModelCategory.UPSCALER) {
                        model.id == activeUpscaleModelId
                    } else {
                        model.id == activeRifeModelId
                    }
                    ModelManagerRowCard(
                        model = model,
                        isSelected = isSelected,
                        onSelect = {
                            if (model.category == ModelCategory.UPSCALER) onSelectUpscaler(model.id)
                            else onSelectRife(model.id)
                        },
                        onDownload = { onDownload(model.id) },
                        onCancel = { onCancelDownload(model.id) },
                        onDelete = { onDelete(model.id) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpeedRampEditorSheet(
    initialCurve: List<CurvePoint>,
    onApply: (List<CurvePoint>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var points by remember(initialCurve) {
        mutableStateOf(
            if (initialCurve.size >= 2) initialCurve.sortedBy { it.timeFraction }
            else CurvePoint.DEFAULT_RAMP
        )
    }
    var draggingIndex by remember { mutableIntStateOf(-1) }
    val minSpeed = 0.15f
    val maxSpeed = 2.50f

    fun speedToFraction(speed: Float): Float =
        ((speed - minSpeed) / (maxSpeed - minSpeed)).coerceIn(0f, 1f)

    fun fractionToSpeed(frac: Float): Float =
        (minSpeed + frac.coerceIn(0f, 1f) * (maxSpeed - minSpeed)).coerceIn(minSpeed, maxSpeed)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfacePlum,
        contentColor = TextPrimary,
        dragHandle = { SheetDragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Speed-Ramp Curve",
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary
                    )
                    Text(
                        text = "Drag dots up/down (0.15× slow-mo to 2.5× fast)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                TextButton(
                    onClick = { points = CurvePoint.DEFAULT_RAMP }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        tint = AccentPink,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Reset", color = AccentPink)
                }
            }

            // Speed readout pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                points.forEachIndexed { idx, pt ->
                    val active = idx == draggingIndex
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (active) AccentLavender else SurfaceDarkPill)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = String.format("%.2f×", pt.speedMultiplier),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) OnDarkPill else TextPrimary
                        )
                    }
                }
            }

            // Interactive Bezier canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceDarkPill)
                    .border(1.dp, SurfacePlumBorder, RoundedCornerShape(20.dp))
                    .padding(18.dp)
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(184.dp)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val nearest = points.indices.minByOrNull { i ->
                                        abs(points[i].timeFraction * w - offset.x)
                                    } ?: -1
                                    draggingIndex = nearest
                                    if (nearest in points.indices) {
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val newFrac = 1f - (offset.y / h).coerceIn(0f, 1f)
                                        val newSpeed = fractionToSpeed(newFrac)
                                        points = points.toMutableList().also {
                                            it[nearest] = it[nearest].copy(speedMultiplier = newSpeed)
                                        }
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val idx = draggingIndex
                                    if (idx in points.indices) {
                                        val h = size.height.toFloat().coerceAtLeast(1f)
                                        val newFrac = 1f - (change.position.y / h).coerceIn(0f, 1f)
                                        val newSpeed = fractionToSpeed(newFrac)
                                        points = points.toMutableList().also {
                                            it[idx] = it[idx].copy(speedMultiplier = newSpeed)
                                        }
                                    }
                                },
                                onDragEnd = { draggingIndex = -1 },
                                onDragCancel = { draggingIndex = -1 }
                            )
                        }
                ) {
                    val w = size.width
                    val h = size.height

                    // Grid lines (2.0x, 1.5x, 1.0x, 0.5x, 0.25x)
                    val gridSpeeds = listOf(2.0f, 1.5f, 1.0f, 0.5f, 0.25f)
                    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                    gridSpeeds.forEach { spd ->
                        val gy = h * (1f - speedToFraction(spd))
                        drawLine(
                            color = if (spd == 1.0f) AccentAmber.copy(alpha = 0.55f) else SurfacePlumBorder.copy(alpha = 0.6f),
                            start = Offset(0f, gy),
                            end = Offset(w, gy),
                            strokeWidth = if (spd == 1.0f) 1.5.dp.toPx() else 1.dp.toPx(),
                            pathEffect = if (spd == 1.0f) null else dash
                        )
                    }

                    // Convert points to pixel offsets
                    val coords = points.map { pt ->
                        Offset(
                            x = pt.timeFraction.coerceIn(0f, 1f) * w,
                            y = (1f - speedToFraction(pt.speedMultiplier)) * h
                        )
                    }

                    if (coords.size >= 2) {
                        val curvePath = Path().apply {
                            moveTo(coords.first().x, coords.first().y)
                            for (i in 0 until coords.lastIndex) {
                                val p0 = coords[i]
                                val p1 = coords[i + 1]
                                val midX = (p0.x + p1.x) * 0.5f
                                cubicTo(midX, p0.y, midX, p1.y, p1.x, p1.y)
                            }
                        }

                        val fillPath = Path().apply {
                            addPath(curvePath)
                            lineTo(coords.last().x, h)
                            lineTo(coords.first().x, h)
                            close()
                        }

                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    AccentLavender.copy(alpha = 0.36f),
                                    AccentPink.copy(alpha = 0.04f)
                                )
                            )
                        )
                        drawPath(
                            path = curvePath,
                            brush = Brush.horizontalGradient(listOf(AccentLavender, AccentPink)),
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }

                    // Draggable handle dots
                    coords.forEachIndexed { idx, pt ->
                        val active = idx == draggingIndex
                        drawCircle(
                            color = if (active) AccentPink.copy(alpha = 0.35f) else AccentLavender.copy(alpha = 0.25f),
                            radius = (if (active) 16f else 11f).dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = if (active) AccentPink else AccentLavender,
                            radius = (if (active) 8f else 6.5f).dp.toPx(),
                            center = pt
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 2.5.dp.toPx(),
                            center = pt
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("0%", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Text("Yellow line = 1.0× real-time", style = MaterialTheme.typography.labelSmall, color = AccentAmber)
                Text("100%", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(50),
                    border = androidx.compose.foundation.BorderStroke(1.dp, SurfacePlumBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel", color = TextSecondary, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = { onApply(points) },
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentLavender,
                        contentColor = OnDarkPill
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Apply Curve", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun MissingModelDialog(
    model: ModelSpec,
    onDownloadNow: () -> Unit,
    onUseInstant: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfacePlumElevated,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        shape = RoundedCornerShape(24.dp),
        title = {
            Text(
                text = "Model not downloaded",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "${model.displayName} (${model.sizeLabel}) needs to be downloaded once before processing.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Text(
                    text = "You can download it right now or run immediately with the built-in Anime4K / FSR shader.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDownloadNow,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentLavender,
                    contentColor = OnDarkPill
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Download now", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onUseInstant) {
                Icon(
                    imageVector = Icons.Rounded.Bolt,
                    contentDescription = null,
                    tint = AccentAmber,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Use Instant", color = AccentAmber, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun SheetDragHandle() {
    Box(
        modifier = Modifier
            .padding(vertical = 12.dp)
            .size(width = 38.dp, height = 4.dp)
            .clip(RoundedCornerShape(50))
            .background(SurfacePlumBorder)
    )
}
