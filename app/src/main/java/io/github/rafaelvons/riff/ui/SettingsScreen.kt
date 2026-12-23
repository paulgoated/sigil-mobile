package io.github.rafaelvons.riff.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.rafaelvons.riff.BuildConfig
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Appearance
import io.github.rafaelvons.riff.data.CloudClient
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Translator
import io.github.rafaelvons.riff.data.Updater
import kotlinx.coroutines.launch

/**
 * Something over the whole app, behind the system bars too. Not a Dialog: those leave strips there.
 * Whoever opens it hides what's below from TalkBack.
 */
@Composable
fun FullPage(onClose: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }, content = content) // taps stay here
}

/** A page of settings over the whole app. */
@Composable
fun SettingsPage(title: String, onClose: () -> Unit, button: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    FullPage(onClose) {
        Column(
            Modifier.fillMaxSize().background(SigilColors.base).windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState())
                .padding(start = PageSide, end = PageSide, top = 6.dp, bottom = 40.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundButton(Glyphs.Back, "Back", onClick = onClose)
                Title(title, 28, Modifier.weight(1f).padding(horizontal = 12.dp))
                button()
            }
            content()
        }
    }
}

/** The name of a group of settings. */
@Composable
fun SettingsHead(text: String) = Title(text, 22, Modifier.padding(top = 28.dp, bottom = 6.dp))

/** A sheet that slides up from below. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
) {
    // It has a window of its own, whose system buttons would follow the phone's theme instead of Sigil's.
    val dark = LocalLook.current.dark
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        WindowCompat.getInsetsController(window, view).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
    }
    content()
}

@Composable
fun SettingsScreen(openAppearance: () -> Unit, onClose: () -> Unit) {
    val app = SigilApp.instance
    val settings = app.settings
    var server by remember { mutableStateOf(settings.serverUrl) }
    var token by remember { mutableStateOf(settings.token) }

    // Everything else here applies right away, so leaving in any way keeps the server too.
    fun save() { if (server != settings.serverUrl || token != settings.token) settings.updateServer(server, token) }
    fun leave() { save(); onClose() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { save() } // turning the phone, or going to copy the token elsewhere

    SettingsPage("Settings", ::leave) {
        SettingsHead("Playback")
        SwitchRow(
            "Autoplay similar songs",
            "When the queue ends, keep playing a radio based on the last YouTube or YT Music song.",
            settings.autoplay,
        ) { settings.updateAutoplay(it) }

        SettingsHead("Audio quality")
        QualityChoice()

        SettingsHead("Look")
        Card(Modifier.fillMaxWidth().padding(top = 4.dp), radius = 20.dp, onClick = { leave(); openAppearance() }) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Appearance", color = SigilColors.bone, fontSize = 16.sp)
                    Text(
                        "${lookSummary(settings.appearance)}. Theme, colors, background, sizes, corners and looks.",
                        color = SigilColors.fog, fontSize = 13.sp,
                    )
                }
                Icon(Glyphs.Forward, null, Modifier.size(18.dp), tint = SigilColors.fog)
            }
        }

        SettingsHead("Lyrics")
        WordFillRow("The current line fills in as it's sung.")
        TranslateRow()

        SettingsHead("Storage")
        val downloads by app.downloads.tracks.collectAsState()
        Text(
            if (downloads.isEmpty()) "No downloaded songs." else "${songCount(downloads.size)} downloaded · ${formatBytes(app.downloads.totalBytes)}",
            color = SigilColors.fog, fontSize = 14.sp,
        )

        SettingsHead("Cloud server")
        ServerSection(server, token, onServer = { server = it }, onToken = { token = it })

        SettingsHead("About")
        AboutSection()
        Pill("Done", Modifier.fillMaxWidth().padding(top = 24.dp), main = true, onClick = ::leave)
    }
}

@Composable
private fun ServerSection(server: String, token: String, onServer: (String) -> Unit, onToken: (String) -> Unit) {
    val app = SigilApp.instance
    val settings = app.settings
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    SwitchRow(
        "Use my cloud server",
        if (settings.useServer) "Songs are found and fetched by your server."
        else "Off: Sigil finds and plays songs straight from YouTube and SoundCloud on this phone.",
        settings.useServer,
    ) { settings.updateUseServer(it); result = null }
    if (!settings.useServer) return

    val colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent, unfocusedBorderColor = SigilColors.line, cursorColor = accent, focusedLabelColor = accent)
    Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = server, onValueChange = { onServer(it); result = null },
            label = { Text("Server address") },
            placeholder = { Text("https://your-server") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            colors = colors,
            shape = rounded(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = token, onValueChange = { onToken(it); result = null },
            label = { Text("Token") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            colors = colors,
            shape = rounded(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Text("The token is in ~/riff-cloud/.env on the server.", color = SigilColors.fog, fontSize = 13.sp)
        Pill(if (testing) "Testing…" else "Test connection", enabled = !testing && server.isNotBlank() && token.isNotBlank()) {
            settings.updateServer(server, token)
            val client = CloudClient.from(settings, app.http)
            if (client == null) result = false to "That address doesn't look right."
            else scope.launch {
                testing = true
                result = try {
                    val health = client.health()
                    client.search("test", Source.YTM) // health is public; this checks the token
                    true to "Connected. yt-dlp ${health.yt_dlp ?: "?"} on the server."
                } catch (e: Exception) {
                    false to (e.message ?: "Connection failed.")
                }
                testing = false
            }
        }
        Announce(result?.second)
        result?.let { (ok, message) -> Text(message, color = if (ok) SigilColors.good else SigilColors.warn, fontSize = 14.sp) }
    }
}

/** "Dark, accent from the cover". */
internal fun lookSummary(a: Appearance): String {
    val mode = when (a.mode) { "light" -> "Light"; "auto" -> "Auto"; else -> "Dark" }
    val accent = when (a.accentSource) { "system" -> "wallpaper accent"; "custom" -> "custom accent"; else -> "accent from the cover" }
    return listOfNotNull(mode, Appearance.palettes[a.palette]?.lowercase().takeIf { a.palette != "classic" }, accent).joinToString(", ")
}

