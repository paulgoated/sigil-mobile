package io.github.rafaelvons.riff.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.ColorUtils
import coil3.compose.AsyncImage
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Appearance
import java.io.File
import kotlin.math.roundToInt

/**
 * Theme, accent, background and interface settings, like the desktop app's
 * Theme / Interface / Banners pages. Changes show right away.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(onClose: () -> Unit) {
    val settings = SigilApp.instance.settings
    val a = settings.appearance
    val accent = LocalAccent.current
    fun set(change: (Appearance) -> Appearance) = settings.tweak(change)

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(SigilColors.base)) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(bottom = 40.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.ArrowBack, "Back", tint = SigilColors.bone) }
                    Text("Appearance", fontFamily = Serif, fontSize = 32.sp, color = SigilColors.bone, modifier = Modifier.weight(1f))
                    TextButton(onClick = { settings.updateAppearance(Appearance(bgImage = a.bgImage)) }) { Text("Reset", color = SigilColors.fog) }
                }

                Preview()
                Looks(a)

                Head("Theme")
                Label("Mode")
                Pills(listOf("dark" to "Dark", "light" to "Light", "auto" to "Auto (album)"), a.mode) { m -> set { it.copy(mode = m) } }
                if (a.mode == "auto") Hint("Light for bright covers, dark for dark ones.")
                Label("Palette style")
                Chips(Appearance.palettes.toList(), a.palette) { p -> set { it.copy(palette = p) } }
                Hint(
                    if (a.palette == "classic") "Sigil's own warm neutrals with the accent on top, like the desktop Afterglow theme."
                    else "Material You colors made from the accent."
                )
                SwitchRow("Pure black (AMOLED)", "Black background in dark mode.", a.amoled) { v -> set { it.copy(amoled = v) } }

                Head("Accent color")
                Chips(
                    listOfNotNull("cover" to "From the cover", if (Build.VERSION.SDK_INT >= 31) "system" to "Wallpaper" else null, "custom" to "Custom"),
                    a.accentSource,
                ) { s -> set { it.copy(accentSource = s) } }
                if (a.accentSource == "custom") {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(265f, 330f, 15f, 35f, 50f, 140f, 185f, 215f).forEach { h ->
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(hsl(h, 0.7f, 0.62f))
                                    .border(3.dp, if (kotlin.math.abs(a.hue - h) < 1f) SigilColors.bone else Color.Transparent, CircleShape)
                                    .clickable { set { it.copy(hue = h) } }
                            )
                        }
                    }
                    SliderRow("Hue", a.hue, 0f..360f, { "${it.roundToInt()}°" }, rainbow = true) { v -> set { it.copy(hue = v) } }
                }
                SliderRow("Intensity", a.intensity, 0f..1f, ::pct, ends = "Gray" to "Vivid") { v -> set { it.copy(intensity = v) } }
                SliderRow("Brightness", a.brightness, 0f..1f, ::pct, ends = "Dark" to "Bright") { v -> set { it.copy(brightness = v) } }
                SwitchRow("Highlight buttons", "Fill the main button of each screen with the accent color.", a.highlight) { v -> set { it.copy(highlight = v) } }

                Head("Background")
                SliderRow("Gradient glow", a.glow, 0f..1f, ::pct, ends = "Off" to "Full") { v -> set { it.copy(glow = v) } }
                SwitchRow("Cover background", "A blurred version of the current cover behind everything.", a.coverBackground) { v -> set { it.copy(coverBackground = v) } }
                if (a.coverBackground) SliderRow("Cover background brightness", a.coverBrightness, 0.05f..1f, ::pct) { v -> set { it.copy(coverBrightness = v) } }
                Label("Background picture")
                BackgroundPicker(a)
                if (a.bgImage != null) {
                    SliderRow("Picture opacity", a.bgOpacity, 0.05f..1f, ::pct) { v -> set { it.copy(bgOpacity = v) } }
                    SliderRow("Picture blur", a.bgBlur, 0f..40f, { "${it.roundToInt()} px" }) { v -> set { it.copy(bgBlur = v) } }
                }
                SliderRow("Now playing blur", a.npBlur, 0f..100f, { "${it.roundToInt()} px" }, ends = "Sharp" to "Soft") { v -> set { it.copy(npBlur = v) } }

                Head("Interface")
                SliderRow("Interface size", a.uiScale, 0.85f..1.2f, ::pct, ends = "Compact" to "Large", steps = 6) { v -> set { it.copy(uiScale = v) } }
                SliderRow("Text size", a.fontScale, 0.85f..1.3f, ::pct, ends = "Small" to "Large", steps = 8) { v -> set { it.copy(fontScale = v) } }
                Label("Title font")
                Pills(listOf("serif" to "Instrument Serif", "sans" to "Same as text"), a.displayFont) { f -> set { it.copy(displayFont = f) } }
                SliderRow(
                    "Corners", a.corners, 0f..2f,
                    { if (it < 0.15f) "Sharp" else if (it > 1.85f) "Round" else "${(it * 16).roundToInt()} px" },
                    ends = "Sharp" to "Round",
                ) { v -> set { it.copy(corners = v) } }
                SliderRow("Panel opacity", a.panelOpacity, 0.2f..1f, ::pct) { v -> set { it.copy(panelOpacity = v) } }
                SliderRow("Text opacity", a.textOpacity, 0.5f..1f, ::pct) { v -> set { it.copy(textOpacity = v) } }
                SwitchRow("Performance mode", "Turns off blur and glow. Saves battery on older phones.", a.performance) { v -> set { it.copy(performance = v) } }
            }
        }
    }
}

private fun pct(v: Float) = "${(v * 100).roundToInt()}%"

private fun hsl(h: Float, s: Float, l: Float) = Color(ColorUtils.HSLToColor(floatArrayOf(h, s, l)))

@Composable
private fun Head(text: String) {
    Text(text, fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone, modifier = Modifier.padding(top = 26.dp, bottom = 4.dp))
}

@Composable
private fun Label(text: String) {
    Text(text, color = SigilColors.bone, fontSize = 16.sp, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
}

@Composable
private fun Hint(text: String) {
    Text(text, color = SigilColors.fog, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun SwitchRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = SigilColors.bone, fontSize = 16.sp)
            Text(body, color = SigilColors.fog, fontSize = 13.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = LocalAccent.current, checkedThumbColor = LocalLook.current.onAccent),
        )
    }
}

/** Segmented choice. */
@Composable
private fun Pills(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val accent = LocalAccent.current
    val look = LocalLook.current
    Row(
        Modifier.clip(pill()).background(SigilColors.raise).border(0.5.dp, SigilColors.line, pill()).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { (id, label) ->
            val on = id == selected
            Text(
                label,
                color = if (on) look.onAccent else SigilColors.fog,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                modifier = Modifier.clip(pill()).background(if (on) accent else Color.Transparent).clickable { onSelect(id) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/** Scrolling chips. */
@Composable
private fun Chips(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val accent = LocalAccent.current
    val look = LocalLook.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(options) { (id, label) ->
            val on = id == selected
            Text(
                label,
                color = if (on) look.onAccent else SigilColors.fog,
                fontSize = 14.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                modifier = Modifier.clip(pill()).background(if (on) accent else SigilColors.raise).clickable { onSelect(id) }
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }
    }
}

/** A labeled slider that previews locally and saves when you let go. */
@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    show: (Float) -> String,
    ends: Pair<String, String>? = null,
    steps: Int = 0,
    rainbow: Boolean = false,
    onDone: (Float) -> Unit,
) {
    val accent = LocalAccent.current
    var local by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(top = 12.dp)) {
        Row {
            Text(label, color = SigilColors.bone, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(show(local), color = SigilColors.fog, fontSize = 13.sp)
        }
        Box(contentAlignment = Alignment.Center) {
            if (rainbow) {
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(6.dp).clip(RoundedCornerShape(3.dp))
                        .background(Brush.horizontalGradient((0..6).map { hsl(it * 60f, 0.7f, 0.6f) }))
                )
            }
            Slider(
                value = local.coerceIn(range),
                onValueChange = { local = it },
                onValueChangeFinished = { onDone(local) },
                valueRange = range,
                steps = steps,
                colors = SliderDefaults.colors(
                    thumbColor = if (rainbow) hsl(local, 0.7f, 0.6f) else SigilColors.bone,
                    activeTrackColor = if (rainbow) Color.Transparent else accent,
                    inactiveTrackColor = if (rainbow) Color.Transparent else SigilColors.line,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
            )
        }
        if (ends != null) {
            Row(Modifier.padding(horizontal = 8.dp)) {
                Text(ends.first, color = SigilColors.fog, fontSize = 11.sp)
                Spacer(Modifier.weight(1f))
                Text(ends.second, color = SigilColors.fog, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun BackgroundPicker(a: Appearance) {
    val context = LocalContext.current
    val settings = SigilApp.instance.settings
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // copy into the app so it keeps working after the picker's permission ends
        val dir = File(context.filesDir, "theme").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "background-${System.currentTimeMillis()}.img")
        val ok = runCatching { context.contentResolver.openInputStream(uri)!!.use { input -> out.outputStream().use { input.copyTo(it) } } }.isSuccess
        if (ok) settings.tweak { it.copy(bgImage = out.absolutePath) } else Ui.say("Couldn't use that picture.")
    }
    val bg = a.bgImage?.takeIf { File(it).exists() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(64.dp).clip(rounded(12.dp)).background(SigilColors.raise), Alignment.Center) {
            if (bg != null) AsyncImage(File(bg), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.Rounded.Image, null, tint = SigilColors.fog)
        }
        OutlinedButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
            Text(if (bg == null) "Choose picture" else "Change", color = SigilColors.bone)
        }
        if (bg != null) TextButton(onClick = { File(bg).delete(); settings.tweak { it.copy(bgImage = null) } }) {
            Text("Remove", color = LocalAccent.current)
        }
    }
}

/** A small sample of the current look. */
@Composable
private fun Preview() {
    val accent = LocalAccent.current
    val look = LocalLook.current
    val t = SigilApp.instance.library.history.value.firstOrNull()
    Column(
        Modifier.padding(top = 4.dp).fillMaxWidth().clip(rounded(24.dp))
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.3f + 0.1f * look.glow), SigilColors.raise)))
            .border(0.5.dp, SigilColors.line, rounded(24.dp)).padding(16.dp),
    ) {
        Text("Preview", color = SigilColors.fog, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text("My Wave", fontFamily = Serif, fontSize = 34.sp, color = SigilColors.bone)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(t?.artwork, size = 48.dp, radius = 10.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(t?.title ?: "Song title", color = SigilColors.bone, fontSize = 15.sp, maxLines = 1)
                Text(t?.artist ?: "Artist", color = SigilColors.fog, fontSize = 13.sp, maxLines = 1)
            }
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("Play", { Icon(Icons.Rounded.PlayArrow, null) }, Modifier.weight(1f)) {}
            PillButton("Shuffle", { Icon(Icons.Rounded.Shuffle, null) }, Modifier.weight(1f)) {}
        }
    }
}

/** Built-in and saved looks, with save, share and import. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun Looks(current: Appearance) {
    val settings = SigilApp.instance.settings
    val clipboard = LocalClipboardManager.current
    val look = LocalLook.current
    var naming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val all = Appearance.presets.map { Triple(it.key, it.value, false) } + settings.savedLooks.map { Triple(it.key, it.value, true) }

    Head("Looks")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(all) { (name, l, mine) ->
            val dark = l.mode != "light"
            val swatch = if (l.accentSource == "custom") hsl(l.hue, l.intensity.coerceIn(0.2f, 1f), if (dark) 0.66f else 0.45f) else look.accent
            val bg = if (l.amoled) Color.Black else if (dark) Color(0xFF1A1920) else Color(0xFFF2EEE8)
            Column(
                Modifier.width(104.dp).height(92.dp).clip(RoundedCornerShape(16.dp * l.corners.coerceIn(0.3f, 2f)))
                    .background(Brush.radialGradient(listOf(swatch.copy(alpha = 0.45f * l.glow), bg), radius = 260f))
                    .background(bg.copy(alpha = 1f - 0.45f * l.glow))
                    .border(1.dp, SigilColors.line, RoundedCornerShape(16.dp * l.corners.coerceIn(0.3f, 2f)))
                    .combinedClickable(
                        onClick = { settings.updateAppearance(l.copy(bgImage = current.bgImage)) },
                        onLongClick = { if (mine) deleting = name },
                    )
                    .padding(10.dp),
            ) {
                Box(Modifier.width(26.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(swatch))
                Spacer(Modifier.weight(1f))
                Text(
                    name,
                    maxLines = 2,
                    fontFamily = if (l.displayFont == "serif") Serif else null,
                    fontSize = if (l.displayFont == "serif") 18.sp else 14.sp,
                    fontWeight = if (l.displayFont == "serif") FontWeight.Normal else FontWeight.SemiBold,
                    color = if (dark) Color(0xFFEEE9E3) else Color(0xFF18161C),
                    lineHeight = 18.sp,
                )
                if (mine) Text("Yours", fontSize = 10.sp, color = if (dark) Color(0xFFA19CA8) else Color(0xFF6E6874))
            }
        }
    }
    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { naming = true }) {
            Icon(Icons.Rounded.BookmarkAdd, null, Modifier.size(18.dp), tint = SigilColors.bone)
            Text("  Save look", color = SigilColors.bone)
        }
        OutlinedButton(onClick = {
            clipboard.setText(AnnotatedString(current.export("My Sigil look")))
            Ui.say("Look copied. Send it to a friend; they tap Import.")
        }) {
            Icon(Icons.Rounded.Share, null, Modifier.size(18.dp), tint = SigilColors.bone)
            Text("  Share", color = SigilColors.bone)
        }
        OutlinedButton(onClick = {
            val got = Appearance.import(clipboard.getText()?.text.orEmpty())
            if (got == null) Ui.say("Copy a look first (it starts with riff-theme:).")
            else {
                settings.saveLook(got.name, got.look)
                settings.updateAppearance(got.look.copy(bgImage = current.bgImage))
                Ui.say("Imported “${got.name}”")
            }
        }) {
            Icon(Icons.Rounded.ContentPaste, null, Modifier.size(18.dp), tint = SigilColors.bone)
            Text("  Import", color = SigilColors.bone)
        }
    }
    Hint("Tap a look to use it. Long-press one of yours to delete it.")

    if (naming) NameDialog("Name this look", "", "Save", onDismiss = { naming = false }) { name ->
        settings.saveLook(name.trim(), current)
        Ui.say("Saved “${name.trim()}”")
        naming = false
    }
    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete “$name”?") },
            confirmButton = { TextButton(onClick = { settings.deleteLook(name); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}
