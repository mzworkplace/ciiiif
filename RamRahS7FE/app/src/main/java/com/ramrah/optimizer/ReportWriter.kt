package com.ramrah.optimizer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject

object ReportWriter {
    fun write(
        context: Context,
        destination: Uri,
        current: DeviceSnapshot?,
        history: List<DeviceSnapshot>,
        usage: List<UsageEntry>
    ) {
        val report = buildJson(current, history, usage)
        context.contentResolver.openOutputStream(destination, "wt")?.use { output ->
            output.write(report.toString(2).toByteArray(Charsets.UTF_8))
            output.flush()
        } ?: error("فایل خروجی باز نشد")
    }

    fun share(context: Context, current: DeviceSnapshot?, usage: List<UsageEntry>) {
        val text = buildString {
            appendLine("گزارش واقعی پایش S7 FE")
            appendLine("دستگاه: " + Build.MANUFACTURER + " " + Build.MODEL)
            appendLine("Android SDK: " + Build.VERSION.SDK_INT)
            if (current == null) {
                appendLine("هنوز نمونه‌ای ثبت نشده است.")
            } else {
                appendLine("زمان: " + Formatters.clock(current.timestamp))
                appendLine("RAM آزاد: " + Formatters.bytes(current.availableRamBytes))
                appendLine("RAM کل: " + Formatters.bytes(current.totalRamBytes))
                appendLine("CPU کل: " + (current.cpuUsagePercent?.let { "%.1f".format(it) + "%" } ?: "نامشخص"))
                appendLine("حافظه آزاد: " + Formatters.bytes(current.availableStorageBytes))
                appendLine("وضعیت حرارتی: " + Diagnostics.thermalLabel(current.thermalStatus))
            }
            if (usage.isNotEmpty()) {
                appendLine("زمان foreground در ۲۴ ساعت (نه مصرف RAM):")
                usage.take(5).forEach {
                    appendLine("- " + it.appName + ": " + Formatters.duration(it.foregroundMs))
                }
            }
            appendLine("محدودیت: برنامه غیرروت نمی‌تواند CPU/Governor را تغییر دهد یا RAM برنامه‌های دیگر را آزاد کند.")
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "گزارش پایش دستگاه")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(send, "اشتراک گزارش"))
    }

    private fun buildJson(
        current: DeviceSnapshot?,
        history: List<DeviceSnapshot>,
        usage: List<UsageEntry>
    ): JSONObject = JSONObject().apply {
        put("schema", "ramrah.device-report.v1")
        put("generatedAt", System.currentTimeMillis())
        put("device", JSONObject().apply {
            put("manufacturer", Build.MANUFACTURER)
            put("model", Build.MODEL)
            put("androidRelease", Build.VERSION.RELEASE)
            put("sdk", Build.VERSION.SDK_INT)
        })
        put("rootUsed", false)
        put("limitations", JSONArray().apply {
            put("Cannot kill third-party background apps")
            put("Cannot change CPU frequency or governor")
            put("CPU is null when procfs is unavailable or only one sample exists")
            put("Usage list measures foreground time, not RAM")
        })
        put("current", current?.toJson() ?: JSONObject.NULL)
        put("history", JSONArray().apply {
            history.takeLast(60).forEach { put(it.toJson()) }
        })
        put("foregroundUsage24h", JSONArray().apply {
            usage.forEach {
                put(JSONObject().apply {
                    put("packageName", it.packageName)
                    put("appName", it.appName)
                    put("foregroundMs", it.foregroundMs)
                })
            }
        })
    }

    private fun DeviceSnapshot.toJson() = JSONObject().apply {
        put("timestamp", timestamp)
        put("totalRamBytes", totalRamBytes)
        put("availableRamBytes", availableRamBytes)
        put("memoryThresholdBytes", memoryThresholdBytes)
        put("lowMemory", lowMemory)
        put("cpuUsagePercent", cpuUsagePercent?.toDouble() ?: JSONObject.NULL)
        put("ownPssBytes", ownPssBytes)
        put("totalStorageBytes", totalStorageBytes)
        put("availableStorageBytes", availableStorageBytes)
        put("batteryTemperatureC", batteryTemperatureC?.toDouble() ?: JSONObject.NULL)
        put("thermalStatus", thermalStatus)
    }
}
