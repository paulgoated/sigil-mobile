package io.github.rafaelvons.riff.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Importer
import io.github.rafaelvons.riff.data.Playlist
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.Wave
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** App-wide UI state: which playlist is open, dialogs, the little message pill. */
object Ui {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val search = SearchState(scope)
    var openPlaylist by mutableStateOf<String?>(null)
    var addToPlaylist by mutableStateOf<Track?>(null)
    var toast by mutableStateOf<String?>(null)
        private set
    var importing by mutableStateOf(false)
        private set
    /** Bumped when custom lyrics change so the lyrics view reloads. */
    var lyricsVersion by mutableIntStateOf(0)
    /** The open tab was tapped again: its page goes back to its top. */
    val backToTop = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private var toastId = 0

    fun say(message: String) {
        toast = message
        val id = ++toastId
        scope.launch {
            delay(maxOf(2800L, message.length * 55L)) // long messages stay long enough to read
            if (toastId == id) toast = null
        }
    }

    /** Searches for what's typed, or imports it if it's a playlist's link. */
    fun find() {
        val typed = search.query.trim()
        if (typed.isEmpty()) return
        if (looksLikePlaylistLink(typed)) importPlaylist(typed) else search.run()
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

/** Up to four covers of a list, as on its page. */
@Composable
internal fun rememberCovers(tracks: List<Track>, most: Int = 4): List<String> =
    remember(tracks, most) { tracks.asSequence().mapNotNull { it.artwork }.distinct().take(most).toList() }

/** Two-by-two artwork mosaic like the desktop playlist covers. It's as wide as [modifier] says, and square. */
@Composable
fun PlaylistCover(playlist: Playlist, modifier: Modifier, radius: Dp = 8.dp) = Mosaic(rememberCovers(playlist.tracks), modifier.aspectRatio(1f).clip(rounded(radius)))

@Composable
internal fun Mosaic(arts: List<String>, modifier: Modifier) = Box(modifier.background(SigilColors.tray), Alignment.Center) {
    when {
        arts.size >= 4 -> Column(Modifier.matchParentSize()) {
            for (r in 0..1) Row(Modifier.weight(1f)) {
                for (c in 0..1) CoverImage(arts[r * 2 + c], Modifier.weight(1f).fillMaxHeight())
            }
        }
        arts.isNotEmpty() -> CoverImage(arts.first(), Modifier.matchParentSize())
        else -> Icon(Glyphs.Wave, null, Modifier.fillMaxSize(0.34f), tint = SigilColors.fog)
    }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val accent = LocalAccent.current
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LocalLook.current.run { card.compositeOverBase(this) }, shape = rounded(28.dp),
        title = { Title(title, 24) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent, unfocusedBorderColor = SigilColors.line, cursorColor = accent),
                shape = rounded(12.dp),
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
        containerColor = LocalLook.current.run { card.compositeOverBase(this) }, shape = rounded(28.dp),
        title = { Title("Add to playlist", 24) },
        text = {
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clip(rounded(12.dp)).clickable { creating = true }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(44.dp).clip(rounded(8.dp)).background(LocalLook.current.soft), Alignment.Center) {
                            Icon(Glyphs.Plus, null, tint = accent)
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
                        PlaylistCover(p, Modifier.size(44.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(p.name, color = SigilColors.bone, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(songCount(p.tracks.size), color = SigilColors.fog, fontSize = 12.sp)
                        }
                        if (has) Icon(Glyphs.Check, "Already added", tint = accent)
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
    Announce(Ui.toast)
    val text = Ui.toast ?: return
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text,
            color = SigilColors.onGlass,
            fontSize = 14.sp,
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .glass(rounded(if (LocalLook.current.glass) 22.dp else 12.dp), thick = true)
                .padding(horizontal = 18.dp, vertical = 11.dp),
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
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, button: @Composable () -> Unit = {}) {
    Column(modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Title(title, 22)
        Text(body, color = SigilColors.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        button()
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
        containerColor = LocalLook.current.run { card.compositeOverBase(this) }, shape = rounded(28.dp),
        title = { Title("Paste a song list", 24) },
        text = {
            Column {
                Text("One song per line, like “Artist - Title”. Or open a CSV or text file exported from Spotify or another app, up to ${Importer.MAX_SONGS} songs.", color = SigilColors.fog, fontSize = 13.sp)
                TextButton(onClick = { pick.launch(arrayOf("*/*")) }) { Text("Open a file", color = accent) }
                fileNote?.let { Text(it, color = SigilColors.bone, fontSize = 13.sp) }
                OutlinedTextField(
                    value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Playlist name") },
                    colors = colors, shape = rounded(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                )
                if (file == null) OutlinedTextField(
                    value = text, onValueChange = { text = it }, label = { Text("Songs") },
                    colors = colors, shape = rounded(12.dp),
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
