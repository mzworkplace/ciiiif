package com.azadmap.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var store: ProfileStore
    private var pendingConfig: String? = null

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val state = intent.getStringExtra("state")
            val msg = intent.getStringExtra("message")
            AzadVpnService.setRunning(state == "started")
            web.evaluateJavascript("AzadMap.onVpnChanged(${(msg ?: "").quoteJs()})", null)
            if (state == "error") {
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ProfileStore(this)
        AzadVpnService.setRunning(AzadVpnService.isRunning())

        web = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.setGeolocationEnabled(true)
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            settings.userAgentString = "AzadMap/1.0 (Android; OpenStreetMap)"
            webViewClient = WebViewClient()
            webChromeClient = object : WebChromeClient() {
                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: GeolocationPermissions.Callback,
                ) {
                    callback.invoke(origin, true, false)
                }
            }
            addJavascriptInterface(Bridge(), "AzadBridge")
            loadUrl("file:///android_asset/www/index.html")
        }
        setContentView(web)
        requestPermissionsIfNeeded()

        val filter = IntentFilter(AzadVpnService.ACTION_STATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(stateReceiver, filter)
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(stateReceiver) }
        super.onDestroy()
    }

    private fun requestPermissionsIfNeeded() {
        val needed = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed += Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.POST_NOTIFICATIONS
        }
        if (needed.isNotEmpty()) {
            requestPermissions(needed.toTypedArray(), 101)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PREPARE && resultCode == Activity.RESULT_OK) {
            val cfg = pendingConfig ?: store.config
            startVpn(cfg)
        }
    }

    private fun connectOrPrepare(config: String) {
        if (config.isBlank()) {
            Toast.makeText(this, R.string.config_empty, Toast.LENGTH_LONG).show()
            openConfigDialog()
            return
        }
        store.config = config
        val intent = VpnService.prepare(this)
        if (intent != null) {
            pendingConfig = config
            startActivityForResult(intent, REQ_PREPARE)
        } else {
            startVpn(config)
        }
    }

    private fun startVpn(config: String) {
        val intent = Intent(this, AzadVpnService::class.java).putExtra("config", config)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun stopVpn() {
        stopService(Intent(this, AzadVpnService::class.java))
        AzadVpnService.setRunning(false)
        web.evaluateJavascript("AzadMap.onVpnChanged('VPN قطع شد')", null)
    }

    private fun evalBridge(msg: String) {
        web.evaluateJavascript("AzadMap.onVpnChanged(${msg.quoteJs()})", null)
    }

    private inner class Bridge {
        @JavascriptInterface
        fun getVpnState(): String = if (AzadVpnService.isRunning()) "on" else "off"

        @JavascriptInterface
        fun getEngineName(): String = store.engineName.ifBlank { "بدون کانفیگ" }

        @JavascriptInterface
        fun getTileUrl(): String = store.tileUrl

        @JavascriptInterface
        fun toggleVpn() {
            runOnUiThread {
                if (AzadVpnService.isRunning()) {
                    stopVpn()
                } else {
                    connectOrPrepare(store.config)
                }
            }
        }

        @JavascriptInterface
        fun openConfig() {
            runOnUiThread { openConfigDialog() }
        }
    }

    private fun openConfigDialog() {
        val options = arrayOf(
            "WARP سریع (Cloudflare رایگان)",
            "وارد کردن کانفیگ / لینک اشتراک",
            "تست سرعت و اتصال",
            "تغییر نقشه (Tile Source)",
            "درباره و منابع متن‌باز",
        )
        AlertDialog.Builder(this)
            .setTitle("تنظیمات آزاد نقشه")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> warpDialog()
                    1 -> configInputDialog()
                    2 -> runProbe()
                    3 -> tileDialog()
                    4 -> aboutDialog()
                }
            }
            .setNegativeButton("بستن", null)
            .show()
    }

    private fun warpDialog() {
        val endpoints = WarpRegistrar.ENDPOINTS.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("اتصال WARP")
            .setMessage("یک هویت WARP رایگان روی دستگاه شما ساخته می‌شود و ترافیک از طریق Cloudflare عبور می‌کند.")

            .setSingleChoiceItems(endpoints, 0) { _, _ -> }
            .setPositiveButton("اتصال") { dialog, _ ->
                val idx = (dialog as AlertDialog).listView.checkedItemPosition.coerceAtLeast(0)
                val endpoint = endpoints[idx]
                evalBridge("در حال ثبت هویت WARP...")
                Thread {
                    try {
                        val result = WarpRegistrar.register(endpoint, store.warpIdentity)
                        store.warpIdentity = result.identityJson
                        store.engineName = "Cloudflare WARP"
                        runOnUiThread {
                            connectOrPrepare(result.configJson)
                            evalBridge("WARP آماده شد، در حال اتصال...")
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "WARP registration failed", e)
                        runOnUiThread {
                            evalBridge("خطای WARP: ${e.message}")
                            Toast.makeText(this, "خطای WARP: ${e.message}", Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun configInputDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 0)
        }
        val input = EditText(this).apply {
            hint = "vless://... یا trojan://... یا JSON کامل sing-box"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 4
            gravity = Gravity.TOP or Gravity.START
        }
        val antiFilter = CheckBox(this).apply {
            text = "ضد فیلتر پیشرفته (uTLS + TLS Fragment)"
            isChecked = true
        }
        val bypassIran = CheckBox(this).apply {
            text = "مسیر مستقیم برای سایت‌های داخلی ایران"
            isChecked = store.bypassIran
        }
        container.addView(input)
        container.addView(antiFilter)
        container.addView(bypassIran)

        AlertDialog.Builder(this)
            .setTitle("وارد کردن کانفیگ")
            .setView(container)
            .setPositiveButton("ذخیره و اتصال") { _, _ ->
                val text = input.text.toString().trim()
                if (text.isEmpty()) return@setPositiveButton
                try {
                    store.bypassIran = bypassIran.isChecked
                    val json = ConfigBuilder.build(text, antiFilter.isChecked, bypassIran.isChecked)
                    store.engineName = guessEngineName(text)
                    connectOrPrepare(json)
                    evalBridge(getString(R.string.config_saved))
                } catch (e: Exception) {
                    Toast.makeText(this, e.message, Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun guessEngineName(text: String): String = when {
        text.startsWith("vless://") -> "VLESS"
        text.startsWith("trojan://") -> "Trojan"
        text.startsWith("vmess://") -> "VMess"
        text.startsWith("ss://") -> "Shadowsocks"
        text.startsWith("hy2://") || text.startsWith("hysteria2://") -> "Hysteria2"
        text.startsWith("tuic://") -> "TUIC"
        text.startsWith("{") -> "sing-box JSON"
        else -> "کانفیگ سفارشی"
    }

    private fun tileDialog() {
        val names = arrayOf("Carto Voyager (پیشنهادی)", "OpenStreetMap استاندارد", "Esris Imagery (ماهواره)")
        val urls = arrayOf(
            "https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png",
            "https://tile.openstreetmap.org/{z}/{x}/{y}.png",
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}",
        )
        AlertDialog.Builder(this)
            .setTitle("منبع نقشه")
            .setSingleChoiceItems(names, 0) { _, _ -> }
            .setPositiveButton("اعمال") { dialog, _ ->
                val idx = (dialog as AlertDialog).listView.checkedItemPosition.coerceAtLeast(0)
                store.tileUrl = urls[idx]
                web.evaluateJavascript("AzadMap.setTileUrl(${urls[idx].quoteJs()})", null)
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun runProbe() {
        evalBridge("در حال تست اتصال...")
        Thread {
            val results = mutableListOf<String>()
            for ((label, url) in listOf(
                "Cloudflare" to "https://www.cloudflare.com/cdn-cgi/trace",
                "OSM Tile" to "https://tile.openstreetmap.org/0/0/0.png",
                "Google" to "https://www.google.com/generate_204",
            )) {
                val t0 = System.currentTimeMillis()
                try {
                    val conn = URL(url).openConnection() as HttpURLConnection
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    conn.requestMethod = "GET"
                    val code = conn.responseCode
                    conn.inputStream.use { it.readBytes() }
                    conn.disconnect()
                    results += "$label: $code (${System.currentTimeMillis() - t0}ms)"
                } catch (e: Exception) {
                    results += "$label: خطا (${e.javaClass.simpleName})"
                }
            }
            runOnUiThread { evalBridge(results.joinToString(" | ")) }
        }.start()
    }

    private fun aboutDialog() {
        AlertDialog.Builder(this)
            .setTitle("آزاد نقشه")
            .setMessage(
                "نقشه متن‌باز مبتنی بر OpenStreetMap با VPN داخلی ضد فیلتر.\n\n" +
                    "• هسته VPN: sing-box / libbox (MIT) — SagerNet/sing-box\n" +
                    "• نقشه: Leaflet (BSD-2) و OpenStreetMap (ODbL)\n" +
                    "• الهام و معماری مسیریابی چندموتوره: mlmvpn (GPL-3.0, https://github.com/mlmvpn)\n\n" +
                    "هیچ سرور یا کانفیگ مخفی‌ای در این APK وجود ندارد؛ اتصال با WARP شخصی یا کانفیگ خودتان انجام می‌شود.",
            )
            .setPositiveButton("تأیید", null)
            .show()
    }

    private fun String.quoteJs(): String =
        org.json.JSONObject.quote(this)

    companion object {
        private const val TAG = "AzadMain"
        private const val REQ_PREPARE = 42
    }
}
