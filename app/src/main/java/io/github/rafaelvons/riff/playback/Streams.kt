@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.Unplayable
import io.github.rafaelvons.riff.data.causes
import java.io.File

/**
 * The data source chain used both for playback and for downloads:
 * riff://source/id → where the song is now (see [SongResolver]) → what was heard before → YouTube request rules →
 * 1 MB chunks → HTTP. content:// (phone music) and file:// (downloads) pass straight through.
 */
object Streams {
    private const val CACHE_BYTES = 256L shl 20

    /** The address of a song in the queue. Where it really is gets decided when it's opened. */
    fun uri(track: Track): String = "riff://${track.source.wire}/${track.id}"

    /** Songs heard lately, so that hearing them again or going back in one needs no internet. */
    fun openCache(context: Context): Cache? = runCatching {
        SimpleCache(File(context.cacheDir, "streams"), LeastRecentlyUsedCacheEvictor(CACHE_BYTES), StandaloneDatabaseProvider(context))
    }.getOrNull()

    /** With [keep] off, songs are read from the cache but not added to it. */
    fun factory(context: Context, keep: Boolean = true): DataSource.Factory = DataSource.Factory {
        val app = SigilApp.instance
        val resolver = SongResolver(app)
        // No User-Agent here on purpose: DefaultHttpDataSource would override the per-request
        // User-Agent that YouTube streams need (set in SongResolver).
        val http = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(15_000)
            // The cloud server fetches a track before answering. YouTube that's silent this long has hung.
            .setReadTimeoutMs(if (app.settings.useServer) 120_000 else 20_000)
            .setAllowCrossProtocolRedirects(true)
            .setKeepPostFor302Redirects(true)
        val chunked = DataSource.Factory { YoutubeChunkedDataSource(http.createDataSource(), resolver::renew) }
        val network = DataSource.Factory {
            WhenOpened {
                app.streamCache?.let { cache ->
                    CacheDataSource.Factory()
                        .setCache(cache)
                        .setUpstreamDataSourceFactory(chunked)
                        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                        .apply { if (!keep) setCacheWriteDataSinkFactory(null) }
                        .createDataSource()
                } ?: chunked.createDataSource()
            }
        }
        ResolvingDataSource(DefaultDataSource.Factory(context, network).createDataSource(), resolver)
    }

    // Cached songs are called "source:id:quality:itag:clen:lmt", or "cloud:source:id" from the server.

    /** The length that YouTube gave the file, from its name in the cache. */
    private fun promised(key: String): Long? = key.split(':').getOrNull(4)?.toLongOrNull()

    private fun Cache.lengthOf(key: String): Long = ContentMetadata.getContentLength(getContentMetadata(key))

    private fun Cache.isWhole(key: String): Boolean {
        val length = lengthOf(key)
        return length > 0 && (promised(key) ?: length) == length && isCached(key, 0, length)
    }

    /** The name of a song that is in the cache from start to end. [quality] null takes any. */
    fun whole(cache: Cache?, track: Track, quality: String? = null): String? = runCatching {
        val song = track.key + ":" + quality?.plus(":").orEmpty()
        cache?.keys?.firstOrNull { (it.startsWith(song) || (quality == null && it == "cloud:${track.key}")) && cache.isWhole(it) }
    }.getOrNull()

    /** Lets go of a song whose stream once ended early: the cache took that for its real length. */
    fun dropIfCutShort(cache: Cache?, key: String) {
        runCatching {
            val length = cache?.lengthOf(key) ?: return
            if (length > 0 && length != (promised(key) ?: return)) cache.removeResource(key)
        }
    }

    fun forget(cache: Cache?, track: Track) {
        runCatching {
            cache?.keys?.filter { it.startsWith(track.key + ":") || it == "cloud:${track.key}" }?.forEach(cache::removeResource)
        }
    }

    /** Doesn't try again what will fail again, so the next song starts sooner. */
    val retries: LoadErrorHandlingPolicy = object : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val final = info.exception.causes().any {
                it is Unplayable || it is HttpDataSource.InvalidResponseCodeException && it.responseCode in 400..499 && it.responseCode !in listOf(408, 429)
            }
            return if (final) C.TIME_UNSET else super.getRetryDelayMsFor(info)
        }
    }
}

/** Makes the real source once it's needed: songs on the phone never open the cache and its database. */
private class WhenOpened(private val make: () -> DataSource) : DataSource {
    private var source: DataSource? = null
    private val listeners = mutableListOf<TransferListener>()

    override fun open(dataSpec: DataSpec): Long {
        val opened = source ?: make().also { made -> listeners.forEach(made::addTransferListener); source = made }
        return opened.open(dataSpec)
    }

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
        source?.addTransferListener(transferListener)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = source!!.read(buffer, offset, length)
    override fun getUri(): Uri? = source?.uri
    override fun getResponseHeaders(): Map<String, List<String>> = source?.responseHeaders.orEmpty()
    override fun close() { source?.close() }
}

/**
 * Finds out where a riff://source/id song is when it's opened: downloaded, on the cloud server, or on YouTube or
 * SoundCloud. There is one for each time a song plays, and it sticks to its first answer: a song can't
 * go on in the middle of another file because its download just finished or a setting changed.
 */
class SongResolver(private val app: SigilApp) : ResolvingDataSource.Resolver {
    private var place: ((DataSpec) -> DataSpec)? = null

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        if (dataSpec.uri.scheme != "riff") return dataSpec
        val source = Source.fromWire(dataSpec.uri.host.orEmpty())
        val id = dataSpec.uri.path?.trimStart('/').orEmpty()
        if (source == null || id.isEmpty()) throw Unplayable("Sigil doesn't know this song.")
        val find = place ?: find(Track(id, source, "", "")).also { place = it }
        return find(dataSpec)
    }

    private fun find(track: Track): (DataSpec) -> DataSpec {
        app.downloads.fileFor(track)?.let { file -> return { it.withUri(Uri.fromFile(file)) } }
        if (app.settings.useServer) {
            val address = app.backend()?.streamUri(track) ?: throw Unplayable("Fill in the cloud server in Settings, or turn the server off.")
            return { it.buildUpon().setUri(address).setKey("cloud:${track.key}").build() }
        }
        val quality = app.settings.streamQuality
        Streams.whole(app.streamCache, track, quality)?.let { key ->
            // Should Android clear the cache meanwhile, the song goes on from the network.
            return { spec ->
                if (Streams.whole(app.streamCache, track, quality) == key) spec.buildUpon().setKey(key).build() else stream(spec, track, quality)
            }
        }
        return { stream(it, track, quality) }
    }

    private fun stream(spec: DataSpec, track: Track, quality: String): DataSpec {
        val fresh = YoutubeStreams.request(spec, app.device.resolveBlocking(track.source.wire, track.id, quality))
        val file = listOf("itag", "clen", "lmt").joinToString(":") { fresh.uri.getQueryParameter(it).orEmpty() }
        val key = "${track.key}:$quality:$file"
        if (spec.position == 0L) Streams.dropIfCutShort(app.streamCache, key)
        return fresh.buildUpon().setKey(key).build()
    }

    /**
     * The same song from a new YouTube session. Null when it now comes as another file,
     * because that can't be continued from the middle.
     */
    fun renew(refused: DataSpec): DataSpec? {
        val song = refused.customData as? DataSpec ?: return null
        app.device.forget(song.uri.host.orEmpty(), song.uri.path.orEmpty().trimStart('/'))
        return resolveDataSpec(song).takeIf { it.key == refused.key }
    }
}
