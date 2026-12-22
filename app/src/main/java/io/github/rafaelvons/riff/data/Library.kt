package io.github.rafaelvons.riff.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.util.UUID

/** Favorites, history, playlists and the cached My Wave, stored as JSON in the app's files folder. */
class Library(context: Context) {
    @Serializable
    private data class Store(
        val favorites: List<Track> = emptyList(),
        val history: List<Track> = emptyList(),
        val playlists: List<Playlist> = emptyList(),
        val wave: List<Track> = emptyList(),
    )

    private val file = File(context.filesDir, "library.json")
    private val _favorites = MutableStateFlow<List<Track>>(emptyList())
    private val _history = MutableStateFlow<List<Track>>(emptyList())
    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    private val _wave = MutableStateFlow<List<Track>>(emptyList())
    val favorites: StateFlow<List<Track>> = _favorites.asStateFlow()
    val history: StateFlow<List<Track>> = _history.asStateFlow()
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()
    val wave: StateFlow<List<Track>> = _wave.asStateFlow()

    init {
        runCatching { CloudClient.json.decodeFromString<Store>(file.readText()) }.getOrNull()?.let {
            _favorites.value = it.favorites
            _history.value = it.history
            _playlists.value = it.playlists
            _wave.value = it.wave
        } ?: loadLeniently()
    }

    /** Reads song by song, skipping any this version doesn't know (e.g. written by another build). */
    private fun loadLeniently() {
        val root = runCatching { CloudClient.json.parseToJsonElement(file.readText()).jsonObject }.getOrNull() ?: return
        fun tracks(e: JsonElement?): List<Track> = (e as? JsonArray).orEmpty()
            .mapNotNull { runCatching { CloudClient.json.decodeFromJsonElement(Track.serializer(), it) }.getOrNull() }
            .filter { it.source != Source.LOCAL || it.id.all(Char::isDigit) }
        _favorites.value = tracks(root["favorites"])
        _history.value = tracks(root["history"])
        _wave.value = tracks(root["wave"])
        _playlists.value = (root["playlists"] as? JsonArray).orEmpty().mapNotNull { p ->
            val o = p as? JsonObject ?: return@mapNotNull null
            val id = (o["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            Playlist(id, (o["name"] as? JsonPrimitive)?.content ?: "Playlist", tracks(o["tracks"]),
                (o["created"] as? JsonPrimitive)?.content?.toLongOrNull() ?: System.currentTimeMillis())
        }
    }

    // ── favorites & history ──

    fun isFavorite(track: Track) = _favorites.value.any { it.key == track.key }

    @Synchronized
    fun toggleFavorite(track: Track) {
        _favorites.value = if (isFavorite(track)) _favorites.value.filterNot { it.key == track.key }
        else listOf(track) + _favorites.value
        save()
    }

    @Synchronized
    fun recordPlay(track: Track) {
        _history.value = (listOf(track) + _history.value.filterNot { it.key == track.key }).take(200)
        save()
    }

    @Synchronized
    fun clearHistory() {
        _history.value = emptyList()
        save()
    }

    // ── playlists ──

    fun playlist(id: String): Playlist? = _playlists.value.firstOrNull { it.id == id }

    @Synchronized
    fun createPlaylist(name: String, tracks: List<Track> = emptyList()): Playlist {
        val p = Playlist(UUID.randomUUID().toString(), name.trim().ifEmpty { "New playlist" }, tracks.distinctBy { it.key })
        _playlists.value = listOf(p) + _playlists.value
        save()
        return p
    }

    @Synchronized
    fun renamePlaylist(id: String, name: String) = updatePlaylist(id) { it.copy(name = name.trim().ifEmpty { it.name }) }

    @Synchronized
    fun deletePlaylist(id: String) {
        _playlists.value = _playlists.value.filterNot { it.id == id }
        save()
    }

    /** Adds unless the song is already in the playlist. Returns false if it was. */
    @Synchronized
    fun addToPlaylist(id: String, track: Track): Boolean {
        val p = playlist(id) ?: return false
        if (p.tracks.any { it.key == track.key }) return false
        updatePlaylist(id) { it.copy(tracks = it.tracks + track) }
        return true
    }

    @Synchronized
    fun removeFromPlaylist(id: String, index: Int) = updatePlaylist(id) {
        it.copy(tracks = it.tracks.filterIndexed { i, _ -> i != index })
    }

    @Synchronized
    fun moveInPlaylist(id: String, from: Int, to: Int) = updatePlaylist(id) {
        if (from !in it.tracks.indices || to !in it.tracks.indices) it
        else it.copy(tracks = it.tracks.toMutableList().apply { add(to, removeAt(from)) })
    }

    private fun updatePlaylist(id: String, change: (Playlist) -> Playlist) {
        _playlists.value = _playlists.value.map { if (it.id == id) change(it) else it }
        save()
    }

    // ── My Wave cache ──

    @Synchronized
    fun setWave(tracks: List<Track>) {
        _wave.value = tracks
        save()
    }

    private fun save() {
        val store = Store(_favorites.value, _history.value, _playlists.value, _wave.value)
        val text = CloudClient.json.encodeToString(Store.serializer(), store)
        val tmp = File(file.parentFile, "library.json.tmp")
        tmp.writeText(text)
        tmp.renameTo(file)
    }
}
