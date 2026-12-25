package com.putyscale.app.media

import com.putyscale.app.domain.model.BitratePreset
import com.putyscale.app.domain.model.CurvePoint
import com.putyscale.app.domain.model.MediaClipInfo
import com.putyscale.app.domain.model.MediaKind
import com.putyscale.app.domain.model.OutputEstimate
import com.putyscale.app.domain.model.ProcessingMode
import com.putyscale.app.domain.model.SlowMoSpeed
import com.putyscale.app.domain.model.TwixtorConfig
import com.putyscale.app.domain.model.TwixtorMode
import com.putyscale.app.domain.model.UpscaleConfig
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Pure Kotlin math helpers for speed-ramp interpolation, output estimation,
 * frame-interpolation timesteps, and codec-safe bitrate calculation.
 *
 * Intentionally free of Android framework dependencies for fast JVM unit testing.
 */
object SpeedRampMath {
    const val MIN_SPEED = 0.15f
    const val MAX_SPEED = 2.5f
    const val MIN_BITRATE_BPS = 2_000_000
    const val MAX_BITRATE_BPS = 80_000_000

    /**
     * Evaluates a piecewise-linear speed ramp curve at normalized time [t] in `0f..1f`.
     * Points are sorted by [CurvePoint.timeFraction] before interpolation, and the result
     * is clamped to `[0.15f, 2.5f]`.
     */
    fun evaluateSpeedAt(points: List<CurvePoint>, t: Float): Float {
        if (points.isEmpty()) return 1.0f
        val clampedT = t.coerceIn(0f, 1f)
        val sorted = points.sortedBy { it.timeFraction }

        if (sorted.size == 1 || clampedT <= sorted.first().timeFraction) {
            return sorted.first().speedMultiplier.coerceIn(MIN_SPEED, MAX_SPEED)
        }
        if (clampedT >= sorted.last().timeFraction) {
            return sorted.last().speedMultiplier.coerceIn(MIN_SPEED, MAX_SPEED)
        }

        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (clampedT in a.timeFraction..b.timeFraction) {
                val span = b.timeFraction - a.timeFraction
                if (span <= 1e-5f) {
                    return b.speedMultiplier.coerceIn(MIN_SPEED, MAX_SPEED)
                }
                val frac = (clampedT - a.timeFraction) / span
                val interpolated = a.speedMultiplier + (b.speedMultiplier - a.speedMultiplier) * frac
                return interpolated.coerceIn(MIN_SPEED, MAX_SPEED)
            }
        }

