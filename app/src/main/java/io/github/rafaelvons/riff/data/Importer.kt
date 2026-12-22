package io.github.rafaelvons.riff.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Playlists from services Sigil can't stream from (Spotify, Deezer, Apple Music, or a pasted
 * list): read the song names, then find each song on YT Music.
 */
object Importer {
    data class Wanted(val title: String, val artist: String, val seconds: Double? = null)

    /** Each song costs a search, so very long lists stop here. */
    const val MAX_SONGS = 2000

    /** Spotify's public page lists only this many songs of a playlist. */
    const val SPOTIFY_PAGE = 100

    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
    private val spotify = Regex("""open\.spotify\.com/(?:intl-[a-z-]+/)?(?:embed/)?(playlist|album|track)/([A-Za-z0-9]+)""")
    private val deezer = Regex("""deezer\.com/(?:[a-z]{2}(?:-[a-z]{2})?/)?(playlist|album|track)/(\d+)""")
    private val apple = Regex("""music\.apple\.com/[^\s]*/(playlist|album)/""")

    /** Which service a link belongs to, or null if it's not one we read here. */
    fun service(link: String): String? {
        val l = link.lowercase()
        return when {
            "spotify.com" in l || "spotify.link" in l || "spoti.fi" in l -> "Spotify"
            "deezer.com" in l || "deezer.page.link" in l || "link.deezer" in l -> "Deezer"
            "music.apple.com" in l -> "Apple Music"
            else -> null
        }
    }

    /** Reads the playlist's name and song list. */
    suspend fun read(http: OkHttpClient, link: String): Pair<String, List<Wanted>> = withContext(Dispatchers.IO) {
        val url = expand(http, link.trim())
        when {
            spotify.containsMatchIn(url) -> readSpotify(http, url)
            deezer.containsMatchIn(url) -> readDeezer(http, url)
            apple.containsMatchIn(url) -> readApple(http, url)
            else -> throw IOException("Sigil can't read that link. Try a public playlist or album link.")
        }
    }

    /** A CSV playlist export, or "Artist - Title" (or anything searchable), one per line. */
    fun parseList(text: String): List<Wanted> = parseCsv(text) ?: text.lines()
        .map { it.trim().removePrefix("-").removePrefix("•").trim() }
        .map { it.replace(Regex("""^\d+[.)]\s*"""), "") }
        .filter { it.length > 1 }
        .map { line ->
            val parts = line.split(" - ", " – ", " — ", limit = 2)
            if (parts.size == 2) Wanted(parts[1].trim(), parts[0].trim()) else Wanted(line, "")
        }

    /** Reads CSV exports by their column names, or null when the text isn't one. */
    private fun parseCsv(text: String): List<Wanted>? {
        val rows = csvRows(text.removePrefix("\uFEFF"))
        val head = rows.firstOrNull()?.map { it.trim().lowercase() } ?: return null
        val title = head.indexOfFirst { it in setOf("track name", "title", "song", "song name", "name") }
        val artist = head.indexOfFirst { it in setOf("artist name(s)", "artist name", "artist names", "artist", "artists") }
        if (title < 0 || artist < 0) return null
        val millis = head.indexOfFirst { it in setOf("track duration (ms)", "duration (ms)") }
        return rows.drop(1).mapNotNull { r ->
            val t = r.getOrNull(title)?.trim().orEmpty()
            if (t.isEmpty()) null
            else Wanted(t, r.getOrNull(artist).orEmpty().replace(';', ',').trim(), r.getOrNull(millis)?.toDoubleOrNull()?.div(1000))
        }
    }

