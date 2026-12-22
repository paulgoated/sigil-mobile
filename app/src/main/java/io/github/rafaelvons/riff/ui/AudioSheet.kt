package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.playback.AudioFx
import kotlin.math.roundToInt

/** Equalizer, preamp, fades and loudness leveling. Changes are heard right away. */
@Composable
fun AudioSheet() {
    val settings = SigilApp.instance.settings
    val accent = LocalAccent.current
    var gains by remember { mutableStateOf(settings.eqGains) }

    fun commit(enabled: Boolean = settings.eqEnabled, preset: String = settings.eqPreset, g: List<Float> = gains, pre: Float = settings.preamp) {
        gains = g
        settings.updateEq(enabled, preset, g, pre)
        AudioFx.apply(settings)
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Audio", fontFamily = Serif, fontSize = 34.sp, color = SigilColors.bone)

        SwitchRow("Equalizer", "10 bands, applied inside the player.", settings.eqEnabled) { commit(enabled = it) }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
            val names = AudioFx.presets.keys.toList() + if (settings.eqPreset == "Custom") listOf("Custom") else emptyList()
            items(names) { name ->
                val on = name == settings.eqPreset
                Text(
                    name,
                    color = if (on) SigilColors.base else SigilColors.fog,
                    fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    modifier = Modifier
                        .clip(pill())
                        .background(if (on) accent else SigilColors.raise)
                        .clickable {
                            AudioFx.presets[name]?.let { commit(enabled = true, preset = name, g = it) }
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            gains.forEachIndexed { i, g ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (g > 0) "+${g.roundToInt()}" else "${g.roundToInt()}", color = SigilColors.fog, fontSize = 10.sp)
                    GainSlider(
                        value = g,
                        enabled = settings.eqEnabled,
                        onChange = { v ->
                            val next = gains.toMutableList().also { it[i] = v }
                            gains = next
                            // live preview without writing settings on every move
                            AudioFx.gains = next.toFloatArray()
                            AudioFx.version++
                        },
                        onDone = { commit(preset = "Custom") },
                    )
                    Text(AudioFx.bandLabels[i], color = SigilColors.fog, fontSize = 10.sp)
                }
            }
        }

        LabeledSlider(
            label = "Preamp",
            value = settings.preamp,
            range = -12f..6f,
            display = { "%+.0f dB".format(it) },
            enabled = settings.eqEnabled,
        ) { commit(pre = it) }

        LabeledSlider(
            label = "Fade between songs",
            value = settings.crossfade.toFloat(),
            range = 0f..12f,
            steps = 11,
            display = { if (it < 0.5f) "Off" else "${it.roundToInt()} s" },
        ) { settings.updateCrossfade(it.roundToInt()) }

        SwitchRow("Even out loudness", "Keeps quiet and loud songs at a similar level.", settings.normalize) {
            settings.updateNormalize(it)
            AudioFx.apply(settings)
        }
    }
}

@Composable
fun SwitchRow(title: String, body: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    val accent = LocalAccent.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = SigilColors.bone, fontSize = 16.sp)
            if (body != null) Text(body, color = SigilColors.fog, fontSize = 13.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = accent, checkedThumbColor = SigilColors.base),
        )
    }
}

@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: (Float) -> String,
    steps: Int = 0,
    enabled: Boolean = true,
    onDone: (Float) -> Unit,
) {
    val accent = LocalAccent.current
    var local by remember(value) { mutableStateOf(value) }
    Column {
        Row {
            Text(label, color = if (enabled) SigilColors.bone else SigilColors.fog, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(display(local), color = SigilColors.fog, fontSize = 13.sp)
        }
        Slider(
            value = local,
            onValueChange = { local = it },
            onValueChangeFinished = { onDone(local) },
            valueRange = range,
            steps = steps,
            enabled = enabled,
            colors = SliderDefaults.colors(thumbColor = SigilColors.bone, activeTrackColor = accent, inactiveTrackColor = Color.White.copy(alpha = 0.15f)),
        )
    }
}

/** A vertical ±12 dB fader. */
@Composable
private fun GainSlider(value: Float, enabled: Boolean, onChange: (Float) -> Unit, onDone: () -> Unit) {
    val accent = LocalAccent.current
    val knob = if (enabled) SigilColors.bone else SigilColors.fog
    val idle = SigilColors.fog.copy(alpha = 0.5f)
    var height by remember { mutableIntStateOf(1) }
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    // top = +12 dB, middle = 0, bottom = -12, in half-dB steps
    fun gainAt(y: Float): Float = (((0.5f - y / height) * 48f).roundToInt() / 2f).coerceIn(-12f, 12f)

    Box(
        Modifier
            .width(28.dp)
            .height(150.dp)
            .onSizeChanged { height = it.height.coerceAtLeast(1) }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectVerticalDragGestures(onDragEnd = { done() }) { change2, _ ->
                    change(gainAt(change2.position.y))
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { change(gainAt(it.y)); done() }
            }
            .drawBehind {
                val w = 4.dp.toPx()
                val x = size.width / 2
                val trackColor = Color.White.copy(alpha = 0.14f)
                drawRoundRect(trackColor, Offset(x - w / 2, 0f), Size(w, size.height), CornerRadius(w))
                val mid = size.height / 2
                val y = mid - (value / 12f) * mid
                val fill = if (enabled) accent else idle
                drawRoundRect(fill, Offset(x - w / 2, minOf(mid, y)), Size(w, kotlin.math.abs(mid - y)), CornerRadius(w))
                drawLine(Color.White.copy(alpha = 0.25f), Offset(x - 7.dp.toPx(), mid), Offset(x + 7.dp.toPx(), mid), 1.dp.toPx())
                drawCircle(knob, 8.dp.toPx(), Offset(x, y))
            }
    )
}
