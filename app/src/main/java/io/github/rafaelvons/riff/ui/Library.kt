package io.github.rafaelvons.riff.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.LocalMusic
import io.github.rafaelvons.riff.data.Playlist
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.PlayerConnection

/** The lists of songs Sigil keeps besides playlists. Each is a page of its own. */
enum class Shelf(val label: String, val icon: ImageVector) {
    FAVORITES("Favorites", Glyphs.HeartOn),
    DOWNLOADS("Downloads", Glyphs.Download),
    PHONE("On this phone", Glyphs.Phone),
    HISTORY("History", Glyphs.History),
}

@Composable
fun LibraryScreen(player: PlayerConnection, open: (Shelf) -> Unit) {
    val app = SigilApp.instance
    val library = app.library
    val favorites by library.favorites.collectAsState()
    val history by library.history.collectAsState()
    val playlists by library.playlists.collectAsState()
    val downloaded by app.downloads.tracks.collectAsState()
    val phone = rememberPhoneMusic()
    var creating by rememberSaveable { mutableStateOf(false) }
    var importing by rememberSaveable { mutableStateOf(false) }
    var pasting by rememberSaveable { mutableStateOf(false) }

    Page {
        item { PageHeader("Library") { RoundButton(Glyphs.Plus, "New playlist") { creating = true } } }
        item { ImportCard(onLink = { importing = true }, onList = { pasting = true }) }
        item { SectionTitle("Your music") }
        item {
            Column(Modifier.padding(horizontal = PageSide), Arrangement.spacedBy(10.dp)) {
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                    ShelfCard(Shelf.FAVORITES, favorites.size, Modifier.weight(1f), favorites.mapNotNull { it.artwork }.distinct().take(2), open = open)
                    ShelfCard(Shelf.DOWNLOADS, downloaded.size, Modifier.weight(1f), open = open)
                }
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                    ShelfCard(Shelf.PHONE, phone.tracks?.size, Modifier.weight(1f), note = if (phone.allowed) null else "Allow access", open = open)
                    ShelfCard(Shelf.HISTORY, history.size, Modifier.weight(1f), open = open)
                }
            }
        }
        item { SectionTitle("Your playlists") }
        if (playlists.isEmpty()) item {
            Text("No playlists yet. Make one with +, or import one from a link.", Modifier.padding(horizontal = PageSide), color = SigilColors.fog, fontSize = 14.sp)
        }
        items(playlists, key = { it.id }) { PlaylistRow(it, player) }
    }

    if (creating) NameDialog("New playlist", "", "Create", onDismiss = { creating = false }) { name ->
        creating = false
        Ui.openPlaylist = library.createPlaylist(name).id
    }
    if (importing) NameDialog("Paste a playlist link", "", "Import", onDismiss = { importing = false }) { link ->
        importing = false
        if (Ui.looksLikePlaylistLink(link)) Ui.importPlaylist(link)
        else Ui.say("That doesn't look like a playlist link.")
    }
    if (pasting) SongListDialog(onDismiss = { pasting = false }) { name, text ->
        pasting = false
        Ui.importList(name, text)
    }
}

/** Brings playlists in from other apps. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportCard(onLink: () -> Unit, onList: () -> Unit) {
    Card(Modifier.padding(start = PageSide, end = PageSide, top = 12.dp).fillMaxWidth()) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                for (service in listOf("YouTube", "YT Music", "SoundCloud", "Spotify", "Deezer", "Apple Music")) Text(
                    service, Modifier.clip(pill()).background(SigilColors.bone.copy(alpha = 0.1f)).padding(horizontal = 12.dp, vertical = 6.dp),
                    color = SigilColors.bone.copy(alpha = 0.88f), fontSize = 13.sp,
                )
            }
            Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Title("Paste a playlist link", 19)
                    Box(Modifier.clip(rounded(8.dp)).clickable(role = Role.Button, onClick = onList).heightIn(min = 48.dp).padding(end = 8.dp), Alignment.CenterStart) {
                        Text("Or paste a song list", color = SigilColors.fog, fontSize = 13.sp)
                    }
                }
                if (Ui.importing) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp).semantics { contentDescription = "Importing" }, color = LocalAccent.current, strokeWidth = 2.dp)
                else Pill("Import", main = true, onClick = onLink)
            }
        }
    }
}

/** A shelf with how many songs are on it, or a [note] when that isn't known. */
@Composable
private fun ShelfCard(shelf: Shelf, songs: Int?, modifier: Modifier = Modifier, covers: List<String> = emptyList(), note: String? = null, open: (Shelf) -> Unit) {
    Card(modifier.fillMaxHeight(), radius = 24.dp, onClick = { open(shelf) }) {
        Column(Modifier.heightIn(min = 94.dp).padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 10.dp), Arrangement.SpaceBetween) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(shelf.icon, null, Modifier.size(17.dp), tint = SigilColors.bone)
                Text(shelf.label, color = SigilColors.bone, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Row(verticalAlignment = Alignment.Bottom) {
                if (note != null) Text(note, Modifier.weight(1f).padding(bottom = 4.dp), color = SigilColors.fog, fontSize = 14.sp)
                else Text(
                    songs?.toString().orEmpty(), Modifier.weight(1f).semantics { contentDescription = songCount(songs ?: 0) },
                    color = SigilColors.fog, style = titleStyle(32, serif = false), maxLines = 1,
                )
                covers.forEachIndexed { i, cover ->
                    Artwork(cover, Modifier.offset(x = if (i == 0) 6.dp else 0.dp, y = 22.dp).rotate(if (i == 0) -9f else 8f), size = 48.dp, radius = 10.dp)
                }
            }
        }
    }
}

