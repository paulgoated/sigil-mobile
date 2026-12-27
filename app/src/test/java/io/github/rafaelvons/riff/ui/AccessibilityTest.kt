package io.github.rafaelvons.riff.ui

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import io.github.rafaelvons.riff.data.Appearance
import org.junit.Assert.assertEquals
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class AccessibilityTest {
    private val compose = createComposeRule()

    /** The empty screen Compose tests run in isn't in the release manifest. */
    private val screen = object : ExternalResource() {
        override fun before() {
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(screen).around(compose)

    @Test fun choicesSayWhichOneIsOn() {
        var source by mutableStateOf("A")
        compose.setContent {
            Row {
                PillSwitch(listOf("A", "B"), source, { it }) { source = it }
                ChoiceChip("Chip", false) {}
            }
        }
        compose.onNodeWithText("A").assertIsSelected()
        compose.onNodeWithText("B").assertIsNotSelected().assertTouchHeightIsEqualTo(48.dp).performClick()
        compose.onNodeWithText("B").assertIsSelected()
        compose.onNodeWithText("Chip").assertTouchHeightIsEqualTo(48.dp)
    }

    @Test fun switchRowsAreOneSwitch() {
        var on by mutableStateOf(false)
        compose.setContent { SwitchRow("Autoplay", "More songs", on) { on = it } }
        compose.onNodeWithText("Autoplay").assertIsOff().performClick()
        compose.onNodeWithText("Autoplay").assertIsOn()
    }

    @Test fun equalizerFadersCanBeSetWithoutDragging() {
        var gain by mutableFloatStateOf(0f)
        var enabled by mutableStateOf(true)
        var saved = 0
        compose.setContent { GainSlider("1000 hertz", gain, enabled, { gain = it }) { saved++ } }
        val fader = compose.onNodeWithContentDescription("1000 hertz")
        fader.performSemanticsAction(SemanticsActions.SetProgress) { it(3.2f) }
        assertEquals(3f, gain)
        assertEquals(1, saved)
        fader.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "+3.0 decibels"))
        fader.performSemanticsAction(SemanticsActions.SetProgress) { it(99f) }
        assertEquals(12f, gain)
        enabled = false
        fader.assertIsNotEnabled()
    }

    @Test fun everyLookIsReadable() {
        val covers = (0 until 360 step 30).map { Color.hsl(it.toFloat(), 0.8f, 0.5f) } + Color.Black + Color.White + Color.Gray
        val problems = mutableListOf<String>()
        val hues = (0..360 step 30).flatMap { h ->
            listOf(0f, 0.5f, 1f).flatMap { b -> listOf(0f, 1f).map { i -> Appearance(accentSource = "custom", hue = h.toFloat(), brightness = b, intensity = i) } }
        }
        val looks = (Appearance.presets.values + hues).flatMap { listOf(it, it.copy(textOpacity = 0.5f), it.copy(amoled = true)) }
        for (glass in listOf(true, false)) for (a in looks) for (dark in listOf(true, false)) for (cover in if (a.accentSource == "custom") covers.take(1) else covers) {
            val l = buildLook(a, dark, cover, null, glass).first
            fun check(what: String, text: Color, on: Color, least: Double) {
                val c = contrast(text, on)
                if (c < least) problems += "$what %.2f dark=$dark glass=$glass $a".format(c)
            }
            check("bone", l.bone, l.base, 4.5)
            check("fog", l.fog, l.base, 4.5)
            val card = l.card.copy(alpha = 1f)
            check("bone on a card", l.bone, card, 4.5)
            check("fog on a card", l.fog, card, 4.5)
            check("accent on a card", l.accent, card, 4.5)
            check("warn", l.warn, l.base, 4.5)
            check("good", l.good, l.base, 4.5)
            check("danger", l.danger, l.base, 4.5)
            check("onAccent", l.onAccent, l.accent, 4.5)
            // Glass, on the worst there could be behind it.
            val worst = if (dark) Color.White else Color.Black
            check("text on glass", l.bone.copy(alpha = 1f), l.pane.copy(alpha = glassTint(l)).compositeOver(worst), 4.5)
            // Now Playing, wherever its blurred cover is as bright (or dark) as it can get.
            val c = l.onCover()
            val soft = Color.Gray.at(softLimit(dark))
            check("text on a cover", c.fog, soft, 4.5)
            check("accent on a cover", c.accent, soft, 4.5)
            check("sung lyrics", c.bone.copy(alpha = 0.6f), soft, 3.0)
            // The solid player takes its accent from the cover.
            val t = l.tinted(cover)
            check("the cover's accent", t.accent, t.base, 4.5)
            check("on the cover's accent", t.onAccent, t.accent, 4.5)
            check("text on a panel over a cover", c.bone, c.raise.compositeOver(soft), 4.5)
        }
        assertTrue(problems.size.toString() + "\n" + problems.take(12).joinToString("\n"), problems.isEmpty())
    }

    /** No cover makes its blurred picture brighter than text can take, or darker in light looks. */
    @Test fun blurredCoversStayCalm() {
        val size = 24
        val colors = listOf(Color.White, Color.Black, Color.Yellow, Color.Cyan, Color.Magenta, Color.Red, Color.Blue, Color(0xFFFFCF4A))
        for (dark in listOf(true, false)) for (a in colors) for (b in colors) {
            val squares = IntArray(size * size) { i -> (if ((i % size / 8 + i / size / 8) % 2 == 0) a else b).toArgb() }
            for (radius in listOf(0, 3)) for (c in soften(squares, size, radius, dark).distinct()) {
                val light = Color(c).luminance()
                assertTrue("$a and $b: $light", if (dark) light <= softLimit(true) + 0.004f else light >= softLimit(false) - 0.004f)
            }
        }
    }
}
