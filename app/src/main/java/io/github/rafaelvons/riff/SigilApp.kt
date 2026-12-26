package io.github.rafaelvons.riff

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import io.github.rafaelvons.riff.data.Backend
import io.github.rafaelvons.riff.data.CloudClient
import io.github.rafaelvons.riff.data.CustomLyrics
import io.github.rafaelvons.riff.data.Downloads
import io.github.rafaelvons.riff.data.DeviceBackend
import io.github.rafaelvons.riff.data.Library
import io.github.rafaelvons.riff.data.Settings
import io.github.rafaelvons.riff.data.Updater
import io.github.rafaelvons.riff.data.Wave
import io.github.rafaelvons.riff.playback.AudioFx
import io.github.rafaelvons.riff.playback.Streams
import androidx.media3.datasource.cache.Cache
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class SigilApp : Application(), SingletonImageLoader.Factory {
    lateinit var settings: Settings
        private set
    lateinit var library: Library
        private set
    lateinit var downloads: Downloads
        private set
    lateinit var customLyrics: CustomLyrics
        private set
    lateinit var wave: Wave
        private set
    lateinit var updater: Updater
        private set

    /** The server downloads a track before answering, so allow long reads. */
    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .build()
    }

    /** On-phone search and streaming (NewPipe Extractor). */
    val device: DeviceBackend by lazy { DeviceBackend(http) }

    /** Streams heard lately. Null when the phone can't keep them. */
    val streamCache: Cache? by lazy { Streams.openCache(this) }

    /** The phone by default; the cloud server only when it's switched on in Settings. */
    fun backend(): Backend? = if (settings.useServer) CloudClient.from(settings, http) else device

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
            .build()

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = Settings(this)
        library = Library(this)
        downloads = Downloads(this)
        customLyrics = CustomLyrics(this)
        wave = Wave(this)
        updater = Updater(this, http)
        if (settings.updateCheck) updater.check(quiet = true)
        AudioFx.apply(settings)
    }

    companion object {
        lateinit var instance: SigilApp
            private set
    }
}
