package io.github.rafaelvons.riff.data

import android.content.Context
import android.util.Log
import io.github.rafaelvons.riff.data.Core.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.File

/**
 * Favorites, history, playlists and the cached My Wave, stored as JSON in the app's files folder.
 * core/src/library.rs keeps and saves them; the flows here are copies for the screens.
 */
class Library(context: Context) {
    /** The parts a call changed. */
    @Serializable
    private data class Changed(
        val favorites: List<Track>? = null,
        val history: List<Track>? = null,
        val playlists: List<Playlist>? = null,
        val wave: List<Track>? = null,
        /** One playlist that is new or different. */
        val playlist: Playlist? = null,
        val unsaved: String? = null,
    )

    private val library = Core.libraryOpen(File(context.filesDir, "library.json").path)
    private val _favorites = MutableStateFlow<List<Track>>(emptyList())
    private val _history = MutableStateFlow<List<Track>>(emptyList())
    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    private val _wave = MutableStateFlow<List<Track>>(emptyList())
    val favorites: StateFlow<List<Track>> = _favorites.asStateFlow()
    val history: StateFlow<List<Track>> = _history.asStateFlow()
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()
    val wave: StateFlow<List<Track>> = _wave.asStateFlow()

    private val _favoriteKeys = MutableStateFlow<Set<String>>(emptySet())
    /** The keys of the favorites, to look one up quickly. */
    val favoriteKeys: StateFlow<Set<String>> = _favoriteKeys.asStateFlow()

    init { change("all") }

    @Synchronized
    private fun change(name: String, vararg args: Pair<String, JsonElement>): Changed {
        val c = CloudClient.json.decodeFromJsonElement<Changed>(Core.askLibrary(library, name, JsonObject(args.toMap())))
        c.favorites?.let { f -> _favorites.value = f; _favoriteKeys.value = f.mapTo(HashSet()) { it.key } }
        c.history?.let { _history.value = it }
        c.playlists?.let { _playlists.value = it }
        c.wave?.let { _wave.value = it }
        c.playlist?.let { p ->
            val old = _playlists.value
            _playlists.value = if (old.any { it.id == p.id }) old.map { if (it.id == p.id) p else it } else listOf(p) + old
        }
        c.unsaved?.let { Log.e("Sigil", "Couldn't save the library: $it") }
        return c
    }

    // ── favorites & history ──

    fun toggleFavorite(track: Track) { change("toggleFavorite", "track" to json(track)) }

    fun recordPlay(track: Track) { change("recordPlay", "track" to json(track)) }

    fun clearHistory() { change("clearHistory") }

    // ── playlists ──

    fun playlist(id: String): Playlist? = _playlists.value.firstOrNull { it.id == id }

    fun createPlaylist(name: String, tracks: List<Track> = emptyList()): Playlist =
        change("createPlaylist", "name" to json(name), "tracks" to json(tracks)).playlist!!

    fun renamePlaylist(id: String, name: String) { change("renamePlaylist", "id" to json(id), "name" to json(name)) }

    @Synchronized
    fun deletePlaylist(id: String) {
        change("deletePlaylist", "id" to json(id))
        _playlists.value = _playlists.value.filterNot { it.id == id }
    }

    /** Adds unless the song is already in the playlist. Returns false if it was. */
    @Synchronized
    fun addToPlaylist(id: String, track: Track): Boolean {
        val before = playlist(id)?.tracks?.size ?: return false
        return change("addToPlaylist", "id" to json(id), "track" to json(track)).playlist!!.tracks.size > before
    }

    fun removeFromPlaylist(id: String, index: Int) { change("removeFromPlaylist", "id" to json(id), "index" to json(index)) }

    fun moveInPlaylist(id: String, from: Int, to: Int) {
        change("moveInPlaylist", "id" to json(id), "from" to json(from), "to" to json(to))
    }

    // ── My Wave cache ──

    fun setWave(tracks: List<Track>) { change("setWave", "tracks" to json(tracks)) }
}
