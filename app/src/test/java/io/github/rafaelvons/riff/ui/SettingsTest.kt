package io.github.rafaelvons.riff.ui

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Appearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** The server's address and token are kept however Settings is left. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = SigilApp::class)
class SettingsTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    private val screen = object : ExternalResource() {
        override fun before() {
            val app = RuntimeEnvironment.getApplication()
            shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
        }
    }

    @get:Rule val rules: RuleChain = RuleChain.outerRule(screen).around(compose)

    private val settings get() = SigilApp.instance.settings
    private var open by mutableStateOf(true)

    private fun type(address: String, token: String) {
        settings.updateUseServer(true)
        val (look, _) = buildLook(Appearance(), true, Color(0xFFB9A3FF), null)
        compose.setContent {
            CompositionLocalProvider(LocalLook provides look, LocalAccent provides look.accent) {
                if (open) SettingsScreen(openAppearance = {}) { open = false }
            }
        }
        compose.onNode(hasText("Server address") and hasSetTextAction()).performTextReplacement(address)
        compose.onNode(hasText("Token") and hasSetTextAction()).performTextReplacement(token)
        assertEquals("", settings.serverUrl)
    }

    private fun check(address: String, token: String) {
        assertEquals(address, settings.serverUrl)
        assertEquals(token, settings.token)
    }

    @Test fun back() {
        type("https://sigil.example", "abc")
        compose.runOnUiThread { @Suppress("DEPRECATION") ShadowDialog.getLatestDialog().onBackPressed() }
        compose.waitForIdle()
        assertFalse(open)
        check("https://sigil.example", "abc")
        open = true
        compose.onNode(hasText("https://sigil.example") and hasSetTextAction()).assertExists()
    }

    @Test fun onlyTheAddress() {
        type("https://sigil.example", "")
        compose.runOnUiThread { @Suppress("DEPRECATION") ShadowDialog.getLatestDialog().onBackPressed() }
        compose.waitForIdle()
        check("https://sigil.example", "")
    }

    @Test fun toAppearance() {
        type("https://sigil.example", "abc")
        compose.onNodeWithText("Appearance").performScrollTo().performClick()
        compose.waitForIdle()
        check("https://sigil.example", "abc")
    }

    @Test fun toAnotherApp() {
        type("https://sigil.example", "abc")
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        check("https://sigil.example", "abc")
    }
}
