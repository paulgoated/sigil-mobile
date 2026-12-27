@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.DefaultLoadControl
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
import io.github.rafaelvons.riff.ui.Ui
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Owns the ExoPlayer. Media3 turns the session into the media notification,
 * lock-screen controls and Bluetooth/headset buttons, and keeps playing in the background.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var radioJob: Job? = null
    private var fadeJob: Job? = null
    /** Saving the library takes a while when it's big, so not on the main thread, and one song after the other. */
    private val saving = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private lateinit var recovery: Recovery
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
            .setMediaSourceFactory(DefaultMediaSourceFactory(Streams.factory(this)).setLoadErrorHandlingPolicy(Streams.retries))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            // Starts after a moment of sound. Then it loads far ahead in one go, so the radio can rest in between.
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(50_000, 120_000, 800, 2_000).build())
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.setShuffleOrder(PlayOrder())
        player.addListener(queueKeeper(player))
        recovery = Recovery(
            player, ::isOnline,
            onPhone = { app.downloads.fileFor(it) != null || Streams.whole(app.streamCache, it) != null },
            forget = { track, damaged ->
                app.device.forget(track.source.wire, track.id)
                if (damaged && track.isStreaming) {
                    app.downloads.markDamaged(track)
                    Streams.forget(app.streamCache, track)
                }
            },
            say = Ui::say,
        )
        player.addListener(recovery)
        player.addListener(fader(player))
        player.addListener(sleeper(player))
        scope.launch { SleepTimer.plan.collectLatest { keepTo(it, player) } }

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(ResolveStreams())
            .build()
    }

    private fun isOnline(): Boolean = getSystemService(ConnectivityManager::class.java)?.activeNetwork != null

    /** The phone's own file, or an address that is looked up when the song is opened (see [SongResolver]). */
    private fun uriFor(track: Track): String =
        if (track.source == Source.LOCAL) LocalMusic.contentUri(track.id) else Streams.uri(track)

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
            recovery.reset()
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
        // An item without an address would crash the player; this one is an error it can skip.
        val uri = track?.let(::uriFor) ?: "riff://unknown"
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
            mediaItem?.toTrack()?.let { saving.launch { app.library.recordPlay(it) } }
            val backend = app.backend() ?: return
            val upcoming = player.currentTimeline.upcoming(player.currentMediaItemIndex, player.shuffleModeEnabled).take(2).toList()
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
            player.addMediaItems(fresh.map { it.toMediaItem().buildUpon().setUri(uriFor(it)).build() })
            if (player.playbackState == Player.STATE_ENDED && player.playWhenReady) {
                player.seekToNextMediaItem()
                player.play()
            }
        }
    }

    /**
     * "Fade between songs": fades the end of a song out and the start of the next one in.
     * One player, so it's a fade rather than a true overlap.
     */
    private fun fader(player: ExoPlayer) = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = fade(player)

        /** A jump lands at once at the volume of its place. */
        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) = fade(player)
    }

    /** Runs while music plays, and only looks often near the start and end of a song. */
    private fun fade(player: ExoPlayer) {
        fadeJob?.cancel()
        if (!player.isPlaying) {
            player.volume = 1f
            return
        }
        fadeJob = scope.launch {
            while (isActive) {
                val fade = app.settings.crossfade
                val sleep = SleepTimer.volume()
                var wait = 1000L
                var volume = 1f
                if (fade > 0) {
                    val pos = player.currentPosition / 1000f
                    val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }?.div(1000f)
                    val fadeIn = (fade / 2f).coerceAtLeast(0.5f)
                    var v = (pos / fadeIn).coerceIn(0f, 1f)
                    val fadesOut = dur != null && dur > fade * 3 && player.hasNextMediaItem()
                    if (fadesOut) v = minOf(v, ((dur!! - pos) / fade).coerceIn(0f, 1f))
                    // ease so the fade sounds even
                    volume = v * v * (3 - 2 * v)
                    if (v < 1f || fadesOut && dur!! - pos < fade + 1.5f) wait = 80
                }
                if (sleep < 1f) wait = 80
                volume *= sleep * sleep
                if (kotlin.math.abs(player.volume - volume) > 0.005f) player.volume = volume
                delay(wait)
            }
        }
    }

    /** Stops the music when the sleep timer says so. It holds the phone awake while it plays, so this is on time. */
    private suspend fun keepTo(plan: SleepTimer.Plan?, player: ExoPlayer) {
        player.pauseAtEndOfMediaItems = plan == SleepTimer.SongEnd
        fade(player) // a new time changes how loud it is
        if (plan !is SleepTimer.At) return
        while (plan.left > 0) delay(plan.left)
        player.pause()
        SleepTimer.cancel()
    }

    private fun sleeper(player: ExoPlayer) = object : Player.Listener {
        override fun onPlayWhenReadyChanged(plays: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) SleepTimer.cancel()
            // Time ran out while nothing played and the phone slept. Now it's awake, and this music is wanted.
            else if (plays && (SleepTimer.plan.value as? SleepTimer.At)?.left == 0L) SleepTimer.cancel()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        saving.launch { app.library.flush() }
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        SleepTimer.cancel() // there is nothing left to stop
        saving.launch { app.library.flush() }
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
