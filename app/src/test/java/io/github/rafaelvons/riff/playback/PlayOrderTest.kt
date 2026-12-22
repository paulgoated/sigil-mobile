@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import org.junit.After
import org.junit.Assert.assertEquals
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

/** With the real service, player and media session: what "Up next" shows is what plays. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SigilApp::class)
class PlayOrderTest {
    private lateinit var service: ServiceController<PlaybackService>
    private lateinit var connection: PlayerConnection
    private lateinit var player: ExoPlayer

    private fun track(id: String) = Track(id, Source.LOCAL, "Song $id", "Artist")
    private val songs = (0 until 20).map { track("$it") }
    private val upNext get() = connection.upNext.map { it.track.id }

    private fun settle() = repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }

    @Before fun start() {
        val app = RuntimeEnvironment.getApplication() as SigilApp
        app.settings.updateAutoplay(false)
        service = Robolectric.buildService(PlaybackService::class.java).create()
        val session = PlaybackService::class.java.getDeclaredField("session").apply { isAccessible = true }
            .get(service.get()) as androidx.media3.session.MediaSession
        player = session.player as ExoPlayer
        connection = PlayerConnection(app as Context, session.token)
        settle()
    }

    @After fun stop() {
        connection.release()
        service.destroy()
        settle()
    }

    /** Skips through the whole queue and lists what comes by. */
    private fun playThrough(): List<String> = generateSequence {
        if (!player.hasNextMediaItem()) null
        else { player.seekToNextMediaItem(); player.currentMediaItem!!.toTrack()!!.id }
    }.toList()

    @Test fun showsTheRestOfThePlainQueue() {
        connection.play(songs, 17)
        settle()
        assertEquals(listOf("18", "19"), upNext)
        connection.playNext(track("next"))
        connection.addToQueue(track("last"))
        settle()
        assertEquals(listOf("next", "18", "19", "last"), upNext)
        assertEquals(upNext, playThrough())
    }

    @Test fun shuffleStillPlaysEverySong() {
        connection.play(songs, 7)
        settle()
        connection.toggleShuffle()
        settle()
        assertEquals((songs.map { it.id } - "7").toSet(), upNext.toSet())
        assertEquals(19, upNext.size)
        assertEquals(upNext, playThrough())
    }

    @Test fun newQueueWithShuffleOnStartsAtTheChosenSong() {
        connection.toggleShuffle()
        connection.play(songs, 12)
        settle()
        assertEquals("12", connection.current?.id)
        assertEquals((songs.map { it.id } - "12").toSet(), upNext.toSet())
        connection.play(songs.take(5), 4)
        settle()
        assertEquals("4", connection.current?.id)
        assertEquals(setOf("0", "1", "2", "3"), upNext.toSet())
    }

    @Test fun addedSongsKeepTheirPlaceWhileShuffled() {
        connection.play(songs, 19) // the last one, so "next" and "at the end" are the same queue position
        settle()
        connection.toggleShuffle()
        settle()
        val before = upNext
        connection.addToQueue(track("last"))
        settle()
        connection.playNext(track("next"))
        settle()
        assertEquals(listOf("next") + before + "last", upNext)
        assertEquals(upNext, playThrough())
    }

    @Test fun removesAndJumpsToTheSongYouTapped() {
        connection.toggleShuffle()
        connection.play(songs, 3)
        settle()
        val before = upNext
        connection.remove(connection.upNext[2])
        settle()
        assertEquals(before - before[2], upNext)
        val stale = connection.upNext[4]
        connection.jumpTo(stale)
        settle()
        assertEquals(stale.track.id, connection.current?.id)
        assertEquals((before - before[2]).drop(5), upNext)
        // A row from before the queue changed must not hit another song.
        connection.play(listOf(track("x"), track("y")))
        settle()
        connection.remove(QueuedTrack(1, track("0")))
        settle()
        assertEquals(listOf("y"), upNext)
    }

    @Test fun repeatingDoesNotRepeatTheList() {
        connection.play(songs, 18)
        connection.cycleRepeat()
        settle()
        assertEquals(Player.REPEAT_MODE_ALL, connection.repeatMode)
        assertEquals(listOf("19"), upNext)
    }

    @Test fun orderSurvivesChanges() {
        fun ShuffleOrder.all() = generateSequence(firstIndex.takeIf { it >= 0 }) { i -> getNextIndex(i).takeIf { it >= 0 } }.toList()
        val order = PlayOrder(listOf(2, 0, 3, 1))
        assertEquals(listOf(2, 0, 5, 1, 3, 4), order.cloneAndInsert(3, 2).all())
        assertEquals(listOf(0, 1), order.cloneAndRemove(1, 3).all())
        assertEquals(order.all().reversed(), generateSequence(order.lastIndex) { i -> order.getPreviousIndex(i).takeIf { it >= 0 } }.toList())
        assertEquals(0, order.cloneAndClear().length)
        assertTrue(PlayOrder().cloneAndInsert(0, 9).all().sorted() == (0..8).toList())
    }
}
