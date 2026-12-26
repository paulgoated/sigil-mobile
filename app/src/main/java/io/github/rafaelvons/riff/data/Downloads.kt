@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.data

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.playback.Streams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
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

    /** Songs with a file, by key. */
    @Volatile private var byKey = emptyMap<String, Entry>()
    /** The keys of the downloaded songs. */
    private val _keys = MutableStateFlow<Set<String>>(emptySet())
    val keys: StateFlow<Set<String>> = _keys.asStateFlow()
    /** Downloads that turned out not to play. They're streamed until the app starts again. */
    private val damaged = ConcurrentHashMap.newKeySet<String>()
    /** "Download all" would otherwise start hundreds at once, which YouTube takes for a bot. */
    private val turns = Semaphore(3)

    init {
        // What was left of downloads when the app closed.
        dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
        val list = runCatching { CloudClient.json.decodeFromString<List<Entry>>(indexFile.readText()) }.getOrDefault(emptyList())
            .filter { File(it.file).exists() }
        _entries.value = list
        publish()
    }

    private fun publish() {
        byKey = _entries.value.associateBy { it.track.key }
        _keys.value = byKey.keys
        tracks.value = _entries.value.map { it.track }
    }

    fun clearMessage() { _message.value = null }

    fun isDownloaded(track: Track) = track.key in byKey

    fun fileFor(track: Track): File? =
        byKey[track.key]?.takeIf { track.key !in damaged }?.let { File(it.file) }?.takeIf { it.exists() }

    fun markDamaged(track: Track) { damaged += track.key }

    val totalBytes: Long get() = _entries.value.sumOf { it.size }

    fun download(track: Track) {
        if (track.source == Source.LOCAL || isDownloaded(track) || jobs.containsKey(track.key)) return
        if (SigilApp.instance.backend() == null) {
            _message.value = "Fill in the cloud server in Settings, or turn the server off."
            return
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val tmp = File(dir, "${System.nanoTime()}.part")
            try {
                setProgress(track.key, 0f)
                turns.withPermit {
                    val written = fetch(track, tmp)
                    val final = File(dir, "${track.key.hashCode().toUInt()}-${System.currentTimeMillis()}.audio")
                    if (!tmp.renameTo(final)) throw IOException("The file couldn't be saved.")
                    damaged -= track.key
                    addEntry(Entry(track, final.absolutePath, written, System.currentTimeMillis()))
                }
                _message.value = "Downloaded “${track.title}”."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.value = "Couldn't download “${track.title}”: ${e.message ?: "unknown error"}"
            } finally {
                tmp.delete()
                // Cancelled and started again: the progress is the new one's.
                if (jobs.remove(track.key, coroutineContext.job)) _progress.update { it - track.key }
            }
        }
        if (jobs.putIfAbsent(track.key, job) == null) job.start() else job.cancel()
    }

    /** Saves the song in [file] and returns its size. */
    private suspend fun fetch(track: Track, file: File): Long {
        val source = Streams.factory(context, keep = false).createDataSource()
        var written = 0L
        try {
            source.open(DataSpec(Uri.parse(Streams.uri(track))))
            // rough size for the progress bar when the stream doesn't say (≈160 kbps)
            val expected = ((track.duration ?: 210.0) * 20_000).toLong()
            var shown = 0f
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    // A cancelled download must not count as a finished one.
                    currentCoroutineContext().ensureActive()
                    val n = source.read(buf, 0, buf.size)
                    if (n == C.RESULT_END_OF_INPUT) break
                    out.write(buf, 0, n)
                    written += n
                    val part = (written.toFloat() / expected).coerceAtMost(0.97f)
                    if (part - shown >= 0.02f) { shown = part; setProgress(track.key, part) }
                }
            }
        } finally {
            runCatching { source.close() }
        }
        if (written < 50_000) throw IOException("The download came back empty.")
        return written
    }

    fun cancel(track: Track) {
        jobs.remove(track.key)?.cancel()
        _progress.update { it - track.key }
    }

    @Synchronized
    fun remove(track: Track) {
        _entries.value.filter { it.track.key == track.key }.forEach { File(it.file).delete() }
        _entries.value = _entries.value.filterNot { it.track.key == track.key }
        saveIndex()
    }

    private fun setProgress(key: String, p: Float) {
        _progress.update { it + (key to p) }
    }

    @Synchronized
    private fun addEntry(e: Entry) {
        _entries.value = listOf(e) + _entries.value.filterNot { it.track.key == e.track.key }
        saveIndex()
    }

    private fun saveIndex() {
        publish()
        indexFile.writeText(CloudClient.json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Entry.serializer()), _entries.value))
    }
}
