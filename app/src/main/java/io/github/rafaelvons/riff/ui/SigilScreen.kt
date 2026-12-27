package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.R
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.playback.PlayerConnection
import java.util.Calendar

private enum class SigilSheet { AUDIO, QUALITY }

/** The settings that are changed most, each on a card. The rest is behind "All settings". */
@Composable
fun SigilScreen(player: PlayerConnection, openAppearance: () -> Unit, openSettings: () -> Unit) {
    val settings = SigilApp.instance.settings
    var sheet by rememberSaveable { mutableStateOf<SigilSheet?>(null) }
    Page {
        item {
            Box(Modifier.fillMaxWidth()) {
                Icon(
                    painterResource(R.drawable.sigil), null,
                    Modifier.matchParentSize().wrapContentSize(Alignment.TopEnd, unbounded = true).offset(58.dp, (-64).dp).size(270.dp)
                        .fadeAlong(Brush.verticalGradient(0.4f to Color.Black, 0.65f to Color.Transparent)),
                    tint = SigilColors.bone.copy(alpha = 0.2f),
                )
                Column(Modifier.padding(horizontal = PageSide).padding(bottom = 14.dp)) {
                    Text(greeting(), color = SigilColors.fog, fontSize = 14.sp)
                    Title("Sigil", 42)
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = PageSide), Arrangement.spacedBy(10.dp)) {
                AppearanceCard(player.current?.artwork, openAppearance)
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                    SoundCard("Equalizer", if (settings.eqEnabled) settings.eqPreset else "Off", Modifier.weight(1f), { sheet = SigilSheet.AUDIO }) {
                        Icon(Glyphs.Faders, null, Modifier.align(Alignment.End).offset(4.dp, 12.dp).rotate(-9f).size(108.dp, 84.dp), tint = SigilColors.fog)
                    }
                    SoundCard("Audio quality", qualityLabel(settings.streamQuality), Modifier.weight(1f), { sheet = SigilSheet.QUALITY }) {
                        Icon(Glyphs.Wave, null, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp).fillMaxWidth().height(48.dp), tint = SigilColors.fog)
                    }
                }
                Card(Modifier.fillMaxWidth()) {
                    Column {
                        WordFillRow(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
                        HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = SigilColors.line)
                        TranslateRow(Modifier.padding(horizontal = 18.dp, vertical = 2.dp))
                    }
                }
                Card(Modifier.fillMaxWidth()) { UpdateStatus(Modifier.padding(start = 18.dp, end = 14.dp, top = 14.dp, bottom = 14.dp)) }
                Card(Modifier.fillMaxWidth(), onClick = openSettings) {
                    Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("All settings", Modifier.weight(1f), color = SigilColors.bone, fontSize = 16.sp)
                        Icon(Glyphs.Forward, null, Modifier.size(18.dp), tint = SigilColors.fog)
                    }
                }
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
        null -> {}
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 4..10 -> "Good morning"
    in 11..14 -> "Good afternoon"
    in 15..18 -> "Good evening"
    else -> "Good night"
}

/** How Sigil looks, with the accent to pick right here and the current cover in the corner. */
@Composable
private fun AppearanceCard(cover: String?, onClick: () -> Unit) {
    val line = SigilColors.bone
    val corner = 30.dp * LocalLook.current.corners.coerceAtMost(1.4f)
    Card(Modifier.fillMaxWidth(), onClick = onClick) {
        Box {
            if (cover != null) {
                CoverImage(cover, Modifier.align(Alignment.TopEnd).size(132.dp, 84.dp).clip(rounded(0.dp).copy(bottomStart = CornerSize(corner))))
                // A line around the cover's corner.
                Box(Modifier.matchParentSize().drawBehind {
                    val gap = 14.dp.toPx()
                    val radius = corner.toPx() + gap
                    val center = Offset(size.width - 132.dp.toPx() + corner.toPx(), 84.dp.toPx() - corner.toPx())
                    val stroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(line, 90f, 90f, false, center - Offset(radius, radius), Size(radius * 2, radius * 2), style = stroke)
                    drawLine(line, Offset(center.x - radius, center.y), Offset(center.x - radius, center.y - 8.dp.toPx()), stroke.width, StrokeCap.Round)
                })
            }
            Column(Modifier.fillMaxWidth().heightIn(min = 166.dp), Arrangement.SpaceBetween) {
                Column(Modifier.padding(start = 18.dp, top = 18.dp, end = if (cover != null) 156.dp else 18.dp)) {
                    Title("Appearance", 22)
                    Text(lookSummary(SigilApp.instance.settings.appearance), Modifier.padding(top = 2.dp), color = SigilColors.fog, fontSize = 13.sp)
                }
                AccentDots(cover)
            }
        }
    }
}

/** The accent from the cover, or one of a few colors, each as it will look. */
@Composable
private fun AccentDots(cover: String?) {
    val settings = SigilApp.instance.settings
    val a = settings.appearance
    val look = LocalLook.current
    val colors = remember(a, look.dark) {
        accentHues.map { (name, hue) -> Triple(name, hue, buildLook(a.copy(accentSource = "custom", hue = hue), look.dark, look.accent, null).first.accent) }
    }

    @Composable
    fun Dot(label: String, on: Boolean, color: Color, onClick: () -> Unit, content: @Composable () -> Unit) = Box(
        Modifier.clip(CircleShape).selectable(on, role = Role.RadioButton, onClick = onClick).minimumInteractiveComponentSize()
            .size(38.dp).border(2.dp, if (on) look.bone else Color.Transparent, CircleShape).padding(5.dp).clip(CircleShape).background(color)
            .semantics { contentDescription = label },
    ) { content() }

    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 8.dp, end = 8.dp, bottom = 6.dp).selectableGroup()) {
        Dot("From the cover", a.accentSource == "cover", look.accent, { settings.tweak { it.copy(accentSource = "cover") } }) {
            CoverImage(cover, Modifier.fillMaxSize())
        }
        colors.forEach { (name, hue, color) ->
            Dot(name, a.accentSource == "custom" && a.hue == hue, color, { settings.tweak { it.copy(accentSource = "custom", hue = hue) } }) {}
        }
    }
}

@Composable
private fun SoundCard(title: String, body: String, modifier: Modifier, onClick: () -> Unit, drawing: @Composable ColumnScope.() -> Unit) {
    Card(modifier.fillMaxHeight(), onClick = onClick) {
        Column(Modifier.heightIn(min = 128.dp), Arrangement.SpaceBetween) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 15.dp, bottom = 6.dp)) {
                Text(title, color = SigilColors.bone, fontSize = 17.sp)
                Text(body, color = SigilColors.fog, fontSize = 13.sp)
            }
            drawing()
        }
    }
}
