package io.github.rafaelvons.riff.data

import io.github.rafaelvons.riff.data.Core.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient

/**
 * Playlists from services Sigil can't stream from (Spotify, Deezer, Apple Music, or a pasted
 * list): read the song names, then find each song on YT Music. The work is in core/src/importer.rs.
 */
object Importer {
    @Serializable
    data class Wanted(val title: String, val artist: String, val seconds: Double? = null)

    @Serializable
    private data class Read(val name: String, val songs: List<Wanted>)

    /** Each song costs a search, so very long lists stop here. Same as in the core. */
    const val MAX_SONGS = 2000

    /** Spotify's public page lists only this many songs of a playlist. */
    const val SPOTIFY_PAGE = 100

    /** Which service a link belongs to, or null if it's not one we read here. */
    fun service(link: String): String? = Core.ask("importer.service", "link" to json(link))

    /** Reads the playlist's name and song list. */
    suspend fun read(http: OkHttpClient, link: String): Pair<String, List<Wanted>> = withContext(Dispatchers.IO) {
        val r = Core.ask<Read>("importer.read", "link" to json(link), host = Core.AppHost(http))
        r.name to r.songs
    }

    /** A CSV playlist export, or "Artist - Title" (or anything searchable), one per line. */
    fun parseList(text: String): List<Wanted> = Core.ask("importer.parseList", "text" to json(text))

    /** Finds each song on YT Music, a few at a time. Songs that can't be found are skipped. */
    suspend fun match(http: OkHttpClient, device: Backend, wanted: List<Wanted>, onProgress: (done: Int, total: Int) -> Unit): List<Track> =
        withContext(Dispatchers.IO) {
            Core.ask("importer.match", "wanted" to json(wanted), host = Core.AppHost(http, device, onProgress))
        }
}
