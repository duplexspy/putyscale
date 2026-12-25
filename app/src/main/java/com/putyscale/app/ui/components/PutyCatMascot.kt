package com.putyscale.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.putyscale.app.ui.theme.AccentAmber
import com.putyscale.app.ui.theme.AccentLavender
import com.putyscale.app.ui.theme.AccentLavenderSoft
import com.putyscale.app.ui.theme.AccentPink
import com.putyscale.app.ui.theme.CatCheekPink
import com.putyscale.app.ui.theme.CatCream
import com.putyscale.app.ui.theme.CatCreamShadow
import com.putyscale.app.ui.theme.CatEarPink
import com.putyscale.app.ui.theme.CatLine
import com.putyscale.app.ui.theme.CatScarfPink
import com.putyscale.app.ui.theme.CatScarfShade
import com.putyscale.app.ui.theme.CityFar
import com.putyscale.app.ui.theme.CityMid
import com.putyscale.app.ui.theme.CityNear
import com.putyscale.app.ui.theme.SkyGlow
import com.putyscale.app.ui.theme.SkyHorizon
import com.putyscale.app.ui.theme.SkyMid
import com.putyscale.app.ui.theme.SkyTop
import com.putyscale.app.ui.theme.TextPrimary
import com.putyscale.app.ui.theme.TextSecondary
import com.putyscale.app.ui.theme.WindowPink
import com.putyscale.app.ui.theme.WindowWarm
import kotlin.math.PI
import kotlin.math.sin

/**
 * Small rounded badge featuring the cute chubby puty cat head and pink scarf collar.
 */
@Composable
fun PutyCatLogoEmblem(
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(34.dp)) {
        val w = size.width
        val h = size.height
        val center = Offset(w * 0.5f, h * 0.5f)

        // Soft twilight badge disc
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF43306E), Color(0xFF281A44)),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            ),
            radius = w * 0.49f,
            center = center
        )
        drawCircle(
            color = AccentLavender.copy(alpha = 0.55f),
            radius = w * 0.47f,
            center = center,
            style = Stroke(width = w * 0.045f)
        )

        // Mini puty cat head
        drawPutyCatHead(
            center = Offset(w * 0.5f, h * 0.54f),
            headRadiusX = w * 0.31f,
            headRadiusY = h * 0.25f,
            sleeping = false
        )

        // Cozy pink scarf band at bottom edge of head
        drawRoundRect(
            color = CatScarfPink,
            topLeft = Offset(w * 0.23f, h * 0.70f),
            size = Size(w * 0.54f, h * 0.14f),
            cornerRadius = CornerRadius(h * 0.07f, h * 0.07f)
        )
        drawRoundRect(
            color = CatScarfShade,
            topLeft = Offset(w * 0.56f, h * 0.74f),
            size = Size(w * 0.11f, h * 0.15f),
            cornerRadius = CornerRadius(h * 0.05f, h * 0.05f)
        )

        // Tiny corner sparkle
        drawSparkle(
            center = Offset(w * 0.80f, h * 0.23f),
            radius = w * 0.09f,
            color = AccentAmber
        )
    }
}

/**
 * PutyScale brand wordmark with emblem, "Puty" in white, and "Scale" in coral pink.
 */
@Composable
fun PutyScaleWordmark(
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        PutyCatLogoEmblem(modifier = Modifier.size(34.dp))
        Text(
            text = buildAnnotatedString {
                withStyle(
                    SpanStyle(
                        color = TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 21.sp,
                        letterSpacing = (-0.4).sp
                    )
                ) {
                    append("Puty")
                }
                withStyle(
                    SpanStyle(
                        color = AccentPink,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 21.sp,
                        letterSpacing = (-0.4).sp
                    )
                ) {
                    append("Scale")
                }
            }
        )
    }
}

/**
 * Cozy purple twilight/night-city anime skyline with twinkling stars, utility poles + wires,
 * glowing moon, layered city silhouettes, and the chubby puty cat sitting happily on the right.
 */
