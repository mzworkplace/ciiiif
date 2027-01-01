package com.azadmap.app

import android.content.Context

/** Local storage for the active sing-box configuration and WARP identity. */
class ProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("azadmap_profiles", Context.MODE_PRIVATE)

    var config: String
        get() = prefs.getString("config", "") ?: ""
        set(value) = prefs.edit().putString("config", value).apply()

    var engineName: String
        get() = prefs.getString("engine", "") ?: ""
        set(value) = prefs.edit().putString("engine", value).apply()

    var warpIdentity: String
        get() = prefs.getString("warp_identity", "") ?: ""
        set(value) = prefs.edit().putString("warp_identity", value).apply()

    var bypassIran: Boolean
        get() = prefs.getBoolean("bypass_iran", false)
        set(value) = prefs.edit().putBoolean("bypass_iran", value).apply()

    var tileUrl: String
        get() = prefs.getString(
            "tile_url",
            "https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png",
        ) ?: "https://{s}.basemaps.cartocdn.com/rastertiles/voyager/{z}/{x}/{y}{r}.png"
        set(value) = prefs.edit().putString("tile_url", value).apply()
}
