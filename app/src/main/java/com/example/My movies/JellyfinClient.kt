package com.mymovie.app.data

import com.mymovie.app.data.remote.JellyfinApi
import com.mymovie.app.data.remote.Network
import okhttp3.MediaType.Companion.toMediaType
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

object JellyfinClient {
    fun create(serverUrl: String): JellyfinApi {
        val normalized = serverUrl.trim().trimEnd('/')
        require(normalized.startsWith("https://", true)) {
            "Use the HTTPS address of your Jellyfin server. The app does not send credentials over unencrypted HTTP."
        }
        val base = "$normalized/"
        return Retrofit.Builder()
            .baseUrl(base)
            .client(okhttp3.OkHttpClient.Builder().connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build())
            .addConverterFactory(Network.json.asConverterFactory("application/json".toMediaType()))
            .build().create(JellyfinApi::class.java)
    }
}