@Composable
fun TwilightHeroIllustration(
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "twilight_hero")
    val twinkle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "twinkle"
    )
    val floatOffset by infiniteTransition.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cat_bob"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // Sky gradient
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to SkyTop,
                    0.45f to SkyMid,
                    0.78f to SkyGlow,
                    1.0f to SkyHorizon
                )
            )
        )

        // Soft glowing cloud wisps near horizon
        drawOval(
            color = AccentPink.copy(alpha = 0.22f),
            topLeft = Offset(w * 0.08f, h * 0.48f),
            size = Size(w * 0.46f, h * 0.14f)
        )
        drawOval(
            color = AccentLavender.copy(alpha = 0.18f),
            topLeft = Offset(w * 0.42f, h * 0.40f),
            size = Size(w * 0.50f, h * 0.16f)
        )

        // Glowing moon with layered halos
        val moonCenter = Offset(w * 0.24f, h * 0.27f)
        val moonR = h * 0.13f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFDE68A).copy(alpha = 0.36f), Color.Transparent),
                center = moonCenter,
                radius = moonR * 3.1f
            ),
            radius = moonR * 3.1f,
            center = moonCenter
        )
        drawCircle(
            color = Color(0xFFFFF7DC),
            radius = moonR,
            center = moonCenter
        )
        drawCircle(
            color = Color(0xFFFDE68A).copy(alpha = 0.45f),
            radius = moonR * 0.85f,
            center = Offset(moonCenter.x - moonR * 0.1f, moonCenter.y + moonR * 0.05f)
        )

        // Twinkling stars
        val stars = listOf(
            Triple(0.08f, 0.14f, 0f),
            Triple(0.15f, 0.38f, 1.3f),
            Triple(0.36f, 0.12f, 2.1f),
            Triple(0.47f, 0.22f, 0.8f),
            Triple(0.56f, 0.10f, 3.0f),
            Triple(0.67f, 0.26f, 1.9f),
            Triple(0.79f, 0.13f, 2.7f),
            Triple(0.90f, 0.20f, 0.4f),
            Triple(0.41f, 0.34f, 2.5f),
            Triple(0.84f, 0.34f, 1.1f),
            Triple(0.12f, 0.27f, 3.8f),
            Triple(0.61f, 0.18f, 4.2f)
        )
        stars.forEachIndexed { idx, (fx, fy, phase) ->
            val pulse = 0.45f + 0.55f * ((sin(twinkle + phase) + 1f) * 0.5f)
            val center = Offset(w * fx, h * fy)
            if (idx % 3 == 0) {
                drawSparkle(
                    center = center,
                    radius = (4.5f + pulse * 3.5f).dp.toPx() * 0.55f,
                    color = if (idx % 2 == 0) AccentAmber.copy(alpha = 0.55f + 0.45f * pulse) else AccentPink.copy(alpha = 0.5f + 0.5f * pulse)
                )
            } else {
                drawCircle(
                    color = Color.White.copy(alpha = 0.35f + 0.65f * pulse),
                    radius = (1.1f + pulse * 1.1f).dp.toPx(),
                    center = center
                )
            }
        }

        // Far city silhouette
        drawCityLayer(
            baseY = h * 0.78f,
            heights = listOf(0.16f, 0.24f, 0.18f, 0.30f, 0.22f, 0.27f, 0.15f, 0.28f, 0.20f, 0.25f, 0.17f, 0.23f),
            color = CityFar,
            windowColor = WindowPink.copy(alpha = 0.42f),
            seed = 3
        )

        // Mid city silhouette
        drawCityLayer(
            baseY = h * 0.87f,
            heights = listOf(0.22f, 0.14f, 0.28f, 0.19f, 0.33f, 0.16f, 0.24f, 0.18f, 0.26f, 0.21f),
            color = CityMid,
            windowColor = WindowWarm.copy(alpha = 0.62f),
            seed = 7
        )

        // Utility poles + sagging power lines (anime twilight vibe)
        drawUtilityPolesAndWires(w = w, h = h)

        // Near rooftop ledge / parapet
        val ledgeTop = h * 0.80f
        drawRect(
            color = CityNear,
            topLeft = Offset(0f, ledgeTop),
            size = Size(w, h - ledgeTop)
        )
        // Subtle lavender rim highlight along rooftop edge
        drawLine(
            color = AccentLavender.copy(alpha = 0.42f),
            start = Offset(0f, ledgeTop),
            end = Offset(w, ledgeTop),
            strokeWidth = 1.6.dp.toPx()
        )
        // Foreground railing on left half
        val railY = ledgeTop - h * 0.08f
        drawLine(
            color = Color(0xFF1F1233),
            start = Offset(0f, railY),
            end = Offset(w * 0.60f, railY),
            strokeWidth = 2.dp.toPx()
        )
        for (i in 0..8) {
            val rx = w * 0.03f + i * (w * 0.068f)
            drawLine(
                color = Color(0xFF1F1233),
                start = Offset(rx, railY),
                end = Offset(rx, ledgeTop),
                strokeWidth = 1.6.dp.toPx()
            )
        }

        // Cute chubby Puty Cat sitting happily on the right side of the rooftop ledge
        val catCenterX = w * 0.77f
        val catBottomY = ledgeTop + h * 0.11f
        val catScale = (h * 0.47f).coerceAtMost(w * 0.24f)

        // Soft ambient glow behind mascot
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(AccentPink.copy(alpha = 0.28f), AccentLavender.copy(alpha = 0.12f), Color.Transparent),
                center = Offset(catCenterX, catBottomY - catScale * 0.56f),
                radius = catScale * 1.15f
            ),
            radius = catScale * 1.15f,
            center = Offset(catCenterX, catBottomY - catScale * 0.56f)
        )

        drawSittingPutyCat(
            centerX = catCenterX,
            bottomY = catBottomY,
            scale = catScale,
            sleeping = false,
            bobOffset = floatOffset.dp.toPx()
        )

        // Sparkles floating around the cat
        val sparkleAlpha = 0.65f + 0.35f * ((sin(twinkle * 1.2f) + 1f) * 0.5f)
        drawSparkle(
            center = Offset(catCenterX - catScale * 0.72f, catBottomY - catScale * 0.98f + floatOffset.dp.toPx()),
            radius = catScale * 0.10f,
            color = AccentAmber.copy(alpha = sparkleAlpha)
        )
        drawSparkle(
            center = Offset(catCenterX + catScale * 0.74f, catBottomY - catScale * 1.06f - floatOffset.dp.toPx() * 0.6f),
            radius = catScale * 0.08f,
            color = AccentPink.copy(alpha = 0.9f)
        )
        drawSparkle(
            center = Offset(catCenterX + catScale * 0.88f, catBottomY - catScale * 0.68f),
            radius = catScale * 0.055f,
            color = AccentAmber.copy(alpha = 0.8f)
        )

        // Bottom vignette fade so hero card text stays ultra legible
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.50f to Color.Transparent,
                    1.0f to Color(0xFF190F27).copy(alpha = 0.88f)
                )
            )
        )
    }
}

