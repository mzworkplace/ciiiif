package com.ramrah.optimizer

import android.content.Context

object AppPreferences {
    data class Config(
        val intervalSeconds: Int = 15,
        val autoStart: Boolean = true,
        val autoMaintenance: Boolean = true
    )

    private const val FILE = "monitor_preferences"
    private const val INTERVAL = "interval_seconds"
    private const val AUTO_START = "auto_start"
    private const val AUTO_MAINTENANCE = "auto_maintenance"
    private const val SERVICE_ENABLED = "service_enabled"
    private const val RESUME_PENDING = "resume_pending"

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun config(context: Context): Config {
        val p = prefs(context)
        return Config(
            intervalSeconds = p.getInt(INTERVAL, 15).coerceIn(5, 120),
            autoStart = p.getBoolean(AUTO_START, true),
            autoMaintenance = p.getBoolean(AUTO_MAINTENANCE, true)
        )
    }

    fun save(context: Context, config: Config) {
        prefs(context).edit()
            .putInt(INTERVAL, config.intervalSeconds.coerceIn(5, 120))
            .putBoolean(AUTO_START, config.autoStart)
            .putBoolean(AUTO_MAINTENANCE, config.autoMaintenance)
            .apply()
    }

    fun setServiceEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(SERVICE_ENABLED, enabled)
            .putBoolean(RESUME_PENDING, false).apply()
    }

    fun isServiceEnabled(context: Context) =
        prefs(context).getBoolean(SERVICE_ENABLED, false)

    fun markResumePending(context: Context) {
        prefs(context).edit().putBoolean(RESUME_PENDING, true).apply()
    }

    fun consumeResumePending(context: Context): Boolean {
        val pending = prefs(context).getBoolean(RESUME_PENDING, false)
        if (pending) prefs(context).edit().putBoolean(RESUME_PENDING, false).apply()
        return pending
    }
}
