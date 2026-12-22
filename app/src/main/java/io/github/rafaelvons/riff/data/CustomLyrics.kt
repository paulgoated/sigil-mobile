package io.github.rafaelvons.riff.data

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/** Lyrics you typed or synced yourself, one .lrc file per song. They win over LRCLIB. */
class CustomLyrics(context: Context) {
    private val dir = File(context.filesDir, "lyrics").apply { mkdirs() }

    private fun fileFor(track: Track): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(track.key.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.lrc")
    }

    fun get(track: Track): String? = fileFor(track).takeIf { it.exists() }?.readText()

    fun save(track: Track, text: String) {
        val f = fileFor(track)
        if (text.isBlank()) f.delete() else f.writeText(text.trim() + "\n")
    }

    fun has(track: Track) = fileFor(track).exists()
}

/** Builds LRC text from timed lines. */
fun toLrc(lines: List<LyricLine>): String = lines.joinToString("\n") { line ->
    val t = line.time
    if (t == null) line.text else {
        val m = (t / 60).toInt()
        val s = t - m * 60
        String.format(Locale.US, "[%02d:%05.2f] %s", m, s, line.text)
    }
}
