package io.github.rafaelvons.riff.data

import android.content.Context
import io.github.rafaelvons.riff.SigilApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * "My Wave", like Sigil on the PC: songs related to what you've been playing and liking,
 * mixed together and without the ones you played recently.
 */
class Wave(@Suppress("unused") private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _loading = MutableStateFlow(false)
    private val _error = MutableStateFlow<String?>(null)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    val error: StateFlow<String?> = _error.asStateFlow()
    private var lastRefresh = 0L

    fun refresh(force: Boolean = false) {
        val app = SigilApp.instance
        if (_loading.value) return
        val stale = System.currentTimeMillis() - lastRefresh > 30 * 60 * 1000L
        if (!force && !stale && app.library.wave.value.isNotEmpty()) return
        val backend = app.backend() ?: return
        _loading.value = true
        _error.value = null
        scope.launch {
            try {
                val history = app.library.history.value.filter { it.supportsRadio }
                val liked = app.library.favorites.value.filter { it.supportsRadio }.shuffled().take(2)
                val seeds = (history.take(3) + liked).distinctBy { it.key }.take(4)
                val lists: List<List<Track>> = if (seeds.isEmpty()) {
                    listOf(backend.search("top hits", Source.YTM))
                } else coroutineScope {
                    seeds.map { seed -> async { runCatching { backend.related(seed) }.getOrDefault(emptyList()) } }.awaitAll()
                }
                val recent = history.take(30).map { it.key }.toSet()
                val merged = interleave(lists).filter { it.key !in recent }.distinctBy { it.key }.take(30)
                if (merged.isNotEmpty()) app.library.setWave(merged)
                else if (app.library.wave.value.isEmpty()) _error.value = "Couldn't load recommendations."
                lastRefresh = System.currentTimeMillis()
            } catch (e: Exception) {
                _error.value = e.message ?: "Couldn't load recommendations."
            } finally {
                _loading.value = false
            }
        }
    }

    private fun interleave(lists: List<List<Track>>): List<Track> {
        val out = mutableListOf<Track>()
        val longest = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) for (l in lists) l.getOrNull(i)?.let(out::add)
        return out
    }
}
