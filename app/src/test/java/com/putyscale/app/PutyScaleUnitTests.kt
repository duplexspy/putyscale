package com.putyscale.app

import com.putyscale.app.data.models.ModelRegistry
import com.putyscale.app.domain.model.BitratePreset
import com.putyscale.app.domain.model.CurvePoint
import com.putyscale.app.domain.model.FpsBoostMultiplier
import com.putyscale.app.domain.model.MediaClipInfo
import com.putyscale.app.domain.model.MediaKind
import com.putyscale.app.domain.model.ModelCategory
import com.putyscale.app.domain.model.PresetCatalog
import com.putyscale.app.domain.model.ProcessingMode
import com.putyscale.app.domain.model.SlowMoSpeed
import com.putyscale.app.domain.model.TargetScale
import com.putyscale.app.domain.model.TwixtorConfig
import com.putyscale.app.domain.model.TwixtorMode
import com.putyscale.app.domain.model.UpscaleConfig
import com.putyscale.app.media.SpeedRampMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PutyScaleUnitTests {

    @Test
    fun modelRegistryContainsAllExpectedModels() {
        val upscalers = ModelRegistry.defaultModels.filter { it.category == ModelCategory.UPSCALER }
        val rifeModels = ModelRegistry.defaultModels.filter { it.category == ModelCategory.RIFE }

        assertEquals(7, upscalers.size)
        assertEquals(3, rifeModels.size)
        assertTrue(upscalers.first { it.id == ModelRegistry.INSTANT_MODEL_ID }.builtIn)
        assertTrue(rifeModels.any { it.id == ModelRegistry.DEFAULT_RIFE_MODEL_ID })
    }

    @Test
    fun presetCatalogReferencesValidModels() {
        val validIds = ModelRegistry.defaultModels.map { it.id }.toSet()
        assertEquals(4, PresetCatalog.presets.size)
        PresetCatalog.presets.forEach { preset ->
            assertTrue(
                "Unknown upscale model ${preset.upscaleConfig.modelId}",
                preset.upscaleConfig.modelId in validIds
            )
            assertTrue(
                "Unknown RIFE model ${preset.twixtorConfig.rifeModelId}",
                preset.twixtorConfig.rifeModelId in validIds
            )
        }
    }

    @Test
    fun interpolationTimestepsAreEvenlySpacedInOpenUnitInterval() {
        val t2 = SpeedRampMath.computeInterpolationTimesteps(2)
        assertEquals(1, t2.size)
        assertEquals(0.5f, t2[0], 0.001f)

        val t4 = SpeedRampMath.computeInterpolationTimesteps(4)
        assertEquals(3, t4.size)
        assertEquals(0.25f, t4[0], 0.001f)
        assertEquals(0.50f, t4[1], 0.001f)
        assertEquals(0.75f, t4[2], 0.001f)
    }

    @Test
    fun speedRampEvaluationInterpolatesAndClamps() {
        val curve = listOf(
            CurvePoint(0.0f, 1.0f),
            CurvePoint(0.5f, 0.25f),
            CurvePoint(1.0f, 2.0f)
        )
        assertEquals(1.0f, SpeedRampMath.evaluateSpeedAt(curve, 0.0f), 0.001f)
        assertEquals(0.625f, SpeedRampMath.evaluateSpeedAt(curve, 0.25f), 0.001f)
        assertEquals(0.25f, SpeedRampMath.evaluateSpeedAt(curve, 0.5f), 0.001f)
        assertEquals(2.0f, SpeedRampMath.evaluateSpeedAt(curve, 1.0f), 0.001f)
    }

    @Test
    fun estimateOutputComputesEvenDimensionsAndFps() {
        val clip = MediaClipInfo(
            uriString = "content://test/video.mp4",
            displayName = "test.mp4",
            kind = MediaKind.VIDEO,
            width = 1280,
            height = 720,
            fps = 30f,
            durationMs = 4000L,
            sizeBytes = 1_000_000L,
            mimeType = "video/mp4"
        )

        val bothEstimate = SpeedRampMath.estimateOutput(
            input = clip,
            mode = ProcessingMode.BOTH,
            upscaleConfig = UpscaleConfig(targetScale = TargetScale.X2),
            twixtorConfig = TwixtorConfig(
                mode = TwixtorMode.FPS_BOOST,
                fpsBoostMultiplier = FpsBoostMultiplier.FPS_60
            )
        )
        assertEquals(2560, bothEstimate.width)
        assertEquals(1440, bothEstimate.height)
        assertEquals(60f, bothEstimate.fps, 0.1f)
        assertEquals(4000L, bothEstimate.durationMs)

        val slowMoEstimate = SpeedRampMath.estimateOutput(
            input = clip,
            mode = ProcessingMode.TWIXTOR,
            upscaleConfig = UpscaleConfig(),
            twixtorConfig = TwixtorConfig(
                mode = TwixtorMode.SLOW_MO,
                slowMoSpeed = SlowMoSpeed.X0_5
            )
        )
        assertEquals(1280, slowMoEstimate.width)
        assertEquals(720, slowMoEstimate.height)
        assertEquals(8000L, slowMoEstimate.durationMs)
    }

    @Test
    fun targetBitrateIsClampedSafely() {
        val low = SpeedRampMath.computeTargetBitrate(320, 240, 15f, BitratePreset.STANDARD)
        val high = SpeedRampMath.computeTargetBitrate(3840, 2160, 60f, BitratePreset.LOSSLESS_ISH)
        assertTrue(low >= 2_000_000)
        assertTrue(high <= 80_000_000)
    }

    @Test
    fun downloadableModelsHaveVerifiedUrlsAndChecksums() {
        val downloadable = ModelRegistry.defaultModels.filter { !it.builtIn }
        assertEquals(9, downloadable.size)
        val seenHashes = mutableSetOf<String>()
        val hexRegex = Regex("^[0-9a-f]{64}$")
        downloadable.forEach { model ->
            assertTrue("Expected real https URL for ${model.id}", model.downloadUrl.startsWith("https://github.com/"))
            assertTrue("Expected non-zero size for ${model.id}", model.fileSizeBytes > 100_000L)
            assertTrue("Expected real 64-char lowercase SHA-256 for ${model.id}", hexRegex.matches(model.sha256))
            assertTrue("Placeholder SHA-256 detected for ${model.id}", !model.sha256.startsWith("0000000000000000"))
            assertTrue("Duplicate SHA-256 detected for ${model.id}", seenHashes.add(model.sha256))
            assertTrue("Expected .param path for ${model.id}", model.paramFilename.endsWith(".param"))
            assertTrue("Expected .bin path for ${model.id}", model.binFilename.endsWith(".bin"))
        }
    }

    @Test
    fun updateVersionComparisonWorks() {
        assertTrue(com.putyscale.app.data.update.AppUpdateChecker.isNewerVersion("1.3.0", "1.2.0"))
        assertTrue(com.putyscale.app.data.update.AppUpdateChecker.isNewerVersion("2.0.0", "1.9.9"))
        assertTrue(!com.putyscale.app.data.update.AppUpdateChecker.isNewerVersion("1.3.0", "1.3.0"))
        assertTrue(!com.putyscale.app.data.update.AppUpdateChecker.isNewerVersion("1.2.9", "1.3.0"))
    }

    @Test
    fun parallelFramesResolutionRespectsCores() {
        assertEquals(1, com.putyscale.app.domain.model.ParallelFramesOption.X1.resolve(8))
        assertEquals(2, com.putyscale.app.domain.model.ParallelFramesOption.X2.resolve(8))
        assertEquals(4, com.putyscale.app.domain.model.ParallelFramesOption.X4.resolve(8))
        assertEquals(8, com.putyscale.app.domain.model.ParallelFramesOption.X8.resolve(8))
        assertEquals(12, com.putyscale.app.domain.model.ParallelFramesOption.X12.resolve(8))
        assertEquals(16, com.putyscale.app.domain.model.ParallelFramesOption.X16.resolve(8))
        assertEquals(12, com.putyscale.app.domain.model.ParallelFramesOption.MAX.resolve(12))
    }

    @Test
    fun highFpsBoostMultipliersWork() {
        val clip = MediaClipInfo(
            uriString = "content://test/v.mp4",
            displayName = "v.mp4",
            kind = MediaKind.VIDEO,
            width = 720,
            height = 1280,
            fps = 30f,
            durationMs = 2000L,
            sizeBytes = 500_000L,
            mimeType = "video/mp4"
        )
        val est120 = SpeedRampMath.estimateOutput(
            clip, ProcessingMode.TWIXTOR, UpscaleConfig(),
            TwixtorConfig(mode = TwixtorMode.FPS_BOOST, fpsBoostMultiplier = FpsBoostMultiplier.FPS_120)
        )
        assertEquals(120f, est120.fps, 0.1f)

        val est12x = SpeedRampMath.estimateOutput(
            clip, ProcessingMode.TWIXTOR, UpscaleConfig(),
            TwixtorConfig(mode = TwixtorMode.FPS_BOOST, fpsBoostMultiplier = FpsBoostMultiplier.X12)
        )
        assertEquals(360f, est12x.fps, 0.1f)

        assertEquals(11, SpeedRampMath.computeInterpolationTimesteps(12).size)
        assertEquals(15, SpeedRampMath.computeInterpolationTimesteps(16).size)
    }
}
