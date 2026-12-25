package com.putyscale.app.utils

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import kotlin.math.max
import kotlin.math.min

/**
 * Inspects device CPU cores and available RAM (inspired by Abug's DeviceCapabilityScanner)
 * to calculate the safest maximum number of simultaneous frames for multi-frame batching.
 */
object DeviceCapabilityScanner {

    data class DeviceProfile(
        val cpuCores: Int,
        val totalRamMb: Long,
        val availRamMb: Long,
        val socName: String,
        val maxParallelFrames: Int
    ) {
        val summaryLine: String
            get() = "${cpuCores}-core CPU ($socName) · ${String.format("%.1f", totalRamMb / 1024.0)} GB RAM (${String.format("%.1f", availRamMb / 1024.0)} GB free) · Up to ${maxParallelFrames}× frames"
    }

    @Volatile
    private var cached: DeviceProfile? = null

    fun scan(context: Context, forceRefresh: Boolean = false): DeviceProfile {
        if (!forceRefresh) cached?.let { return it }

        val cores = max(2, Runtime.getRuntime().availableProcessors())
        var totalRamMb = 4096L
        var availRamMb = 2048L
        var isLowMem = false

        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val info = ActivityManager.MemoryInfo()
                am.getMemoryInfo(info)
                totalRamMb = info.totalMem / (1024L * 1024L)
                availRamMb = info.availMem / (1024L * 1024L)
                isLowMem = info.lowMemory
            }
        }

        // Leave ~600 MB OS headroom; budget ~96 MB per concurrent frame slot (safe for 1080p–1440p).
        val memBudgetFrames = if (isLowMem) {
            1
        } else {
            max(2, ((availRamMb - 600L).coerceAtLeast(192L) / 96L).toInt())
        }

        val maxParallel = min(cores, memBudgetFrames).coerceIn(1, 16)
        val soc = when {
            !Build.SOC_MODEL.isNullOrBlank() && Build.SOC_MODEL != Build.UNKNOWN -> Build.SOC_MODEL
            !Build.HARDWARE.isNullOrBlank() && Build.HARDWARE != "unknown" -> Build.HARDWARE
            !Build.BOARD.isNullOrBlank() -> Build.BOARD
            else -> "ARM64"
        }

        return DeviceProfile(
            cpuCores = cores,
            totalRamMb = totalRamMb,
            availRamMb = availRamMb,
            socName = soc,
            maxParallelFrames = maxParallel
        ).also { cached = it }
    }
}
