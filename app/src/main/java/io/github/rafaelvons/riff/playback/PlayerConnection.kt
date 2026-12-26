package io.github.rafaelvons.riff.playback

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A song waiting to play, and its position in the player's queue. */
data class QueuedTrack(val at: Int, val track: Track)

/** UI-side view of the player, exposed as Compose state. Talks to [PlaybackService] through a MediaController. */
class PlayerConnection(
    context: Context,
    token: SessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java)),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var controller: MediaController? = null

    var current by mutableStateOf<Track?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var position by mutableDoubleStateOf(0.0)
        private set
    var duration by mutableDoubleStateOf(0.0)
        private set
    /** What plays after this song, in the order it will play (also with shuffle on). */
    var upNext by mutableStateOf<List<QueuedTrack>>(emptyList())
        private set
    var error by mutableStateOf<String?>(null)
    /** What's actually playing, e.g. "Opus · 160 kbps · 48 kHz" or "FLAC · 44.1 kHz". */
    var audioFormat by mutableStateOf<String?>(null)
        private set
    var shuffle by mutableStateOf(false)
        private set
    /** Player.REPEAT_MODE_OFF / _ALL / _ONE */
    var repeatMode by mutableStateOf(Player.REPEAT_MODE_OFF)
        private set

    val progress: Float get() = if (duration > 0) (position / duration).toFloat().coerceIn(0f, 1f) else 0f

    init {
        scope.launch {
            val c = try {
                MediaController.Builder(context, token).buildAsync().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "The player couldn't start. Close Sigil and open it again."
                return@launch
            }
            controller = c
            c.addListener(listener)
            syncQueue(c)
            syncAll(c)
        }
    }

    /** The screen can be seen. The time only moves while it can. */
    var visible = true
        set(value) {
            field = value
            controller?.let { syncTime(it); keepTime() }
        }

    private var clock: Job? = null

    private fun keepTime() {
        val on = visible && (isPlaying || isLoading)
        if (on == (clock?.isActive == true)) return
        clock?.cancel()
        clock = if (!on) null else scope.launch {
            while (isActive) {
                controller?.let(::syncTime)
                delay(250)
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) syncQueue(player)
            syncAll(player)
        }

        override fun onPlayerError(e: PlaybackException) {
            scope.launch {
                delay(300)
                // Usually Recovery is already playing it again, or the next song.
                if (controller?.playerError == null) return@launch
                val track = current ?: return@launch
                if (!track.isStreaming) {
                    error = "This file couldn't be played."
                    return@launch
                }
                error = "Couldn't play this track."
                val backend = SigilApp.instance.backend() ?: return@launch
                val reason = backend.diagnose(track)
                if (current?.key == track.key) error = reason
            }
        }
    }

    /** The songs of the queue, by how they travel (see [packedTrack]), so each is unpacked once. */
    private var unpacked = HashMap<String, Track>()

    private fun syncQueue(p: Player) {
        val before = unpacked
        val now = HashMap<String, Track>()
        fun read(i: Int): Track? {
            val packed = p.getMediaItemAt(i).packedTrack ?: return null
            return now[packed] ?: (before[packed] ?: unpackTrack(packed))?.also { now[packed] = it }
        }
        if (p.currentMediaItemIndex in 0 until p.mediaItemCount) read(p.currentMediaItemIndex)
        upNext = p.currentTimeline.upcoming(p.currentMediaItemIndex, p.shuffleModeEnabled)
            .mapNotNull { i -> read(i)?.let { QueuedTrack(i, it) } }.toList()
        unpacked = now
    }

    private fun syncAll(p: Player) {
        val now = p.currentMediaItem?.let { item -> item.packedTrack?.let { unpacked[it] ?: unpackTrack(it) } }
        if (now?.key != current?.key) error = null
        current = now
        isPlaying = p.isPlaying
        isLoading = p.playbackState == Player.STATE_BUFFERING && p.playWhenReady
        shuffle = p.shuffleModeEnabled
        audioFormat = describeAudio(p, now)
        repeatMode = p.repeatMode
        syncTime(p)
        keepTime()
    }

    private fun describeAudio(p: Player, track: Track?): String? {
        val group = p.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected } ?: return null
        val f = (0 until group.length).firstOrNull { group.isTrackSelected(it) }?.let(group::getTrackFormat) ?: group.getTrackFormat(0)
        val mime = f.sampleMimeType ?: f.containerMimeType ?: return null
        val codec = when (mime) {
            MimeTypes.AUDIO_OPUS -> "Opus"
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_FLAC -> "FLAC"
            MimeTypes.AUDIO_MPEG -> "MP3"
            MimeTypes.AUDIO_VORBIS -> "Vorbis"
            MimeTypes.AUDIO_ALAC -> "ALAC"
            MimeTypes.AUDIO_RAW, MimeTypes.AUDIO_WAV -> "WAV"
            MimeTypes.AUDIO_AC3, MimeTypes.AUDIO_E_AC3 -> "Dolby"
            else -> mime.substringAfter('/').uppercase()
        }
        val bps = listOf(f.averageBitrate, f.bitrate, f.peakBitrate).firstOrNull { it != Format.NO_VALUE && it > 0 }
        val kbps = bps?.div(1000) ?: track?.let { SigilApp.instance.device.peek(it)?.kbps }?.takeIf { it > 0 }
        val lossless = codec == "FLAC" || codec == "ALAC" || codec == "WAV"
        val parts = mutableListOf(codec)
        if (kbps != null && !lossless) parts += "$kbps kbps"
        if (f.sampleRate != Format.NO_VALUE && f.sampleRate > 0) parts += "%.1f kHz".format(f.sampleRate / 1000.0).replace(".0 ", " ")
        if (lossless && f.pcmEncoding == C.ENCODING_PCM_24BIT) parts += "24-bit"
        return parts.joinToString(" · ")
    }

    private fun syncTime(p: Player) {
        position = p.currentPosition.coerceAtLeast(0) / 1000.0
        val d = p.duration
        duration = if (d != C.TIME_UNSET && d > 0) d / 1000.0 else (current?.duration ?: 0.0)
    }

    fun play(tracks: List<Track>, start: Int = 0) {
        val c = controller ?: return
        val app = SigilApp.instance
        val needsNet = tracks.any { it.isStreaming && !app.downloads.isDownloaded(it) }
        if (needsNet && app.backend() == null) {
            error = "Fill in the cloud server in Settings, or turn the server off."
            return
        }
        error = null
        c.setMediaItems(tracks.map { it.toMediaItem() }, start, 0L)
        c.prepare()
        c.play()
    }

    fun playNext(track: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(track))
        c.sendCustomCommand(PlaybackService.PLAY_NEXT, track.toMediaItem().toBundle())
    }

    fun addToQueue(track: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(track))
        c.addMediaItem(track.toMediaItem())
    }

    fun remove(q: QueuedTrack) {
        controller?.let { if (it.has(q) && q.at != it.currentMediaItemIndex) it.removeMediaItem(q.at) }
    }

    /** False when the queue changed since [q] was shown. */
    private fun Player.has(q: QueuedTrack) = q.at in 0 until mediaItemCount && getMediaItemAt(q.at).toTrack()?.key == q.track.key

    fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun jumpTo(q: QueuedTrack) {
        controller?.run { if (has(q)) { seekTo(q.at, 0L); play() } }
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            error = null
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() { controller?.seekToNext() }

    fun previous() { controller?.seekToPrevious() }

    fun seekTo(seconds: Double) {
        controller?.seekTo((seconds * 1000).toLong())
        position = seconds
    }

    fun release() {
        scope.cancel()
        controller?.release()
        controller = null
    }
}

