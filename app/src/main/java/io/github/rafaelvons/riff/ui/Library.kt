package io.github.rafaelvons.riff.ui

import io.github.rafaelvons.riff.data.Track
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Playlist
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

    val glass = LocalLook.current.glass
    val columns = if (LocalConfiguration.current.screenWidthDp >= 600) 4 else 2
    val notes = mapOf(Shelf.FAVORITES to favorites.size, Shelf.DOWNLOADS to downloaded.size, Shelf.PHONE to phone.songs?.tracks?.size, Shelf.HISTORY to history.size)

    @Composable
    fun ShelfRow(shelf: Shelf, modifier: Modifier) {
        val asks = shelf == Shelf.PHONE && !phone.readable
        val songs = notes[shelf]
        LinkRow(
            if (shelf == Shelf.FAVORITES && glass) Glyphs.Heart else shelf.icon, shelf.label, if (asks) "Allow access" else songs?.toString(), modifier,
            tint = if (glass) LocalAccent.current else SigilColors.fog, description = if (asks || songs == null) null else songCount(songs),
        ) { open(shelf) }
    }

    Page("Library", buttons = { BarButton(Glyphs.Plus, "New playlist") { creating = true } }) {
        val import: @Composable () -> Unit = { ImportCard(onLink = { importing = true }, onList = { pasting = true }) }
        if (glass) {
            items(Shelf.entries) { ShelfRow(it, Modifier.lineBelow(PageSide).padding(horizontal = PageSide)) }
            item { Box(Modifier.padding(top = 12.dp)) { import() } }
        } else {
            item { import() }
            item { SectionTitle("Your music") }
            item {
                Card(Modifier.padding(horizontal = CardSide).fillMaxWidth()) {
                    Column { Shelf.entries.forEach { ShelfRow(it, (if (it == Shelf.entries.last()) Modifier else Modifier.lineBelow(16.dp, 16.dp)).padding(horizontal = 16.dp)) } }
                }
            }
        }
        item { SectionTitle("Your playlists") }
        if (playlists.isEmpty()) item {
            Text("No playlists yet. Make one with +, or import one from a link.", Modifier.padding(horizontal = PageSide), color = SigilColors.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal)
        }
        if (glass) items(playlists.chunked(columns), key = { row -> row.first().id }) { row ->
            Row(Modifier.padding(start = PageSide, end = PageSide, bottom = 18.dp), Arrangement.spacedBy(14.dp)) {
                row.forEach { PlaylistTile(it, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        } else items(playlists, key = { it.id }) { PlaylistRow(it, player) }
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
@Composable
private fun ImportCard(onLink: () -> Unit, onList: () -> Unit) {
    Card(Modifier.padding(start = CardSide, end = CardSide, top = 8.dp).fillMaxWidth()) {
        Column {
            Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Paste a playlist link", color = SigilColors.bone, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("YouTube, YT Music, SoundCloud, Spotify, Deezer, Apple Music", Modifier.padding(top = 2.dp), color = SigilColors.fog, fontSize = 13.sp, fontWeight = FontWeight.Normal)
                }
                if (Ui.importing) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp).semantics { contentDescription = "Importing" }, color = LocalAccent.current, strokeWidth = 2.dp)
                else Pill("Import", main = true, onClick = onLink)
            }
            Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().lineBelow())
            LinkRow(null, "Or paste a song list", null, Modifier.padding(horizontal = 16.dp), onClick = onList)
        }
    }
}

