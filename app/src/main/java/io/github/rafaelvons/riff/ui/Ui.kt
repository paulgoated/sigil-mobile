package io.github.rafaelvons.riff.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Importer
import io.github.rafaelvons.riff.data.Playlist
import io.github.rafaelvons.riff.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** App-wide UI state: which playlist is open, dialogs, the little message pill. */
object Ui {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var openPlaylist by mutableStateOf<String?>(null)
    var addToPlaylist by mutableStateOf<Track?>(null)
    var toast by mutableStateOf<String?>(null)
        private set
    var importing by mutableStateOf(false)
        private set
    /** Bumped when custom lyrics change so the lyrics view reloads. */
    var lyricsVersion by mutableIntStateOf(0)

    private var toastId = 0

    fun say(message: String) {
        toast = message
        val id = ++toastId
        scope.launch {
            delay(maxOf(2800L, message.length * 55L)) // long messages stay long enough to read
            if (toastId == id) toast = null
        }
    }

    fun looksLikePlaylistLink(s: String): Boolean {
        val t = s.trim()
        if (t.contains(' ') || (!t.startsWith("http") && !t.contains(".com/") && !t.contains(".link/"))) return false
        return t.contains("list=") || (t.contains("soundcloud.com") && t.contains("/sets/")) || Importer.service(t) != null
    }

    /** Which service a link is from, for labels. */
    fun linkService(s: String): String = Importer.service(s) ?: when {
        "soundcloud" in s -> "SoundCloud"
        "music.youtube" in s -> "YT Music"
        else -> "YouTube"
    }

    fun importPlaylist(link: String) {
        if (importing) return
        importing = true
        val service = Importer.service(link)
        say(if (service != null) "Reading the $service playlist…" else "Reading the playlist…")
        scope.launch {
            try {
                val app = SigilApp.instance
                if (service == null) {
                    val (name, tracks) = app.device.importPlaylist(link)
                    finishImport(name, tracks)
                } else {
                    val (name, wanted) = Importer.read(app.http, link)
                    if (wanted.isEmpty()) throw java.io.IOException("That playlist looks empty.")
                    val cut = service == "Spotify" && wanted.size == Importer.SPOTIFY_PAGE
                    finishImport(
                        name, matchAll(wanted), wanted.size,
                        if (cut) "Spotify links only share the first 100 songs. For all of them, export the playlist as CSV and open it with “Paste a song list”." else null,
                    )
                }
            } catch (e: Exception) {
                say(e.message ?: "Couldn't import that playlist.")
            } finally {
                importing = false
            }
        }
    }

    /** A pasted list of songs, one per line. */
    fun importList(name: String, text: String) {
        if (importing) return
        val wanted = Importer.parseList(text)
        if (wanted.isEmpty()) { say("Paste at least one song."); return }
        importing = true
        scope.launch {
            try {
                finishImport(name.ifBlank { "Imported list" }, matchAll(wanted), wanted.size)
            } catch (e: Exception) {
                say(e.message ?: "Couldn't import that list.")
            } finally {
                importing = false
            }
        }
    }

    private suspend fun matchAll(wanted: List<Importer.Wanted>): List<Track> {
        say("Finding ${minOf(wanted.size, Importer.MAX_SONGS)} songs on YT Music…")
        return Importer.match(SigilApp.instance.http, SigilApp.instance.device, wanted) { done, total ->
            if (done % 3 == 0 || done == total) scope.launch { say("Finding songs on YT Music… $done/$total") }
        }.also { if (it.isEmpty()) throw java.io.IOException("Couldn't find these songs on YT Music.") }
    }

    private fun finishImport(name: String, tracks: List<Track>, wanted: Int = tracks.size, note: String? = null) {
        val p = SigilApp.instance.library.createPlaylist(name, tracks)
        val count = if (tracks.size < wanted) "${tracks.size} of $wanted songs" else "${tracks.size} songs"
        say(note ?: "Imported “$name” · $count")
        openPlaylist = p.id
    }
}

fun formatBytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toDouble())
    b >= 1L shl 20 -> "%.0f MB".format(b / (1L shl 20).toDouble())
    else -> "%.0f KB".format(b / 1024.0)
}

/** Two-by-two artwork mosaic like the desktop playlist covers. */
@Composable
fun PlaylistCover(playlist: Playlist, size: Dp, radius: Dp = 14.dp) {
    val arts = playlist.tracks.mapNotNull { it.artwork }.distinct()
    val shape = rounded(radius)
    when {
        arts.size >= 4 -> Column(Modifier.size(size).clip(shape)) {
            for (r in 0..1) Row {
                for (c in 0..1) Artwork(arts[r * 2 + c], size = size / 2, radius = 0.dp)
            }
        }
        arts.isNotEmpty() -> Artwork(arts.first(), size = size, radius = radius)
        else -> Box(Modifier.size(size).clip(shape).background(SigilColors.raise), Alignment.Center) {
            Icon(Icons.Rounded.LibraryMusic, null, tint = SigilColors.fog, modifier = Modifier.size(size / 3))
        }
    }
}