@Composable
internal fun WordFillRow(body: String? = null, modifier: Modifier = Modifier) {
    val settings = SigilApp.instance.settings
    SwitchRow("Word-by-word fill", body, settings.karaokeWords, modifier) { settings.updateKaraokeWords(it) }
}

/** The language the Translate button on the lyrics translates to. */
@Composable
internal fun TranslateRow(modifier: Modifier = Modifier) {
    val settings = SigilApp.instance.settings
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.DropdownList) { menu = true }.then(modifier).heightIn(min = 52.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
        ) {
            Text("Translate lyrics to", Modifier.weight(1f), color = SigilColors.bone, fontSize = 16.sp)
            Text(Translator.languages.firstOrNull { it.first == settings.translateTo }?.second ?: settings.translateTo, color = SigilColors.fog, fontSize = 15.sp)
            Icon(Glyphs.Down, null, Modifier.size(16.dp), tint = SigilColors.fog)
        }
        Box(Modifier.align(Alignment.BottomEnd)) {
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                Translator.languages.forEach { (code, name) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { settings.updateTranslateTo(code); menu = false })
                }
            }
        }
    }
}

internal fun qualityLabel(quality: String) = when (quality) { "best" -> "High · Opus"; "aac" -> "Standard · AAC"; else -> "Data saver" }

@Composable
internal fun QualityChoice() {
    val app = SigilApp.instance
    val settings = app.settings
    PillSwitch(listOf("best", "aac", "saver"), settings.streamQuality, ::qualityLabel, Modifier.padding(top = 4.dp)) {
        settings.updateStreamQuality(it)
        app.device.clearStreams()
    }
    Text(
        when (settings.streamQuality) {
            "best" -> "The best stream YouTube has, usually Opus around 130–160 kbps. If a song won't play, switch to Standard."
            "aac" -> "AAC (M4A) around 128 kbps. Plays everywhere."
            else -> "The smallest stream, around 50–70 kbps. Saves data."
        } + " Applies to streaming and new downloads. YouTube and SoundCloud don't offer lossless (FLAC), so High is the best available. FLAC and other files on your phone play as they are, in Library → On this phone.",
        Modifier.padding(top = 10.dp), color = SigilColors.fog, fontSize = 13.sp,
    )
}

/** How the search for a newer version is going, with a button for what to do next. */
@Composable
internal fun UpdateStatus(modifier: Modifier = Modifier) {
    val updater = SigilApp.instance.updater
    val state = updater.state
    val status = when (state) {
        Updater.State.Idle -> null
        Updater.State.Checking -> "Checking for updates…"
        Updater.State.UpToDate -> "You have the newest version"
        is Updater.State.Available -> "Version ${state.release.version} is available (${formatBytes(state.release.size)})." +
            state.release.notes.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
        is Updater.State.Downloading -> "Downloading: ${state.percent}%"
        is Updater.State.Ready -> "Version ${state.release.version} is downloaded. Android asks before it installs."
        is Updater.State.Failed -> state.message
    }
    val (label, action) = when (state) {
        is Updater.State.Available -> "Update now" to { updater.download(state.release) }
        is Updater.State.Ready -> "Install" to { updater.install(state.apk) }
        Updater.State.UpToDate -> "Check again" to { updater.check(quiet = false) }
        else -> "Check for updates" to { updater.check(quiet = false) }
    }
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Title(BuildConfig.VERSION_NAME, 34)
            if (status != null) Text(status, Modifier.padding(top = 2.dp), color = SigilColors.fog, fontSize = 13.sp)
        }
        Pill(
            label, main = state is Updater.State.Available || state is Updater.State.Ready,
            enabled = state !is Updater.State.Checking && state !is Updater.State.Downloading, onClick = action,
        )
    }
}

@Composable
private fun AboutSection() {
    val settings = SigilApp.instance.settings
    val links = LocalUriHandler.current
    UpdateStatus()
    SwitchRow("Check for updates at start", "Asks GitHub whether a newer version is out.", settings.updateCheck, Modifier.padding(top = 8.dp)) {
        settings.updateUpdateCheck(it)
    }
    Text(
        "Based on Riff by rootscripts. Unofficial, not affiliated with the original project. " +
            "Uses NewPipe Extractor. Free software under the GNU GPL 3.0. Lyrics from LRCLIB. Translations by Google Translate.",
        Modifier.padding(top = 10.dp), color = SigilColors.fog, fontSize = 13.sp,
    )
    Row {
        TextButton(onClick = { links.openUri("https://github.com/rootscripts/riff") }) { Text("Original Riff", color = LocalAccent.current) }
        TextButton(onClick = { links.openUri("https://github.com/paulgoated/sigil-mobile") }) { Text("Source code", color = LocalAccent.current) }
    }
}
