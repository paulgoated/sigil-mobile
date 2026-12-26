package io.github.rafaelvons.riff.ui

import android.Manifest
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.provider.MediaStore.Audio.Media
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.media3.session.MediaSessionService
import androidx.test.core.app.ActivityScenario
import io.github.rafaelvons.riff.MainActivity
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.playback.PlaybackService
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The music on the phone by folder, from Android's list to the songs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SigilApp::class, qualifiers = "w390dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FoldersTest {
    @get:Rule(order = 0) val drawing = NativeDrawing()
    @get:Rule(order = 1) val compose = createEmptyComposeRule()

    class MediaList : ContentProvider() {
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor {
            val out = MatrixCursor(projection!!)
            listOf(
                Triple("external_primary", "Music/Rock/", "10 Akhir.mp3"), Triple("external_primary", "Music/Rock/", "2 Lampu.flac"),
                Triple("external_primary", "Download/", "Hujan.mp3"), Triple("1234-abcd", "Lagu/Rock/", "Pantai.mp3"),
            ).forEachIndexed { i, (volume, path, file) ->
                out.addRow(projection.map { column ->
                    when (column) {
                        Media._ID -> i + 1L
                        Media.TITLE -> file.substringBefore('.')
                        Media.ARTIST -> "Artist"
                        Media.DURATION -> 180_000L
                        Media.DISPLAY_NAME -> file
                        Media.VOLUME_NAME -> volume
                        Media.RELATIVE_PATH -> path
                        else -> null
                    }
                })
            }
            return out
        }
        override fun onCreate() = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    }

    private fun settle() = repeat(10) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10); compose.waitForIdle() }

    /** Pictures of the screen, for people: app/build/folders. */
    private fun save(name: String) {
        settle()
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val picture = compose.runOnIdle { drawn(view) }
        File("build/folders/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun opensAFolder() {
        val app = RuntimeEnvironment.getApplication() as SigilApp
        app.settings.updateAutoplay(false)
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        Robolectric.buildContentProvider(MediaList::class.java).create("media")
        val service = Robolectric.buildService(PlaybackService::class.java).create()
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(app, PlaybackService::class.java), service.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE)),
        )
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            settle()
            compose.onNodeWithContentDescription("Library").performClick()
            settle()
            compose.onNodeWithText("On this phone").performClick()
            settle()
            compose.onNodeWithText("Hujan").assertExists()
            save("songs")
            compose.onNodeWithText("Folders").performClick()
            save("folders")
            compose.onNodeWithText("1 song · Memory card/Lagu").assertExists()
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("2 songs · Phone storage/Music"))
            compose.onNodeWithText("2 songs · Phone storage/Music").performClick()
            save("folder")
            compose.onNodeWithText("2 Lampu").assertExists()
            compose.onNodeWithText("Hujan").assertDoesNotExist()
            activity.recreate()
            settle()
            compose.onNodeWithText("2 Lampu").assertExists()
            compose.onNode(hasContentDescription("Back")).performClick()
            settle()
            compose.onNodeWithText("Download").assertExists() // still by folder
        }
        service.destroy()
        shadowOf(Looper.getMainLooper()).idle()
    }
}
