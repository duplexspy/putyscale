package com.putyscale.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class PutyScaleExtendedColors(
    val bgDeepPlum: Color = BgDeepPlum,
    val surfacePlum: Color = SurfacePlum,
    val surfacePlumElevated: Color = SurfacePlumElevated,
    val surfaceDarkPill: Color = SurfaceDarkPill,
    val surfaceBorder: Color = SurfacePlumBorder,
    val accentLavender: Color = AccentLavender,
    val accentLavenderSoft: Color = AccentLavenderSoft,
    val accentPink: Color = AccentPink,
    val accentPinkSoft: Color = AccentPinkSoft,
    val accentAmber: Color = AccentAmber,
    val accentAmberSoft: Color = AccentAmberSoft,
    val accentMint: Color = AccentMint,
    val accentMintSoft: Color = AccentMintSoft,
    val accentSky: Color = AccentSky,
    val accentSkySoft: Color = AccentSkySoft,
    val accentCoral: Color = AccentCoral,
    val accentCoralSoft: Color = AccentCoralSoft,
    val ctaCream: Color = CtaCream,
    val onDarkPill: Color = OnDarkPill,
    val textPrimary: Color = TextPrimary,
    val textSecondary: Color = TextSecondary,
    val textMuted: Color = TextMuted
)

val LocalPutyScaleColors = staticCompositionLocalOf { PutyScaleExtendedColors() }

object PutyScaleColors {
    val current: PutyScaleExtendedColors
        @Composable get() = LocalPutyScaleColors.current

    val BgDeepPlum = com.putyscale.app.ui.theme.BgDeepPlum
    val SurfacePlum = com.putyscale.app.ui.theme.SurfacePlum
    val SurfacePlumElevated = com.putyscale.app.ui.theme.SurfacePlumElevated
    val SurfaceDarkPill = com.putyscale.app.ui.theme.SurfaceDarkPill
    val SurfaceBorder = com.putyscale.app.ui.theme.SurfacePlumBorder
    val AccentLavender = com.putyscale.app.ui.theme.AccentLavender
    val AccentLavenderSoft = com.putyscale.app.ui.theme.AccentLavenderSoft
    val AccentPink = com.putyscale.app.ui.theme.AccentPink
    val AccentPinkSoft = com.putyscale.app.ui.theme.AccentPinkSoft
    val AccentAmber = com.putyscale.app.ui.theme.AccentAmber
    val AccentAmberSoft = com.putyscale.app.ui.theme.AccentAmberSoft
    val AccentMint = com.putyscale.app.ui.theme.AccentMint
    val AccentMintSoft = com.putyscale.app.ui.theme.AccentMintSoft
    val AccentSky = com.putyscale.app.ui.theme.AccentSky
    val AccentSkySoft = com.putyscale.app.ui.theme.AccentSkySoft
    val AccentCoral = com.putyscale.app.ui.theme.AccentCoral
    val AccentCoralSoft = com.putyscale.app.ui.theme.AccentCoralSoft
    val CtaCream = com.putyscale.app.ui.theme.CtaCream
    val OnDarkPill = com.putyscale.app.ui.theme.OnDarkPill
    val TextPrimary = com.putyscale.app.ui.theme.TextPrimary
    val TextSecondary = com.putyscale.app.ui.theme.TextSecondary
    val TextMuted = com.putyscale.app.ui.theme.TextMuted
}

private val PutyScaleDarkColorScheme = darkColorScheme(
    primary = AccentLavender,
    onPrimary = OnDarkPill,
    primaryContainer = AccentLavenderSoft,
    onPrimaryContainer = TextPrimary,
    secondary = AccentPink,
    onSecondary = OnDarkPill,
    secondaryContainer = AccentPinkSoft,
    onSecondaryContainer = TextPrimary,
    tertiary = AccentAmber,
    onTertiary = OnDarkPill,
    tertiaryContainer = AccentAmberSoft,
    onTertiaryContainer = AccentAmber,
    background = BgDeepPlum,
    onBackground = TextPrimary,
    surface = SurfacePlum,
    onSurface = TextPrimary,
    surfaceVariant = SurfacePlumElevated,
    onSurfaceVariant = TextSecondary,
    outline = SurfacePlumBorder,
    outlineVariant = SurfaceDarkPill,
    error = AccentCoral,
    onError = OnDarkPill,
    errorContainer = AccentCoralSoft,
    onErrorContainer = AccentCoral
)

val PutyScaleShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun PutyScaleTheme(
    content: @Composable () -> Unit
) {
    val extendedColors = PutyScaleExtendedColors()
    CompositionLocalProvider(LocalPutyScaleColors provides extendedColors) {
        MaterialTheme(
            colorScheme = PutyScaleDarkColorScheme,
            typography = PutyScaleTypography,
            shapes = PutyScaleShapes,
            content = content
        )
    }
}
