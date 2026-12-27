package io.github.rafaelvons.riff.ui

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.test.core.app.ActivityScenario
import io.github.rafaelvons.riff.MainActivity
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.playback.PlaybackService
import io.github.rafaelvons.riff.playback.toMediaItem
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The whole app: tabs keep what you did on them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SigilApp::class, qualifiers = "w390dp-h820dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabsTest {
    @get:Rule(order = 0) val drawing = NativeDrawing()
    @get:Rule(order = 1) val compose = createEmptyComposeRule()

    private val app get() = RuntimeEnvironment.getApplication() as SigilApp

    private fun isTab(name: String) = hasContentDescription(name) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    private fun hasTab(name: String) = compose.onAllNodes(isTab(name)).fetchSemanticsNodes().isNotEmpty()

    private fun tab(name: String) {
        // The glass search field leaves room for one other tab: the one that was open before.
        if (!hasTab(name)) compose.onNode(isTab("Home")).performClick()
        compose.onNode(isTab(name)).performClick().assertIsSelected()
    }

    /**
     * What moves is only drawn anew, never put together anew: that's what makes frames late. [start] sets something in motion.
     * Whatever it changes besides is done within the first frames.
     */
    private fun checkMotionIsLight(what: String, start: () -> Unit) {
        compose.waitForIdle()
        fun composed() = Recomposer.runningRecomposers.value.sumOf { it.changeCount }
        fun picture() = drawn((compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view)
        val atRest = composed()
        compose.mainClock.autoAdvance = false
        start()
        repeat(6) { compose.mainClock.advanceTimeByFrame(); shadowOf(Looper.getMainLooper()).idle() }
        val before = composed()
        assertTrue("nothing was counted", before > atRest)
        val first = picture()
        repeat(12) { compose.mainClock.advanceTimeByFrame(); shadowOf(Looper.getMainLooper()).idle() }
        val times = composed() - before
        assertTrue("$what didn't move", !first.sameAs(picture()))
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        assertTrue("$what is put together anew $times times in 12 frames", times <= 2)
    }

    /** Scrolling down folds the glass bar into one line, and a tap on what's left of it opens it again. */
    private fun checkFolding() {
        compose.onNode(hasScrollToNodeAction()).performTouchInput { swipeUp(startY = height * .6f, endY = height * .3f, durationMillis = 400) }
        compose.waitForIdle()
        assertTrue("the tabs are still there", !hasTab("Home") && hasTab("Library") && hasTab("Search"))
        compose.onNodeWithContentDescription("Next").assertExists()
        save("folded")
        checkMotionIsLight("the folding bar") { compose.onNode(isTab("Library")).performClick() }
        assertTrue("the tabs didn't come back", hasTab("Home"))
        compose.onNodeWithText("Song number 20").assertExists() // and it's still the same page
    }

    private fun checkMenu(mode: String) {
        compose.onAllNodes(hasContentDescription("More for Song number", substring = true))[1].performClick()
        compose.waitForIdle()
        save("menu-$mode")
        compose.onNodeWithText("Play next").assertExists()
        compose.onNodeWithText("Add to playlist").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Play next").assertDoesNotExist()
        compose.onNodeWithText("Close").performClick()
        compose.waitForIdle()
    }

    /** Pictures of the screen, for people: app/build/tabs. */
    private fun save(name: String) {
        repeat(10) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10); compose.waitForIdle() } // covers load in the background
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        val picture = compose.runOnIdle { drawn(view) }
        File("build/tabs/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Circles, in the colors of cover number [i]. */
    private fun cover(i: Int): String {
        val colors = listOf(
            listOf(0xFF2A1757, 0xFFFF7A9C, 0xFFFFB03A), listOf(0xFF7A0F16, 0xFFF2432F, 0xFF1C0508), listOf(0xFFFBF3DF, 0xFFFF8C70, 0xFF8EDFCF), listOf(0xFF0B3D66, 0xFF53D6F2, 0xFFEAF7FF),
        )[i % 4].map { it.toInt() }
        val picture = Bitmap.createBitmap(544, 544, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        with(Canvas(picture)) {
            drawColor(colors[0])
            for (k in 0 until 9) { paint.color = colors[1 + k % 2]; drawCircle((k * 197 % 544).toFloat(), (k * 131 % 544).toFloat(), 40f + k * 9, paint) }
        }
        val file = File("build/cover-$i.png").apply { outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        return "file://${file.absolutePath}"
    }

    private fun check(glass: Boolean, mode: String) {
        app.settings.updateGlass(glass)
        app.settings.tweak { it.copy(mode = mode) }
        val now = Track("now", Source.LOCAL, "Lampu Teras", "Ruang Tunggu", artwork = cover(1))
        if (app.library.favorites.value.isEmpty()) {
            val songs = List(30) { Track("$it", Source.LOCAL, "Song number $it", "Artist $it", artwork = cover(it % 4)) }
            songs.forEach(app.library::toggleFavorite)
            songs.take(6).forEach(app.library::recordPlay)
            app.library.setWave(songs.drop(8).take(12))
            app.library.createPlaylist("Malam di Selat", songs.take(5))
        }
        app.settings.updateAutoplay(false)
        val service = Robolectric.buildService(PlaybackService::class.java).create()
        shadowOf(app).setComponentNameAndServiceForBindService(
            ComponentName(app, PlaybackService::class.java), service.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE)),
        )
        val session = PlaybackService::class.java.getDeclaredField("session").apply { isAccessible = true }.get(service.get()) as MediaSession
        session.player.setMediaItem(now.toMediaItem().buildUpon().setUri("file:///none").build())
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            save("home-$mode")
            tab("Search")
            compose.onNode(hasSetTextAction()).performTextInput("lampu teras")
            save("search-$mode")
            tab("Library")
            save("library-$mode")
            compose.onNodeWithText("Favorites").performClick()
            save("favorites-$mode")
            checkMenu(mode)
            if (glass) checkFolding()

            // The last song can be scrolled clear of the bars.
            val songs = hasText("Song number", substring = true)
            compose.onNode(hasScrollToNodeAction() and hasAnyDescendant(songs)).performScrollToIndex(31)
            val end = compose.onAllNodes(songs).fetchSemanticsNodes().maxBy { it.boundsInRoot.bottom }
            val last = end.config[SemanticsProperties.Text].first().text
            val bar = compose.onNodeWithContentDescription("Next").fetchSemanticsNode().boundsInRoot.top
            assertTrue("$last ends at ${end.boundsInRoot.bottom}, below the mini player at $bar", end.boundsInRoot.bottom <= bar)
            save("favorites-end-$mode")

            // Each tab stays as it was, also when the phone is turned.
            tab("Home")
            tab("Search")
            compose.onNode(hasSetTextAction()).assertTextContains("lampu teras")
            tab("Library")
            compose.onNodeWithText(last).assertExists()
            activity.recreate()
            compose.onNodeWithText(last).assertExists()
            tab("Search")
            compose.onNode(hasSetTextAction()).assertTextContains("lampu teras")

            // The tab that's open leads back to its first page.
            tab("Library")
            compose.onNodeWithText(last).assertExists()
            tab("Library")
            compose.onNodeWithText(last).assertDoesNotExist()
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Malam di Selat"))
            compose.onNodeWithText("Malam di Selat").performClick()
            compose.onNodeWithText("5 songs").assertExists()
            save("playlist-$mode")
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Paste a playlist link").assertExists()

            tab("Sigil")
            save("sigil-$mode")
            checkMotionIsLight("the opening player") { compose.onNodeWithText("Lampu Teras").performClick() }
            compose.onNodeWithContentDescription("Close").assertExists()
            save("playing-$mode")
            checkMotionIsLight("the closing player") { compose.onNodeWithContentDescription("Close").performClick() }
            compose.onNodeWithContentDescription("Position in the song").assertDoesNotExist()
            compose.onNodeWithText("Appearance").performScrollTo().performTouchInput { click(Offset(40f, 40f)) } // the middle of that card is a color
            save("appearance-$mode")
            compose.onNodeWithText("Theme").assertExists()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("Equalizer").performScrollTo().performClick()
            save("audio-$mode")
            compose.onNodeWithText("Preamp").assertExists()
        }
        service.destroy()
        shadowOf(Looper.getMainLooper()).idle()
        Ui.search.query = ""
    }

    /**
     * One test on purpose: between tests Robolectric empties the main thread's queue, and Compose then
     * waits forever for a message of the app's background work that was in it.
     */
    @Test fun tabsKeepWhatYouDid() {
        check(glass = true, mode = "dark")
        check(glass = false, mode = "light")
    }

    /** A list can't have two rows that go by the same name. */
    @Test fun everyRowHasAKeyOfItsOwn() {
        val songs = listOf("a", "b", "a", "a#2", "a").map { Track(it, Source.YT, "", "") }
        val keys = rowKeys(songs)
        assertEquals(keys.size, keys.toSet().size)
        // Another song on top changes no other key.
        assertEquals(keys, rowKeys(listOf(Track("new", Source.YT, "", "")) + songs).drop(1))
    }
}
