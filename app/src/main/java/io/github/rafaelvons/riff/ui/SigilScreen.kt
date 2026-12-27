package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.R
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Wave
import io.github.rafaelvons.riff.playback.PlayerConnection
import java.util.Calendar
import kotlinx.coroutines.flow.map

private enum class SigilSheet { AUDIO, QUALITY, SLEEP }

/** The settings that are changed most, each on a card. The rest is behind "All settings". */
@Composable
fun SigilScreen(player: PlayerConnection, openAppearance: () -> Unit, openSettings: () -> Unit) {
    val settings = SigilApp.instance.settings
    var sheet by rememberSaveable { mutableStateOf<SigilSheet?>(null) }
    val cards = Modifier.padding(horizontal = CardSide).fillMaxWidth()
    val inside = Modifier.padding(horizontal = 16.dp)
    Page("Sigil", head = {
        Row(Modifier.padding(start = PageSide, end = PageSide - 8.dp, top = 4.dp, bottom = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(greeting(), color = SigilColors.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal)
                Title("Sigil", 34)
            }
            Icon(painterResource(R.drawable.sigil), null, Modifier.size(76.dp), tint = SigilColors.bone)
        }
    }) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppearanceCard(player.current?.artwork, cards, openAppearance)
                Card(cards) {
                    Column {
                        LinkRow(Glyphs.Audio, "Equalizer", if (settings.eqEnabled) settings.eqPreset else "Off", Modifier.lineBelow(16.dp, 16.dp).then(inside)) { sheet = SigilSheet.AUDIO }
                        LinkRow(Glyphs.Wave, "Audio quality", qualityLabel(settings.streamQuality), Modifier.lineBelow(16.dp, 16.dp).then(inside)) { sheet = SigilSheet.QUALITY }
                        LinkRow(Glyphs.Moon, "Sleep timer", sleepSummary(), inside) { sheet = SigilSheet.SLEEP }
                    }
                }
                Card(cards) {
                    Column {
                        WordFillRow(modifier = Modifier.lineBelow(16.dp, 16.dp).then(inside), icon = Glyphs.Lyrics)
                        TranslateRow(inside, Glyphs.Globe)
                    }
                }
                Card(cards) { UpdateStatus(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)) }
                Card(cards) { LinkRow(null, "All settings", null, inside, onClick = openSettings) }
            }
        }
    }
    when (sheet) {
        SigilSheet.AUDIO -> Sheet({ sheet = null }) { AudioSheet() }
        SigilSheet.QUALITY -> Sheet({ sheet = null }) {
            Column(Modifier.padding(start = PageSide, end = PageSide, bottom = 32.dp)) {
                Title("Audio quality", 28, Modifier.padding(bottom = 10.dp))
                QualityChoice()
            }
        }
        SigilSheet.SLEEP -> Sheet({ sheet = null }) { SleepSheet() }
        null -> {}
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 4..10 -> "Good morning"
    in 11..14 -> "Good afternoon"
    in 15..18 -> "Good evening"
    else -> "Good night"
}

/** How Sigil looks, with the accent, and solid or glass, to pick right here. */
@Composable
private fun AppearanceCard(cover: String?, modifier: Modifier, onClick: () -> Unit) {
    val settings = SigilApp.instance.settings
    Card(modifier, onClick = onClick) {
        Column(Modifier.padding(vertical = 14.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Appearance", color = SigilColors.bone, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(lookSummary(settings.appearance), color = SigilColors.fog, fontSize = 14.sp, fontWeight = FontWeight.Normal)
                }
                Icon(Glyphs.Forward, null, Modifier.size(18.dp), tint = SigilColors.fog)
            }
            AccentDots(cover)
            if (glassSupported) SurfaceSwitch(Modifier.padding(horizontal = 16.dp).padding(top = 6.dp))
        }
    }
}

/** Solid or glass. Performance mode is always solid. */
@Composable
internal fun SurfaceSwitch(modifier: Modifier = Modifier) {
    val settings = SigilApp.instance.settings
    PillSwitch(listOf(false, true), LocalLook.current.glass, { if (it) "Glass" else "Solid" }, modifier.fillMaxWidth()) { glass ->
        settings.updateGlass(glass)
        if (glass && settings.appearance.performance) settings.tweak { it.copy(performance = false) }
    }
}

/** The accent from the cover, or one of a few colors, each as it will look. */
@Composable
private fun AccentDots(cover: String?) {
    val settings = SigilApp.instance.settings
    val a = settings.appearance
    val look = LocalLook.current
    val colors = remember(a, look.dark) {
        accentHues.map { (name, hue) -> Triple(name, hue, accentFor(a.copy(accentSource = "custom", hue = hue), look.accent, null, look.dark)) }
    }

    @Composable
    fun Dot(label: String, on: Boolean, color: Color, onClick: () -> Unit, content: @Composable () -> Unit) = Box(
        Modifier.clip(CircleShape).selectable(on, role = Role.RadioButton, onClick = onClick).minimumInteractiveComponentSize()
            .size(38.dp).border(2.dp, if (on) look.bone else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).background(color)
            .semantics { contentDescription = label },
    ) { content() }

    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp).selectableGroup()) {
        Dot("From the cover", a.accentSource == "cover", look.accent, { settings.tweak { it.copy(accentSource = "cover") } }) {
            CoverImage(cover, Modifier.fillMaxSize())
        }
        colors.forEach { (name, hue, color) ->
            Dot(name, a.accentSource == "custom" && a.hue == hue, color, { settings.tweak { it.copy(accentSource = "custom", hue = hue) } }) {}
        }
    }
}
