package com.ramrah.optimizer

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    fun bytes(value: Long): String {
        if (value < 0L) return "—"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var number = value.toDouble()
        var unit = 0
        while (number >= 1024.0 && unit < units.lastIndex) {
            number /= 1024.0
            unit++
        }
        return String.format(Locale.getDefault(), "%.1f %s", number, units[unit])
    }

    fun duration(milliseconds: Long): String {
        val totalMinutes = milliseconds / 60_000L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0) "$hours ساعت و $minutes دقیقه" else "$minutes دقیقه"
    }

    fun clock(timestamp: Long): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestamp))
}
