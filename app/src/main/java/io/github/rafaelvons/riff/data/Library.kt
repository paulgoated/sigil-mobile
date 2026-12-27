package io.github.rafaelvons.riff.data

import android.content.Context
import android.util.Log
import io.github.rafaelvons.riff.data.Core.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.util.concurrent.FutureTask

/**
 * Favorites, history, playlists and the cached My Wave, stored as JSON in the app's files folder.
 * core/src/library.rs keeps them, and saves them a moment after a change; the flows here are copies for the screens.
 */
class Library(context: Context) {
    @Serializable
    private class All(
        val favorites: List<Track> = emptyList(), val history: List<Track> = emptyList(),
        val playlists: List<Playlist> = emptyList(), val wave: List<Track> = emptyList(),
    )

    /** What became of a list: the places in [out] went, then the song came in at [put], and what's past [keep] went too. */
    @Serializable
    private class Edit(val out: List<Int> = emptyList(), val put: Int? = null, val keep: Int? = null)

    @Serializable
    private class Changed(val edit: Edit? = null, val name: String? = null, val playlist: Playlist? = null, val unsaved: String? = null)

    /** The library as it was when the app started. */
    private class Opened(val library: Long, all: All) {
        val favorites = MutableStateFlow(all.favorites)
        val favoriteKeys = MutableStateFlow<Set<String>>(all.favorites.mapTo(HashSet()) { it.key })
        val history = MutableStateFlow(all.history)
        val playlists = MutableStateFlow(all.playlists)
        val wave = MutableStateFlow(all.wave)
    }

    /** Read while the app gets the rest ready. Whoever needs it first waits for what's left of it. */
    private val opening = FutureTask {
        val library = Core.libraryOpen(File(context.filesDir, "library.json").path)
        Opened(library, Core.askLibrary(library, "all"))
    }.also { Thread(it, "library").start() }
    private val open: Opened by lazy { opening.get() }

    val favorites: StateFlow<List<Track>> get() = open.favorites
    val history: StateFlow<List<Track>> get() = open.history
    val playlists: StateFlow<List<Playlist>> get() = open.playlists
    val wave: StateFlow<List<Track>> get() = open.wave
    /** The keys of the favorites, to look one up quickly. */
    val favoriteKeys: StateFlow<Set<String>> get() = open.favoriteKeys

    private fun change(name: String, vararg args: Pair<String, JsonElement>): Changed {
        val c = Core.askLibrary<Changed>(open.library, name, *args)
        c.unsaved?.let { Log.e("Sigil", "Couldn't save the library: $it") }
        return c
    }

    /** The songs that stay are the same objects, so lists on the screen only touch what's new. [song] is what comes in. */
    private fun List<Track>.after(edit: Edit?, song: Track?): List<Track> {
        if (edit == null || edit.out.isEmpty() && edit.put == null) return this
        val new = ArrayList<Track>(size + 1)
        forEachIndexed { i, t -> if (i !in edit.out) new += t }
        if (edit.put != null && song != null) new.add(edit.put, song)
        return if (edit.keep != null && new.size > edit.keep) new.subList(0, edit.keep).toList() else new
    }

    private fun update(id: String, change: (Playlist) -> Playlist) {
        open.playlists.value = open.playlists.value.map { if (it.id == id) change(it) else it }
    }

    /** Writes what isn't written yet. Waits for it, so not on the main thread. */
    fun flush() { change("flush") }

    // ── favorites & history ──

    @Synchronized
    fun toggleFavorite(track: Track) {
        val edit = change("toggleFavorite", "track" to json(track)).edit
        open.favorites.value = open.favorites.value.after(edit, track)
        open.favoriteKeys.value = if (edit?.put != null) open.favoriteKeys.value + track.key else open.favoriteKeys.value - track.key
    }

    @Synchronized
    fun recordPlay(track: Track) {
        open.history.value = open.history.value.after(change("recordPlay", "track" to json(track)).edit, track)
    }

    @Synchronized
    fun clearHistory() {
        change("clearHistory")
        open.history.value = emptyList()
    }

    // ── playlists ──

    fun playlist(id: String): Playlist? = playlists.value.firstOrNull { it.id == id }

    @Synchronized
    fun createPlaylist(name: String, tracks: List<Track> = emptyList()): Playlist {
        val new = change("createPlaylist", "name" to json(name), "tracks" to json(tracks)).playlist!!
        open.playlists.value = listOf(new) + open.playlists.value
        return new
    }

    @Synchronized
    fun renamePlaylist(id: String, name: String) {
        change("renamePlaylist", "id" to json(id), "name" to json(name)).name?.let { now -> update(id) { it.copy(name = now) } }
    }

    @Synchronized
    fun deletePlaylist(id: String) {
        change("deletePlaylist", "id" to json(id))
        open.playlists.value = open.playlists.value.filterNot { it.id == id }
    }

    /** Adds unless the song is already in the playlist. Returns false if it was. */
    @Synchronized
    fun addToPlaylist(id: String, track: Track): Boolean {
        val edit = change("addToPlaylist", "id" to json(id), "track" to json(track)).edit
        update(id) { it.copy(tracks = it.tracks.after(edit, track)) }
        return edit?.put != null
    }

    @Synchronized
    fun removeFromPlaylist(id: String, index: Int) {
        val edit = change("removeFromPlaylist", "id" to json(id), "index" to json(index)).edit
        update(id) { it.copy(tracks = it.tracks.after(edit, null)) }
    }

    @Synchronized
    fun moveInPlaylist(id: String, from: Int, to: Int) {
        val edit = change("moveInPlaylist", "id" to json(id), "from" to json(from), "to" to json(to)).edit
        update(id) { it.copy(tracks = it.tracks.after(edit, it.tracks.getOrNull(from))) }
    }

    // ── My Wave cache ──

    @Synchronized
    fun setWave(tracks: List<Track>) {
        change("setWave", "tracks" to json(tracks))
        open.wave.value = tracks
    }
}