@Composable
private fun PlaylistTile(p: Playlist, modifier: Modifier) = Column(modifier.clickable(interactionSource = null, indication = Squeeze, role = Role.Button) { Ui.openPlaylist = p.id }) {
    PlaylistCover(p, Modifier.fillMaxWidth(), 12.dp)
    Text(p.name, Modifier.padding(top = 8.dp), color = SigilColors.bone, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(songCount(p.tracks.size), color = SigilColors.fog, fontSize = 14.sp, fontWeight = FontWeight.Normal)
}

@Composable
private fun PlaylistRow(p: Playlist, player: PlayerConnection) {
    Row(
        Modifier.fillMaxWidth().clickable { Ui.openPlaylist = p.id }.padding(start = PageSide, end = PageSide - 10.dp, top = 5.dp, bottom = 5.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        PlaylistCover(p, Modifier.size(52.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, color = SigilColors.bone, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(songCount(p.tracks.size), color = SigilColors.fog, fontSize = 14.sp, fontWeight = FontWeight.Normal)
        }
        if (p.tracks.isNotEmpty()) RoundButton(Glyphs.Play, "Play ${p.name}", iconSize = 18.dp, color = Color.Transparent) { player.play(p.tracks) }
    }
}

// ───────────────────────── a shelf ─────────────────────────

@Composable
fun ShelfScreen(shelf: Shelf, player: PlayerConnection, openFolder: (FolderPage) -> Unit, onBack: () -> Unit) {
    val app = SigilApp.instance
    when (shelf) {
        Shelf.FAVORITES -> {
            val favorites by app.library.favorites.collectAsState()
            Songs(shelf.label, favorites, player, onBack, "No favorites yet", "Use the heart on a song to keep it here.")
        }
        Shelf.HISTORY -> {
            val history by app.library.history.collectAsState()
            Songs(
                shelf.label, history, player, onBack, "No history yet", "Songs you play show up here.",
                button = { if (history.isNotEmpty()) Pill("Clear", label = "Clear history") { app.library.clearHistory() } },
            )
        }
        Shelf.DOWNLOADS -> {
            val downloaded by app.downloads.tracks.collectAsState()
            Songs(
                shelf.label, downloaded, player, onBack, "No downloads yet", "Use ⋯ → Download on any song to keep it on this phone.",
                note = "${songCount(downloaded.size)} · ${formatBytes(app.downloads.totalBytes)} on this phone",
            )
        }
        Shelf.PHONE -> PhoneSongs(player, openFolder, onBack)
    }
}

/** A page with nothing but songs. [above] goes between its name and the songs. */
@Composable
internal fun Songs(
    title: String, tracks: List<Track>, player: PlayerConnection, onBack: () -> Unit, emptyTitle: String, emptyBody: String,
    note: String = songCount(tracks.size), button: @Composable () -> Unit = {}, above: LazyListScope.() -> Unit = {},
) {
    val rows = rememberRows(tracks)
    Page(title, onBack, buttons = { button() }) {
        above()
        if (tracks.isEmpty()) item { EmptyState(emptyTitle, emptyBody, Modifier.fillParentMaxHeight(0.6f)) }
        else {
            item {
                Column(Modifier.padding(start = PageSide, end = PageSide, top = 4.dp, bottom = 10.dp)) {
                    Text(note, color = SigilColors.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal)
                    PlayShuffle(tracks, player, Modifier.padding(top = 14.dp))
                }
            }
            songRows(tracks, rows, player)
        }
    }
}

/** The songs a list has now. Its rows look here when they're tapped, so a song more or less doesn't touch the others. */
internal class Rows(val removes: Boolean) {
    var tracks: List<Track> = emptyList()
    var onRemove: ((Int) -> Unit)? = null

    fun play(track: Track, player: PlayerConnection) { at(track)?.let { player.play(tracks, it) } }
    fun remove(track: Track) { at(track)?.let { onRemove?.invoke(it) } }
    private fun at(track: Track) = tracks.indexOfFirst { it === track }.takeIf { it >= 0 }
}

@Composable
internal fun rememberRows(tracks: List<Track>, onRemove: ((Int) -> Unit)? = null): Rows =
    remember { Rows(onRemove != null) }.also { SideEffect { it.tracks = tracks; it.onRemove = onRemove } }

/** Each row goes by its song. One that's there twice gets a number. */
internal fun rowKeys(tracks: List<Track>): List<String> {
    val seen = HashSet<String>(tracks.size * 2)
    return tracks.map { t -> if (seen.add(t.key)) t.key else generateSequence(2) { it + 1 }.map { "${t.key}#$it" }.first(seen::add) }
}

private fun LazyListScope.songRows(tracks: List<Track>, rows: Rows, player: PlayerConnection) {
    val keys = rowKeys(tracks)
    items(tracks.size, key = { keys[it] }) { i ->
        val track = tracks[i]
        val play = remember(rows, track, player) { { rows.play(track, player) } }
        val remove = remember(rows, track) { if (rows.removes) ({ rows.remove(track) }) else null }
        TrackRow(track, player, onRemove = remove, onClick = play)
    }
}

// ───────────────────────── a playlist ─────────────────────────

@Composable
fun PlaylistScreen(id: String, player: PlayerConnection, onAdd: () -> Unit, onBack: () -> Unit) {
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
    val note = if (p.tracks.isEmpty()) "No songs yet. Use ⋯ → Add to playlist on any song."
        else songCount(p.tracks.size) + if (total > 0) " · ${formatClock(total)}" else ""
    val glass = LocalLook.current.glass
    val rows = rememberRows(p.tracks) { library.removeFromPlaylist(id, it) }
    val covers = rememberCovers(p.tracks)
    val screen = LocalConfiguration.current
    val high = minOf(screen.screenWidthDp.dp, screen.screenHeightDp.dp * 0.47f)
    fun download() {
        val missing = p.tracks.filter { it.isStreaming && !app.downloads.isDownloaded(it) }
        missing.forEach(app.downloads::download)
        Ui.say(if (missing.isEmpty()) "These songs are already on this phone." else "Downloading ${songCount(missing.size)}…")
    }

    Page(
        p.name, onBack,
        buttons = { PlaylistButtons(onAdd, onRename = { renaming = true }, onDownload = ::download, onDelete = { confirmDelete = true }) },
        heroEnd = if (glass) high - 80.dp else 100.dp,
        head = if (glass) null else ({ PlaylistHead(p, note) }),
        hero = if (!glass) null else ({ PlaylistHero(p.name, note, covers, high) }),
    ) {
        if (p.tracks.isNotEmpty()) item {
            if (!glass) PlayShuffle(p.tracks, player, Modifier.padding(start = PageSide, end = PageSide, top = 18.dp, bottom = 10.dp))
            else Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 14.dp), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                RoundButton(Glyphs.Shuffle, "Shuffle", size = 48.dp) { player.play(p.tracks.shuffled()) }
                Pill("Play", Modifier.width(168.dp), icon = Glyphs.Play, main = true, color = SigilColors.bone.copy(alpha = 1f), ink = SigilColors.base) { player.play(p.tracks) }
                RoundButton(Glyphs.Download, "Download all", size = 48.dp, onClick = ::download)
            }
        }
        songRows(p.tracks, rows, player)
    }

    if (renaming) NameDialog("Rename playlist", p.name, "Save", onDismiss = { renaming = false }) { name ->
        library.renamePlaylist(p.id, name)
        renaming = false
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        containerColor = LocalLook.current.run { card.compositeOverBase(this) },
        title = { Title("Delete “${p.name}”?", 22) },
        text = { Text("The songs stay in your favorites and downloads.", color = SigilColors.fog) },
        confirmButton = {
            TextButton(onClick = { confirmDelete = false; library.deletePlaylist(p.id); onBack() }) { Text("Delete", color = SigilColors.danger) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = SigilColors.fog) } },
    )
}

