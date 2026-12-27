@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.time.Duration

/** The sleep timer, with the real service and player. The songs are a minute long. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SigilApp::class)
class SleepTimerTest {
    private lateinit var service: ServiceController<PlaybackService>
    private lateinit var connection: PlayerConnection
    private lateinit var player: ExoPlayer

    @Before fun start() {
        val app = RuntimeEnvironment.getApplication() as SigilApp
        app.settings.updateAutoplay(false)
        Robolectric.buildContentProvider(RecoveryTest.Songs::class.java).create("songs")
        service = Robolectric.buildService(PlaybackService::class.java).create()
        val session = PlaybackService::class.java.getDeclaredField("session").apply { isAccessible = true }.get(service.get()) as MediaSession
        player = session.player as ExoPlayer
        connection = PlayerConnection(app, session.token)
        // It takes a moment, and what's tapped before that does nothing.
        val controller = PlayerConnection::class.java.getDeclaredField("controller").apply { isAccessible = true }
        until("It doesn't connect") { controller.get(connection) != null }
        connection.play(List(6) { Track("content://songs/good$it", Source.LOCAL, "good$it", "Artist") })
        until("It doesn't play") { player.isPlaying }
    }

    @After fun stop() {
        connection.release()
        service.destroy()
        assertNull("The timer outlives the player", SleepTimer.plan.value)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun pass(ms: Long) = repeat((ms / 20).toInt()) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
        Thread.sleep(1)
    }

    private fun until(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 30_000
        while (!done()) {
            assertTrue(what, System.currentTimeMillis() < end)
            pass(20)
        }
    }

    @Test fun fadesOutAndStopsOnTime() {
        val from = SystemClock.elapsedRealtime()
        SleepTimer.start(1)
        var quietest = 1f
        var early = 1f
        until("It doesn't stop") {
            if (player.playWhenReady) quietest = minOf(quietest, player.volume)
            if (SystemClock.elapsedRealtime() - from < 49_000) early = minOf(early, player.volume)
            !player.playWhenReady
        }
        val took = SystemClock.elapsedRealtime() - from
        assertTrue("Stopped after $took ms", took in 60_000..60_500)
        assertEquals(1f, early)
        assertTrue("Only got down to $quietest", quietest < 0.1f)
        assertNull(SleepTimer.plan.value)
        // The music comes back as loud as before.
        connection.toggle()
        until("It doesn't play again") { player.isPlaying }
        pass(1500)
        assertTrue(player.isPlaying)
        assertEquals(1f, player.volume)
    }

    @Test fun tenMinutesMoreWhileItFades() {
        SleepTimer.start(1)
        until("It doesn't fade") { player.volume < 0.5f }
        SleepTimer.more(10)
        pass(200)
        assertEquals(1f, player.volume)
        val plan = SleepTimer.plan.value as SleepTimer.At
        assertEquals(11, plan.minutes)
        assertTrue("${plan.left}", plan.left in 600_000..610_000)
        pass(15_000)
        assertTrue(player.playWhenReady)
    }

    @Test fun turnedOffItDoesNothing() {
        SleepTimer.start(1)
        until("It doesn't fade") { player.volume < 0.5f }
        SleepTimer.cancel()
        pass(15_000)
        assertTrue(player.playWhenReady)
        assertEquals(1f, player.volume)
    }

    @Test fun stopsWhenTheSongIsOver() {
        val song = player.currentMediaItemIndex
        SleepTimer.untilSongEnds()
        until("It doesn't stop") { !player.playWhenReady }
        assertNull(SleepTimer.plan.value)
        pass(2000)
        assertFalse(player.isPlaying)
        assertTrue(player.currentMediaItemIndex - song <= 1)
        // From then on songs follow each other again.
        connection.toggle()
        val next = player.currentMediaItemIndex
        until("The next song doesn't come") { player.currentMediaItemIndex >= next + 1 && player.isPlaying }
    }

    @Test fun theLastSongEndsItToo() {
        player.seekTo(5, 0)
        SleepTimer.untilSongEnds()
        until("It doesn't end") { player.playbackState == Player.STATE_ENDED }
        pass(200)
        assertNull(SleepTimer.plan.value)
        assertFalse(player.playWhenReady)
    }

    /** The time runs on in a pause. Music that's started after it is over isn't stopped. */
    @Test fun musicStartedLaterGoesOn() {
        SleepTimer.start(1)
        connection.toggle()
        pass(100)
        assertFalse(player.playWhenReady)
        // As a phone that slept: the time is over, and nobody noticed yet.
        SystemClock.sleep(70_000)
        player.play()
        pass(3000)
        assertTrue(player.playWhenReady)
        assertNull(SleepTimer.plan.value)
    }
}