        return sorted.last().speedMultiplier.coerceIn(MIN_SPEED, MAX_SPEED)
    }

    /**
     * Computes the harmonic-mean playback duration factor across a speed ramp curve:
     * total duration = integral of `1 / speed(t)` from 0 to 1.
     */
    fun computeCurveDurationScale(points: List<CurvePoint>, samples: Int = 64): Float {
        val count = samples.coerceAtLeast(8)
        var integral = 0.0
        for (i in 0 until count) {
            val t = (i + 0.5f) / count
            val speed = evaluateSpeedAt(points, t).coerceIn(MIN_SPEED, MAX_SPEED)
            integral += 1.0 / speed
        }
        return (integral / count).toFloat().coerceIn(1f / MAX_SPEED, 1f / MIN_SPEED)
    }

    /**
     * Computes the effective integer frame-multiplier factor for FPS boost modes.
     */
    fun resolveFpsBoostFactor(inputFps: Float, twixtorConfig: TwixtorConfig): Int {
        val safeInput = if (inputFps > 1f) inputFps else 30f
        val mult = twixtorConfig.fpsBoostMultiplier
        val target = mult.targetFps
        return if (target != null) {
            if (safeInput >= target - 0.5f) 1 else ceil(target.toFloat() / safeInput).toInt().coerceIn(2, 16)
        } else {
            mult.factor.coerceIn(2, 16)
        }
    }

    /**
     * Ensures video dimensions are even integers >= 2 for H.264/HEVC encoder compatibility.
     */
    fun makeEven(value: Int): Int {
        val clamped = value.coerceAtLeast(2)
        return clamped and 1.inv()
    }

    /**
     * Estimates output resolution, frame rate, and duration for the selected processing mode.
     */
    fun estimateOutput(
        input: MediaClipInfo,
        mode: ProcessingMode,
        upscaleConfig: UpscaleConfig,
        twixtorConfig: TwixtorConfig
    ): OutputEstimate {
        val appliesUpscale = mode == ProcessingMode.UPSCALE || mode == ProcessingMode.BOTH
        val appliesTwixtor = mode == ProcessingMode.TWIXTOR || mode == ProcessingMode.BOTH
        val scale = if (appliesUpscale) upscaleConfig.targetScale.factor else 1

        if (input.kind == MediaKind.IMAGE) {
            return OutputEstimate(
                width = makeEven(input.width * scale),
                height = makeEven(input.height * scale),
                fps = 0f,
                durationMs = 0L,
                isImage = true
            )
        }

        val outWidth = makeEven(input.width * scale)
        val outHeight = makeEven(input.height * scale)
        val safeInputFps = if (input.fps > 1f) input.fps else 30f

        if (!appliesTwixtor) {
            return OutputEstimate(
                width = outWidth,
                height = outHeight,
                fps = safeInputFps,
                durationMs = input.durationMs,
                isImage = false
            )
        }

        return when (twixtorConfig.mode) {
            TwixtorMode.FPS_BOOST -> {
                val factor = resolveFpsBoostFactor(safeInputFps, twixtorConfig)
                val target = twixtorConfig.fpsBoostMultiplier.targetFps
                val outFps = if (target != null && safeInputFps < target) {
                    target.toFloat()
                } else {
                    safeInputFps * factor
                }
                OutputEstimate(
                    width = outWidth,
                    height = outHeight,
                    fps = outFps,
                    durationMs = input.durationMs,
                    isImage = false
                )
            }

            TwixtorMode.SLOW_MO -> {
                val durationScale = when (twixtorConfig.slowMoSpeed) {
                    SlowMoSpeed.CURVE -> computeCurveDurationScale(twixtorConfig.speedRampCurve)
                    else -> (1f / twixtorConfig.slowMoSpeed.speedMultiplier.coerceIn(MIN_SPEED, MAX_SPEED))
                }
                val outDurationMs = (input.durationMs * durationScale).toLong().coerceAtLeast(input.durationMs / 4L)
                OutputEstimate(
                    width = outWidth,
                    height = outHeight,
                    fps = safeInputFps,
                    durationMs = outDurationMs,
                    isImage = false
                )
            }
        }
    }

    /**
     * Returns intermediate interpolation timesteps strictly inside `(0, 1)`.
     * Example: factor=2 -> `[0.5f]`, factor=3 -> `[1/3f, 2/3f]`, factor=4 -> `[0.25f, 0.5f, 0.75f]`.
     */
    fun computeInterpolationTimesteps(factor: Int): List<Float> {
        if (factor <= 1) return emptyList()
        return (1 until factor).map { step -> step.toFloat() / factor.toFloat() }
    }

    /**
     * Computes target H.264/HEVC encoder bitrate clamped safely between 2 Mbps and 80 Mbps.
     */
    fun computeTargetBitrate(
        width: Int,
        height: Int,
        fps: Float,
        preset: BitratePreset
    ): Int {
        val safeW = width.coerceAtLeast(2).toDouble()
        val safeH = height.coerceAtLeast(2).toDouble()
        val safeFps = fps.coerceAtLeast(1f).toDouble()
        val raw = safeW * safeH * safeFps * preset.bitsPerPixelPerFrame.toDouble()
        return raw.roundToInt().coerceIn(MIN_BITRATE_BPS, MAX_BITRATE_BPS)
    }
}
