package io.github.rafaelvons.riff.data

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import io.github.rafaelvons.riff.playback.AudioFx
import io.github.rafaelvons.riff.playback.EqualizerProcessor
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections

/** The way between Kotlin and Rust. What the core itself does is tested in core/tests. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CoreTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val asked = Collections.synchronizedList(mutableListOf<Request>())

    private fun track(id: String, title: String = "Lagu “$id” 🎵") = Track(id, Source.YTM, title, "Artist", duration = 100.0)

    /** An HTTP client that never leaves the computer. */
    private fun web(code: Int = 200, body: String) = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
        asked += chain.request()
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()
    }).build()

    @Test fun libraryKeepsItsSongs() {
        val a = track("a")
        val b = track("b")
        val library = Library(context)
        library.toggleFavorite(a)
        library.recordPlay(b)
        library.setWave(listOf(a, b))
        val p = library.createPlaylist("Malam", listOf(a))
        assertTrue(library.addToPlaylist(p.id, b))
        assertFalse(library.addToPlaylist(p.id, b))
        assertFalse(library.addToPlaylist("gone", b))
        library.moveInPlaylist(p.id, 1, 0)
        library.renamePlaylist(p.id, "Pagi")
        library.deletePlaylist(library.createPlaylist("Other").id)
        library.flush()

        for (l in listOf(library, Library(context))) {
            assertEquals(listOf(a), l.favorites.value)
            assertEquals(listOf(b), l.history.value)
            assertEquals(listOf(a, b), l.wave.value)
            assertEquals(listOf(p.copy(name = "Pagi", tracks = listOf(b, a))), l.playlists.value)
        }
        library.toggleFavorite(a)
        library.removeFromPlaylist(p.id, 0)
        library.clearHistory()
        assertTrue(library.favorites.value.isEmpty() && library.history.value.isEmpty())
        assertEquals(listOf(a), library.playlist(p.id)!!.tracks)
    }

    @Test fun findsSongsWithTheAppsSearch() = runBlocking {
        val device = object : Backend {
            override val isLocal = true
            override suspend fun search(query: String, source: Source): List<Track> =
                if (query.endsWith("7")) throw IOException("no") else listOf(track(query, query.substringAfter(' ')))
            override suspend fun related(track: Track) = emptyList<Track>()
            override fun streamUri(track: Track) = ""
            override fun prefetch(track: Track) = Unit
            override suspend fun diagnose(track: Track) = ""
        }
        val steps = Collections.synchronizedList(mutableListOf<Int>())
        val wanted = Importer.parseList((1..40).joinToString("\n") { "Artist - Song $it" })
        val found = Importer.match(web(body = ""), device, wanted) { done, total -> steps += done; assertEquals(40, total) }
        assertEquals((1..40).filter { it % 10 != 7 }.map { "Artist Song $it" }, found.map { it.id })
        assertEquals((1..40).toList(), steps.sorted())
    }

    @Test fun importerReadsAndExplains() = runBlocking {
        assertEquals("Spotify", Importer.service("https://open.spotify.com/playlist/x"))
        assertNull(Importer.service("https://example.com"))
        val e = runCatching { Importer.read(web(404, ""), "https://www.deezer.com/playlist/1") }.exceptionOrNull()
        assertEquals("That playlist wasn't found. Is it public?", e?.message)
        val offline = OkHttpClient.Builder().addInterceptor { throw IOException("offline") }.build()
        assertEquals("offline", runCatching { Importer.read(offline, "https://www.deezer.com/playlist/1") }.exceptionOrNull()?.message)
    }

    @Test fun lyricsAndTranslation() = runBlocking {
        val found = LyricsService.fetch(web(body = """[{"syncedLyrics":"[00:01.50]Hai"}]"""), track("a"))
        assertEquals(listOf(LyricLine(0, 1.5, "Hai")), found)
        assertNull(LyricsService.fetch(web(body = "[]"), track("a")))
        assertEquals("[00:01.50] Hai", toLrc(found!!))
        assertEquals(listOf(LyricLine(0, null, "Hai")), LyricsService.parseAny("Hai"))

        val own = CustomLyrics(context)
        assertNull(own.get(track("a")))
        own.save(track("a"), "Halo 🎵")
        assertEquals("Halo 🎵\n", own.get(track("a")))
        own.save(track("a"), "")
        assertFalse(own.has(track("a")))

        assertEquals("Indonesian", Translator.languages.first { it.first == "id" }.second)
        asked.clear()
        assertEquals(listOf("satu"), Translator.translate(web(body = """[[["satu","one"]]]"""), listOf("one"), "id"))
        val request = asked.single()
        assertEquals("q=one", Buffer().also { request.body!!.writeTo(it) }.readUtf8())
        assertEquals("application/x-www-form-urlencoded", request.header("Content-Type"))
    }

    @Test fun talksToTheServer() = runBlocking {
        val ok = CloudClient(web(body = """{"ok":true,"yt_dlp":"1"}"""), "http://1.2.3.4:8787/", "t")
        assertEquals("1", ok.health().yt_dlp)
        assertEquals("http://1.2.3.4:8787/api/health?token=t", asked.single().url.toString())
        assertEquals("http://1.2.3.4:8787/api/audio/ytm/a.m4a?token=t", ok.streamUri(track("a")))
        val refused = CloudClient(web(401, ""), "http://1.2.3.4", "t")
        val e = runCatching { refused.search("x", Source.YTM) }.exceptionOrNull()
        assertEquals("The token was rejected. Check it in Settings.", e?.message)
    }

    @Test fun errorsComeBackAsExceptions() {
        assertThrows(IOException::class.java) { Core.ask<String>("nothing.here") }
        assertThrows(IOException::class.java) { Core.ask<String>("importer.service") }
    }

    @Test fun equalizerRunsInThePlayer() {
        assertEquals(listOf("Flat", "Bass boost"), AudioFx.presets.keys.take(2))
        assertEquals(10, AudioFx.bandLabels.size)
        val eq = EqualizerProcessor()
        eq.configure(AudioProcessor.AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
        eq.flush()
        fun play(): Int {
            val input = ByteBuffer.allocateDirect(4000).order(ByteOrder.nativeOrder())
            while (input.hasRemaining()) input.putShort(1000)
            input.flip()
            eq.queueInput(input.asReadOnlyBuffer().order(ByteOrder.nativeOrder()))
            val out = eq.output
            assertEquals(4000, out.remaining())
            return out.getShort(3998).toInt()
        }
        assertEquals(1000, play())
        try {
            AudioFx.enabled = true
            AudioFx.preampDb = 6f
            AudioFx.version++
            assertEquals(1995.0, play().toDouble(), 2.0)
        } finally {
            AudioFx.enabled = false
            AudioFx.preampDb = 0f
            AudioFx.version++
        }
        eq.reset()
        eq.reset()
    }
}
