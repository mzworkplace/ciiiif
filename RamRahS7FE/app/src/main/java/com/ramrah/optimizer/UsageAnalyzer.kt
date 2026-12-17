package com.ramrah.optimizer

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process

data class UsageEntry(
    val packageName: String,
    val appName: String,
    val foregroundMs: Long
)

object UsageAnalyzer {
    fun hasAccess(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val mode = appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        )
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Foreground time is not RAM consumption and is deliberately labelled that way in the UI. */
    fun topForegroundApps(context: Context, hours: Int = 24): List<UsageEntry> {
        if (!hasAccess(context)) return emptyList()
        val usage = context.getSystemService(UsageStatsManager::class.java)
        val end = System.currentTimeMillis()
        val stats = usage.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            end - hours.toLong() * 60L * 60L * 1000L,
            end
        ) ?: return emptyList()
        val pm = context.packageManager
        return stats.groupBy { it.packageName }.mapNotNull { (packageName, rows) ->
            @Suppress("DEPRECATION")
            val duration = rows.sumOf { it.totalTimeInForeground }
            if (duration <= 0L || packageName == context.packageName) return@mapNotNull null
            val label = try {
                pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                packageName
            }
            UsageEntry(packageName, label, duration)
        }.sortedByDescending { it.foregroundMs }.take(10)
    }
}
