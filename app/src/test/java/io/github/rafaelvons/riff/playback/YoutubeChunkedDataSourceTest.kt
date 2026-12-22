@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

/** YouTube sessions that refuse everything past the first megabyte, as seen in December 2026. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YoutubeChunkedDataSourceTest {
    private val megabyte = 1 shl 20
    private val song = ByteArray(4 * megabyte + 1234) { (it xor (it shr 8) xor (it shr 16)).toByte() }
    private val requests = mutableListOf<String>()

    private fun address(session: String) = DataSpec(Uri.parse("https://r1.googlevideo.com/videoplayback?session=$session"))

    /** Answers like googlevideo. Sessions named "cut…" get 403 past the first megabyte. */
    private inner class FakeYouTube : BaseDataSource(true), HttpDataSource {
        private var at = 0
        private var end = 0

        override fun open(dataSpec: DataSpec): Long {
            val session = dataSpec.uri.getQueryParameter("session")!!
            requests += "$session:${dataSpec.position / megabyte}"
            val refusal = when {
                session.startsWith("cut") && dataSpec.position >= megabyte -> 403
                dataSpec.position >= song.size -> 416
                else -> null
            }
            if (refusal != null) throw HttpDataSource.InvalidResponseCodeException(refusal, null, null, emptyMap(), dataSpec, ByteArray(0))
            at = dataSpec.position.toInt()
            end = minOf(song.size.toLong(), dataSpec.position + dataSpec.length).toInt()
            return dataSpec.length
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (at == end) return C.RESULT_END_OF_INPUT
            val n = minOf(length, end - at)
            song.copyInto(buffer, offset, at, at + n)
            at += n
            return n
        }

        override fun close() = Unit
        override fun getUri(): Uri? = null
        override fun getResponseCode() = 206
        override fun getResponseHeaders(): Map<String, List<String>> = emptyMap()
        override fun setRequestProperty(name: String, value: String) = Unit
        override fun clearRequestProperty(name: String) = Unit
        override fun clearAllRequestProperties() = Unit
    }

    private fun YoutubeChunkedDataSource.readFrom(position: Int, session: String): ByteArray {
        open(address(session).buildUpon().setPosition(position.toLong()).build())
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = read(buffer, 0, buffer.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buffer, 0, n)
        }
        close()
        return out.toByteArray()
    }

    @Test fun carriesOnInANewSession() {
        val sessions = ArrayDeque(listOf("cut2", "good"))
        val source = YoutubeChunkedDataSource(FakeYouTube()) { address(sessions.removeFirst()) }
        assertArrayEquals(song, source.readFrom(0, "cut1"))
        assertEquals(listOf("cut1:0", "cut1:1", "cut2:1", "good:1", "good:2", "good:3", "good:4", "good:4"), requests)
    }

    @Test fun jumpsAheadInACutOffSession() {
        val from = 3 * megabyte + 5
        val source = YoutubeChunkedDataSource(FakeYouTube()) { address("good") }
        assertArrayEquals(song.copyOfRange(from, song.size), source.readFrom(from, "cut"))
    }

    @Test fun givesUpWhenEverySessionIsCutOff() {
        var renewals = 0
        val source = YoutubeChunkedDataSource(FakeYouTube()) { address("cut${++renewals}") }
        assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) { source.readFrom(0, "cut") }
        assertEquals(8, renewals)
        // The player itself tries again a few times: that must not start another round.
        assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) { source.readFrom(megabyte, "cut") }
        assertEquals(8, renewals)
    }

    @Test fun stopsWhenTheSongIsNowAnotherFile() {
        val source = YoutubeChunkedDataSource(FakeYouTube()) { null }
        val refused = assertThrows(HttpDataSource.InvalidResponseCodeException::class.java) { source.readFrom(0, "cut") }
        assertEquals(403, refused.responseCode)
    }
}
