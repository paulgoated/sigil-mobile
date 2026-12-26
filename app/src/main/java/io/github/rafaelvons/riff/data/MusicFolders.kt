package io.github.rafaelvons.riff.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.security.MessageDigest

/** A song on the phone and where it is: [folder] is like "primary:Music/Rock", or "1234-ABCD:Music" on a memory card. */
data class PhoneSong(val track: Track, val folder: String, val file: String) {
    val place: String get() = "$folder/$file".lowercase()
}

/** Songs in one folder, or for a folder someone [added] also those in the folders inside it. */
data class MusicFolder(val path: String, val tracks: List<Track>, val added: Boolean = false) {
    private val inside = path.substringAfter(':')
    private val storage = if (path.startsWith("primary:")) "Phone storage" else "Memory card"
    val name: String = inside.substringAfterLast('/').ifEmpty { storage }
    /** What it's in, to tell folders with the same name apart. */
    val parent: String = if (inside.isEmpty()) "" else listOf(storage, inside.substringBeforeLast('/', "")).filter { it.isNotEmpty() }.joinToString("/")
}

/** Folders with music, by name, and the songs in them by file name with 2 before 10. */
fun foldersOf(songs: List<PhoneSong>, added: List<String> = emptyList()): List<MusicFolder> {
    val digits = Regex("\\d+")
    fun order(s: String) = s.lowercase().replace(digits) { it.value.trimStart('0').padStart(12, '0') }
    val sorted = songs.map { (order(it.folder) to order(it.file)) to it }
        .sortedWith(compareBy({ it.first.first }, { it.first.second })).map { it.second }
    val chosen = added.distinct().map { root ->
        val within = if (root.endsWith(":")) root else "$root/"
        MusicFolder(root, sorted.filter { it.folder.equals(root, true) || it.folder.startsWith(within, true) }.map { it.track }, added = true)
    }
    return (chosen + sorted.groupBy { it.folder.lowercase() }.values.map { inOne -> MusicFolder(inOne.first().folder, inOne.map { it.track }) })
        .sortedWith(compareBy({ !it.added }, { order(it.name) }))
}

/** "/storage/emulated/0/Music/Rock" → "primary:Music/Rock". Null for what isn't on the shared storage. */
fun folderFromPath(path: String): String? {
    val parts = path.trim('/').split('/')
    if (parts.size < 2 || parts[0] != "storage") return null
    val (volume, from) = if (parts[1] == "emulated") "primary" to 3 else parts[1] to 2
    return "$volume:" + parts.drop(from).joinToString("/")
}

/**
 * Folders someone chose in Android's own picker. Sigil reads them itself, so they work without access to all music, and
 * also when Android leaves them out of its music list (memory cards, folders with a .nomedia file, short recordings).
 */
class MusicFolders(private val context: Context) {
    private val resolver: ContentResolver = context.contentResolver

    /** What a file says about itself. */
    @Serializable
    private data class Tags(
        val modified: Long, val title: String? = null, val artist: String? = null, val album: String? = null,
        val duration: Double? = null, val cover: String? = null,
    )

    private data class Found(val uri: Uri, val folder: String, val file: String, val mime: String?, val modified: Long)

    private val tagFile = File(context.cacheDir, "folder-tags.json")
    private val covers = File(context.cacheDir, "folder-covers")
    private val tagsFormat = MapSerializer(String.serializer(), Tags.serializer())

    /** The chosen folders. Android remembers them, together with the permission to read them. */
    private fun roots(): List<Uri> = resolver.persistedUriPermissions
        .filter { it.isReadPermission && DocumentsContract.isTreeUri(it.uri) }.sortedBy { it.persistedTime }.map { it.uri }

    val any: Boolean get() = roots().isNotEmpty()
    val paths: List<String> get() = roots().map(::pathOf)

