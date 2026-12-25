package com.putyscale.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.putyscale.app.domain.model.BitratePreset
import com.putyscale.app.domain.model.EngineSettings
import com.putyscale.app.domain.model.OutputCodec
import com.putyscale.app.domain.model.ParallelFramesOption
import com.putyscale.app.domain.model.SlowMoAudioMode
import com.putyscale.app.domain.model.TileSizeOption
import com.putyscale.app.domain.model.UhdMode
import com.putyscale.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.putyScaleDataStore: DataStore<Preferences> by preferencesDataStore(name = "putyscale_settings")

class DataStoreSettingsRepository(private val context: Context) : SettingsRepository {

    private object Keys {
        val FP16_ENABLED = booleanPreferencesKey("fp16_enabled")
        val UHD_MODE = stringPreferencesKey("uhd_mode")
        val TILE_SIZE = stringPreferencesKey("tile_size")
        val OUTPUT_CODEC = stringPreferencesKey("output_codec")
        val BITRATE_PRESET = stringPreferencesKey("bitrate_preset")
        val THERMAL_GUARD = booleanPreferencesKey("thermal_guard")
        val SLOW_MO_AUDIO = stringPreferencesKey("slow_mo_audio")
        val PARALLEL_FRAMES = stringPreferencesKey("parallel_frames")
    }

    override val engineSettings: Flow<EngineSettings> = context.putyScaleDataStore.data.map { prefs ->
        EngineSettings(
            fp16Enabled = prefs[Keys.FP16_ENABLED] ?: true,
            uhdMode = enumOrDefault(prefs[Keys.UHD_MODE], UhdMode.AUTO),
            tileSize = enumOrDefault(prefs[Keys.TILE_SIZE], TileSizeOption.AUTO),
            outputCodec = enumOrDefault(prefs[Keys.OUTPUT_CODEC], OutputCodec.H264),
            bitratePreset = enumOrDefault(prefs[Keys.BITRATE_PRESET], BitratePreset.HIGH),
            thermalGuardEnabled = prefs[Keys.THERMAL_GUARD] ?: true,
            slowMoAudioMode = enumOrDefault(prefs[Keys.SLOW_MO_AUDIO], SlowMoAudioMode.MUTE),
            parallelFrames = enumOrDefault(prefs[Keys.PARALLEL_FRAMES], ParallelFramesOption.AUTO)
        )
    }

    override suspend fun updateEngineSettings(transform: (EngineSettings) -> EngineSettings) {
        context.putyScaleDataStore.edit { prefs ->
            val current = EngineSettings(
                fp16Enabled = prefs[Keys.FP16_ENABLED] ?: true,
                uhdMode = enumOrDefault(prefs[Keys.UHD_MODE], UhdMode.AUTO),
                tileSize = enumOrDefault(prefs[Keys.TILE_SIZE], TileSizeOption.AUTO),
                outputCodec = enumOrDefault(prefs[Keys.OUTPUT_CODEC], OutputCodec.H264),
                bitratePreset = enumOrDefault(prefs[Keys.BITRATE_PRESET], BitratePreset.HIGH),
                thermalGuardEnabled = prefs[Keys.THERMAL_GUARD] ?: true,
                slowMoAudioMode = enumOrDefault(prefs[Keys.SLOW_MO_AUDIO], SlowMoAudioMode.MUTE),
                parallelFrames = enumOrDefault(prefs[Keys.PARALLEL_FRAMES], ParallelFramesOption.AUTO)
            )
            val next = transform(current)
            prefs[Keys.FP16_ENABLED] = next.fp16Enabled
            prefs[Keys.UHD_MODE] = next.uhdMode.name
            prefs[Keys.TILE_SIZE] = next.tileSize.name
            prefs[Keys.OUTPUT_CODEC] = next.outputCodec.name
            prefs[Keys.BITRATE_PRESET] = next.bitratePreset.name
            prefs[Keys.THERMAL_GUARD] = next.thermalGuardEnabled
            prefs[Keys.SLOW_MO_AUDIO] = next.slowMoAudioMode.name
            prefs[Keys.PARALLEL_FRAMES] = next.parallelFrames.name
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, fallback: T): T {
        if (name == null) return fallback
        return runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)
    }
}
