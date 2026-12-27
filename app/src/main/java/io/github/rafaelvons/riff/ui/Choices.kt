package io.github.rafaelvons.riff.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlinx.coroutines.delay

/** One of a few choices. Put them in a parent with `Modifier.selectableGroup()`. */
@Composable
fun ChoiceChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val look = LocalLook.current
    val shape = buttonShape()
    Box(
        modifier.minimumInteractiveComponentSize().clip(shape)
            .background(if (selected) look.bone.copy(alpha = 1f) else if (look.glass) look.tray else look.card)
            .then(if (selected || look.glass) Modifier else Modifier.border(1.dp, look.line, shape))
            .selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 38.dp).padding(horizontal = 15.dp),
        Alignment.Center,
    ) { Text(label, color = if (selected) look.base else look.bone, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** A few choices side by side, as wide as each other. The mark of the chosen one slides along, and stretches as it goes. */
@Composable
fun <T> PillSwitch(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val look = LocalLook.current
    val shape = buttonShape()
    val chosen = options.indexOf(selected).coerceAtLeast(0)
    val at = remember { Animatable(chosen.toFloat()) }
    LaunchedEffect(chosen) { at.animateTo(chosen.toFloat(), springy(0.34f, 0.74f)) }
    val round = look.corners.coerceAtMost(1f)
    Layout(
        content = {
            options.forEach { o ->
                Box(Modifier.clip(shape).selectable(o == selected, role = Role.RadioButton) { onSelect(o) }.heightIn(min = 36.dp).padding(horizontal = 12.dp), Alignment.Center) {
                    Text(
                        label(o), color = if (o == selected) look.bone else look.fog.copy(alpha = 1f), fontSize = 14.sp,
                        fontWeight = if (o == selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        modifier = modifier.clip(shape).background(look.tray).then(if (look.glass) Modifier else Modifier.border(1.dp, look.line, shape))
            .padding(4.dp).selectableGroup().drawBehind { mark(at.value, at.velocity, options.size, look.raise, if (look.glass) size.height / 2 * round else 7.dp.toPx() * look.corners) },
    ) { parts, room ->
        val widest = parts.maxOf { it.maxIntrinsicWidth(Constraints.Infinity) }
        val width = (if (room.minWidth > 0) room.minWidth else widest * parts.size).coerceAtMost(room.maxWidth)
        val slots = parts.mapIndexed { i, p -> (width * (i + 1) / parts.size - width * i / parts.size).let { p.measure(Constraints(minWidth = it, maxWidth = it)) } }
        val height = slots.maxOf { it.height }
        layout(width, height) { slots.forEachIndexed { i, p -> p.placeRelative(width * i / parts.size, (height - p.height) / 2) } }
    }
}

/** The mark behind choice number [at] of [count], stretched by its [speed] (in choices a second). */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.mark(at: Float, speed: Float, count: Int, color: Color, corner: Float, alpha: Float = 1f) {
    val slot = size.width / count
    val x = (if (layoutDirection == LayoutDirection.Ltr) at else count - 1 - at) * slot
    val more = (abs(speed) * 0.035f).coerceAtMost(0.32f)
    val w = slot * (1f + more)
    val h = size.height * (1f - more * 0.35f)
    drawRoundRect(color, Offset((x + (slot - w) / 2).coerceIn(-slot * 0.05f, size.width - slot * 0.95f), (size.height - h) / 2), Size(w, h), CornerRadius(corner), alpha = alpha)
}

/** On or off. Drawn only: the row it's in is what can be tapped. */
@Composable
internal fun Toggle(on: Boolean, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val at by animateFloatAsState(if (on) 1f else 0f, springy(0.32f, 0.78f), label = "toggle")
    val track = if (look.highlight) look.accent else look.bone.copy(alpha = 1f)
    val off = if (look.glass) look.raise.takeIf { look.dark } ?: look.line else look.line
    val knob = if (look.highlight && look.glass) Color.White else if (look.highlight) look.onAccent else look.base
    Box(modifier.size(if (look.glass) 62.dp else 44.dp, if (look.glass) 28.dp else 26.dp).drawBehind {
        val p = at.coerceIn(0f, 1f)
        val round = CornerRadius(size.height / 2 * look.corners.coerceAtMost(1f))
        drawRoundRect(lerp(off, track, p), cornerRadius = round)
        val gap = (if (look.glass) 2.dp else 4.dp).toPx()
        val h = size.height - gap * 2
        val w = if (look.glass) 38.dp.toPx() else h
        val x = lerp(gap, size.width - gap - w, if (layoutDirection == LayoutDirection.Ltr) at else 1f - at)
        drawRoundRect(lerp(if (look.dark || look.glass) Color.White else look.fog, knob, p), Offset(x, gap), Size(w, h), CornerRadius(h / 2 * look.corners.coerceAtMost(1f)))
    })
}

/** A setting that is on or off. The whole row can be tapped and is read out as one switch. */
@Composable
fun SwitchRow(title: String, body: String?, checked: Boolean, modifier: Modifier = Modifier, icon: ImageVector? = null, onChange: (Boolean) -> Unit) = Row(
    Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange).then(modifier).fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    RowIcon(icon)
    Column(Modifier.weight(1f)) {
        Text(title, color = SigilColors.bone, fontSize = 16.sp)
        if (body != null) Text(body, Modifier.padding(top = 1.dp), color = SigilColors.fog, fontSize = 13.sp, fontWeight = FontWeight.Normal)
    }
    Toggle(checked, Modifier.padding(start = 14.dp))
}

/** The icon at the start of a row of settings. */
@Composable
internal fun RowIcon(icon: ImageVector?) {
    if (icon != null) Icon(icon, null, Modifier.padding(end = 14.dp).size(20.dp), tint = SigilColors.fog)
}

/**
 * A slider with its name and value above it. It shows what's chosen right away and tells [onDone] when the finger lets go.
 * [colors] paints the whole bar, for picking a color.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SliderRow(
    label: String, value: Float, range: ClosedFloatingPointRange<Float>, show: (Float) -> String, modifier: Modifier = Modifier,
    ends: Pair<String, String>? = null, steps: Int = 0, enabled: Boolean = true, colors: Brush? = null, onDone: (Float) -> Unit,
) {
    val look = LocalLook.current
    var local by remember(value) { mutableStateOf(value.coerceIn(range)) }
    Column(modifier.padding(top = 10.dp)) {
        Row {
            Text(label, Modifier.weight(1f), color = if (enabled) look.bone else look.fog, fontSize = 15.sp)
            Text(show(local), color = look.fog, fontSize = 14.sp, fontWeight = FontWeight.Normal)
        }
        Slider(
            value = local, onValueChange = { local = it }, onValueChangeFinished = { onDone(local) }, valueRange = range, steps = steps, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label; stateDescription = show(local) },
            thumb = {
                val shape = pill()
                Box(Modifier.size(if (look.glass) 34.dp else 20.dp, if (look.glass) 22.dp else 20.dp).shadow(3.dp, shape).background(if (look.dark || look.glass) Color.White else look.accent, shape))
            },
            track = {
                val on = if (enabled) look.accent else look.fog
                Box(Modifier.fillMaxWidth().height(5.dp).drawBehind {
                    val round = CornerRadius(size.height / 2)
                    val free = 4.dp.toPx() // Material leaves it for the thumb
                    if (colors != null) drawRoundRect(colors, Offset(-free, 0f), Size(size.width + free * 2, size.height), round)
                    else {
                        drawRoundRect(look.bone.copy(alpha = 0.16f), Offset(-free, 0f), Size(size.width + free * 2, size.height), round)
                        val p = (local - range.start) / (range.endInclusive - range.start)
                        drawRoundRect(on, Offset(-free, 0f), Size((size.width + free) * p + free, size.height), round)
                    }
                })
            },
        )
        if (ends != null) Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), Arrangement.SpaceBetween) {
            for (end in listOf(ends.first, ends.second)) Text(end, color = look.fog, fontSize = 12.sp, fontWeight = FontWeight.Normal)
        }
    }
}

/** Lets TalkBack read a message that shows up by itself. Fast changes, like a counter, are only read once they settle. */
@Composable
fun Announce(text: String?) {
    val view = LocalView.current
    LaunchedEffect(text) {
        if (text == null) return@LaunchedEffect
        delay(500)
        view.announceForAccessibility(text)
    }
}
