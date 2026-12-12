package dev.aura.music.playback

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/** Probe and playback use the same connection pool, network stack and per-source headers. */
object PlaybackHttpClient {
    val instance by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followSslRedirects(false)
            .build()
    }
}
