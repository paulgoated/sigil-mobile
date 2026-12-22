@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.data

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.playback.Streams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Songs saved to the phone for offline listening. Files live in the app's private storage. */
class Downloads(private val context: Context) {
    @Serializable
    private data class Entry(val track: Track, val file: String, val size: Long, val at: Long)

    private val dir = File(context.filesDir, "downloads").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    private val _message = MutableStateFlow<String?>(null)

    /** Downloaded songs, newest first. */
    val tracks = MutableStateFlow<List<Track>>(emptyList())
    /** key → 0..1 while downloading. */
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()
    /** Last error or confirmation, for a small banner. */
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        val list = runCatching { CloudClient.json.decodeFromString<List<Entry>>(indexFile.readText()) }.getOrDefault(emptyList())
            .filter { File(it.file).exists() }
        _entries.value = list
        tracks.value = list.map { it.track }
    }

    fun clearMessage() { _message.value = null }

    fun isDownloaded(track: Track) = _entries.value.any { it.track.key == track.key }

    fun fileFor(track: Track): File? = _entries.value.firstOrNull { it.track.key == track.key }?.file?.let(::File)?.takeIf { it.exists() }

    val totalBytes: Long get() = _entries.value.sumOf { it.size }

    fun download(track: Track) {
        if (track.source == Source.LOCAL || isDownloaded(track) || jobs.containsKey(track.key)) return
        val backend = SigilApp.instance.backend() ?: run {
            _message.value = "Fill in the cloud server in Settings, or turn the server off."
            return
        }
        jobs[track.key] = scope.launch {
            val tmp = File(dir, "${System.nanoTime()}.part")
            try {
                setProgress(track.key, 0f)
                val source = Streams.factory(context).createDataSource()
                source.open(DataSpec(Uri.parse(backend.streamUri(track))))
                // rough size for the progress bar when the stream doesn't say (≈160 kbps)
                val expected = ((track.duration ?: 210.0) * 20_000).toLong()
                var written = 0L
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (isActive) {
                        val n = source.read(buf, 0, buf.size)
                        if (n == C.RESULT_END_OF_INPUT) break
                        out.write(buf, 0, n)
                        written += n
                        setProgress(track.key, (written.toFloat() / expected).coerceAtMost(0.97f))
                    }
                }
                source.close()
                if (written < 50_000) throw IllegalStateException("The download came back empty.")
                val final = File(dir, "${track.key.hashCode().toUInt()}-${System.currentTimeMillis()}.audio")
                tmp.renameTo(final)
                addEntry(Entry(track, final.absolutePath, written, System.currentTimeMillis()))
                _message.value = "Downloaded “${track.title}”."
            } catch (e: Exception) {
                tmp.delete()
                _message.value = "Couldn't download “${track.title}”: ${e.message ?: "unknown error"}"
            } finally {
                jobs.remove(track.key)
                _progress.value = _progress.value - track.key
            }
        }
    }

    fun cancel(track: Track) {
        jobs.remove(track.key)?.cancel()
        _progress.value = _progress.value - track.key
    }

    @Synchronized
    fun remove(track: Track) {
        _entries.value.filter { it.track.key == track.key }.forEach { File(it.file).delete() }
        _entries.value = _entries.value.filterNot { it.track.key == track.key }
        saveIndex()
    }

    private fun setProgress(key: String, p: Float) {
        _progress.value = _progress.value + (key to p)
    }

    @Synchronized
    private fun addEntry(e: Entry) {
        _entries.value = listOf(e) + _entries.value.filterNot { it.track.key == e.track.key }
        saveIndex()
    }

    private fun saveIndex() {
        tracks.value = _entries.value.map { it.track }
        indexFile.writeText(CloudClient.json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Entry.serializer()), _entries.value))
    }
}