/**
 * Sleeping or curious puty cat illustration for empty gallery / downloading states.
 */
@Composable
fun PutyCatEmptyState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    sleeping: Boolean = true,
    action: (@Composable () -> Unit)? = null
) {
    val infiniteTransition = rememberInfiniteTransition(label = "empty_cat")
    val drift by infiniteTransition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "drift"
    )
    val twinkle by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "empty_twinkle"
    )

    Column(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(modifier = Modifier.size(164.dp)) {
            val w = size.width
            val h = size.height

            // Soft cozy twilight cushion halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(AccentLavenderSoft.copy(alpha = 0.9f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.56f),
                    radius = w * 0.48f
                ),
                radius = w * 0.48f,
                center = Offset(w * 0.5f, h * 0.56f)
            )

            // Cushion ellipse
            drawOval(
                color = Color(0xFF2E2240),
                topLeft = Offset(w * 0.16f, h * 0.72f),
                size = Size(w * 0.68f, h * 0.16f)
            )
            drawOval(
                color = AccentLavender.copy(alpha = 0.35f),
                topLeft = Offset(w * 0.16f, h * 0.72f),
                size = Size(w * 0.68f, h * 0.16f),
                style = Stroke(width = 1.5.dp.toPx())
            )

            drawSittingPutyCat(
                centerX = w * 0.5f,
                bottomY = h * 0.80f,
                scale = w * 0.46f,
                sleeping = sleeping,
                bobOffset = drift.dp.toPx() * 0.5f
            )

            // Floating sparkles around sleeping cat
            drawSparkle(
                center = Offset(w * 0.20f, h * 0.30f + drift.dp.toPx()),
                radius = 7.dp.toPx(),
                color = AccentAmber.copy(alpha = twinkle)
            )
            drawSparkle(
                center = Offset(w * 0.81f, h * 0.26f - drift.dp.toPx()),
                radius = 6.dp.toPx(),
                color = AccentPink.copy(alpha = 0.4f + twinkle * 0.6f)
            )
            drawSparkle(
                center = Offset(w * 0.76f, h * 0.46f + drift.dp.toPx() * 0.6f),
                radius = 4.dp.toPx(),
                color = AccentLavender.copy(alpha = twinkle)
            )
            if (sleeping) {
                // Soft "Z" sleep glyph drawn with crisp strokes
                val zx = w * 0.72f
                val zy = h * 0.29f + drift.dp.toPx() * 0.7f
                val zs = 9.dp.toPx()
                val zPath = Path().apply {
                    moveTo(zx, zy)
                    lineTo(zx + zs, zy)
                    lineTo(zx, zy + zs)
                    lineTo(zx + zs, zy + zs)
                }
                drawPath(
                    path = zPath,
                    color = TextSecondary.copy(alpha = twinkle * 0.9f),
                    style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center
        )
        if (action != null) {
            Spacer(modifier = Modifier.height(16.dp))
            action()
        }
    }
}

