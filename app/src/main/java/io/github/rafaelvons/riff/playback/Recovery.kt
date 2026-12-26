@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.Unplayable
import io.github.rafaelvons.riff.data.causes
import kotlin.math.abs

/**
 * Keeps the music going when a song can't be played. It gets one more try from where it stopped, with
 * everything that was remembered about it forgotten; then the next song plays. After a few of those in a row
 * something else must be wrong, so it stops and leaves the error for the screen to explain.
 */
class Recovery(
    private val player: Player,
    private val online: () -> Boolean,
    /** The song can be played without internet. */
    private val onPhone: (Track) -> Boolean,
    /** Forget where the song was; `damaged` when what was found there isn't music. */
    private val forget: (Track, damaged: Boolean) -> Unit,
    private val say: (String) -> Unit,
) : Player.Listener {
    /** The song that got its second try, and where it had stopped. */
    private var tried: Pair<String, Long>? = null
    private var skipped = 0

    /** Someone chose something else to play. */
    fun reset() {
        tried = null
        skipped = 0
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) reset() // the last one played to its end
    }

    override fun onPlayerError(error: PlaybackException) {
        val item = player.currentMediaItem ?: return
        val track = item.toTrack()
        val at = player.currentPosition
        if (at > STEADY_MS) skipped = 0
        val streamed = track?.isStreaming == true
        val offline = track != null && streamed && !online() && !onPhone(track)
        val again = tried?.let { (id, before) -> id == item.mediaId && abs(at - before) < STEADY_MS } == true
        if (track != null && !again && !offline && !isFinal(error, streamed)) {
            tried = item.mediaId to at
            forget(track, isDamage(error))
            player.prepare() // goes on from the same place
            return
        }
        if (offline) playFromPhone() else skip(track, error.causes().firstOrNull { it is Unplayable }?.message)
    }

    /** ExoPlayer plays a file whose sound it can't decode as silence, without an error. */
    override fun onTracksChanged(tracks: Tracks) {
        if (tracks.containsType(C.TRACK_TYPE_AUDIO) && !tracks.isTypeSupported(C.TRACK_TYPE_AUDIO, true)) {
            if (skip(player.currentMediaItem?.toTrack(), "This phone can't play its format.")) return
            player.stop()
            say("This phone can't play the format of this song.")
        }
    }

    private fun skip(track: Track?, reason: String?): Boolean {
        val most = if (track?.isStreaming == true) MOST_SKIPPED else player.mediaItemCount
        val next = player.nextMediaItemIndex
        if (!player.playWhenReady || ++skipped > most || next == C.INDEX_UNSET || next == player.currentMediaItemIndex) {
            reset()
            return false
        }
        val why = reason ?: if (track?.isStreaming == false) "The file is missing or damaged." else "It couldn't be loaded."
        say("Skipped “${track?.title ?: "a song"}”. $why")
        player.seekToNextMediaItem()
        player.prepare()
        return true
    }

    /** Without internet, the next song that doesn't need it. */
    private fun playFromPhone() {
        if (!player.playWhenReady || ++skipped > player.mediaItemCount) return reset()
        val next = player.currentTimeline.upcoming(player.currentMediaItemIndex, player.shuffleModeEnabled)
            .firstOrNull { i -> player.getMediaItemAt(i).toTrack()?.let { !it.isStreaming || onPhone(it) } == true } ?: return reset()
        say("No internet. Playing what's on this phone.")
        player.seekTo(next, 0L)
        player.prepare()
    }

    private fun isDamage(e: PlaybackException) = e.errorCode in 3000..4999 // parsing and decoding

    /** Trying again won't help. A stream that couldn't be read may come out right the second time; a file won't. */
    private fun isFinal(e: PlaybackException, streamed: Boolean) = e.causes().any { it is Unplayable } || !streamed && (
        e.errorCode in 3000..3999 || e.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
            e.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION
        )

    private companion object {
        /** A song that played on this long after trouble is fine. */
        const val STEADY_MS = 10_000L
        const val MOST_SKIPPED = 5
    }
}
