package io.github.rafaelvons.riff.ui

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Appearance
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.playback.PlaybackService
import io.github.rafaelvons.riff.playback.PlayerConnection
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Nothing on Now Playing may be cut off or overlap, whatever the size of the window. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SigilApp::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NowPlayingLayoutTest {
    private val compose = createComposeRule()

    private val screen = object : ExternalResource() {
        override fun before() {
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(screen).around(compose)

    private lateinit var service: ServiceController<PlaybackService>
    private lateinit var player: PlayerConnection

    @Before fun start() {
        val app = RuntimeEnvironment.getApplication() as SigilApp
        app.settings.updateAutoplay(false)
        service = Robolectric.buildService(PlaybackService::class.java).create()
        val session = PlaybackService::class.java.getDeclaredField("session").apply { isAccessible = true }
            .get(service.get()) as androidx.media3.session.MediaSession
        player = PlayerConnection(app, session.token)
        settle()
        val track = Track("1", Source.LOCAL, TITLE, "Ruang Tunggu")
        // Own lyrics, so nothing is looked up. The song stands at the seventh line.
        app.customLyrics.save(track, (0..11).joinToString("\n") {
            if (it < 7) "[00:00.0$it]${if (it == 6) CURRENT else "hujan turun $it"}" else "[01:%02d.00]tanpa banyak kata %d".format(it, it)
        })
        player.play(listOf(track), 0)
        settle()
        assertEquals(TITLE, player.current?.title)
    }

    /** Not a check, but pictures of glass on a dark and a light cover. */
    private fun onCover(name: String, dark: Boolean) {
        val picture = Bitmap.createBitmap(544, 544, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        with(Canvas(picture)) {
            drawColor(if (dark) 0xFF2A1757.toInt() else 0xFFFBF3DF.toInt())
            val colors = if (dark) listOf(0xFFFF7A9C, 0xFFFFB03A, 0xFF53D6F2, 0xFF07060F) else listOf(0xFFFFCF4A, 0xFFFF8C70, 0xFF8EDFCF, 0xFFFFB7D5)
            for (i in 0 until 40) { paint.color = colors[i % 4].toInt(); drawCircle((i * 97 % 544).toFloat(), (i * 61 % 544).toFloat(), if (dark) 22f else 60f, paint) }
        }
        val file = File("build/cover-$dark.png")
        file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        player.play(listOf(Track("2", Source.LOCAL, "Lampu Teras", "Ruang Tunggu", artwork = "file://${file.absolutePath}")), 0)
        settle()
        show(name, dark = dark)
        repeat(20) { settle(); compose.waitForIdle() }
        save(name)
        compose.onNodeWithText("Queue").performClick()
        compose.waitForIdle()
        save("$name-queue")
        for (t in TABS) assertTrue(compose.onNodeWithText(t).bounds().width > 20.dp)
    }

    @Test @Config(qualifiers = "w360dp-h740dp-xhdpi") fun darkCover() = onCover("cover-dark", dark = true)
    @Test @Config(qualifiers = "w360dp-h740dp-xhdpi") fun lightCover() = onCover("cover-light", dark = false)
    @Test @Config(qualifiers = "w740dp-h340dp-land-xhdpi") fun landscapeCover() = onCover("cover-land", dark = true)

    private fun settle() = repeat(20) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) }

    @After fun stop() {
        player.release()
        service.destroy()
        settle()
    }

    private fun show(name: String, font: Float = 1f, ui: Float = 1f, dark: Boolean = true) {
        val (look, _) = buildLook(Appearance(), dark, Color(0xFFB9A3FF), null)
        compose.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(
                LocalLook provides look, LocalAccent provides look.accent, LocalDensity provides Density(d.density * ui, font),
                LocalMinimumInteractiveComponentSize provides 48.dp / ui,
            ) { NowPlayingScreen(player) {} }
        }
        save(name)
    }

    /** Pictures of the screen, for people: app/build/now-playing. */
    private fun save(name: String) {
        val file = File("build/now-playing/$name.png").apply { parentFile!!.mkdirs() }
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        compose.runOnIdle {
            val picture = drawn(view)
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** In real dp, whatever the interface size. */
    private fun SemanticsNodeInteraction.bounds() = with(compose.density) {
        fetchSemanticsNode().boundsInRoot.let { DpRect(it.left.toDp(), it.top.toDp(), it.right.toDp(), it.bottom.toDp()) }
    }

    private fun named(name: String) = compose.onNodeWithContentDescription(name).bounds()

    private fun DpRect.overlaps(o: DpRect) =
        left + 0.5.dp < o.right && o.left + 0.5.dp < right && top + 0.5.dp < o.bottom && o.top + 0.5.dp < bottom

    private fun checkAllVisible(cover: Boolean, ui: Float = 1f) {
        val root = compose.onRoot().bounds()
        val parts = CONTROLS.associateWith(::named) + TABS.associateWith { compose.onNodeWithText(it).bounds() } + ("title" to compose.onNodeWithText(TITLE).bounds()) +
            (if (cover) mapOf("cover" to compose.onNodeWithTag("cover").bounds()) else emptyMap())
        for ((name, r) in parts) {
            assertTrue("$name $r is outside $root", r.left >= 0.dp && r.top >= 0.dp && r.right <= root.right && r.bottom <= root.bottom)
            assertTrue("$name $r is squeezed", r.width >= 32.dp * ui && r.height >= 15.dp * ui)
        }
        for (name in TRANSPORT) assertTrue("$name ${parts[name]} is too small", parts[name]!!.height >= 39.5.dp * ui)
        val list = parts.toList()
        for ((i, a) in list.withIndex()) for (b in list.drop(i + 1)) assertTrue("$a covers $b", !a.second.overlaps(b.second))
        parts["cover"]?.let { assertEquals("cover isn't square: $it", it.width.value, it.height.value, 1f) }
    }

    private fun checkLyrics(name: String, minHeight: Int) {
        compose.mainClock.autoAdvance = false // lyrics follow the song on every frame, so they're never idle
        compose.onNodeWithText("Lyrics").performClick()
        compose.mainClock.advanceTimeBy(2000)
        save("$name-lyrics")
        val controls = CONTROLS.map(::named) + TABS.map { compose.onNodeWithText(it).bounds() }
        val root = compose.onRoot().bounds()
        val pane = compose.onNodeWithTag("lyrics").bounds()
        val chip = compose.onNodeWithText("Translate").bounds()
        for (r in controls) {
            assertTrue("$r is outside $root", r.bottom <= root.bottom && r.right <= root.right)
            assertTrue("lyrics $pane cover $r", !pane.overlaps(r) && !chip.overlaps(r))
        }
        val line = compose.onNodeWithText(CURRENT).bounds()
        assertTrue("current line $line is outside $pane", line.top >= pane.top && line.bottom <= pane.bottom && line.height > 20.dp)
        assertTrue("lyrics only get ${pane.height}", pane.height >= minHeight.dp)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xhdpi") fun tall() { show("tall"); checkAllVisible(cover = false); checkLyrics("tall", 300) }

    // Minus the system bars, about what 360 x 640 leaves.
    @Test @Config(qualifiers = "w360dp-h560dp-xhdpi") fun short() { show("short"); checkAllVisible(cover = false); checkLyrics("short", 150) }

    @Test @Config(qualifiers = "w360dp-h560dp-xhdpi") fun shortWithLargeText() { show("short-text", font = 1.5f); checkAllVisible(cover = false) }

    @Test @Config(qualifiers = "w740dp-h312dp-land-xhdpi") fun landscape() {
        show("landscape")
        checkAllVisible(cover = true)
        val cover = compose.onNodeWithTag("cover").bounds()
        assertTrue("the cover is beside the controls", cover.right <= named("Shuffle").left)
        checkLyrics("landscape", 200)
    }

    @Test @Config(qualifiers = "w740dp-h312dp-land-xhdpi") fun landscapeWithLargeText() { show("landscape-text", font = 1.5f); checkAllVisible(cover = true) }

    @Test @Config(qualifiers = "w568dp-h272dp-land-xhdpi") fun smallLandscape() { show("small-landscape"); checkAllVisible(cover = true) }

    @Test @Config(qualifiers = "w740dp-h360dp-land-xhdpi") fun landscapeWithSmallInterface() { show("landscape-ui", ui = 0.8f); checkAllVisible(cover = true, ui = 0.8f) }

    @Test @Config(qualifiers = "w1280dp-h752dp-land-xhdpi") fun tablet() { show("tablet"); checkAllVisible(cover = true); checkLyrics("tablet", 400) }

    @Test @Config(qualifiers = "w411dp-h891dp-xhdpi") fun lyricsStayWhereTheyAreScrolled() {
        show("browse")
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Lyrics").performClick()
        compose.mainClock.advanceTimeBy(2000)
        fun back() = compose.onAllNodesWithText("Back to current line") // a collection remembers what it found first
        fun shown(line: String) = compose.onAllNodesWithText(line).fetchSemanticsNodes().any { it.boundsInRoot.height > 0 }
        fun drag() {
            compose.onNodeWithTag("lyrics").performTouchInput { swipeDown(startY = height * .3f, endY = height * .9f) }
            compose.mainClock.advanceTimeBy(2000)
        }
        val top = "hujan turun 0"
        back().assertCountEquals(0)
        assertTrue(!shown(top))

        drag()
        assertTrue("dragged to the top", shown(top))
        player.seekTo(68.0)
        compose.mainClock.advanceTimeBy(10_000)
        assertTrue("another line moved the lyrics", shown(top))
        save("browse-lyrics")
        back().assertCountEquals(1)[0].performClick()
        compose.mainClock.advanceTimeBy(2000)
        back().assertCountEquals(0)
        assertTrue("back at the current line", shown("tanpa banyak kata 8") && !shown(top))

        // While the song plays they go back by themselves, but not at once.
        @Suppress("UNCHECKED_CAST")
        val playing = PlayerConnection::class.java.getDeclaredField("isPlaying\$delegate").apply { isAccessible = true }.get(player) as MutableState<Boolean>
        playing.value = true
        drag(); drag()
        back().assertCountEquals(1)
        assertTrue(shown(top))
        compose.mainClock.advanceTimeBy(6000)
        back().assertCountEquals(0)
        assertTrue(!shown(top))

        // Playing from a tapped line follows the song again.
        drag(); drag()
        compose.onNodeWithText(top).performClick()
        compose.mainClock.advanceTimeBy(500)
        back().assertCountEquals(0)
    }

    @Test @Config(qualifiers = "w411dp-h400dp-xhdpi") fun halfScreen() { show("half"); checkAllVisible(cover = false) }

    @Test @Config(qualifiers = "w411dp-h200dp-xhdpi") fun tinyWindowScrolls() {
        show("tiny")
        assertEquals(0, compose.onAllNodesWithTag("cover").fetchSemanticsNodes().size)
        compose.onNodeWithText("Queue").performScrollTo()
        assertTrue(compose.onNodeWithText("Queue").bounds().bottom <= 200.5.dp)
    }

    private companion object {
        const val TITLE = "Lampu Teras yang Masih Menyala Sampai Kau Pulang"
        const val CURRENT = "lampu teras masih menyala"
        val TRANSPORT = listOf("Shuffle", "Previous", "Next", "Repeat")
        val TABS = listOf("Cover", "Lyrics", "Queue")
        val CONTROLS = TRANSPORT + listOf("Close", "Audio", "Position in the song", "More", "Add to favorites")
    }
}