/** Pill switch like the source picker on desktop. */
@Composable
fun <T> PillSwitch(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val accent = LocalAccent.current
    Row(
        modifier
            .clip(pill())
            .background(SigilColors.raise)
            .border(0.5.dp, SigilColors.line, pill())
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Text(
                label(o),
                color = if (on) SigilColors.base else SigilColors.fog,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                modifier = Modifier
                    .clip(pill())
                    .background(if (on) accent else Color.Transparent)
                    .clickable { onSelect(o) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val accent = LocalAccent.current
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(title, fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent, unfocusedBorderColor = SigilColors.line, cursorColor = accent),
                shape = rounded(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(confirm, color = accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SigilColors.fog) } },
    )
}

@Composable
fun AddToPlaylistDialog(track: Track, onDismiss: () -> Unit) {
    val library = SigilApp.instance.library
    val playlists by library.playlists.collectAsState()
    var creating by remember { mutableStateOf(false) }
    val accent = LocalAccent.current

    if (creating) {
        NameDialog("New playlist", "", "Create", onDismiss = { creating = false }) { name ->
            library.createPlaylist(name, listOf(track))
            Ui.say("Added to “${name.trim()}”")
            onDismiss()
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Add to playlist", fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone) },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clip(rounded(12.dp)).clickable { creating = true }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(44.dp).clip(rounded(10.dp)).background(accent.copy(alpha = 0.2f)), Alignment.Center) {
                            Icon(Icons.Rounded.Add, null, tint = accent)
                        }
                        Text("New playlist", color = accent, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                items(playlists, key = { it.id }) { p ->
                    val has = p.tracks.any { it.key == track.key }
                    Row(
                        Modifier.fillMaxWidth().clip(rounded(12.dp)).clickable(enabled = !has) {
                            library.addToPlaylist(p.id, track)
                            Ui.say("Added to “${p.name}”")
                            onDismiss()
                        }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlaylistCover(p, 44.dp, 10.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(p.name, color = SigilColors.bone, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${p.tracks.size} songs", color = SigilColors.fog, fontSize = 12.sp)
                        }
                        if (has) Icon(Icons.Rounded.Check, "Already added", tint = accent)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = SigilColors.fog) } },
    )
}

/** The small message pill above the mini player. */
@Composable
fun ToastPill(modifier: Modifier = Modifier) {
    val text = Ui.toast ?: return
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text,
            color = Color(0xFFEEE9E3),
            fontSize = 13.sp,
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 4.dp)
                .clip(pill())
                .background(Color(0xF22A2830))
                .border(0.5.dp, SigilColors.line, pill())
                .padding(horizontal = 16.dp, vertical = 9.dp),
        )
    }
}

/** Forwards download results to the message pill. */
@Composable
fun DownloadMessages() {
    val downloads = SigilApp.instance.downloads
    val msg by downloads.message.collectAsState()
    LaunchedEffect(msg) {
        msg?.let { Ui.say(it); downloads.clearMessage() }
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone)
        Text(body, color = SigilColors.fog, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
fun SongListDialog(onDismiss: () -> Unit, onImport: (name: String, text: String) -> Unit) {
    val accent = LocalAccent.current
    var name by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var file by remember { mutableStateOf<String?>(null) }
    var fileNote by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val read = withContext(Dispatchers.IO) { runCatching { readSongFile(context, uri) }.getOrNull() }
            val songs = read?.let { Importer.parseList(it.second).size } ?: 0
            file = read?.second?.takeIf { songs > 0 }
            if (name.isBlank() && file != null) name = read!!.first.substringBeforeLast('.').replace('_', ' ')
            fileNote = if (songs > 0) "$songs songs in ${read!!.first}" else "That file has no song list in it."
        }
    }
    val colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent, unfocusedBorderColor = SigilColors.line, cursorColor = accent, focusedLabelColor = accent)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Paste a song list", fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone) },
        text = {
            Column {
                Text("One song per line, like “Artist - Title”. Or open a CSV or text file exported from Spotify or another app, up to ${Importer.MAX_SONGS} songs.", color = SigilColors.fog, fontSize = 13.sp)
                TextButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text("Open a file", color = accent) }
                fileNote?.let { Text(it, color = SigilColors.bone, fontSize = 13.sp) }
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Playlist name") },
                    colors = colors, shape = rounded(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
                if (file == null) OutlinedTextField(
                    value = text, onValueChange = { text = it }, label = { Text("Songs") },
                    colors = colors, shape = rounded(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 280.dp).padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onImport(name, file ?: text) }, enabled = file != null || text.isNotBlank()) { Text("Import", color = accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SigilColors.fog) } },
    )
}

/** Name and text of a picked file. Song lists are small, so anything past 5 MB is refused. */
private fun readSongFile(context: android.content.Context, uri: android.net.Uri): Pair<String, String> {
    val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Imported list"
    val max = 5 * 1024 * 1024
    val out = java.io.ByteArrayOutputStream()
    context.contentResolver.openInputStream(uri)!!.use { input ->
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > max) throw java.io.IOException("Too big")
        }
    }
    return name to out.toString("UTF-8")
}
