package io.github.rafaelvons.riff.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

data class LyricLine(val index: Int, val time: Double?, val text: String)

/** Synced lyrics from LRCLIB (lrclib.net). */
object LyricsService {
    @Serializable
    private data class Result(
        val duration: Double? = null,
        val syncedLyrics: String? = null,
        val plainLyrics: String? = null,
        val instrumental: Boolean? = null,
    )

    suspend fun fetch(http: OkHttpClient, track: Track): List<LyricLine>? = withContext(Dispatchers.IO) {
        val title = cleanTitle(track.title)
        val artist = cleanArtist(track.artist)
        var candidates = search(http, listOf("track_name" to title, "artist_name" to artist))
        if (candidates.isEmpty()) candidates = search(http, listOf("q" to "$artist $title"))
        val target = track.duration ?: 0.0
        val best = candidates
            .filter { it.instrumental != true && (it.syncedLyrics != null || it.plainLyrics != null) }
            .sortedWith(compareBy<Result> { if (it.syncedLyrics != null) 0 else 1 }
                .thenBy { if (target > 0) kotlin.math.abs((it.duration ?: 0.0) - target) else 0.0 })
            .firstOrNull() ?: return@withContext null
        best.syncedLyrics?.takeIf { it.isNotBlank() }?.let { return@withContext parseLrc(it) }
        best.plainLyrics?.lines()?.mapIndexed { i, s -> LyricLine(i, null, s) }
    }

    private fun search(http: OkHttpClient, query: List<Pair<String, String>>): List<Result> {
        val b = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
        query.forEach { (k, v) -> b.addQueryParameter(k, v) }
        val req = Request.Builder().url(b.build()).header("User-Agent", "Sigil Android (https://github.com/paulgoated/sigil-mobile)").build()
        return runCatching {
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) emptyList()
                else CloudClient.json.decodeFromString<List<Result>>(r.body?.string().orEmpty())
            }
        }.getOrDefault(emptyList())
    }

    /** LRC with timestamps, or plain lines without them. */
    fun parseAny(text: String): List<LyricLine> {
        val timed = parseLrc(text)
        if (timed.isNotEmpty()) return timed
        return text.lines().mapIndexed { i, s -> LyricLine(i, null, s) }
    }

    private val stamp = Regex("""\[(\d{1,2}):(\d{2}(?:[.:]\d{1,3})?)]""")

    fun parseLrc(text: String): List<LyricLine> {
        val out = mutableListOf<Pair<Double, String>>()
        for (raw in text.lines()) {
            val matches = stamp.findAll(raw).toList()
            if (matches.isEmpty()) continue
            val body = raw.substring(matches.last().range.last + 1).trim()
            for (m in matches) {
                val min = m.groupValues[1].toDoubleOrNull() ?: 0.0
                val sec = m.groupValues[2].replace(':', '.').toDoubleOrNull() ?: 0.0
                out += (min * 60 + sec) to body
            }
        }
        return out.sortedBy { it.first }.mapIndexed { i, (t, s) -> LyricLine(i, t, s.ifEmpty { "♪" }) }
    }

    fun cleanTitle(s: String): String {
        var t = s.replace(Regex("""\s*[(\[][^)\]]*(official|video|audio|lyric|visualizer|mv|hd|4k|remaster)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
        val dash = t.indexOf(" - ")
        if (dash >= 0) t = t.substring(dash + 3)
        return t.trim()
    }

    fun cleanArtist(s: String): String =
        s.replace(Regex("""(VEVO|\s*-\s*Topic|\s*Official)$""", RegexOption.IGNORE_CASE), "")
            .split(',').first().trim()
}
