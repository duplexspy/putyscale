package com.putyscale.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.putyscale.app.domain.model.AppTab
import com.putyscale.app.domain.model.ModelInstallStatus
import com.putyscale.app.domain.model.ModelTier
import com.putyscale.app.domain.model.ThermalLevel
import com.putyscale.app.ui.theme.AccentAmber
import com.putyscale.app.ui.theme.AccentAmberSoft
import com.putyscale.app.ui.theme.AccentCoral
import com.putyscale.app.ui.theme.AccentCoralSoft
import com.putyscale.app.ui.theme.AccentLavender
import com.putyscale.app.ui.theme.AccentLavenderSoft
import com.putyscale.app.ui.theme.AccentMint
import com.putyscale.app.ui.theme.AccentMintSoft
import com.putyscale.app.ui.theme.AccentPink
import com.putyscale.app.ui.theme.AccentPinkSoft
import com.putyscale.app.ui.theme.AccentSky
import com.putyscale.app.ui.theme.AccentSkySoft
import com.putyscale.app.ui.theme.OnDarkPill
import com.putyscale.app.ui.theme.SurfaceDarkPill
import com.putyscale.app.ui.theme.SurfacePlum
import com.putyscale.app.ui.theme.SurfacePlumBorder
import com.putyscale.app.ui.theme.SurfacePlumElevated
import com.putyscale.app.ui.theme.TextPrimary
import com.putyscale.app.ui.theme.TextSecondary

/**
 * Reusable cozy dark-plum section card (20.dp rounded corners).
 */
@Composable
fun PutySectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = SurfacePlum,
    borderColor: Color = SurfacePlumBorder.copy(alpha = 0.55f),
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(containerColor)
            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
            .padding(16.dp),
        content = content
    )
}

/**
 * Full-pill segmented selector with SurfaceDarkPill track and highlighted active thumb.
 */
@Composable
fun <T> SegmentedPillSelector(
    options: List<T>,
    selectedOption: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    useSoftThumb: Boolean = false,
    badgeProvider: ((T) -> String?)? = null
) {
    val rows = if (options.size > 5) options.chunked(4) else listOf(options)
    val containerShape = if (rows.size > 1) RoundedCornerShape(20.dp) else RoundedCornerShape(50)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(containerShape)
            .background(SurfaceDarkPill)
            .border(1.dp, SurfacePlumBorder.copy(alpha = 0.45f), containerShape)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        rows.forEach { rowOptions ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                rowOptions.forEach { option ->
                    val selected = option == selectedOption
                    val bgColor by animateColorAsState(
                        targetValue = when {
                            selected && useSoftThumb -> AccentLavenderSoft
                            selected -> AccentLavender
                            else -> Color.Transparent
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "pill_bg"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = when {
                            selected && useSoftThumb -> TextPrimary
                            selected -> OnDarkPill
                            else -> TextSecondary
                        },
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "pill_fg"
                    )
                    val borderCol = if (selected && useSoftThumb) AccentLavender else Color.Transparent

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(50))
                            .background(bgColor)
                            .border(1.dp, borderCol, RoundedCornerShape(50))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelect(option) },
                        contentAlignment = Alignment.Center
                    ) {
                        val badge = badgeProvider?.invoke(option)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 6.dp)
                        ) {
                            Text(
                                text = labelProvider(option),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                    color = contentColor
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!badge.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(
                                            if (selected) OnDarkPill.copy(alpha = 0.2f) else SurfacePlumElevated
                                        )
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = badge,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected && !useSoftThumb) OnDarkPill else AccentPink
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Color-coded compact badge for AI model tiers.
 */
@Composable
fun TierBadge(
    tier: ModelTier,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (tier) {
        ModelTier.INSTANT -> AccentMintSoft to AccentMint
        ModelTier.FAST -> AccentSkySoft to AccentSky
        ModelTier.BALANCED -> AccentLavenderSoft to AccentLavender
        ModelTier.HIGH_QUALITY -> AccentAmberSoft to AccentAmber
        ModelTier.ULTRA_SMOOTH -> AccentPinkSoft to AccentPink
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(0.75.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = tier.label.uppercase(),
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.5.sp,
            color = fg,
            maxLines = 1
        )
    }
}

/**
 * Compact status pill for model download/install state.
 */
@Composable
fun ModelStatusPill(
    status: ModelInstallStatus,
    modifier: Modifier = Modifier
) {
    val (label, bg, fg) = when (status) {
        ModelInstallStatus.BUILT_IN -> Triple("BUILT-IN", AccentMintSoft, AccentMint)
        ModelInstallStatus.INSTALLED -> Triple("READY", AccentMintSoft, AccentMint)
        ModelInstallStatus.DOWNLOADING -> Triple("DOWNLOADING", AccentLavenderSoft, AccentLavender)
        ModelInstallStatus.VERIFYING -> Triple("VERIFYING", AccentSkySoft, AccentSky)
        ModelInstallStatus.NOT_DOWNLOADED -> Triple("NOT INSTALLED", SurfacePlumElevated, TextSecondary)
        ModelInstallStatus.ERROR -> Triple("ERROR", AccentCoralSoft, AccentCoral)
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
            color = fg,
            maxLines = 1
        )
    }
}

