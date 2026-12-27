package io.github.rafaelvons.riff.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** A search and what it found. Outlives the Search tab, so a search also goes on while you look elsewhere. */
class SearchState(
    private val scope: CoroutineScope,
    private val find: suspend (query: String, source: Source) -> List<Track>? = { q, source -> SigilApp.instance.backend()?.search(q, source) },
) {
    var query by mutableStateOf("")
    var results by mutableStateOf<List<Track>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var job: Job? = null

    fun run() {
        val q = query.trim()
        if (q.isEmpty()) return
        val source = SigilApp.instance.settings.searchSource.takeIf { it in Source.searchable } ?: Source.YTM
        job?.cancel()
        loading = true
        error = null
        job = scope.launch {
            try {
                val found = find(q, source)
                results = found.orEmpty()
                if (found == null) error = "Fill in the cloud server in Settings, or turn the server off."
                else if (found.isEmpty()) error = "No results for “$q” on ${source.label}."
            } catch (e: CancellationException) {
                throw e // a newer search took over, and says itself how it goes
            } catch (e: Exception) {
                results = emptyList()
                error = e.message ?: "Search failed."
            }
            loading = false
        }
    }

    companion object {
        /** Brings back what was typed after Android closed the app in the background. */
        val saver = Saver<SearchState, String>(save = { it.query }, restore = { q -> Ui.search.also { if (it.query.isEmpty()) it.query = q } })
    }
}
