package io.github.rafaelvons.riff.data

import io.github.rafaelvons.riff.data.Core.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap

/** Line-by-line lyric translation. The work is in core/src/translator.rs. */
object Translator {
    /** Code and name. */
    val languages: List<Pair<String, String>> by lazy {
        Core.ask<List<List<String>>>("translator.languages").map { (code, name) -> code to name }
    }

    private val cache = ConcurrentHashMap<Pair<String, List<String>>, List<String>>()

    /** Returns one translation per input line, or null if it couldn't be matched up. */
    suspend fun translate(http: OkHttpClient, lines: List<String>, target: String): List<String>? = withContext(Dispatchers.IO) {
        cache[target to lines] ?: Core.ask<List<String>?>(
            "translator.translate", "lines" to json(lines), "target" to json(target), host = Core.AppHost(http),
        )?.also { cache[target to lines] = it }
    }
}
