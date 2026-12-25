package com.putyscale.app.service

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.util.Log
import com.putyscale.app.domain.model.ThermalLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors device thermal status via [PowerManager] on API 29+ (reports [ThermalLevel.NORMAL]
 * on API 26–28) and provides frame throttling delays plus auto-pause signaling.
 */
class ThermalGuard(context: Context) {
    private val powerManager: PowerManager? =
        context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager

    private val _level = MutableStateFlow(ThermalLevel.NORMAL)
    val level: StateFlow<ThermalLevel> = _level.asStateFlow()

    private var listener: Any? = null

    fun start() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            _level.value = ThermalLevel.NORMAL
            return
        }
        val pm = powerManager ?: return
        if (listener != null) return

        try {
            _level.value = mapStatus(pm.currentThermalStatus)
            val statusListener = PowerManager.OnThermalStatusChangedListener { status ->
                _level.value = mapStatus(status)
            }
            pm.addThermalStatusListener(statusListener)
            listener = statusListener
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to register thermal status listener", t)
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val statusListener = listener as? PowerManager.OnThermalStatusChangedListener
            if (statusListener != null) {
                try {
                    powerManager?.removeThermalStatusListener(statusListener)
                } catch (_: Throwable) {
                }
            }
        }
        listener = null
    }

    fun refresh(): ThermalLevel {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = powerManager
            if (pm != null) {
                try {
                    _level.value = mapStatus(pm.currentThermalStatus)
                } catch (_: Throwable) {
                }
            }
        }
        return _level.value
    }

    fun throttleDelayMs(): Long = when (_level.value) {
        ThermalLevel.NORMAL -> 0L
        ThermalLevel.MODERATE -> 25L
        ThermalLevel.SEVERE -> 120L
        ThermalLevel.CRITICAL -> 500L
    }

    fun shouldAutoPause(): Boolean = _level.value == ThermalLevel.CRITICAL

    private fun mapStatus(status: Int): ThermalLevel {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (status) {
                PowerManager.THERMAL_STATUS_NONE,
                PowerManager.THERMAL_STATUS_LIGHT -> ThermalLevel.NORMAL
                PowerManager.THERMAL_STATUS_MODERATE -> ThermalLevel.MODERATE
                PowerManager.THERMAL_STATUS_SEVERE -> ThermalLevel.SEVERE
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> ThermalLevel.CRITICAL
                else -> ThermalLevel.NORMAL
            }
        } else {
            ThermalLevel.NORMAL
        }
    }

    companion object {
        private const val TAG = "ThermalGuard"
    }
}
