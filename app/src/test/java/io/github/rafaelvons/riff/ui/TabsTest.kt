package io.github.rafaelvons.riff.ui

import android.content.ComponentName
import android.content.Intent
import androidx.media3.session.MediaSessionService
import io.github.rafaelvons.riff.playback.PlaybackService
import org.robolectric.Robolectric
import androidx.media3.session.MediaSession
import io.github.rafaelvons.riff.playback.toMediaItem
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performScrollToIndex
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import io.github.rafaelvons.riff.MainActivity
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The whole app: tabs keep what you did on them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SigilApp::class, qualifiers = "w360dp-h740dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabsTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val app get() = RuntimeEnvironment.getApplication() as SigilApp

    private fun tab(name: String) {
        compose.onNode(hasText(name) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab))
            .performClick().assertIsSelected()
    }

    private fun save(name: String) {
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val picture = compose.runOnIdle { drawn(view) }
        File("build/tabs/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun check(glass: Boolean) {
        app.settings.updateGlass(glass)
        repeat(30) { app.library.toggleFavorite(Track("$it", Source.LOCAL, "Song number $it", "Artist $it")) }
        app.settings.updateAutoplay(false)
        val service = Robolectric.buildService(PlaybackService::class.java).create()
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(app, PlaybackService::class.java), service.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE)),
        )
        val session = PlaybackService::class.java.getDeclaredField("session").apply { isAccessible = true }.get(service.get()) as MediaSession
        session.player.setMediaItem(Track("now", Source.LOCAL, "Lampu Teras", "Ruang Tunggu").toMediaItem().buildUpon().setUri("file:///none").build())
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            tab("Search")
            compose.onNode(hasSetTextAction()).performTextInput("lampu teras")
            save("search-$glass")
            tab("Library")
            save("library-$glass")
            // The last song can be scrolled clear of the bars.
            compose.onNode(hasScrollToNodeAction() and hasAnyDescendant(hasText("Song number", substring = true))).performScrollToIndex(30)
            val last = compose.onAllNodes(hasText("Song number", substring = true)).fetchSemanticsNodes().maxOf { it.boundsInRoot.bottom }
            val bar = compose.onNodeWithContentDescription("Next").fetchSemanticsNode().boundsInRoot.top
            assertTrue("the last song ends at $last, below the mini player at $bar", last <= bar)
            save("end-$glass")
            compose.onNode(hasText("Downloads") and isSelectable()).performClick()
            tab("Home")
            save("home-$glass")
            tab("Search")
            compose.onNode(hasSetTextAction()).assertTextContains("lampu teras")
            tab("Library")
            compose.onNode(hasText("Downloads") and isSelectable()).assertIsSelected()
            activity.recreate()
            compose.onNode(hasText("Downloads") and isSelectable()).assertIsSelected()
            tab("Search")
            compose.onNode(hasSetTextAction()).assertTextContains("lampu teras")
            compose.onNode(hasText("Lampu Teras")).performClick()
            compose.onNode(hasText("Queue")).performClick().assertIsSelected()
            save("playing-$glass")
        }
        service.destroy()
        shadowOf(Looper.getMainLooper()).idle()
        Ui.search.query = ""
    }

    @Test fun tabsKeepSearchAndFilters() = check(glass = true)
    @Test fun alsoWithoutGlass() = check(glass = false)

    @Test fun aSearchGoesOnAndTheLastOneWins() {
        val answers = mutableMapOf<String, CompletableDeferred<List<Track>?>>()
        val search = SearchState(CoroutineScope(Dispatchers.Main + Job())) { q, _ -> answers.getOrPut(q) { CompletableDeferred() }.await() }
        fun settle() = shadowOf(Looper.getMainLooper()).idle()
        search.query = "one"; search.run(); settle()
        search.query = "two"; search.run(); settle()
        assertTrue(search.loading)
        answers["one"]!!.complete(listOf(Track("1", Source.YTM, "One", "A"))); settle()
        assertTrue("the first search is over", search.loading && search.results.isEmpty())
        answers["two"]!!.complete(listOf(Track("2", Source.YTM, "Two", "A"))); settle()
        assertEquals(listOf("2"), search.results.map { it.id })
        assertFalse(search.loading)
        assertNull(search.error)
        search.query = "none"; search.run(); settle()
        answers["none"]!!.complete(emptyList()); settle()
        assertTrue(search.error!!.startsWith("No results"))
    }
}
