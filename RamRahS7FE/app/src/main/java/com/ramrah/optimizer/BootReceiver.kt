package com.ramrah.optimizer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != "android.intent.action.QUICKBOOT_POWERON"
        ) return
        if (!AppPreferences.isServiceEnabled(context) ||
            !AppPreferences.config(context).autoStart
        ) return

        try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, MonitorService::class.java)
            )
        } catch (_: RuntimeException) {
            // New Android releases can reject a background FGS start. Never crash or pretend it ran.
            AppPreferences.markResumePending(context)
            Notifications.showResumeRequired(context)
        }
    }
}
