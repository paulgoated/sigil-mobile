package io.github.rafaelvons.riff.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Music files already on the phone, read from MediaStore. */
object LocalMusic {
    private val albumArt = android.net.Uri.parse("content://media/external/audio/albumart")

    fun contentUri(id: String): String =
        ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id.toLongOrNull() ?: 0L).toString()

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

    suspend fun scan(context: Context): List<Track> = withContext(Dispatchers.IO) {
        val out = mutableListOf<Track>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.MIME_TYPE,
        )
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
                out += Track(
                    id = c.getLong(id).toString(),
                    source = Source.LOCAL,
                    title = c.getString(title) ?: "Untitled",
                    artist = artistName,
                    album = c.getString(album),
                    duration = c.getLong(duration) / 1000.0,
                    artwork = ContentUris.withAppendedId(albumArt, c.getLong(albumId)).toString(),
                    format = formatOf(c.getString(fileName), c.getString(mime)),
                )
            }
        }
        out
    }
}
