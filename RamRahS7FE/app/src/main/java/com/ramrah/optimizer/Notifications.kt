package com.ramrah.optimizer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object Notifications {
    const val MONITOR_NOTIFICATION_ID = 41
    private const val RESUME_NOTIFICATION_ID = 42
    private const val CHANNEL_MONITOR = "real_time_monitor"
    private const val CHANNEL_STATUS = "monitor_status"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_MONITOR,
                "پایش مستمر دستگاه",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "نمایش وضعیت واقعی RAM و ذخیره‌سازی" }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_STATUS,
                "وضعیت سرویس",
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
    }

    fun monitorNotification(context: Context, value: DeviceSnapshot?): Notification {
        val open = PendingIntent.getActivity(
            context,
            1,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            context,
            2,
            Intent(context, MonitorService::class.java).setAction(MonitorService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (value == null) {
            "در حال خواندن نخستین نمونه واقعی…"
        } else {
            "RAM آزاد: " + Formatters.bytes(value.availableRamBytes) +
                "  •  حافظه آزاد: " + Formatters.bytes(value.availableStorageBytes)
        }
        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_monitor)
            .setContentTitle("پایش فعال — بدون بوست جعلی")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, "توقف", stop)
            .build()
    }

    fun updateMonitor(context: Context, value: DeviceSnapshot) {
        if (!canPost(context)) return
        try {
            NotificationManagerCompat.from(context).notify(
                MONITOR_NOTIFICATION_ID,
                monitorNotification(context, value)
            )
        } catch (_: SecurityException) {
            // Android 13+ notification permission can be denied; monitoring still works in-app.
        }
    }

    fun showResumeRequired(context: Context) {
        if (!canPost(context)) return
        createChannels(context)
        val open = PendingIntent.getActivity(
            context,
            3,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_monitor)
            .setContentTitle("برای ادامه پایش، برنامه را باز کنید")
            .setContentText("اندروید اجرای سرویس پس از بوت را محدود کرد. با یک لمس، پایش را دوباره روشن کنید.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(RESUME_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
}
