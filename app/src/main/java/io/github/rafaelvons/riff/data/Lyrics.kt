package io.github.rafaelvons.riff.data

import android.content.Context
import io.github.rafaelvons.riff.data.Core.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import java.io.File

@Serializable
data class LyricLine(val index: Int, val time: Double? = null, val text: String)

/** Synced lyrics from LRCLIB (lrclib.net). The work is in core/src/lyrics.rs. */
object LyricsService {
    suspend fun fetch(http: OkHttpClient, track: Track): List<LyricLine>? = withContext(Dispatchers.IO) {
        Core.ask("lyrics.fetch", "track" to json(track), host = Core.AppHost(http))
    }

    /** LRC with timestamps, or plain lines without them. */
    fun parseAny(text: String): List<LyricLine> = Core.ask("lyrics.parse", "text" to json(text))
}

/** Builds LRC text from timed lines. */
fun toLrc(lines: List<LyricLine>): String = Core.ask("lyrics.toLrc", "lines" to json(lines))

/** Lyrics you typed or synced yourself, one .lrc file per song. They win over LRCLIB. */
class CustomLyrics(context: Context) {
    private val folder = "folder" to json(File(context.filesDir, "lyrics").path)

    fun get(track: Track): String? = Core.ask("ownLyrics.get", folder, "track" to json(track))

    /** Blank text removes the song's lyrics. */
    fun save(track: Track, text: String) {
        Core.ask<Unit?>("ownLyrics.save", folder, "track" to json(track), "text" to json(text))
    }

    fun has(track: Track): Boolean = Core.ask("ownLyrics.has", folder, "track" to json(track))
}
