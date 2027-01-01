package com.azadmap.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.net.IpPrefix
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Log
import io.nekohasekai.libbox.CommandServer
import io.nekohasekai.libbox.CommandServerHandler
import io.nekohasekai.libbox.OverrideOptions
import io.nekohasekai.libbox.SystemProxyStatus
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.newCommandServer
import java.net.InetAddress

/**
 * Android VpnService hosting the sing-box (libbox) TUN stack.
 * All traffic of the map app — and optionally all other apps — passes through
 * the configured anti-censorship outbound.
 */
class AzadVpnService : VpnService(), CommandServerHandler {
    private val platform = object : LibboxPlatform() {
        override fun autoDetectInterfaceControl(fd: Int) {
            protect(fd)
        }

        override fun openTun(options: TunOptions): Int = this@AzadVpnService.openTun(options)
    }

    private var server: CommandServer? = null
    private var tunFd: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotification()
        val config = intent?.getStringExtra("config") ?: ProfileStore(this).config
        Thread {
            try {
                if (config.isBlank()) {
                    error("پیکربندی فعالی یافت نشد")
                }
                val commandServer = newCommandServer(this, platform)
                    ?: error("ساخت سرور libbox ناموفق بود")
                server = commandServer
                commandServer.start()
                commandServer.startOrReloadService(
                    config,
                    OverrideOptions(false, emptyList(), emptyList()),
                )
                setRunning(true)
                broadcast("started", "VPN متصل شد")
            } catch (e: Throwable) {
                Log.e(TAG, "VPN start failed", e)
                broadcast("error", e.message ?: "خطای ناشناخته")
                stopSelf()
            }
        }.start()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = super.onBind(intent)

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    override fun onRevoke() {
        teardown()
        stopSelf()
        super.onRevoke()
    }

    private fun teardown() {
        setRunning(false)
        runCatching { server?.closeService() }
        runCatching { server?.close() }
        server = null
        runCatching { tunFd?.close() }
        tunFd = null
        broadcast("stopped", "VPN قطع شد")
    }

    private fun openTun(options: TunOptions): Int {
        if (prepare(this) != null) error("مجوز VPN اندروید داده نشده است")
        val builder = Builder()
            .setSession(getString(R.string.app_name))
            .setMtu(options.mtu.coerceAtLeast(1280))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }

        for (addr in options.inet4Address) {
            builder.addAddress(addr.address, addr.prefix)
        }
        for (addr in options.inet6Address) {
            builder.addAddress(addr.address, addr.prefix)
        }

        if (options.autoRoute) {
            for (dns in options.dnsServerAddress) {
                runCatching { builder.addDnsServer(dns) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                for (r in options.inet4RouteRange) {
                    builder.addRoute(IpPrefix(InetAddress.getByName(r.address), r.prefix))
                }
                for (r in options.inet6RouteRange) {
                    builder.addRoute(IpPrefix(InetAddress.getByName(r.address), r.prefix))
                }
                for (r in options.inet4RouteExcludeAddress) {
                    builder.excludeRoute(IpPrefix(InetAddress.getByName(r.address), r.prefix))
                }
                for (r in options.inet6RouteExcludeAddress) {
                    builder.excludeRoute(IpPrefix(InetAddress.getByName(r.address), r.prefix))
                }
            } else {
                for (r in options.inet4RouteRange) builder.addRoute(r.address, r.prefix)
                for (r in options.inet6RouteRange) builder.addRoute(r.address, r.prefix)
            }
            for (pkg in options.includePackage) {
                runCatching { builder.addAllowedApplication(pkg) }
            }
            for (pkg in options.excludePackage) {
                runCatching { builder.addDisallowedApplication(pkg) }
            }
        }

        val pfd = builder.establish() ?: error("برقراری رابط VPN ناموفق بود")
        tunFd = pfd
        return pfd.fd
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(NotificationManager::class.java)
        val channelId = "azad_vpn"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    channelId,
                    getString(R.string.channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_body))
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        startForeground(1, notification)
    }

    private fun broadcast(state: String, message: String) {
        sendBroadcast(
            Intent(ACTION_STATE)
                .setPackage(packageName)
                .putExtra("state", state)
                .putExtra("message", message),
        )
    }

    // CommandServerHandler
    override fun serviceStop() {
        teardown()
        stopSelf()
    }

    override fun serviceReload() {
        val config = ProfileStore(this).config
        if (config.isNotBlank()) {
            server?.startOrReloadService(config, OverrideOptions(false, emptyList(), emptyList()))
        }
    }

    override fun getSystemProxyStatus(): SystemProxyStatus = SystemProxyStatus(false, false)

    override fun setSystemProxyEnabled(enabled: Boolean) = Unit

    override fun triggerNativeCrash() = Unit

    override fun writeDebugMessage(message: String) {
        Log.d(TAG, message)
    }

    override fun connectSSHAgent(): Int = -1

    companion object {
        private const val TAG = "AzadVpn"
        const val ACTION_STATE = "com.azadmap.VPN_STATE"

        fun isRunning(): Boolean = runningState

        @Volatile
        private var runningState = false

        internal fun setRunning(value: Boolean) {
            runningState = value
        }
    }
}
