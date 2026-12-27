package io.github.rafaelvons.riff.ui

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.runtime.MutableDoubleState
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.test.core.app.ActivityScenario
import io.github.rafaelvons.riff.MainActivity
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Library
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.playback.PlaybackService
import io.github.rafaelvons.riff.playback.PlayerConnection
import io.github.rafaelvons.riff.playback.toMediaItem
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Not a test: how much work the screens are. Runs with SIGIL_SPEED=1 and prints "SPEED" lines: middle, 95 %, changes put together. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SigilApp::class, qualifiers = "w390dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiSpeed {
    @get:Rule(order = 0) val drawing = NativeDrawing()
    @get:Rule(order = 1) val compose = createEmptyComposeRule()
    private val app get() = RuntimeEnvironment.getApplication() as SigilApp

    private fun composed() = Recomposer.runningRecomposers.value.sumOf { it.changeCount }
    private fun idle() { shadowOf(Looper.getMainLooper()).idle(); compose.waitForIdle() }

    private fun measure(name: String, warmup: Int, times: Int, run: (Int) -> Unit) {
        repeat(warmup) { run(it) }
        val before = composed()
        val took = LongArray(times) { i -> val at = System.nanoTime(); run(warmup + i); System.nanoTime() - at }.sorted()
        println("SPEED ui | $name | ${"%.2f".format(took[times / 2] / 1e6)} | ${"%.2f".format(took[times * 95 / 100] / 1e6)} | ${"%.2f".format((composed() - before) / times.toDouble())}")
    }

    @Test fun screens() {
        assumeTrue(System.getenv("SIGIL_SPEED") == "1")
        app.settings.updateAutoplay(false)
        val songs = List(2000) { Track("$it", Source.LOCAL, "Song number $it", "Artist $it") }
        // All at once, as an import does.
        val file = java.io.File(app.filesDir, "library.json")
        file.writeText("""{"favorites":${io.github.rafaelvons.riff.data.Core.json(songs)},"history":${io.github.rafaelvons.riff.data.Core.json(songs.take(50))}}""")
        SigilApp::class.java.getDeclaredField("library").apply { isAccessible = true }.set(app, Library(app))

        val service = Robolectric.buildService(PlaybackService::class.java).create()
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(app, PlaybackService::class.java), service.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE)),
        )
        val session = PlaybackService::class.java.getDeclaredField("session").apply { isAccessible = true }.get(service.get()) as MediaSession
        session.player.setMediaItem(songs[1].copy(duration = 200.0).toMediaItem().buildUpon().setUri("file:///none").build())

        measure("open the app's screen", 5, 15) { ActivityScenario.launch(MainActivity::class.java).use { idle() } }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idle()
            compose.onNode(hasContentDescription("Library") and androidx.compose.ui.test.isSelectable()).performClick()
            idle()
            compose.onNodeWithText("Favorites").performClick()
            idle()
            val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
            measure("tap a heart in a list of 2,000", 6, 20) {
                compose.runOnIdle { app.library.toggleFavorite(songs[it / 2 + 100]) }
                idle()
                compose.runOnIdle { drawn(view) }
            }
            val list = compose.onNode(hasScrollToNodeAction())
            list.performTouchInput { down(center) }
            measure("a frame of scrolling", 30, 90) {
                list.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, if (it / 15 % 2 == 0) -40f else 38f)) }
                compose.runOnIdle { drawn(view) }
            }
            list.performTouchInput { up() }
            idle()
            var player: PlayerConnection? = null
            scenario.onActivity { player = MainActivity::class.java.getDeclaredField("player").apply { isAccessible = true }.get(it) as PlayerConnection }
            val position = PlayerConnection::class.java.getDeclaredField("position\$delegate").apply { isAccessible = true }.get(player) as MutableDoubleState
            fun clock(name: String) = measure(name, 20, 80) {
                compose.runOnIdle { position.doubleValue = 10 + it * 0.25 }
                idle()
                compose.runOnIdle { drawn(view) }
            }
            clock("a quarter second of music, mini player")
            compose.onNodeWithText("Song number 1").performClick()
            idle()
            compose.onNodeWithContentDescription("Close").assertExists()
            clock("a quarter second of music, player")
            compose.onNodeWithContentDescription("Lyrics").performClick()
            idle()
            clock("a quarter second of music, lyrics")
        }
    }
}