@Composable
private fun PlaylistRow(p: Playlist, player: PlayerConnection) {
    Row(
        Modifier.fillMaxWidth().clickable { Ui.openPlaylist = p.id }.padding(horizontal = PageSide, vertical = 7.dp),
        Arrangement.spacedBy(13.dp), Alignment.CenterVertically,
    ) {
        PlaylistCover(p, 56.dp, 14.dp)
        Column(Modifier.weight(1f)) {
            Text(p.name, color = SigilColors.bone, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(songCount(p.tracks.size), color = SigilColors.fog, fontSize = 13.sp)
        }
        if (p.tracks.isNotEmpty()) RoundButton(Glyphs.Play, "Play ${p.name}", iconSize = 18.dp) { player.play(p.tracks) }
    }
}

// ───────────────────────── a shelf ─────────────────────────

@Composable
fun ShelfScreen(shelf: Shelf, player: PlayerConnection, onBack: () -> Unit) {
    val app = SigilApp.instance
    when (shelf) {
        Shelf.FAVORITES -> {
            val favorites by app.library.favorites.collectAsState()
            Songs(shelf, favorites, player, onBack, "No favorites yet", "Use the heart on a song to keep it here.")
        }
        Shelf.HISTORY -> {
            val history by app.library.history.collectAsState()
            Songs(
                shelf, history, player, onBack, "No history yet", "Songs you play show up here.",
                button = { if (history.isNotEmpty()) Pill("Clear", label = "Clear history") { app.library.clearHistory() } },
            )
        }
        Shelf.DOWNLOADS -> {
            val downloaded by app.downloads.tracks.collectAsState()
            Songs(
                shelf, downloaded, player, onBack, "No downloads yet", "Use ⋯ → Download on any song to keep it on this phone.",
                note = "${songCount(downloaded.size)} · ${formatBytes(app.downloads.totalBytes)} on this phone",
            )
        }
        Shelf.PHONE -> PhoneSongs(player, onBack)
    }
}

/** A page with nothing but songs. [above] goes between its name and the songs. */
@Composable
private fun Songs(
    shelf: Shelf, tracks: List<Track>, player: PlayerConnection, onBack: () -> Unit, emptyTitle: String, emptyBody: String,
    note: String = songCount(tracks.size), button: @Composable () -> Unit = {}, above: LazyListScope.() -> Unit = {},
) = Page {
    item { PageHeader(shelf.label, onBack, button) }
    above()
    if (tracks.isEmpty()) item { EmptyState(emptyTitle, emptyBody, Modifier.fillParentMaxHeight(0.6f)) }
    else {
        item {
            Column(Modifier.padding(start = PageSide, end = PageSide, top = 6.dp, bottom = 8.dp)) {
                Text(note, color = SigilColors.fog, fontSize = 14.sp)
                PlayShuffle(tracks, player, Modifier.padding(top = 10.dp))
            }
        }
        itemsIndexed(tracks, key = { i, t -> "$i-${t.key}" }) { i, track -> TrackRow(track, player) { player.play(tracks, i) } }
    }
}

@Composable
private fun PhoneSongs(player: PlayerConnection, onBack: () -> Unit) {
    val phone = rememberPhoneMusic()
    val all = phone.tracks
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    if (!phone.allowed || all == null) return Page {
        item { PageHeader(Shelf.PHONE.label, onBack) }
        item {
            if (phone.allowed) Box(Modifier.fillParentMaxHeight(0.6f).fillMaxWidth(), Alignment.Center) { CircularProgressIndicator(color = LocalAccent.current) }
            else EmptyState("Music on this phone", "Let Sigil read your music files to play them here, offline.", Modifier.fillParentMaxHeight(0.6f)) {
                Pill("Allow access", Modifier.padding(top = 14.dp), main = true, onClick = phone.ask)
            }
        }
    }
    val formats = all.groupingBy { it.format ?: "Audio" }.eachCount().entries.sortedByDescending { it.value }
    val format = chosen?.takeIf { c -> formats.any { it.key == c } } // its last song may be gone by now
    val shown = if (format == null) all else all.filter { (it.format ?: "Audio") == format }
    Songs(
        Shelf.PHONE, shown, player, onBack, "No music files found", "Songs saved on the phone (MP3, M4A, FLAC…) show up here.",
        note = songCount(shown.size) + if (format != null) " in $format" else " on this phone",
    ) {
        if (formats.size > 1) item {
            LazyRow(Modifier.selectableGroup().padding(top = 4.dp), contentPadding = PaddingValues(horizontal = PageSide), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { ChoiceChip("All formats", format == null) { chosen = null } }
                items(formats) { (name, songs) -> ChoiceChip("$name · $songs", name == format) { chosen = name } }
            }
        }
    }
}

private class PhoneMusic(val allowed: Boolean, val tracks: List<Track>?, val ask: () -> Unit)

/** What the last look through the phone found. It's shown until the next one is done. */
private var onThisPhone by mutableStateOf<List<Track>?>(null)

/** The music files on this phone, once Sigil may read them. */
@Composable
private fun rememberPhoneMusic(): PhoneMusic {
    val context = LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(allowed) { if (allowed) onThisPhone = runCatching { LocalMusic.scan(context) }.getOrDefault(emptyList()) }
    return PhoneMusic(allowed, onThisPhone) { ask.launch(permission) }
}

// ───────────────────────── a playlist ─────────────────────────

@Composable
fun PlaylistScreen(id: String, player: PlayerConnection, onBack: () -> Unit) {
    val app = SigilApp.instance
    val library = app.library
    val playlists by library.playlists.collectAsState()
    val p = playlists.firstOrNull { it.id == id }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (p == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val total = p.tracks.sumOf { it.duration ?: 0.0 }

    Page(hero = true) {
        item {
            Hero(
                cover = p.tracks.firstNotNullOfOrNull { it.artwork },
                top = {
                    RoundButton(Glyphs.Back, "Back", color = SigilColors.base.copy(alpha = 0.55f), onClick = onBack)
                    Box(Modifier.weight(1f))
                    PlaylistMenu(
                        onRename = { renaming = true },
                        onDownload = {
                            val missing = p.tracks.filter { it.isStreaming && !app.downloads.isDownloaded(it) }
                            missing.forEach(app.downloads::download)
                            Ui.say(if (missing.isEmpty()) "These songs are already on this phone." else "Downloading ${songCount(missing.size)}…")
                        },
                        onDelete = { confirmDelete = true },
                    )
                },
            ) {
                Title(p.name, 34, lines = 3)
                Text(
                    if (p.tracks.isEmpty()) "No songs yet. Use ⋯ → Add to playlist on any song."
                    else songCount(p.tracks.size) + if (total > 0) " · ${formatClock(total)}" else "",
                    Modifier.padding(top = 2.dp), color = SigilColors.bone.copy(alpha = 0.8f), fontSize = 14.sp,
                )
                if (p.tracks.isNotEmpty()) PlayShuffle(p.tracks, player, Modifier.padding(top = 14.dp, bottom = 10.dp))
            }
        }
        itemsIndexed(p.tracks, key = { i, t -> "$i-${t.key}" }) { i, track ->
            TrackRow(track, player, onRemove = { library.removeFromPlaylist(p.id, i) }) { player.play(p.tracks, i) }
        }
    }

    if (renaming) NameDialog("Rename playlist", p.name, "Save", onDismiss = { renaming = false }) { name ->
        library.renamePlaylist(p.id, name)
        renaming = false
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Title("Delete “${p.name}”?", 22) },
        text = { Text("The songs stay in your favorites and downloads.", color = SigilColors.fog) },
        confirmButton = {
            TextButton(onClick = { confirmDelete = false; library.deletePlaylist(p.id); onBack() }) { Text("Delete", color = SigilColors.danger) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = SigilColors.fog) } },
    )
}

@Composable
private fun PlaylistMenu(onRename: () -> Unit, onDownload: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }

    @Composable
    fun Item(text: String, icon: ImageVector, action: () -> Unit) =
        DropdownMenuItem(text = { Text(text) }, leadingIcon = { Icon(icon, null) }, onClick = { menu = false; action() })

    Box {
        RoundButton(Glyphs.More, "More", color = SigilColors.base.copy(alpha = 0.55f)) { menu = true }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            Item("Rename", Icons.Rounded.Edit, onRename)
            Item("Download all", Icons.Rounded.Download, onDownload)
            Item("Delete playlist", Icons.Rounded.DeleteOutline, onDelete)
        }
    }
}