    /** Splits CSV text; quoted fields may hold commas, line breaks and doubled quotes. */
    private fun csvRows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        fun endField() { row.add(field.toString()); field.clear() }
        fun endRow() { endField(); if (row.any { it.isNotBlank() }) rows.add(row); row = mutableListOf() }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                c == '"' && (quoted || field.isEmpty()) -> quoted = !quoted
                quoted -> field.append(c)
                c == ',' -> endField()
                c == '\n' -> endRow()
                c != '\r' -> field.append(c)
            }
            i++
        }
        endRow()
        return rows
    }

    /** Finds each song on YT Music, a few at a time. Songs that can't be found are skipped. */
    suspend fun match(device: DeviceBackend, wanted: List<Wanted>, onProgress: (done: Int, total: Int) -> Unit): List<Track> = coroutineScope {
        val gate = Semaphore(4)
        val done = AtomicInteger()
        val list = wanted.take(MAX_SONGS)
        list.map { w ->
            async(Dispatchers.IO) {
                gate.withPermit {
                    val t = runCatching { best(device, w) }.getOrNull()
                    onProgress(done.incrementAndGet(), list.size)
                    t
                }
            }
        }.awaitAll().filterNotNull().distinctBy { it.key }
    }

    private suspend fun best(device: DeviceBackend, w: Wanted): Track? {
        val query = listOf(w.artist.split(",").first(), w.title).filter { it.isNotBlank() }.joinToString(" ")
        var found = device.search(query, Source.YTM).take(6)
        if (found.isEmpty()) found = device.search(query, Source.YT).take(4)
        if (found.isEmpty()) return null
        val title = norm(w.title)
        val artist = norm(w.artist.split(",").first())
        return found.maxByOrNull { t ->
            var score = 0.0
            val tt = norm(t.title)
            if (tt == title) score += 3 else if (title.isNotEmpty() && (tt.contains(title) || title.contains(tt))) score += 2
            if (artist.isNotEmpty() && norm(t.artist).contains(artist)) score += 2
            val d = t.duration
            if (w.seconds != null && d != null) score -= (abs(d - w.seconds) / 15.0).coerceAtMost(3.0)
            score
        }
    }

    private fun norm(s: String) = s.lowercase()
        .replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), "")
        .replace(Regex("""\s*-\s*(remaster|live|radio edit).*$"""), "")
        .replace(Regex("""[^\p{L}\p{N} ]"""), "")
        .replace(Regex("""\s+"""), " ")
        .trim()

    // ───────────────────────── services ─────────────────────────

    /** Short links (spotify.link, deezer.page.link…) → the real address. */
    private fun expand(http: OkHttpClient, link: String): String {
        if (spotify.containsMatchIn(link) || deezer.containsMatchIn(link) || apple.containsMatchIn(link)) return link
        val (finalUrl, body) = get(http, link)
        listOf(spotify, deezer).forEach { r ->
            r.find(finalUrl)?.let { return "https://" + it.value }
            r.find(body)?.let { return "https://" + it.value }
        }
        return finalUrl
    }

    private fun readSpotify(http: OkHttpClient, url: String): Pair<String, List<Wanted>> {
        val m = spotify.find(url)!!
        val (_, html) = get(http, "https://open.spotify.com/embed/${m.groupValues[1]}/${m.groupValues[2]}")
        val json = Regex("""<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)?.groupValues?.get(1) ?: throw IOException("Spotify didn't share this playlist. Is it public?")
        val entity = CloudClient.json.parseToJsonElement(json).path("props", "pageProps", "state", "data", "entity") as? JsonObject
            ?: throw IOException("Spotify didn't share this playlist. Is it public?")
        val name = entity.str("name") ?: entity.str("title") ?: "Spotify playlist"
        val list = (entity["trackList"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val title = o.str("title") ?: return@mapNotNull null
            Wanted(title, (o.str("subtitle") ?: "").replace(' ', ' '), o.num("duration")?.div(1000))
        }.ifEmpty {
            // a single track link
            listOfNotNull(entity.str("title")?.let { t ->
                val artists = (entity["artists"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.str("name") }?.joinToString(", ")
                Wanted(t, artists ?: "", entity.num("duration")?.div(1000))
            })
        }
        return name to list
    }

    private fun readDeezer(http: OkHttpClient, url: String): Pair<String, List<Wanted>> {
        val m = deezer.find(url)!!
        val type = m.groupValues[1]
        val id = m.groupValues[2]
        val info = CloudClient.json.parseToJsonElement(get(http, "https://api.deezer.com/$type/$id").second).jsonObject
        info["error"]?.let { throw IOException("Deezer says this playlist isn't available.") }
        if (type == "track") return (info.str("title") ?: "Deezer") to listOf(deezerTrack(info)!!)
        val out = mutableListOf<Wanted>()
        var next: String? = "https://api.deezer.com/$type/$id/tracks?limit=200"
        while (next != null && out.size < MAX_SONGS) {
            val page = CloudClient.json.parseToJsonElement(get(http, next).second).jsonObject
            (page["data"] as? JsonArray).orEmpty().mapNotNullTo(out) { (it as? JsonObject)?.let(::deezerTrack) }
            next = page.str("next")
        }
        return (info.str("title") ?: "Deezer playlist") to out
    }

    private fun deezerTrack(o: JsonObject): Wanted? {
        val title = o.str("title") ?: return null
        val artist = (o["artist"] as? JsonObject)?.str("name") ?: ""
        return Wanted(title, artist, o.num("duration"))
    }

    private fun readApple(http: OkHttpClient, url: String): Pair<String, List<Wanted>> {
        val (_, html) = get(http, url)
        val name = Regex("""<meta property="og:title" content="([^"]+)"""").find(html)?.groupValues?.get(1)
            ?.let(::unescape)?.substringBefore(" by ")?.substringBefore(" - Apple Music") ?: "Apple Music playlist"
        val out = mutableListOf<Wanted>()
        Regex("""<script[^>]*type="application/json"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL).findAll(html).forEach { s ->
            runCatching { CloudClient.json.parseToJsonElement(s.groupValues[1]) }.getOrNull()?.let { walkApple(it, out) }
        }
        if (out.isEmpty()) throw IOException("Apple Music didn't share this playlist. Is it public?")
        return name to out.distinctBy { it.title + "|" + it.artist }
    }

    /** Song entries in Apple's page data are objects with a title and an artistName. */
    private fun walkApple(e: JsonElement, out: MutableList<Wanted>) {
        when (e) {
            is JsonObject -> {
                val title = e.str("title")
                val artist = e.str("artistName")
                if (title != null && artist != null) out += Wanted(title, artist, e.num("duration")?.div(1000))
                else e.values.forEach { walkApple(it, out) }
            }
            is JsonArray -> e.forEach { walkApple(it, out) }
            else -> {}
        }
    }

    // ───────────────────────── helpers ─────────────────────────

    private fun get(http: OkHttpClient, url: String): Pair<String, String> {
        val req = Request.Builder().url(url).header("User-Agent", UA).header("Accept-Language", "en-US,en;q=0.9").build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException(
                if (r.code == 404) "That playlist wasn't found. Is it public?" else "The service answered ${r.code}. Try again later."
            )
            return r.request.url.toString() to (r.body?.string() ?: "")
        }
    }

    private fun JsonElement.path(vararg keys: String): JsonElement? {
        var cur: JsonElement? = this
        for (k in keys) cur = (cur as? JsonObject)?.get(k)
        return cur
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun unescape(s: String) = s.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'")
}
