package io.github.rafaelvons.riff.data

import android.util.Base64
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.playback.Streams
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.soundcloud.linkHandler.SoundcloudSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Everything on the phone, no server: NewPipe Extractor searches YouTube / YT Music /
 * SoundCloud and finds the audio stream; ExoPlayer plays it straight from the source.
 */
class DeviceBackend(http: OkHttpClient) : Backend {

    override val isLocal = true

    /** A playable stream URL. [youtube] means it needs YouTube's request rules (see YoutubeStreams). */
    data class Resolved(val url: String, val youtube: Boolean, val expiresAt: Long, val kbps: Int = 0, val codec: String = "")

    private val streams = LruCache<String, Resolved>(300)
    private val relatedSeeds = LruCache<String, List<StreamInfoItem>>(40)
    /** Songs being looked up right now. */
    private val lookups = ConcurrentHashMap<String, Deferred<Resolved>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        synchronized(DeviceBackend::class.java) {
            if (!initialized) {
                // YouTube answers fast or not at all; the app's own client waits minutes for the cloud server.
                val quick = http.newBuilder().readTimeout(20, TimeUnit.SECONDS).build()
                NewPipe.init(NewPipeDownloader(quick), Localization("en", "US"), ContentCountry("ID"))
                initialized = true
            }
        }
    }

    // ───────────────────────── search ─────────────────────────

    override suspend fun search(query: String, source: Source): List<Track> = withContext(Dispatchers.IO) {
        val (service, filter) = when (source) {
            Source.YTM -> ServiceList.YouTube to YoutubeSearchQueryHandlerFactory.MUSIC_SONGS
            Source.YT -> ServiceList.YouTube to YoutubeSearchQueryHandlerFactory.VIDEOS
            Source.SC -> ServiceList.SoundCloud to SoundcloudSearchQueryHandlerFactory.TRACKS
            Source.LOCAL -> return@withContext emptyList()
        }
        val info = friendly { SearchInfo.getInfo(service, service.searchQHFactory.fromQuery(query, listOf(filter), "")) }
        info.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .filter { it.streamType != StreamType.LIVE_STREAM }
            .mapNotNull { toTrack(it, source) }
            .take(25)
    }

    override suspend fun related(track: Track): List<Track> = withContext(Dispatchers.IO) {
        val items = relatedSeeds[track.key] ?: friendly {
            StreamInfo.getInfo(serviceFor(track.source), pageUrl(track.source, track.id)).relatedItems
                .filterIsInstance<StreamInfoItem>()
        }
        items.filter { it.streamType != StreamType.LIVE_STREAM }
            .mapNotNull { toTrack(it, if (track.source == Source.SC) Source.SC else Source.YTM) }
            .filter { it.key != track.key }
            .take(25)
    }

    /**
     * Reads a public playlist (YouTube, YT Music or SoundCloud link) into a name and its songs.
     * Stops at [limit] songs. YouTube mixes (list=RD…) never end, so they stop much sooner.
     */
    suspend fun importPlaylist(link: String, limit: Int = if ("list=RD" in link) 500 else 5000): Pair<String, List<Track>> = withContext(Dispatchers.IO) {
        val isMusic = link.contains("music.youtube.com")
        val url = link.trim().replace("music.youtube.com", "www.youtube.com")
        val service = friendly { NewPipe.getServiceByUrl(url) }
        val source = when {
            service.serviceId == ServiceList.SoundCloud.serviceId -> Source.SC
            isMusic -> Source.YTM
            else -> Source.YT
        }
        val info = friendly { PlaylistInfo.getInfo(service, url) }
        val items = info.relatedItems.toMutableList()
        var page: Page? = if (info.hasNextPage()) info.nextPage else null
        while (items.size < limit) {
            val p = page ?: break
            val more = friendly { PlaylistInfo.getMoreItems(service, url, p) }
            items += more.items
            page = if (more.hasNextPage()) more.nextPage else null
        }
        val tracks = items.filter { it.streamType != StreamType.LIVE_STREAM }
            .mapNotNull { toTrack(it, source) }
            .distinctBy { it.key }
            .take(limit)
        if (tracks.isEmpty()) throw IOException("That playlist is empty or private.")
        (info.name?.takeIf { it.isNotBlank() } ?: "Imported playlist") to tracks
    }

    // ───────────────────────── streams ─────────────────────────

    override fun streamUri(track: Track): String = Streams.uri(track)

    /** Forget picked streams so the next play uses the new quality setting. */
    fun clearStreams() = streams.evictAll()

    override fun prefetch(track: Track) {
        scope.launch { runCatching { resolveBlocking(track.source.wire, track.id) } }
    }

    /**
     * Blocking; called on ExoPlayer's loading thread when a song is opened. A song that is already being looked
     * up isn't looked up twice, and skipping past it doesn't throw away the answer.
     */
    fun resolveBlocking(sourceWire: String, id: String, quality: String = SigilApp.instance.settings.streamQuality): Resolved {
        val key = "$sourceWire:$id:$quality"
        streams[key]?.takeIf { it.expiresAt > System.currentTimeMillis() }?.let { return it }
        val mine = scope.async(start = CoroutineStart.LAZY) { lookUp(sourceWire, id, quality).also { streams.put(key, it) } }
        val lookup = lookups.putIfAbsent(key, mine) ?: mine.also { it.invokeOnCompletion { lookups.remove(key, mine) } }
        if (lookup !== mine) mine.cancel()
        return try {
            runBlocking { lookup.await() }
        } catch (e: InterruptedException) {
            throw InterruptedIOException()
        }
    }

    private fun lookUp(sourceWire: String, id: String, quality: String): Resolved {
        val source = Source.fromWire(sourceWire) ?: throw Unplayable("Unknown source $sourceWire")
        val info = friendly { StreamInfo.getInfo(serviceFor(source), pageUrl(source, id)) }
        relatedSeeds.put("$sourceWire:$id", info.relatedItems.filterIsInstance<StreamInfoItem>())
        val best = pickAudio(info.audioStreams, quality) ?: throw Unplayable(
            if (source == Source.SC) "This SoundCloud track only streams in a format Sigil can't play on the phone."
            else "No playable audio stream was found for this song."
        )
        // YouTube stream URLs live about 6 hours; refresh well before that.
        return Resolved(
            best.content, source != Source.SC, System.currentTimeMillis() + 4 * 60 * 60 * 1000L,
            kbps = kbps(best), codec = codecName(best),
        )
    }

    fun forget(sourceWire: String, id: String) {
        streams.snapshot().keys.filter { it.startsWith("$sourceWire:$id:") }.forEach(streams::remove)
    }

    /** What the current quality setting picked for this song, if it's been looked up. */
    fun peek(track: Track): Resolved? = streams["${track.key}:${SigilApp.instance.settings.streamQuality}"]

    override suspend fun diagnose(track: Track): String = withContext(Dispatchers.IO) {
        forget(track.source.wire, track.id)
        try {
            resolveBlocking(track.source.wire, track.id)
            "The song was found but its audio couldn't be played."
        } catch (e: Exception) {
            e.message ?: "Couldn't load this song."
        }
    }

    // ───────────────────────── helpers ─────────────────────────

    private fun pickAudio(list: List<AudioStream>, quality: String): AudioStream? {
        // original-language track only (skips dubbed / descriptive audio tracks)
        val usable = list.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .let { all -> all.filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }.ifEmpty { all } }
        return when (quality) {
            "aac" -> usable.filter { it.format == MediaFormat.M4A }.maxByOrNull(::kbps) ?: usable.maxByOrNull(::kbps)
            "saver" -> usable.filter { kbps(it) > 0 }.minByOrNull(::kbps) ?: usable.firstOrNull()
            else -> usable.sortedWith(
                compareByDescending<AudioStream> { kbps(it) }
                    .thenByDescending { if (it.format == MediaFormat.M4A) 1 else 0 }
            ).firstOrNull()
        }
    }

    private fun kbps(s: AudioStream): Int = maxOf(s.averageBitrate, s.bitrate / 1000).coerceAtLeast(0)

    private fun codecName(s: AudioStream): String = when (s.format) {
        MediaFormat.M4A -> "AAC"
        MediaFormat.WEBMA_OPUS, MediaFormat.OPUS -> "Opus"
        MediaFormat.MP3 -> "MP3"
        MediaFormat.WEBMA -> if (s.codec?.contains("opus") == true) "Opus" else "Vorbis"
        MediaFormat.OGG -> "Vorbis"
        else -> s.format?.getSuffix()?.uppercase() ?: ""
    }

    private fun toTrack(item: StreamInfoItem, source: Source): Track? {
        val id = if (source == Source.SC) b64url(item.url) else youtubeId(item.url) ?: return null
        val duration = item.duration.takeIf { it > 0 }?.toDouble()
        return Track(
            id = id,
            source = source,
            title = item.name ?: "Untitled",
            artist = item.uploaderName?.removeSuffix(" - Topic") ?: "Unknown artist",
            album = null,
            duration = duration,
            artwork = artworkFor(item, source, id),
        )
    }

    private fun artworkFor(item: StreamInfoItem, source: Source, id: String): String? {
        val best = item.thumbnails.maxByOrNull { it.height }?.url
        return when {
            source == Source.YT -> "https://i.ytimg.com/vi/$id/hqdefault.jpg"
            best != null && best.contains("googleusercontent.com") -> best.replace(Regex("=w\\d+-h\\d+"), "=w544-h544")
            else -> best
        }
    }

    private fun youtubeId(url: String): String? =
        runCatching { ServiceList.YouTube.streamLHFactory.getId(url) }.getOrNull()

    private fun serviceFor(source: Source): StreamingService =
        if (source == Source.SC) ServiceList.SoundCloud else ServiceList.YouTube

    private fun pageUrl(source: Source, id: String): String =
        if (source == Source.SC) b64decode(id) else "https://www.youtube.com/watch?v=$id"

    private inline fun <T> friendly(block: () -> T): T = try {
        block()
    } catch (e: ReCaptchaException) {
        throw IOException("YouTube is asking this network to prove it isn't a bot. Try again in a while.")
    } catch (e: IOException) {
        throw IOException("Can't reach YouTube or SoundCloud. Check the internet connection.")
    } catch (e: ContentNotAvailableException) {
        throw Unplayable(e.message ?: "This song isn't available.")
    } catch (e: Exception) {
        throw IOException(e.message ?: "Couldn't load this song.")
    } catch (e: StackOverflowError) { // YouTube's scripts run in an interpreter; as an Error this would close the app
        throw IOException("Couldn't load this song.")
    }

    companion object {
        @Volatile private var initialized = false

        fun b64url(s: String): String =
            Base64.encodeToString(s.toByteArray(), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

        fun b64decode(s: String): String = String(Base64.decode(s, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP))
    }
}
