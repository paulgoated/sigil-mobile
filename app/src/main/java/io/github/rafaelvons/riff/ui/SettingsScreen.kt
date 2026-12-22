package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import io.github.rafaelvons.riff.data.Appearance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import io.github.rafaelvons.riff.BuildConfig
import io.github.rafaelvons.riff.data.Translator
import io.github.rafaelvons.riff.data.Updater
import androidx.compose.ui.platform.LocalUriHandler
import java.io.File
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.CloudClient
import io.github.rafaelvons.riff.data.Source
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(openAppearance: () -> Unit, onClose: () -> Unit) {
    val app = SigilApp.instance
    val settings = app.settings
    val accent = LocalAccent.current
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf(settings.serverUrl) }
    var token by remember { mutableStateOf(settings.token) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = accent,
        unfocusedBorderColor = SigilColors.line,
        cursorColor = accent,
        focusedLabelColor = accent,
    )

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .fillMaxSize()
                .background(SigilColors.base)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Settings", fontFamily = Serif, fontSize = 44.sp, color = SigilColors.bone)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Use my cloud server", color = SigilColors.bone, fontSize = 16.sp)
                    Text(
                        if (settings.useServer) "Songs are found and fetched by your server."
                        else "Off: Sigil finds and plays songs straight from YouTube and SoundCloud on this phone.",
                        color = SigilColors.fog, fontSize = 13.sp,
                    )
                }
                Switch(
                    checked = settings.useServer,
                    onCheckedChange = { settings.updateUseServer(it); result = null },
                    colors = SwitchDefaults.colors(checkedTrackColor = accent, checkedThumbColor = SigilColors.base),
                )
            }
            if (settings.useServer) {
                Text("Cloud server", color = SigilColors.fog, fontSize = 13.sp)
                OutlinedTextField(
                    value = server, onValueChange = { server = it; result = null },
                    label = { Text("Server address") },
                    placeholder = { Text("https://your-server") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    colors = fieldColors,
                    shape = rounded(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token, onValueChange = { token = it; result = null },
                    label = { Text("Token") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    colors = fieldColors,
                    shape = rounded(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("The token is in ~/riff-cloud/.env on the server.", color = SigilColors.fog, fontSize = 13.sp)

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        enabled = !testing && server.isNotBlank() && token.isNotBlank(),
                        onClick = {
                            settings.updateServer(server, token)
                            val client = CloudClient.from(settings, app.http)
                            if (client == null) {
                                result = false to "That address doesn't look right."
                            } else scope.launch {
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
                        },
                    ) {
                        if (testing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                        else Text("Test connection", color = SigilColors.bone)
                    }
                }
                result?.let { (ok, msg) ->
                    Text(msg, color = if (ok) Color(0xFF7BD88F) else Color(0xFFFFB066), fontSize = 14.sp)
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Autoplay similar songs", color = SigilColors.bone, fontSize = 16.sp)
                    Text("When the queue ends, keep playing a radio based on the last YouTube or YT Music song.", color = SigilColors.fog, fontSize = 13.sp)
                }
                Switch(
                    checked = settings.autoplay,
                    onCheckedChange = { settings.updateAutoplay(it) },
                    colors = SwitchDefaults.colors(checkedTrackColor = accent, checkedThumbColor = SigilColors.base),
                )
            }

            QualitySection()
            Text("Look", fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone, modifier = Modifier.padding(top = 12.dp))
            val look = settings.appearance
            Row(
                Modifier.fillMaxWidth().clip(rounded(18.dp)).background(SigilColors.raise)
                    .clickable { onClose(); openAppearance() }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Palette, null, tint = accent)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Appearance", color = SigilColors.bone, fontWeight = FontWeight.SemiBold)
                    Text(
                        listOf(
                            mapOf("dark" to "Dark", "light" to "Light", "auto" to "Auto")[look.mode],
                            Appearance.palettes[look.palette],
                            mapOf("cover" to "accent from the cover", "system" to "wallpaper accent", "custom" to "custom accent")[look.accentSource],
                        ).joinToString(" · ") + "\nTheme, colors, background, sizes, corners, looks",
                        color = SigilColors.fog, fontSize = 13.sp,
                    )
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = SigilColors.fog)
            }
            LyricsSection()

            Text("Storage", fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone, modifier = Modifier.padding(top = 12.dp))
            val downloads by app.downloads.tracks.collectAsState()
            Text(
                if (downloads.isEmpty()) "No downloaded songs."
                else "${downloads.size} downloaded songs · ${formatBytes(app.downloads.totalBytes)}",
                color = SigilColors.fog, fontSize = 14.sp,
            )

            AboutSection()

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { if (settings.useServer) settings.updateServer(server, token); onClose() },
                colors = ButtonDefaults.buttonColors(containerColor = SigilColors.bone, contentColor = SigilColors.base),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save") }
            Text("Lyrics from LRCLIB. Translations by Google Translate.", color = SigilColors.fog, fontSize = 12.sp)
        }
    }
}

