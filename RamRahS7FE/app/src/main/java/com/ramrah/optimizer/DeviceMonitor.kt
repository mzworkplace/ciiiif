package com.ramrah.optimizer

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Debug
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import java.io.File

data class DeviceSnapshot(
    val timestamp: Long,
    val totalRamBytes: Long,
    val availableRamBytes: Long,
    val memoryThresholdBytes: Long,
    val lowMemory: Boolean,
    val cpuUsagePercent: Float?,
    val ownPssBytes: Long,
    val totalStorageBytes: Long,
    val availableStorageBytes: Long,
    val batteryTemperatureC: Float?,
    val thermalStatus: Int
) {
    val usedRamPercent: Float
        get() = if (totalRamBytes == 0L) 0f
        else ((totalRamBytes - availableRamBytes).toFloat() / totalRamBytes) * 100f

    val freeStoragePercent: Float
        get() = if (totalStorageBytes == 0L) 0f
        else (availableStorageBytes.toFloat() / totalStorageBytes) * 100f
}

/** Reads only APIs that Android exposes to an ordinary, non-root application. */
class DeviceMonitor(private val context: Context) {
    private var previousCpu: CpuTimes? = null

    fun sample(): DeviceSnapshot {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memory)

        val storage = StatFs(Environment.getDataDirectory().absolutePath)
        val storageTotal = storage.blockCountLong * storage.blockSizeLong
        val storageAvailable = storage.availableBlocksLong * storage.blockSizeLong

        val cpuNow = readCpuTimes()
        val cpuBefore = previousCpu
        previousCpu = cpuNow
        val cpuUsage = if (cpuNow != null && cpuBefore != null) {
            cpuUsageBetween(cpuBefore, cpuNow)
        } else {
            null // The first sample is intentionally not presented as a fake 0%.
        }

        val power = context.getSystemService(PowerManager::class.java)
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            power.currentThermalStatus
        } else {
            -1 // Thermal Status API does not exist before Android 10.
        }

        val battery = context.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val batteryTemperature = battery?.let {
            val raw = it.getIntExtra("temperature", Int.MIN_VALUE)
            if (raw == Int.MIN_VALUE) null else raw / 10f
        }

        return DeviceSnapshot(
            timestamp = System.currentTimeMillis(),
            totalRamBytes = memory.totalMem,
            availableRamBytes = memory.availMem,
            memoryThresholdBytes = memory.threshold,
            lowMemory = memory.lowMemory,
            cpuUsagePercent = cpuUsage,
            ownPssBytes = Debug.getPss() * 1024L,
            totalStorageBytes = storageTotal,
            availableStorageBytes = storageAvailable,
            batteryTemperatureC = batteryTemperature,
            thermalStatus = thermal
        )
    }

    private data class CpuTimes(val idle: Long, val total: Long)

    private fun readCpuTimes(): CpuTimes? {
        return try {
            val firstLine = File("/proc/stat").bufferedReader().use { it.readLine() }
            if (!firstLine.startsWith("cpu ")) return null
            val values = firstLine.trim().split(Regex("\\s+"))
                .drop(1).mapNotNull { it.toLongOrNull() }
            if (values.size < 4) return null
            // user, nice, system, idle, iowait, irq, softirq, steal, ...
            val idle = values[3] + values.getOrElse(4) { 0L }
            CpuTimes(idle = idle, total = values.sum())
        } catch (_: Exception) {
            // Some vendors restrict procfs. The UI will say unavailable instead of inventing data.
            null
        }
    }

    private fun cpuUsageBetween(before: CpuTimes, now: CpuTimes): Float? {
        val totalDelta = now.total - before.total
        val idleDelta = now.idle - before.idle
        if (totalDelta <= 0L || idleDelta < 0L) return null
        return (((totalDelta - idleDelta).toDouble() / totalDelta.toDouble()) * 100.0)
            .toFloat().coerceIn(0f, 100f)
    }
}
