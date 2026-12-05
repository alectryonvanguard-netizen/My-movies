package com.mymovie.app.data

import android.content.Context
import android.content.SharedPreferences

/** Stores the private server address and an Android-Keystore-encrypted Jellyfin API key. */
class JellyfinPrefs(context: Context) {
    private val preferences: SharedPreferences = context.getSharedPreferences("jellyfin_private", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = preferences.getString("server_url", "").orEmpty()
        set(value) { preferences.edit().putString("server_url", value.trim().trimEnd('/')).apply() }

    var apiKey: String
        get() = preferences.getString("api_key", null)?.let { SecureStore.decrypt(it) }.orEmpty()
        private set(value) {
            if (value.isBlank()) preferences.edit().remove("api_key").apply()
            else preferences.edit().putString("api_key", SecureStore.encrypt(value.trim())).apply()
        }

    val configured: Boolean get() = serverUrl.isNotBlank() && apiKey.isNotBlank()

    fun save(url: String, key: String) {
        serverUrl = url
        apiKey = key
    }

    fun clear() {
        preferences.edit().clear().apply()
    }
}