@Composable
private fun LyricsSection() {
    val settings = SigilApp.instance.settings
    var menu by remember { mutableStateOf(false) }
    Text("Lyrics", fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone, modifier = Modifier.padding(top = 12.dp))
    SwitchRow("Word-by-word fill", "The current line fills in as it's sung.", settings.karaokeWords) { settings.updateKaraokeWords(it) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Translate to", color = SigilColors.bone, fontSize = 16.sp)
            Text("Used by the Translate button on the lyrics.", color = SigilColors.fog, fontSize = 13.sp)
        }
        Box {
            TextButton(onClick = { menu = true }) {
                Text(Translator.languages.firstOrNull { it.first == settings.translateTo }?.second ?: settings.translateTo, color = LocalAccent.current)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                Translator.languages.forEach { (code, name) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { settings.updateTranslateTo(code); menu = false })
                }
            }
        }
    }
}

@Composable
private fun QualitySection() {
    val app = SigilApp.instance
    val settings = app.settings
    Text("Audio quality", fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone, modifier = Modifier.padding(top = 12.dp))
    PillSwitch(
        options = listOf("best", "aac", "saver"),
        selected = settings.streamQuality,
        label = { when (it) { "best" -> "High · Opus"; "aac" -> "Standard · AAC"; else -> "Data saver" } },
    ) {
        settings.updateStreamQuality(it)
        app.device.clearStreams()
    }
    Text(
        when (settings.streamQuality) {
            "best" -> "The best stream YouTube has, usually Opus around 130–160 kbps. If a song won't play, switch to Standard."
            "aac" -> "AAC (M4A) around 128 kbps. Plays everywhere."
            else -> "The smallest stream, around 50–70 kbps. Saves data."
        } + " Applies to streaming and new downloads. YouTube and SoundCloud don't offer lossless (FLAC), so High is the best available. FLAC and other files on your phone play as they are, in Library → On this phone.",
        color = SigilColors.fog, fontSize = 13.sp,
    )
}

@Composable
private fun AboutSection() {
    val app = SigilApp.instance
    val updater = app.updater
    val links = LocalUriHandler.current
    Text("About", fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone, modifier = Modifier.padding(top = 12.dp))
    val state = updater.state
    Text("Sigil ${BuildConfig.VERSION_NAME}", color = SigilColors.bone, fontSize = 16.sp)
    val status = when (state) {
        Updater.State.Idle -> null
        Updater.State.Checking -> "Checking for updates…"
        Updater.State.UpToDate -> "You have the newest version."
        is Updater.State.Available -> "Version ${state.release.version} is available (${formatBytes(state.release.size)})." +
            state.release.notes.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty()
        is Updater.State.Downloading -> "Downloading: ${state.percent}%"
        is Updater.State.Ready -> "Version ${state.release.version} is downloaded. Android asks before it installs."
        is Updater.State.Failed -> state.message
    }
    if (status != null) Text(status, color = SigilColors.fog, fontSize = 13.sp)
    val (label, action) = when (state) {
        is Updater.State.Available -> "Update now" to { updater.download(state.release) }
        is Updater.State.Ready -> "Install" to { updater.install(state.apk) }
        else -> "Check for updates" to { updater.check(quiet = false) }
    }
    OutlinedButton(
        enabled = state !is Updater.State.Checking && state !is Updater.State.Downloading,
        onClick = action,
    ) { Text(label, color = SigilColors.bone) }
    SwitchRow("Check for updates at start", "Asks GitHub whether a newer version is out.", app.settings.updateCheck) {
        app.settings.updateUpdateCheck(it)
    }
    Text(
        "Based on Riff by rootscripts. Unofficial, not affiliated with the original project. " +
            "Uses NewPipe Extractor. Free software under the GNU GPL 3.0.",
        color = SigilColors.fog, fontSize = 13.sp,
    )
    Row {
        TextButton(onClick = { links.openUri("https://github.com/rootscripts/riff") }) { Text("Original Riff", color = LocalAccent.current) }
        TextButton(onClick = { links.openUri("https://github.com/paulgoated/sigil-mobile") }) { Text("Source code", color = LocalAccent.current) }
    }
}