    fun add(tree: Uri) = resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** Only stops reading it: the files stay. */
    fun remove(path: String) = roots().filter { pathOf(it) == path }.forEach {
        resolver.releasePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun pathOf(tree: Uri): String {
        val id = DocumentsContract.getTreeDocumentId(tree)
        return when {
            id.startsWith("raw:") -> folderFromPath(id.removePrefix("raw:")) ?: "primary:Download"
            tree.authority == "com.android.externalstorage.documents" -> id
            else -> "primary:" + (nameOf(tree, id) ?: "Folder") // from another app, whose ids say nothing
        }
    }

    private fun nameOf(tree: Uri, id: String): String? = runCatching {
        resolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, id), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    /**
     * The songs in the chosen folders and the folders in them, without those at a place in [known].
     * [onFound] gets them by file name first, because reading what's in new files takes a while.
     */
    suspend fun scan(known: Set<String>, onFound: (List<PhoneSong>) -> Unit): List<PhoneSong> {
        val found = LinkedHashMap<String, Found>()
        // A folder that's gone, such as on a memory card that was taken out, doesn't hold up the others.
        for (root in roots()) try { walk(root, found) } catch (e: SecurityException) { continue } catch (e: IllegalArgumentException) { continue }
        val files = found.filterKeys { it !in known }.values
        if (files.isEmpty()) return emptyList()

        val old = runCatching { CloudClient.json.decodeFromString(tagsFormat, tagFile.readText()) }.getOrDefault(emptyMap())
            .filterValues { it.cover == null || File(it.cover).exists() } // Android may have cleared the covers
        fun Found.tags(from: Map<String, Tags>) = from[uri.toString()]?.takeIf { it.modified == modified }
        if (files.all { it.tags(old) != null }) return files.map { song(it, it.tags(old)) }

        onFound(files.map { song(it, it.tags(old)) })
        val turns = Semaphore(4)
        val tags = coroutineScope {
            files.map { f -> async { f.uri.toString() to (f.tags(old) ?: turns.withPermit { ensureActive(); read(f) }) } }.awaitAll().toMap()
        }
        runCatching { tagFile.writeText(CloudClient.json.encodeToString(tagsFormat, tags)) }
        return files.map { song(it, tags[it.uri.toString()]) }
    }

    private suspend fun walk(tree: Uri, found: MutableMap<String, Found>) {
        val left = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree) to pathOf(tree)))
        while (left.isNotEmpty() && found.size < MOST_FILES) {
            currentCoroutineContext().ensureActive()
            val (id, folder) = left.removeFirst()
            val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED)
            resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val child = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2)
                    if (mime == Document.MIME_TYPE_DIR) left += child to if (folder.endsWith(":")) folder + name else "$folder/$name"
                    else if (LocalMusic.isMusic(name, mime)) {
                        val file = Found(DocumentsContract.buildDocumentUriUsingTree(tree, child), folder, name, mime, c.getLong(3))
                        found.putIfAbsent("$folder/$name".lowercase(), file)
                    }
                }
            }
        }
    }

    private fun song(f: Found, tags: Tags?) = PhoneSong(
        Track(
            id = f.uri.toString(),
            source = Source.LOCAL,
            title = tags?.title ?: f.file.substringBeforeLast('.'),
            artist = tags?.artist ?: "Unknown artist",
            album = tags?.album,
            duration = tags?.duration,
            artwork = tags?.cover?.let { Uri.fromFile(File(it)).toString() },
            format = LocalMusic.formatOf(f.file, f.mime),
        ),
        f.folder, f.file,
    )

    /** A file that can't be read keeps its name; it isn't tried again until it changes. */
    private fun read(f: Found): Tags {
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(context, f.uri)
            fun text(key: Int) = reader.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
            Tags(
                f.modified,
                text(MediaMetadataRetriever.METADATA_KEY_TITLE),
                text(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: text(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
                text(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                text(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.div(1000.0),
                reader.embeddedPicture?.let(::keepCover),
            )
        } catch (e: Exception) {
            Tags(f.modified)
        } finally {
            runCatching { reader.release() }
        }
    }

    /** Songs of an album have the same cover, which is kept once. */
    private fun keepCover(picture: ByteArray): String? = runCatching {
        val name = MessageDigest.getInstance("SHA-1").digest(picture).joinToString("") { "%02x".format(it) }
        val file = File(covers.apply { mkdirs() }, name)
        if (!file.exists()) {
            val part = File.createTempFile("cover", null, covers)
            part.writeBytes(picture)
            part.renameTo(file)
        }
        file.path
    }.getOrNull()

    private companion object {
        const val MOST_FILES = 20_000
    }
}
