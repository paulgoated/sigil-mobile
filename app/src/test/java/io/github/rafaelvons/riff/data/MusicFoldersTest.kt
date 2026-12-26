package io.github.rafaelvons.riff.data

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MusicFoldersTest {
    /** A phone with these files. */
    class Storage : ContentProvider() {
        private val files = listOf(
            "primary:Music/Rock/10 Ten.mp3", "primary:Music/Rock/2 Two.flac", "primary:Music/Rock/Live/Encore.opus",
            "primary:Music/Rock/cover.jpg", "primary:Music/Rock/list.m3u", "primary:Music/Pop/Song.mp3",
        )

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            val parent = DocumentsContract.getDocumentId(uri) + "/"
            val out = MatrixCursor(projection!!)
            files.filter { it.startsWith(parent) }.map { it.removePrefix(parent) }.groupBy { it.substringBefore('/') }.forEach { (name, inside) ->
                val type = if (inside.any { '/' in it }) Document.MIME_TYPE_DIR else if (name.endsWith("m3u")) "audio/x-mpegurl" else "application/octet-stream"
                out.addRow(listOf<Any>(parent + name, name, type, 5L))
            }
            return out
        }
        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    @Test fun readsAnAddedFolderAndTheFoldersInIt() {
        val authority = "com.android.externalstorage.documents"
        Robolectric.buildContentProvider(Storage::class.java).create(authority)
        val context = RuntimeEnvironment.getApplication()
        val folders = MusicFolders(context)
        assertFalse(folders.any)
        folders.add(DocumentsContract.buildTreeDocumentUri(authority, "primary:Music/Rock"))
        assertEquals(listOf("primary:Music/Rock"), folders.paths)

        var first = emptyList<PhoneSong>()
        val songs = runBlocking { folders.scan(emptySet()) { first = it } }
        assertEquals(setOf("10 Ten", "2 Two", "Encore"), first.map { it.track.title }.toSet())
        assertEquals(first.map { it.track.id }, songs.map { it.track.id })
        // The address is what plays, and what favorites remember.
        songs.forEach { assertEquals(it.track.id, LocalMusic.contentUri(it.track.id)) }

        // What's known about the files is kept, so the next look is done in one go.
        var again = false
        runBlocking { folders.scan(emptySet()) { again = true } }
        assertFalse(again)

        // Songs Android lists already aren't there twice.
        val rest = runBlocking { folders.scan(setOf("primary:music/rock/2 two.flac")) {} }
        assertEquals(setOf("10 Ten", "Encore"), rest.map { it.track.title }.toSet())

        val shown = foldersOf(songs, folders.paths)
        assertEquals(listOf("Rock" to true, "Live" to false, "Rock" to false), shown.map { it.name to it.added })
        assertEquals(listOf("2 Two", "10 Ten", "Encore"), shown[0].tracks.map { it.title })
        assertEquals(listOf("2 Two", "10 Ten"), shown[2].tracks.map { it.title })

        folders.remove("primary:Music/Rock")
        assertFalse(folders.any)
    }

    @Test fun namesFolders() {
        assertEquals("primary:Music/Rock", folderFromPath("/storage/emulated/0/Music/Rock"))
        assertEquals("1234-ABCD:Music", folderFromPath("/storage/1234-ABCD/Music"))
        assertEquals("primary:", folderFromPath("/storage/emulated/0"))
        assertNull(folderFromPath("/system/media"))
        val card = MusicFolder("1234-ABCD:", emptyList())
        assertEquals("Memory card" to "", card.name to card.parent)
        val rock = MusicFolder("primary:Music/Rock", emptyList())
        assertEquals("Rock" to "Phone storage/Music", rock.name to rock.parent)
    }

    @Test fun aFolderIsNotOneThatStartsWithItsName() {
        fun song(folder: String) = PhoneSong(Track(folder, Source.LOCAL, folder, ""), folder, "a.mp3")
        val chosen = foldersOf(listOf(song("primary:Music"), song("primary:Musicals"), song("primary:Music/Rock")), listOf("primary:Music")).first()
        assertTrue(chosen.added)
        assertEquals(listOf("primary:Music", "primary:Music/Rock"), chosen.tracks.map { it.id })
    }
}
