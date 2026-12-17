package com.ramrah.optimizer

import android.app.Service
import android.content.ComponentCallbacks2
import android.content.Intent
import android.os.IBinder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var monitor: DeviceMonitor
    private var monitorJob: Job? = null
    private var lastNotificationUpdate = 0L
    private var lastAutomaticTrim = 0L

    override fun onCreate() {
        super.onCreate()
        monitor = DeviceMonitor(applicationContext)
        Notifications.createChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            AppPreferences.setServiceEnabled(this, false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(
            Notifications.MONITOR_NOTIFICATION_ID,
            Notifications.monitorNotification(this, MonitorRepository.snapshot.value)
        )
        MonitorRepository.setRunning(true)
        AppPreferences.setServiceEnabled(this, true)

        if (monitorJob?.isActive != true) {
            monitorJob = serviceScope.launch { monitorLoop() }
        }
        return START_STICKY
    }

    private suspend fun monitorLoop() {
        while (serviceScope.isActive) {
            try {
                val value = monitor.sample()
                MonitorRepository.publish(value)
                val now = System.currentTimeMillis()
                val config = AppPreferences.config(this)

                // This intentionally trims only our own process, at most once per 10 minutes.
                if (config.autoMaintenance && value.lowMemory &&
                    now - lastAutomaticTrim > 10L * 60L * 1000L
                ) {
                    Maintenance.trimOwnProcess()
                    lastAutomaticTrim = now
                }

                // Updating a notification every few seconds wastes power; throttle it to 30 s.
                if (now - lastNotificationUpdate >= 30_000L) {
                    Notifications.updateMonitor(this, value)
                    lastNotificationUpdate = now
                }
                delay(config.intervalSeconds.coerceIn(5, 120) * 1000L)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                MonitorRepository.reportError(error.message ?: "خطای ناشناخته در پایش")
                delay(15_000L)
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            Maintenance.trimOwnProcess()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        Maintenance.trimOwnProcess()
    }

    override fun onDestroy() {
        MonitorRepository.setRunning(false)
        monitorJob?.cancel()
        monitorJob = null
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.ramrah.optimizer.action.STOP"
    }
}
