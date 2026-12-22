@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.rafaelvons.riff.MainActivity
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.LocalMusic
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Owns the ExoPlayer. Media3 turns the session into the media notification,
 * lock-screen controls and Bluetooth/headset buttons, and keeps playing in the background.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var radioJob: Job? = null
    /** Another queue is on its way, which shuffle has to start at the chosen song. */
    private var newQueue = false
    private val app get() = SigilApp.instance

    override fun onCreate() {
        super.onCreate()
        // The equalizer and leveling run inside ExoPlayer's audio pipeline.
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(EqualizerProcessor()))
                .build()
        }
        val player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(Streams.factory(this)))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.setShuffleOrder(PlayOrder())
        player.addListener(queueKeeper(player))
        startFader(player)

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(ResolveStreams())
            .build()
    }

    /** Downloaded copy first, then the phone's own file, then the stream. */
    private fun uriFor(track: Track): String? {
        app.downloads.fileFor(track)?.let { return Uri.fromFile(it).toString() }
        if (track.source == Source.LOCAL) return LocalMusic.contentUri(track.id)
        return app.backend()?.streamUri(track)
    }

    /** Items from the UI only carry metadata; attach the stream address here. */
    private inner class ResolveStreams : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(PLAY_NEXT).build())
                .build()

        /** Only the player itself can place a song in the shuffled order, so "Play next" is a command of its own. */
        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand != PLAY_NEXT) return super.onCustomCommand(session, controller, customCommand, args)
            (session.player as ExoPlayer).playNext(resolve(MediaItem.fromBundle(args)))
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            newQueue = true
            return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            return Futures.immediateFuture(mediaItems.map(::resolve).toMutableList())
        }
    }

    private fun resolve(item: MediaItem): MediaItem {
        val track = item.toTrack() ?: trackFromId(item.mediaId)
        val uri = track?.let(::uriFor) ?: return item
        return item.buildUpon().setUri(uri).build()
    }

    private fun trackFromId(mediaId: String): Track? {
        val parts = mediaId.split(":", limit = 2)
        val source = parts.getOrNull(0)?.let(Source::fromWire) ?: return null
        return Track(parts.getOrElse(1) { return null }, source, "", "")
    }

    /** History, prefetching the next song, and autoplay radio when the queue runs low. */
    private fun queueKeeper(player: ExoPlayer) = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaItem?.toTrack()?.let { app.library.recordPlay(it) }
            val backend = app.backend() ?: return
            val upcoming = player.currentTimeline.upcoming(player.currentMediaItemIndex, player.shuffleModeEnabled)
            upcoming.firstOrNull()?.let { player.getMediaItemAt(it).toTrack() }
                ?.takeIf { it.isStreaming && !app.downloads.isDownloaded(it) }
                ?.let(backend::prefetch)
            if (app.settings.autoplay && upcoming.size <= 1) extendWithRadio(player)
        }

        override fun onShuffleModeEnabledChanged(on: Boolean) {
            if (on) player.shuffleFromHere()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (!newQueue || reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            newQueue = false
            if (player.shuffleModeEnabled) player.shuffleFromHere()
        }
    }

    private fun extendWithRadio(player: ExoPlayer) {
        if (radioJob?.isActive == true) return
        val backend = app.backend() ?: return
        val seed = (0 until player.mediaItemCount).reversed()
            .mapNotNull { player.getMediaItemAt(it).toTrack() }
            .firstOrNull { it.supportsRadio } ?: return
        radioJob = scope.launch {
            val more = runCatching { backend.related(seed) }.getOrNull() ?: return@launch
            val known = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
            val fresh = more.filter { it.key !in known }
            if (fresh.isEmpty()) return@launch
            player.addMediaItems(fresh.map { t ->
                val item = t.toMediaItem()
                uriFor(t)?.let { item.buildUpon().setUri(it).build() } ?: item
            })
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekToNextMediaItem()
                player.play()
            }
        }
    }

    /**
     * "Fade between songs": fades the end of a song out and the start of the next one in.
     * One player, so it's a fade rather than a true overlap.
     */
    private fun startFader(player: ExoPlayer) {
        scope.launch {
            while (isActive) {
                val fade = app.settings.crossfade
                val volume = if (fade <= 0 || !player.isPlaying) 1f else {
                    val pos = player.currentPosition / 1000f
                    val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.div(1000f)
                    val fadeIn = (fade / 2f).coerceAtLeast(0.5f)
                    var v = (pos / fadeIn).coerceIn(0f, 1f)
                    if (dur != null && dur > fade * 3 && player.hasNextMediaItem()) {
                        v = minOf(v, ((dur - pos) / fade).coerceIn(0f, 1f))
                    }
                    // ease so the fade sounds even
                    v * v * (3 - 2 * v)
                }
                if (kotlin.math.abs(player.volume - volume) > 0.005f) player.volume = volume
                delay(80)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    companion object {
        /** Puts the song in the arguments (a MediaItem bundle) right after the current one. */
        val PLAY_NEXT = SessionCommand("io.github.rafaelvons.riff.PLAY_NEXT", Bundle.EMPTY)
    }
}
