package io.github.rafaelvons.riff.ui

import android.content.ComponentName
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.github.rafaelvons.riff.data.Appearance
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Glass as Android 12 draws it. The graphics library for tests can't run the shader of Android 13. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31], application = android.app.Application::class, qualifiers = "w360dp-h300dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassTest {
    private val compose = createComposeRule()
    private val screen = object : ExternalResource() {
        override fun before() {
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }

    @get:Rule(order = 0) val drawing = NativeDrawing()
    @get:Rule(order = 1) val rules: RuleChain = RuleChain.outerRule(screen).around(compose)

    private val busy: DrawScope.() -> Unit = {
        val colors = listOf(Color.White, Color.Black, Color(0xFFFFD54F), Color(0xFFE91E63), Color(0xFF00BCD4), Color(0xFF1B1450))
        val step = 24.dp.toPx()
        for (y in 0..(size.height / step).toInt()) for (x in 0..(size.width / step).toInt())
            drawRect(colors[(x * 2 + y * 3) % colors.size], Offset(x * step, y * step), Size(step, step))
    }

    private fun draw(name: String, look: Look, behind: DrawScope.() -> Unit): Bitmap {
        compose.setContent {
            CompositionLocalProvider(LocalLook provides look) {
                val glass = rememberGlassBackdrop(true)
                Box(Modifier.fillMaxSize()) {
                    Canvas(Modifier.fillMaxSize().behindGlass(glass)) { behind() }
                    CompositionLocalProvider(LocalGlass provides glass) {
                        Column(Modifier.padding(16.dp)) { Box(Modifier.fillMaxWidth().height(180.dp).glass(rounded(28.dp))) }
                    }
                }
            }
        }
        val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
        return compose.runOnIdle { drawn(view) }.also { b ->
            File("build/glass/$name.png").apply { parentFile!!.mkdirs() }.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** Where text is: the middle of the panel, away from the rim. */
    private fun checkReadable(b: Bitmap, look: Look) {
        val worst = (60 until 660 step 3).flatMap { x -> (60 until 360 step 3).map { y -> contrast(look.bone.copy(alpha = 1f), Color(b.getPixel(x, y))) } }.min()
        assertTrue("contrast on glass is only $worst", worst >= 4.5)
    }

    private val dark = buildLook(Appearance(), true, Color(0xFFB9A4FF), null).first
    private val light = buildLook(Appearance(mode = "light"), false, Color(0xFFB9A4FF), null).first

    @Test fun darkOnBusy() = checkReadable(draw("dark-busy", dark, busy), dark)
    @Test fun lightOnBusy() = checkReadable(draw("light-busy", light, busy), light)
    @Test fun darkOnWhite() = checkReadable(draw("dark-white", dark) { drawRect(Color.White) }, dark)
    @Test fun lightOnBlack() = checkReadable(draw("light-black", light) { drawRect(Color.Black) }, light)
}