private fun DrawScope.drawCityLayer(
    baseY: Float,
    heights: List<Float>,
    color: Color,
    windowColor: Color,
    seed: Int
) {
    val w = size.width
    val h = size.height
    val count = heights.size
    val bw = w / count.toFloat()

    for (i in 0 until count) {
        val bh = h * heights[i]
        val left = i * bw - 1f
        val top = baseY - bh
        val width = bw + 2f
        drawRect(
            color = color,
            topLeft = Offset(left, top),
            size = Size(width, h - top)
        )
        // Lit windows
        val cols = 3
        val winW = (bw * 0.16f).coerceAtLeast(3f)
        val winH = (winW * 1.35f)
        val gapX = (bw - cols * winW) / (cols + 1)
        val rows = ((bh - 12f) / (winH + 7f)).toInt().coerceAtMost(7)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val hash = (i * 31 + r * 17 + c * 13 + seed * 7) % 11
                if (hash < 4) {
                    drawRoundRect(
                        color = windowColor.copy(alpha = if (hash == 0) 0.85f else 0.45f),
                        topLeft = Offset(left + gapX + c * (winW + gapX), top + 8f + r * (winH + 7f)),
                        size = Size(winW, winH),
                        cornerRadius = CornerRadius(1.2f, 1.2f)
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawUtilityPolesAndWires(w: Float, h: Float) {
    val poleColor = Color(0xFF150B24)
    val wireColor = Color(0xFF1B0F2E).copy(alpha = 0.85f)
    val poles = listOf(w * 0.11f, w * 0.54f)

    poles.forEachIndexed { index, px ->
        val topY = if (index == 0) h * 0.30f else h * 0.35f
        val bottomY = h * 0.84f
        val strokeW = (if (index == 0) 3.4f else 2.6f).dp.toPx()
        // Main pole
        drawLine(poleColor, Offset(px, topY), Offset(px, bottomY), strokeWidth = strokeW)
        // Crossarms
        val armW = (if (index == 0) 20f else 15f).dp.toPx()
        drawLine(
            poleColor,
            Offset(px - armW, topY + h * 0.045f),
            Offset(px + armW, topY + h * 0.045f),
            strokeWidth = 2.2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            poleColor,
            Offset(px - armW * 0.78f, topY + h * 0.11f),
            Offset(px + armW * 0.78f, topY + h * 0.11f),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )
    }

    // Sagging cables across sky
    val cableStarts = listOf(
        Triple(Offset(0f, h * 0.31f), Offset(poles[0], h * 0.345f), h * 0.03f),
        Triple(Offset(poles[0], h * 0.345f), Offset(poles[1], h * 0.395f), h * 0.075f),
        Triple(Offset(poles[0], h * 0.41f), Offset(poles[1], h * 0.46f), h * 0.06f),
        Triple(Offset(poles[1], h * 0.395f), Offset(w, h * 0.34f), h * 0.055f),
        Triple(Offset(poles[1], h * 0.46f), Offset(w, h * 0.43f), h * 0.045f)
    )
    cableStarts.forEach { (start, end, sag) ->
        val path = Path().apply {
            moveTo(start.x, start.y)
            quadraticTo(
                (start.x + end.x) * 0.5f,
                maxOf(start.y, end.y) + sag,
                end.x,
                end.y
            )
        }
        drawPath(path, color = wireColor, style = Stroke(width = 1.1.dp.toPx()))
    }
}

private fun DrawScope.drawSittingPutyCat(
    centerX: Float,
    bottomY: Float,
    scale: Float,
    sleeping: Boolean,
    bobOffset: Float
) {
    val lineW = (scale * 0.035f).coerceAtLeast(1.8f)

    // Curled tail peeking from the left
    val tailPath = Path().apply {
        moveTo(centerX - scale * 0.34f, bottomY - scale * 0.15f)
        cubicTo(
            centerX - scale * 0.72f, bottomY - scale * 0.14f,
            centerX - scale * 0.74f, bottomY - scale * 0.45f,
            centerX - scale * 0.54f, bottomY - scale * 0.42f
        )
    }
    drawPath(
        path = tailPath,
        color = CatCream,
        style = Stroke(width = scale * 0.17f, cap = StrokeCap.Round)
    )
    drawPath(
        path = tailPath,
        color = CatLine.copy(alpha = 0.25f),
        style = Stroke(width = lineW * 0.7f, cap = StrokeCap.Round)
    )

    // Soft ground shadow
    drawOval(
        color = Color.Black.copy(alpha = 0.24f),
        topLeft = Offset(centerX - scale * 0.48f, bottomY - scale * 0.08f),
        size = Size(scale * 0.96f, scale * 0.16f)
    )

    // Squishy round cream body
    val bodyRect = Rect(
        left = centerX - scale * 0.44f,
        top = bottomY - scale * 0.64f,
        right = centerX + scale * 0.44f,
        bottom = bottomY + scale * 0.04f
    )
    drawOval(
        color = CatCream,
        topLeft = bodyRect.topLeft,
        size = bodyRect.size
    )
    // Gentle belly shade
    drawOval(
        color = CatCreamShadow.copy(alpha = 0.42f),
        topLeft = Offset(centerX - scale * 0.30f, bottomY - scale * 0.22f),
        size = Size(scale * 0.60f, scale * 0.24f)
    )

    // Tiny paws
    drawOval(
        color = CatCream,
        topLeft = Offset(centerX - scale * 0.27f, bottomY - scale * 0.11f),
        size = Size(scale * 0.20f, scale * 0.13f)
    )
    drawOval(
        color = CatCream,
        topLeft = Offset(centerX + scale * 0.07f, bottomY - scale * 0.11f),
        size = Size(scale * 0.20f, scale * 0.13f)
    )
    drawOval(
        color = CatLine.copy(alpha = 0.18f),
        topLeft = Offset(centerX - scale * 0.27f, bottomY - scale * 0.11f),
        size = Size(scale * 0.20f, scale * 0.13f),
        style = Stroke(width = lineW * 0.6f)
    )
    drawOval(
        color = CatLine.copy(alpha = 0.18f),
        topLeft = Offset(centerX + scale * 0.07f, bottomY - scale * 0.11f),
        size = Size(scale * 0.20f, scale * 0.13f),
        style = Stroke(width = lineW * 0.6f)
    )

    // Head (subtly bobbing)
    val headCenter = Offset(centerX, bottomY - scale * 0.72f + bobOffset)
    drawPutyCatHead(
        center = headCenter,
        headRadiusX = scale * 0.46f,
        headRadiusY = scale * 0.37f,
        sleeping = sleeping
    )

    // Cozy pink scarf wrapped around neck
    val scarfY = headCenter.y + scale * 0.24f
    // Hanging scarf tail on right
    drawRoundRect(
        color = CatScarfShade,
        topLeft = Offset(centerX + scale * 0.14f, scarfY + scale * 0.06f),
        size = Size(scale * 0.16f, scale * 0.28f),
        cornerRadius = CornerRadius(scale * 0.07f, scale * 0.07f)
    )
    // Main scarf wrap
    drawRoundRect(
        color = CatScarfPink,
        topLeft = Offset(centerX - scale * 0.39f, scarfY),
        size = Size(scale * 0.78f, scale * 0.18f),
        cornerRadius = CornerRadius(scale * 0.09f, scale * 0.09f)
    )
    // Scarf knit highlight
    drawLine(
        color = Color.White.copy(alpha = 0.35f),
        start = Offset(centerX - scale * 0.27f, scarfY + scale * 0.055f),
        end = Offset(centerX + scale * 0.12f, scarfY + scale * 0.055f),
        strokeWidth = lineW * 0.9f,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawPutyCatHead(
    center: Offset,
    headRadiusX: Float,
    headRadiusY: Float,
    sleeping: Boolean
) {
    val lineW = (headRadiusX * 0.075f).coerceAtLeast(1.4f)

    // Left outer ear
    val leftEar = Path().apply {
        moveTo(center.x - headRadiusX * 0.80f, center.y - headRadiusY * 0.18f)
        quadraticTo(
            center.x - headRadiusX * 0.78f,
            center.y - headRadiusY * 1.24f,
            center.x - headRadiusX * 0.24f,
            center.y - headRadiusY * 0.74f
        )
        close()
    }
    drawPath(leftEar, color = CatCream)

    // Right outer ear
    val rightEar = Path().apply {
        moveTo(center.x + headRadiusX * 0.80f, center.y - headRadiusY * 0.18f)
        quadraticTo(
            center.x + headRadiusX * 0.78f,
            center.y - headRadiusY * 1.24f,
            center.x + headRadiusX * 0.24f,
            center.y - headRadiusY * 0.74f
        )
        close()
    }
    drawPath(rightEar, color = CatCream)

    // Inner pink ears
    val leftInnerEar = Path().apply {
        moveTo(center.x - headRadiusX * 0.66f, center.y - headRadiusY * 0.34f)
        quadraticTo(
            center.x - headRadiusX * 0.63f,
            center.y - headRadiusY * 0.98f,
            center.x - headRadiusX * 0.34f,
            center.y - headRadiusY * 0.67f
        )
        close()
    }
    drawPath(leftInnerEar, color = CatEarPink)

    val rightInnerEar = Path().apply {
        moveTo(center.x + headRadiusX * 0.66f, center.y - headRadiusY * 0.34f)
        quadraticTo(
            center.x + headRadiusX * 0.63f,
            center.y - headRadiusY * 0.98f,
            center.x + headRadiusX * 0.34f,
            center.y - headRadiusY * 0.67f
        )
        close()
    }
    drawPath(rightInnerEar, color = CatEarPink)

    // Squishy round head oval
    drawOval(
        color = CatCream,
        topLeft = Offset(center.x - headRadiusX, center.y - headRadiusY),
        size = Size(headRadiusX * 2f, headRadiusY * 2f)
    )

    // Rosy cheeks
    drawOval(
        color = CatCheekPink.copy(alpha = 0.85f),
        topLeft = Offset(center.x - headRadiusX * 0.72f, center.y + headRadiusY * 0.08f),
        size = Size(headRadiusX * 0.34f, headRadiusY * 0.22f)
    )
    drawOval(
        color = CatCheekPink.copy(alpha = 0.85f),
        topLeft = Offset(center.x + headRadiusX * 0.38f, center.y + headRadiusY * 0.08f),
        size = Size(headRadiusX * 0.34f, headRadiusY * 0.22f)
    )

    // Eyes
    if (sleeping) {
        val eyeStroke = Stroke(width = lineW * 1.1f, cap = StrokeCap.Round)
        val leftEye = Path().apply {
            moveTo(center.x - headRadiusX * 0.46f, center.y - headRadiusY * 0.05f)
            quadraticTo(
                center.x - headRadiusX * 0.33f,
                center.y + headRadiusY * 0.10f,
                center.x - headRadiusX * 0.20f,
                center.y - headRadiusY * 0.05f
            )
        }
        val rightEye = Path().apply {
            moveTo(center.x + headRadiusX * 0.20f, center.y - headRadiusY * 0.05f)
            quadraticTo(
                center.x + headRadiusX * 0.33f,
                center.y + headRadiusY * 0.10f,
                center.x + headRadiusX * 0.46f,
                center.y - headRadiusY * 0.05f
            )
        }
        drawPath(leftEye, CatLine, style = eyeStroke)
        drawPath(rightEye, CatLine, style = eyeStroke)
    } else {
        val eyeR = headRadiusX * 0.115f
        val leftEyeCenter = Offset(center.x - headRadiusX * 0.34f, center.y - headRadiusY * 0.06f)
        val rightEyeCenter = Offset(center.x + headRadiusX * 0.34f, center.y - headRadiusY * 0.06f)
        drawCircle(color = CatLine, radius = eyeR, center = leftEyeCenter)
        drawCircle(color = CatLine, radius = eyeR, center = rightEyeCenter)
        // Bright anime eye specular dot
        drawCircle(
            color = Color.White,
            radius = eyeR * 0.38f,
            center = Offset(leftEyeCenter.x - eyeR * 0.28f, leftEyeCenter.y - eyeR * 0.28f)
        )
        drawCircle(
            color = Color.White,
            radius = eyeR * 0.38f,
            center = Offset(rightEyeCenter.x - eyeR * 0.28f, rightEyeCenter.y - eyeR * 0.28f)
        )
    }

    // Kawaii :3 mouth
    val mouthY = center.y + headRadiusY * 0.16f
    val mouthW = headRadiusX * 0.13f
    val mouthPath = Path().apply {
        moveTo(center.x - mouthW, mouthY)
        quadraticTo(center.x - mouthW * 0.45f, mouthY + headRadiusY * 0.17f, center.x, mouthY + headRadiusY * 0.02f)
        quadraticTo(center.x + mouthW * 0.45f, mouthY + headRadiusY * 0.17f, center.x + mouthW, mouthY)
    }
    drawPath(
        path = mouthPath,
        color = CatLine,
        style = Stroke(width = lineW * 0.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    // Tiny pink button nose
    drawCircle(
        color = CatEarPink,
        radius = headRadiusX * 0.045f,
        center = Offset(center.x, center.y + headRadiusY * 0.09f)
    )
}

private fun DrawScope.drawSparkle(
    center: Offset,
    radius: Float,
    color: Color
) {
    val inner = radius * 0.28f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(path = path, color = color)
}
