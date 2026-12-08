package dev.haauto.data

import android.content.Context

class Settings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var url: String
        get() = prefs.getString("url", "") ?: ""
        set(v) = prefs.edit().putString("url", v.trim()).apply()

    var token: String
        get() = prefs.getString("token", "") ?: ""
        set(v) = prefs.edit().putString("token", v.trim()).apply()

    val isConfigured: Boolean get() = url.isNotBlank() && token.isNotBlank()

    /** Überträgt die gespeicherten Zugangsdaten an den Client. */
    fun applyTo(client: HaClient = HaClient): Boolean {
        if (!isConfigured) return false
        client.configure(url, token)
        return true
    }
}