/**
 * Color-coded thermal guard status badge.
 */
@Composable
fun ThermalBadge(
    level: ThermalLevel,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (level) {
        ThermalLevel.NORMAL -> AccentMintSoft to AccentMint
        ThermalLevel.MODERATE -> AccentAmberSoft to AccentAmber
        ThermalLevel.SEVERE -> AccentCoralSoft to AccentCoral
        ThermalLevel.CRITICAL -> AccentCoralSoft to AccentCoral
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(0.75.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(fg)
        )
        Text(
            text = level.label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = fg,
            maxLines = 1
        )
    }
}

/**
 * Floating rounded dark-plum bottom navigation dock anchored above navigationBarsPadding().
 */
@Composable
fun FloatingBottomNav(
    activeTab: AppTab,
    activeJobCount: Int,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF1D1429).copy(alpha = 0.96f),
            tonalElevation = 8.dp,
            modifier = Modifier
                .shadow(
                    elevation = 16.dp,
                    shape = RoundedCornerShape(28.dp),
                    ambientColor = Color.Black.copy(alpha = 0.6f),
                    spotColor = AccentLavender.copy(alpha = 0.18f)
                )
                .border(
                    width = 1.dp,
                    color = SurfacePlumBorder.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(28.dp)
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavTabItem(
                    tab = AppTab.STUDIO,
                    icon = Icons.Rounded.AutoAwesome,
                    selected = activeTab == AppTab.STUDIO,
                    badgeCount = 0,
                    onClick = { onSelectTab(AppTab.STUDIO) },
                    modifier = Modifier.weight(1f)
                )
                NavTabItem(
                    tab = AppTab.CLIPS,
                    icon = Icons.Rounded.MovieFilter,
                    selected = activeTab == AppTab.CLIPS,
                    badgeCount = activeJobCount,
                    onClick = { onSelectTab(AppTab.CLIPS) },
                    modifier = Modifier.weight(1f)
                )
                NavTabItem(
                    tab = AppTab.SETTINGS,
                    icon = Icons.Rounded.Tune,
                    selected = activeTab == AppTab.SETTINGS,
                    badgeCount = 0,
                    onClick = { onSelectTab(AppTab.SETTINGS) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun NavTabItem(
    tab: AppTab,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) AccentLavender else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "nav_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) OnDarkPill else TextSecondary,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "nav_fg"
    )

    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Icon(
                imageVector = icon,
                contentDescription = tab.label,
                tint = fg,
                modifier = Modifier.size(19.dp)
            )
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(if (selected) OnDarkPill else AccentPink)
                )
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                color = fg
            ),
            maxLines = 1
        )
    }
}

fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format("%d:%02d", minutes, seconds)
}

fun formatEtaSeconds(etaSeconds: Long): String {
    val safe = etaSeconds.coerceAtLeast(0L)
    val minutes = safe / 60L
    val seconds = safe % 60L
    return String.format("%02d:%02d", minutes, seconds)
}

fun formatFileSize(bytes: Long): String {
    return when {
        bytes >= 1_000_000_000L -> String.format("%.2f GB", bytes / 1_000_000_000.0)
        bytes >= 1_000_000L -> String.format("%.1f MB", bytes / 1_000_000.0)
        bytes >= 1_000L -> String.format("%.0f KB", bytes / 1_000.0)
        else -> "$bytes B"
    }
}