/** The covers of a playlist from edge to edge, fading into its name and the songs. */
@Composable
private fun PlaylistHero(name: String, note: String, covers: List<String>, high: Dp) {
    val base = SigilColors.base
    Box(Modifier.fillMaxWidth().height(high), Alignment.BottomCenter) {
        Mosaic(covers, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to base.copy(alpha = 0.4f), 0.2f to base.copy(alpha = 0f), 0.4f to base.copy(alpha = 0f), 0.76f to base.copy(alpha = 0.82f), 0.96f to base,
        )))
        Column(Modifier.padding(horizontal = PageSide), horizontalAlignment = Alignment.CenterHorizontally) {
            Title(name, 28, lines = 2, align = TextAlign.Center)
            Text(note, Modifier.padding(top = 4.dp), color = SigilColors.bone.copy(alpha = 0.86f), fontSize = 15.sp, fontWeight = FontWeight.Normal, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun PlaylistHead(p: Playlist, note: String) = Row(
    Modifier.padding(start = PageSide, end = PageSide, top = 54.dp).fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.Bottom,
) {
    PlaylistCover(p, Modifier.size(136.dp))
    Column(Modifier.weight(1f)) {
        Title(p.name, 26, lines = 3)
        Text(note, Modifier.padding(top = 4.dp), color = SigilColors.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal)
    }
}

@Composable
private fun PlaylistButtons(onAdd: () -> Unit, onRename: () -> Unit, onDownload: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val more: @Composable () -> Unit = {
        Box {
            RoundButton(Glyphs.More, "More", color = Color.Transparent) { menu = true }
            if (menu) Menu(listOf(
                Item("Rename", Glyphs.Edit, action = onRename), Item("Download all", Glyphs.Download, action = onDownload), Item("Delete playlist", Glyphs.Trash, bad = true, action = onDelete),
            )) { menu = false }
        }
    }
    if (LocalLook.current.glass) Row(Modifier.height(44.dp).glass(pill())) {
        RoundButton(Glyphs.Plus, "Add songs", color = Color.Transparent, onClick = onAdd)
        more()
    } else more()
}
