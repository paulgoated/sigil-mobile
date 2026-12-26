package io.github.rafaelvons.riff.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The music on this phone: what Android lists as music, and the folders someone added (see [MusicFolders]). */
object LocalMusic {
    class Songs(val tracks: List<Track>, val folders: List<MusicFolder>)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val oneAtATime = Mutex()
    private val _songs = MutableStateFlow<Songs?>(null)
    /** What the last look through the phone found, shown until the next one is done. Null before the first. */
    val songs: StateFlow<Songs?> = _songs.asStateFlow()
    private var looked = 0L
    private var lookedWith: Any? = null

    /** Looks through the phone again, unless it just did. [allowed] to read all music, or only the added folders. */
    fun refresh(context: Context, allowed: Boolean) {
        val app = context.applicationContext
        val added = MusicFolders(app)
        if (!allowed && !added.any) {
            _songs.value = Songs(emptyList(), emptyList())
            return
        }
        scope.launch {
            oneAtATime.withLock {
                val with = allowed to added.paths
                if (with == lookedWith && SystemClock.elapsedRealtime() - looked < 10_000) return@launch
                val listed = if (allowed) runCatching { scan(app) }.getOrDefault(emptyList()) else emptyList()
                fun show(more: List<PhoneSong>) { _songs.value = Songs((listed + more).map { it.track }, foldersOf(listed + more, with.second)) }
                show(added.scan(listed.mapTo(HashSet()) { it.place }, ::show))
                lookedWith = with
                looked = SystemClock.elapsedRealtime()
            }
        }
    }

    private val extensions = setOf("mp3", "flac", "m4a", "aac", "alac", "wav", "ogg", "oga", "opus", "aif", "aiff", "wma", "ape", "dsf", "dff", "mka", "amr")

    /** Android doesn't know every kind of music file, and calls playlists audio too. */
    fun isMusic(fileName: String, mime: String?): Boolean =
        fileName.substringAfterLast('.', "").lowercase() in extensions ||
            mime?.startsWith("audio/") == true && listOf("mpegurl", "scpls", "midi").none { it in mime }

    private val albumArt = android.net.Uri.parse("content://media/external/audio/albumart")

    fun contentUri(id: String): String =
        if (id.startsWith("content://")) id // from an added folder
        else ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toLongOrNull() ?: 0L).toString()

    /** FLAC, MP3, AAC… from the file extension, or the MIME type when there's none. */
    fun formatOf(fileName: String?, mime: String?): String {
        val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return when (ext) {
            "flac" -> "FLAC"
            "mp3" -> "MP3"
            "m4a", "aac", "mp4" -> if (mime?.contains("alac") == true) "ALAC" else "AAC"
            "alac" -> "ALAC"
            "wav" -> "WAV"
            "ogg", "oga" -> "OGG"
            "opus" -> "Opus"
            "aif", "aiff" -> "AIFF"
            "wma" -> "WMA"
            "ape" -> "APE"
            "dsf", "dff" -> "DSD"
            else -> mime?.substringAfter('/')?.removePrefix("x-")?.uppercase() ?: "Audio"
        }
    }

    private fun scan(context: Context): List<PhoneSong> {
        val out = mutableListOf<PhoneSong>()
        val byVolume = Build.VERSION.SDK_INT >= 29
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.MIME_TYPE,
        ) + if (byVolume) arrayOf(MediaStore.MediaColumns.VOLUME_NAME, MediaStore.MediaColumns.RELATIVE_PATH)
        else @Suppress("DEPRECATION") arrayOf(MediaStore.MediaColumns.DATA)
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 30000"
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        )?.use { c ->
            val id = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val title = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val album = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val duration = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val fileName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val mime = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
            while (c.moveToNext()) {
                val artistName = c.getString(artist)?.takeIf { it != "<unknown>" } ?: "Unknown artist"
                val file = c.getString(fileName).orEmpty()
                val at = projection.size
                val folder = if (byVolume) {
                    val volume = c.getString(at - 2)?.takeIf { it != MediaStore.VOLUME_EXTERNAL_PRIMARY }?.uppercase() ?: "primary"
                    "$volume:${c.getString(at - 1).orEmpty().trim('/')}"
                } else c.getString(at - 1)?.let { folderFromPath(it.substringBeforeLast('/')) } ?: "primary:"
                val track = Track(
                    id = c.getLong(id).toString(),
                    source = Source.LOCAL,
                    title = c.getString(title) ?: "Untitled",
                    artist = artistName,
                    album = c.getString(album),
                    duration = c.getLong(duration) / 1000.0,
                    artwork = ContentUris.withAppendedId(albumArt, c.getLong(albumId)).toString(),
                    format = formatOf(file, c.getString(mime)),
                )
                out += PhoneSong(track, folder, file)
            }
        }
        return out
    }
}
