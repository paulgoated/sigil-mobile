@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.DeviceBackend
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.ui.Ui
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import java.io.File
import java.io.FileNotFoundException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** Songs that can't be played, with the real service and player, and streams from a server on this computer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SigilApp::class)
class RecoveryTest {
    private lateinit var app: SigilApp
    private lateinit var service: ServiceController<PlaybackService>
    private lateinit var connection: PlayerConnection
    private lateinit var player: ExoPlayer
    private lateinit var server: ServerSocket
    private val requests = AtomicInteger()
    private val body = ByteArray(300_000) { (it * 31 shr 3).toByte() }
    @Volatile private var pause = 0L

    /** content://songs/good… is a minute of silence, content://songs/bad… isn't music, and others don't exist. */
    class Songs : ContentProvider() {
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
            val file = File.createTempFile("song", null)
            val name = uri.lastPathSegment!!
            when {
                name.startsWith("good") -> file.writeBytes(silence(60))
                name.startsWith("bad") -> file.writeBytes(ByteArray(5000) { 7 })
                else -> throw FileNotFoundException(name)
            }
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        private fun silence(seconds: Int): ByteArray {
            val rate = 8000
            val bytes = rate * 2 * seconds
            return ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
                putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(bytes)
            }.array()
        }

        override fun onCreate() = true
        override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
        override fun getType(uri: Uri) = "audio/wav"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    }

    private fun song(name: String) = Track("content://songs/$name", Source.LOCAL, name, "Artist")
    private val stream = Track("abc", Source.SC, "Stream", "Artist")

    private fun until(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!done()) {
            assertTrue("$what; at ${connection.current?.title}, state ${player.playbackState}, ${player.playerError?.cause}", System.currentTimeMillis() < end)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(20))
            Thread.sleep(5)
        }
    }

    /** On a busy computer a song may be over before anyone looks. */
    private fun plays(title: String) =
        connection.current?.title == title && (player.isPlaying || player.playbackState == Player.STATE_ENDED)

    /** Lets the phone find [stream] on the server. */
    private fun publish() {
        val found = DeviceBackend::class.java.getDeclaredField("streams").apply { isAccessible = true }.get(app.device)
        @Suppress("UNCHECKED_CAST")
        (found as android.util.LruCache<String, DeviceBackend.Resolved>).put(
            "${stream.key}:${app.settings.streamQuality}",
            DeviceBackend.Resolved("http://127.0.0.1:${server.localPort}/song", false, Long.MAX_VALUE),
        )
    }

    private fun serve(visitor: Socket) {
        val asked = visitor.getInputStream().bufferedReader()
        while (asked.readLine().orEmpty().isNotEmpty()) Unit
        requests.incrementAndGet()
        val out = visitor.getOutputStream()
        out.write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
        for (from in body.indices step 100_000) {
            out.write(body, from, 100_000)
            out.flush()
            Thread.sleep(pause)
        }
    }

    @Before fun start() {
        app = RuntimeEnvironment.getApplication() as SigilApp
        app.settings.updateAutoplay(false)
        Robolectric.buildContentProvider(Songs::class.java).create("songs")
        server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (true) {
                val visitor = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { visitor.use(::serve) } }
            }
        }
        service = Robolectric.buildService(PlaybackService::class.java).create()
        val session = PlaybackService::class.java.getDeclaredField("session").apply { isAccessible = true }
            .get(service.get()) as androidx.media3.session.MediaSession
        player = session.player as ExoPlayer
        connection = PlayerConnection(app, session.token)
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }
    }

    @After fun stop() {
        connection.release()
        service.destroy()
        server.close()
        app.streamCache?.release()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun goesOnToTheNextSongThatPlays() {
        connection.play(listOf(song("bad"), song("gone"), song("good")))
        until("It didn't get to the good song") { plays("good") }
        assertNull(connection.error)
        assertTrue(Ui.toast.orEmpty().startsWith("Skipped “gone”"))
    }

    @Test fun stopsWhenNothingPlays() {
        connection.play(List(4) { song("bad$it") })
        connection.cycleRepeat() // around and around otherwise
        until("It didn't stop") { connection.error != null }
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertNotNull(player.playerError)
        // Choosing a song that's fine works right away.
        connection.play(listOf(song("good")))
        until("It didn't play again") { plays("good") }
        assertNull(connection.error)
    }

    @Test fun aStreamThatIsNotMusicDoesNotStopTheQueue() {
        publish()
        connection.play(listOf(stream, song("good")))
        until("It didn't get to the good song") { plays("good") }
    }

    @Test fun anItemWithoutASongDoesNotCrashThePlayer() {
        val session = PlaybackService::class.java.getDeclaredField("session").apply { isAccessible = true }.get(service.get()) as androidx.media3.session.MediaSession
        val other = androidx.media3.session.MediaController.Builder(app, session.token).buildAsync()
        until("No controller") { other.isDone }
        other.get().apply {
            setMediaItems(listOf(MediaItem.Builder().setMediaId("?").build(), song("good").toMediaItem()))
            prepare()
            play()
        }
        until("It didn't get to the good song") { plays("good") }
        other.get().release()
    }

    private fun read(keep: Boolean = true): ByteArray {
        val source = Streams.factory(app, keep).createDataSource()
        source.open(DataSpec(Uri.parse(Streams.uri(stream))))
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(10_000)
        while (true) {
            val n = source.read(buffer, 0, buffer.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buffer, 0, n)
        }
        source.close()
        return out.toByteArray()
    }

    @Test fun aSongHeardBeforeNeedsNoInternet() {
        publish()
        assertArrayEquals(body, read(keep = false))
        assertNull(Streams.whole(app.streamCache, stream))
        assertArrayEquals(body, read())
        assertNotNull(Streams.whole(app.streamCache, stream))
        app.device.clearStreams()
        server.close()
        assertArrayEquals(body, read())
        assertEquals(2, requests.get())
        Streams.forget(app.streamCache, stream)
        assertNull(Streams.whole(app.streamCache, stream))
    }

    @Test fun aCancelledDownloadIsNotKept() {
        publish()
        pause = 300
        app.downloads.download(stream)
        until("It didn't start") { (app.downloads.progress.value[stream.key] ?: 0f) > 0f }
        app.downloads.cancel(stream)
        Thread.sleep(1200)
        assertFalse(app.downloads.isDownloaded(stream))
        assertEquals(emptyList<String>(), File(app.filesDir, "downloads").list()!!.filter { it != "index.json" })
        pause = 0
        app.downloads.download(stream)
        until("It didn't finish") { app.downloads.isDownloaded(stream) }
        assertArrayEquals(body, app.downloads.fileFor(stream)!!.readBytes())
    }
}
