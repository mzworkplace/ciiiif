package com.azadmap.app

import android.app.Application
import android.os.Build
import io.nekohasekai.libbox.SetupOptions
import io.nekohasekai.libbox.setup
import org.json.JSONObject

/**
 * Initializes the sing-box Go core (libbox) once per process.
 * Attribution: libbox is the MIT-licensed core of SagerNet/sing-box.
 */
class AzadApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val work = getExternalFilesDir(null) ?: filesDir
        runCatching {
            setup(
                SetupOptions(
                    basePath = filesDir.path,
                    workingPath = work.path,
                    tempPath = cacheDir.path,
                    fixAndroidStack = false,
                    commandServerListenPort = 0,
                    commandServerSecret = "",
                    logMaxLines = 1000,
                    debug = false,
                    crashReportSource = "AzadMap",
                    appVersion = "1",
                    appMarketingVersion = "1.0.0",
                    oomKillerEnabled = false,
                    oomKillerDisabled = true,
                    oomMemoryLimit = 0L,
                    powerReportEnabled = false,
                    platformMetadata = JSONObject().apply {
                        put("os", "Android ${Build.VERSION.RELEASE}")
                        put("sdk", Build.VERSION.SDK_INT)
                        put("manufacturer", Build.MANUFACTURER)
                        put("model", Build.MODEL)
                    }.toString(),
                ),
            )
        }
    }
}
