package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** One of a few choices. Put them in a parent with `Modifier.selectableGroup()`. */
@Composable
fun ChoiceChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Choice(label, selected, SigilColors.raise, modifier.minimumInteractiveComponentSize(), onClick)

@Composable
private fun Choice(label: String, selected: Boolean, background: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(pill())
            .background(if (selected) LocalAccent.current else background)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) SigilColors.onAccent else SigilColors.fog,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** Pill switch like the source picker on desktop. */
@Composable
fun <T> PillSwitch(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    Row(
        modifier
            .clip(pill())
            .background(SigilColors.raise)
            .border(0.5.dp, SigilColors.line, pill())
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { o -> Choice(label(o), o == selected, Color.Transparent, Modifier) { onSelect(o) } }
    }
}

/** A setting that is on or off. The whole row can be tapped and is read out as one switch. */
@Composable
fun SwitchRow(title: String, body: String?, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(
        modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = SigilColors.bone, fontSize = 16.sp)
            if (body != null) Text(body, color = SigilColors.fog, fontSize = 13.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = LocalAccent.current, checkedThumbColor = SigilColors.onAccent),
            modifier = Modifier.padding(start = 12.dp),
        )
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
