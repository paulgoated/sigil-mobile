package io.github.rafaelvons.riff.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.palette.graphics.Palette
import io.github.rafaelvons.riff.BuildConfig
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Appearance
import io.github.rafaelvons.riff.data.CloudClient
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Translator
import io.github.rafaelvons.riff.data.Updater
import kotlinx.coroutines.flow.map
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
                .padding(top = 2.dp, bottom = 40.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                RoundButton(Glyphs.Back, "Back", color = if (LocalLook.current.glass) SigilColors.button else Color.Transparent, iconSize = 22.dp, onClick = onClose)
                button()
            }
            Title(title, 34, Modifier.padding(horizontal = PageSide, vertical = 4.dp))
            content()
        }
    }
}

/** The name of a group of settings. */
@Composable
fun SettingsHead(text: String) = Title(text, 18, Modifier.padding(start = PageSide, end = PageSide, top = 26.dp, bottom = 9.dp))

/** A group of settings on a card. */
@Composable
fun SettingsCard(content: @Composable ColumnScope.() -> Unit) = Card(Modifier.padding(horizontal = CardSide).fillMaxWidth()) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), content = content)
}

/** The line between two settings. */
@Composable
internal fun Between() = HorizontalDivider(color = SigilColors.line)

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
        SettingsCard {
            SwitchRow(
                "Autoplay similar songs",
                "When the queue ends, keep playing a radio based on the last YouTube or YT Music song.",
                settings.autoplay,
            ) { settings.updateAutoplay(it) }
        }

        SettingsHead("Audio quality")
        SettingsCard { QualityChoice(Modifier.padding(vertical = 8.dp)) }

        SettingsHead("Look")
        SettingsCard {
            LinkRow(Glyphs.Palette, "Appearance", null, body = "${lookSummary(settings.appearance)}. Theme, colors, background, sizes, corners and looks.") { leave(); openAppearance() }
        }

        SettingsHead("Lyrics")
        SettingsCard {
            WordFillRow("The current line fills in as it's sung.")
            Between()
            TranslateRow()
        }

        SettingsHead("Storage")
        SettingsCard {
            val downloads by app.downloads.tracks.collectAsState()
            Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                RowIcon(Glyphs.Download)
                Column {
                    Text("Downloads", color = SigilColors.bone, fontSize = 16.sp)
                    Text(
                        if (downloads.isEmpty()) "No downloaded songs." else "${songCount(downloads.size)} downloaded · ${formatBytes(app.downloads.totalBytes)}",
                        color = SigilColors.fog, fontSize = 13.sp, fontWeight = FontWeight.Normal,
                    )
                }
            }
        }

        SettingsHead("Cloud server")
        SettingsCard { ServerSection(server, token, onServer = { server = it }, onToken = { token = it }) }

        SettingsHead("About")
        SettingsCard { AboutSection() }
        Pill("Done", Modifier.padding(horizontal = CardSide).fillMaxWidth().padding(top = 24.dp), main = true, onClick = ::leave)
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
        icon = Glyphs.Cloud,
    ) { settings.updateUseServer(it); result = null }
    if (!settings.useServer) return

    val colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent, unfocusedBorderColor = SigilColors.line, cursorColor = accent, focusedLabelColor = accent)
    Column(Modifier.padding(top = 4.dp, bottom = 10.dp), Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = server, onValueChange = { onServer(it); result = null },
            label = { Text("Server address") },
            placeholder = { Text("https://your-server") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            colors = colors,
            shape = rounded(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = token, onValueChange = { onToken(it); result = null },
            label = { Text("Token") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            colors = colors,
            shape = rounded(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Text("The token is in ~/riff-cloud/.env on the server.", color = SigilColors.fog, fontSize = 13.sp, fontWeight = FontWeight.Normal)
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
internal fun WordFillRow(body: String? = null, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val settings = SigilApp.instance.settings
    SwitchRow("Word-by-word fill", body, settings.karaokeWords, modifier, icon) { settings.updateKaraokeWords(it) }
}

/** The language the Translate button on the lyrics translates to. */
@Composable
internal fun TranslateRow(modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val settings = SigilApp.instance.settings
    var menu by remember { mutableStateOf(false) }
    Box {
        val language = Translator.languages.firstOrNull { it.first == settings.translateTo }?.second ?: settings.translateTo
        LinkRow(icon, "Translate lyrics to", language, modifier, forward = Glyphs.Down, role = Role.DropdownList) { menu = true }
        if (menu) Menu(Translator.languages.map { (code, name) -> Item(name, chosen = code == settings.translateTo) { settings.updateTranslateTo(code) } }) { menu = false }
    }
}

internal fun qualityLabel(quality: String) = when (quality) { "best" -> "High · Opus"; "aac" -> "Standard · AAC"; else -> "Data saver" }

@Composable
internal fun QualityChoice(modifier: Modifier = Modifier) = Column(modifier) {
    val app = SigilApp.instance
    val settings = app.settings
    PillSwitch(listOf("best", "aac", "saver"), settings.streamQuality, { qualityLabel(it).substringBefore(" · ") }, Modifier.fillMaxWidth()) {
        settings.updateStreamQuality(it)
        app.device.clearStreams()
    }
    Text(
        when (settings.streamQuality) {
            "best" -> "The best stream YouTube has, usually Opus around 130–160 kbps. If a song won't play, switch to Standard."
            "aac" -> "AAC (M4A) around 128 kbps. Plays everywhere."
            else -> "The smallest stream, around 50–70 kbps. Saves data."
        } + " Applies to streaming and new downloads. YouTube and SoundCloud don't offer lossless (FLAC), so High is the best available. FLAC and other files on your phone play as they are, in Library → On this phone.",
        Modifier.padding(top = 10.dp), color = SigilColors.fog, fontSize = 13.sp, fontWeight = FontWeight.Normal,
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
            Text("Sigil ${BuildConfig.VERSION_NAME}", color = SigilColors.bone, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            if (status != null) Text(status, color = SigilColors.fog, fontSize = 14.sp, fontWeight = FontWeight.Normal)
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
    UpdateStatus(Modifier.padding(vertical = 8.dp))
    Between()
    SwitchRow("Check for updates at start", "Asks GitHub whether a newer version is out.", settings.updateCheck) { settings.updateUpdateCheck(it) }
    Between()
    LinkRow(null, "Licenses", null) { links.openUri("https://github.com/paulgoated/sigil-mobile/blob/main/app/src/main/assets/NOTICE.md") }
    Between()
    LinkRow(null, "Source code", null) { links.openUri("https://github.com/paulgoated/sigil-mobile") }
    Text(
        "Uses NewPipe Extractor. Free software under the GNU GPL 3.0. Lyrics from LRCLIB. Translations by Google Translate.",
        Modifier.padding(top = 4.dp, bottom = 10.dp), color = SigilColors.fog, fontSize = 13.sp, fontWeight = FontWeight.Normal,
    )
}
