@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import android.content.Context
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import io.github.rafaelvons.riff.SigilApp

/**
 * The data source chain used both for playback and for downloads:
 * riff://source/id → resolved on the phone → YouTube request rules → 1 MB chunks → HTTP.
 * content:// (phone music) and file:// (downloads) pass straight through.
 */
object Streams {
    fun factory(context: Context): DataSource.Factory {
        // No User-Agent here on purpose: DefaultHttpDataSource would override the per-request
        // User-Agent that YouTube streams need (set in YoutubeStreams.resolve).
        val http = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(120_000) // the cloud server fetches a track before answering
            .setAllowCrossProtocolRedirects(true)
            .setKeepPostFor302Redirects(true)
        val chunked = DataSource.Factory {
            YoutubeChunkedDataSource(http.createDataSource()) { YoutubeStreams.renew(it, SigilApp.instance.device) }
        }
        return ResolvingDataSource.Factory(DefaultDataSource.Factory(context, chunked)) { spec ->
            YoutubeStreams.resolve(spec, SigilApp.instance.device)
        }
    }
}
