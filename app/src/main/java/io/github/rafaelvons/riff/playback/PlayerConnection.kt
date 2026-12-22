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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** UI-side view of the player, exposed as Compose state. Talks to [PlaybackService] through a MediaController. */
class PlayerConnection(context: Context) {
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
    var queue by mutableStateOf<List<Track>>(emptyList())
        private set
    var index by mutableStateOf(-1)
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

    val upNext: List<Track> get() = if (index + 1 < queue.size) queue.subList(index + 1, queue.size) else emptyList()
    val progress: Float get() = if (duration > 0) (position / duration).toFloat().coerceIn(0f, 1f) else 0f

    init {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        scope.launch {
            val c = MediaController.Builder(context, token).buildAsync().await()
            controller = c
            c.addListener(listener)
            syncAll(c)
            while (isActive) {
                controller?.let { if (it.isPlaying || isLoading) syncTime(it) }
                delay(250)
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = syncAll(player)

        override fun onPlayerError(e: PlaybackException) {
            error = "Couldn't play this track."
            val track = current ?: return
            if (!track.isStreaming || SigilApp.instance.downloads.isDownloaded(track)) {
                error = "This file couldn't be played."
                return
            }
            val backend = SigilApp.instance.backend() ?: return
            scope.launch {
                val reason = backend.diagnose(track)
                if (current?.key == track.key) error = reason
            }
        }
    }

    private fun syncAll(p: Player) {
        val items = (0 until p.mediaItemCount).mapNotNull { p.getMediaItemAt(it).toTrack() }
        queue = items
        index = p.currentMediaItemIndex
        val now = p.currentMediaItem?.toTrack()
        if (now?.key != current?.key) error = null
        current = now
        isPlaying = p.isPlaying
        isLoading = p.playbackState == Player.STATE_BUFFERING && p.playWhenReady
        shuffle = p.shuffleModeEnabled
        audioFormat = describeAudio(p, now)
        repeatMode = p.repeatMode
        syncTime(p)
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
        c.addMediaItem(c.currentMediaItemIndex + 1, track.toMediaItem())
    }

    fun addToQueue(track: Track) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(listOf(track))
        c.addMediaItem(track.toMediaItem())
    }

    fun removeAt(i: Int) {
        controller?.let { if (i in 0 until it.mediaItemCount && i != it.currentMediaItemIndex) it.removeMediaItem(i) }
    }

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

    fun jumpTo(i: Int) {
        controller?.run { seekTo(i, 0L); play() }
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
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

