package io.github.rafaelvons.riff.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Importer
import io.github.rafaelvons.riff.data.LocalMusic
import io.github.rafaelvons.riff.data.Playlist
import io.github.rafaelvons.riff.data.Source
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.PlayerConnection
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// ───────────────────────── Home ─────────────────────────

@Composable
fun HomeScreen(player: PlayerConnection, openAppearance: () -> Unit, openSettings: () -> Unit) {
    val app = SigilApp.instance
    val history by app.library.history.collectAsState()
    val favorites by app.library.favorites.collectAsState()
    val playlists by app.library.playlists.collectAsState()
    val wave by app.library.wave.collectAsState()
    val downloaded by app.downloads.tracks.collectAsState()
    val waveLoading by app.wave.loading.collectAsState()
    val waveError by app.wave.error.collectAsState()

    LaunchedEffect(app.settings.ready) { if (app.settings.ready) app.wave.refresh() }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting(), color = SigilColors.fog, fontSize = 14.sp)
                    Text("Sigil", fontFamily = Serif, fontStyle = FontStyle.Italic, fontSize = 52.sp, lineHeight = 54.sp, color = SigilColors.bone)
                }
                IconButton(onClick = openAppearance) { Icon(Icons.Rounded.Palette, "Appearance", tint = SigilColors.fog) }
                IconButton(onClick = openSettings) { Icon(Icons.Rounded.Settings, "Settings", tint = SigilColors.fog) }
            }
        }
        if (!app.settings.ready) item {
            Column(
                Modifier.padding(20.dp).fillMaxWidth().clip(rounded(24.dp)).background(SigilColors.raise).padding(20.dp)
            ) {
                Text("Connect your server", fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone)
                Spacer(Modifier.height(6.dp))
                Text("The cloud server is switched on but not filled in. Add its address and token, or turn it off to play straight from this phone.", color = SigilColors.fog, fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                Button(onClick = openSettings, colors = ButtonDefaults.buttonColors(containerColor = SigilColors.bone, contentColor = SigilColors.base)) { Text("Open settings") }
            }
        }
        if (app.settings.ready) item {
            WaveHero(
                wave = wave,
                loading = waveLoading,
                error = waveError,
                onPlay = { if (wave.isNotEmpty()) player.play(wave) },
                onShuffle = { if (wave.isNotEmpty()) player.play(wave.shuffled()) },
                onRefresh = { app.wave.refresh(force = true) },
            )
        }
        if (wave.isNotEmpty()) item { Shelf("For you", wave.take(15), player) }
        if (history.isNotEmpty()) item { Shelf("Jump back in", history.take(12), player) }
        if (playlists.isNotEmpty()) item { PlaylistShelf(playlists) }
        if (favorites.isNotEmpty()) item { Shelf("Favorites", favorites.take(12), player) }
        if (downloaded.isNotEmpty()) item { Shelf("Downloaded", downloaded.take(12), player) }
        if (app.settings.ready && history.isEmpty() && wave.isEmpty() && !waveLoading) item {
            Column(Modifier.padding(20.dp)) {
                Text("Nothing played yet", fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone)
                Text("Search for a song to start. My Wave learns from what you play.", color = SigilColors.fog, fontSize = 14.sp)
            }
        }
    }
}

private fun greeting(): String {
    val h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when (h) {
        in 4..10 -> "Good morning"
        in 11..14 -> "Good afternoon"
        in 15..18 -> "Good evening"
        else -> "Good night"
    }
}

/** The big "My Wave" card from the desktop home. */
@Composable
private fun WaveHero(
    wave: List<Track>,
    loading: Boolean,
    error: String?,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onRefresh: () -> Unit,
) {
    val accent = LocalAccent.current
    val shape = rounded(28.dp)
    Box(
        Modifier
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.38f), accent.copy(alpha = 0.08f), Color(0x22FFFFFF))))
            .border(0.5.dp, SigilColors.line, shape)
            .padding(20.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Made for you", color = SigilColors.bone.copy(alpha = 0.7f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("My Wave", fontFamily = Serif, fontSize = 40.sp, lineHeight = 42.sp, color = SigilColors.bone)
                }
                IconButton(onClick = onRefresh, enabled = !loading) {
                    if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = SigilColors.bone, strokeWidth = 2.dp)
                    else Icon(Icons.Rounded.Refresh, "New mix", tint = SigilColors.bone)
                }
            }
            Text(
                when {
                    wave.isNotEmpty() -> "A never-ending mix from " + wave.take(3).joinToString(", ") { it.artist }.ifBlank { "your music" } + " and more."
                    loading -> "Mixing songs from what you've been playing…"
                    error != null -> error
                    else -> "Play a few songs and Sigil builds a mix around them."
                },
                color = SigilColors.bone.copy(alpha = 0.75f),
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (wave.isNotEmpty()) {
                Box(Modifier.padding(top = 14.dp)) {
                    wave.take(6).forEachIndexed { i, t ->
                        Box(Modifier.offset(x = (32 * i).dp).size(46.dp).clip(rounded(23.dp)).border(2.dp, SigilColors.base, rounded(23.dp))) {
                            Artwork(t.artwork, size = 46.dp, radius = 23.dp)
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onPlay,
                    enabled = wave.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = SigilColors.bone, contentColor = SigilColors.base),
                ) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Play wave", fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onShuffle,
                    enabled = wave.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.12f), contentColor = SigilColors.bone),
                ) {
                    Icon(Icons.Rounded.Shuffle, null)
                }
            }
        }
    }
}

@Composable
private fun Shelf(title: String, tracks: List<Track>, player: PlayerConnection) {
    Column(Modifier.padding(top = 20.dp)) {
        SectionTitle(title, Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(tracks) { i, track ->
                Column(Modifier.width(140.dp).clickable { player.play(tracks, i) }) {
                    Artwork(track.artwork, size = 140.dp, radius = 16.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(track.title, color = SigilColors.bone, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, color = SigilColors.fog, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun PlaylistShelf(playlists: List<Playlist>) {
    Column(Modifier.padding(top = 20.dp)) {
        SectionTitle("Your playlists", Modifier.padding(horizontal = 20.dp))
        Spacer(Modifier.height(10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(playlists, key = { it.id }) { p ->
                Column(Modifier.width(140.dp).clickable { Ui.openPlaylist = p.id }) {
                    PlaylistCover(p, 140.dp, 16.dp)
                    Spacer(Modifier.height(6.dp))
                    Text(p.name, color = SigilColors.bone, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${p.tracks.size} songs", color = SigilColors.fog, fontSize = 12.sp)
                }
            }
        }
    }
}

// ───────────────────────── Search ─────────────────────────

@Composable
fun SearchScreen(player: PlayerConnection) {
    val app = SigilApp.instance
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val accent = LocalAccent.current
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val isLink = Ui.looksLikePlaylistLink(query)

    fun doSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        if (Ui.looksLikePlaylistLink(q)) {
            focus.clearFocus()
            Ui.importPlaylist(q)
            return
        }
        val client = app.backend()
        if (client == null) {
            error = "Fill in the cloud server in Settings, or turn the server off."
            return
        }
        focus.clearFocus()
        job?.cancel()
        loading = true
        error = null
        val source = app.settings.searchSource.takeIf { it in Source.searchable } ?: Source.YTM
        job = scope.launch {
            try {
                val found = client.search(q, source)
                results = found
                if (found.isEmpty()) error = "No results for “$q” on ${source.label}."
            } catch (e: Exception) {
                results = emptyList()
                error = e.message ?: "Search failed."
            } finally {
                loading = false
            }
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Text("Search", fontFamily = Serif, fontSize = 44.sp, color = SigilColors.bone, modifier = Modifier.padding(start = 20.dp, top = 8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Songs, artists, or a playlist link") },
            leadingIcon = { Icon(if (isLink) Icons.Rounded.Link else Icons.Rounded.Search, null) },
            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Clear") } },
            singleLine = true,
            shape = rounded(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { doSearch() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = accent.copy(alpha = 0.6f),
                unfocusedBorderColor = SigilColors.line,
                focusedContainerColor = SigilColors.raise,
                unfocusedContainerColor = SigilColors.raise,
                cursorColor = accent,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        PillSwitch(
            options = Source.searchable,
            selected = app.settings.searchSource,
            label = { it.label },
            modifier = Modifier.padding(horizontal = 16.dp),
        ) { s -> app.settings.updateSearchSource(s); if (query.isNotBlank() && !isLink) doSearch() }

        if (isLink) {
            Row(
                Modifier.padding(16.dp).fillMaxWidth().clip(rounded(20.dp)).background(accent.copy(alpha = 0.14f))
                    .clickable(enabled = !Ui.importing) { focus.clearFocus(); Ui.importPlaylist(query) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Link, null, tint = accent)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    val service = Ui.linkService(query)
                    Text("Import this $service playlist", color = SigilColors.bone, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (Importer.service(query) != null) "Sigil reads the song list and finds each song on YT Music."
                        else "Saves it to your Library so you can play it here.",
                        color = SigilColors.fog, fontSize = 13.sp,
                    )
                }
                if (Ui.importing) CircularProgressIndicator(Modifier.size(20.dp), color = accent, strokeWidth = 2.dp)
            }
        }

        Box(Modifier.fillMaxSize()) {
            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.TopCenter).padding(top = 40.dp), color = accent)
                error != null -> Text(error!!, color = Color(0xFFFFB066), modifier = Modifier.padding(20.dp))
                results.isEmpty() && !isLink -> Text(
                    "Find something to play on ${app.settings.searchSource.label}.\nPaste a YouTube, YT Music or SoundCloud playlist link to import it.",
                    color = SigilColors.fog, modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
                else -> LazyColumn(contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 16.dp)) {
                    itemsIndexed(results) { i, track ->
                        TrackRow(track, player) { player.play(results, i) }
                    }
                }
            }
        }
    }
}

// ───────────────────────── Library ─────────────────────────

private enum class Shelfs(val label: String) { FAVORITES("Favorites"), PLAYLISTS("Playlists"), DOWNLOADS("Downloads"), PHONE("On this phone"), HISTORY("History") }

@Composable
fun LibraryScreen(player: PlayerConnection) {
    val app = SigilApp.instance
    val library = app.library
    val favorites by library.favorites.collectAsState()
    val history by library.history.collectAsState()
    val downloaded by app.downloads.tracks.collectAsState()
    var section by rememberSaveable { mutableStateOf(Shelfs.FAVORITES) }
    val accent = LocalAccent.current

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Library", fontFamily = Serif, fontSize = 44.sp, color = SigilColors.bone, modifier = Modifier.weight(1f))
            if (section == Shelfs.HISTORY && history.isNotEmpty()) TextButton(onClick = { library.clearHistory() }) { Text("Clear", color = accent) }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(Shelfs.entries) { s ->
                val on = s == section
                Text(
                    s.label,
                    color = if (on) SigilColors.base else SigilColors.fog,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 14.sp,
                    modifier = Modifier
                        .clip(pill())
                        .background(if (on) accent else SigilColors.raise)
                        .clickable { section = s }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        when (section) {
            Shelfs.FAVORITES -> TrackList(favorites, player, "No favorites yet", "Use the heart on a song to keep it here.")
            Shelfs.HISTORY -> TrackList(history, player, "No history yet", "Songs you play show up here.")
            Shelfs.DOWNLOADS -> TrackList(
                downloaded, player, "No downloads yet", "Use ⋮ → Download on any song to keep it on this phone.",
                header = if (downloaded.isNotEmpty()) "${downloaded.size} songs · ${formatBytes(app.downloads.totalBytes)} on this phone" else null,
            )
            Shelfs.PLAYLISTS -> PlaylistsSection()
            Shelfs.PHONE -> PhoneMusicSection(player)
        }
    }
}

@Composable
private fun TrackList(tracks: List<Track>, player: PlayerConnection, emptyTitle: String, emptyBody: String, header: String? = null) {
    if (tracks.isEmpty()) {
        EmptyState(emptyTitle, emptyBody)
        return
    }
    LazyColumn(contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 16.dp)) {
        item {
            Column {
                if (header != null) Text(header, color = SigilColors.fog, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                PlayShuffle(tracks, player)
            }
        }
        itemsIndexed(tracks, key = { i, t -> "$i-${t.key}" }) { i, track ->
            TrackRow(track, player) { player.play(tracks, i) }
        }
    }
}

@Composable
private fun PlayShuffle(tracks: List<Track>, player: PlayerConnection) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PillButton("Play", { Icon(Icons.Rounded.PlayArrow, null) }, Modifier.weight(1f)) { player.play(tracks) }
        PillButton("Shuffle", { Icon(Icons.Rounded.Shuffle, null) }, Modifier.weight(1f)) { player.play(tracks.shuffled()) }
    }
}

@Composable
private fun PlaylistsSection() {
    val library = SigilApp.instance.library
    val playlists by library.playlists.collectAsState()
    var creating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var pasting by remember { mutableStateOf(false) }

    LazyColumn(contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp)) {
        item {
            Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PillButton("New playlist", { Icon(Icons.Rounded.Add, null) }, Modifier.weight(1f)) { creating = true }
                    PillButton("Import link", { Icon(Icons.Rounded.Link, null) }, Modifier.weight(1f)) { importing = true }
                }
                PillButton("Paste a song list", { Icon(Icons.Rounded.Notes, null) }, Modifier.fillMaxWidth()) { pasting = true }
                Text(
                    "Links from YouTube, YT Music, SoundCloud, Spotify, Deezer and Apple Music work. Spotify, Deezer and Apple songs are found on YT Music.",
                    color = SigilColors.fog, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        if (playlists.isEmpty()) item {
            EmptyState("No playlists yet", "Make one, or import one from a link.", Modifier.height(240.dp))
        }
        items(playlists, key = { it.id }) { p ->
            Row(
                Modifier.fillMaxWidth().clip(rounded(14.dp)).clickable { Ui.openPlaylist = p.id }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaylistCover(p, 60.dp, 12.dp)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(p.name, color = SigilColors.bone, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${p.tracks.size} songs", color = SigilColors.fog, fontSize = 13.sp)
                }
            }
        }
    }

    if (creating) NameDialog("New playlist", "", "Create", onDismiss = { creating = false }) { name ->
        val p = library.createPlaylist(name)
        creating = false
        Ui.openPlaylist = p.id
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

@Composable
private fun PhoneMusicSection(player: PlayerConnection) {
    val context = LocalContext.current
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED)
    }
    var tracks by remember { mutableStateOf<List<Track>?>(null) }
    var format by rememberSaveable { mutableStateOf<String?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    LaunchedEffect(granted) {
        if (granted) tracks = runCatching { LocalMusic.scan(context) }.getOrDefault(emptyList())
    }

    when {
        !granted -> Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Music on this phone", fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone)
            Text("Let Sigil read your music files to play them here, offline.", color = SigilColors.fog, fontSize = 14.sp, modifier = Modifier.padding(vertical = 8.dp))
            Button(onClick = { ask.launch(permission) }, colors = ButtonDefaults.buttonColors(containerColor = SigilColors.bone, contentColor = SigilColors.base)) {
                Text("Allow access")
            }
        }
        tracks == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator(color = LocalAccent.current) }
        else -> {
            val all = tracks!!
            val formats = all.groupingBy { it.format ?: "Audio" }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
            Column {
                if (formats.size > 1) {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("All") + formats) { f ->
                            val on = f == (format ?: "All")
                            Text(
                                if (f == "All") "All formats" else "$f · ${all.count { (it.format ?: "Audio") == f }}",
                                color = if (on) SigilColors.bone else SigilColors.fog,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .clip(pill())
                                    .background(if (on) Color.White.copy(alpha = 0.16f) else SigilColors.raise)
                                    .clickable { format = if (f == "All") null else f }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
                val shown = format?.let { f -> all.filter { (it.format ?: "Audio") == f } } ?: all
                TrackList(
                    shown, player, "No music files found", "Songs saved on the phone (MP3, M4A, FLAC…) show up here.",
                    header = "${shown.size} songs" + (format?.let { " in $it" } ?: " on this phone"),
                )
            }
        }
    }
}

// ───────────────────────── Playlist ─────────────────────────

@Composable
fun PlaylistScreen(id: String, player: PlayerConnection, onBack: () -> Unit) {
    val app = SigilApp.instance
    val library = app.library
    val playlists by library.playlists.collectAsState()
    val p = playlists.firstOrNull { it.id == id }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (p == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val total = p.tracks.sumOf { it.duration ?: 0.0 }

    LazyColumn(
        Modifier.fillMaxSize().background(SigilColors.base.copy(alpha = 0.92f)).statusBarsPadding(),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 16.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.Rounded.ArrowBack, "Back", tint = SigilColors.bone) }
                Spacer(Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = SigilColors.fog) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { renaming = true; menu = false })
                        DropdownMenuItem(
                            text = { Text("Download all") },
                            leadingIcon = { Icon(Icons.Rounded.Download, null) },
                            onClick = {
                                p.tracks.filter { it.isStreaming }.forEach(app.downloads::download)
                                Ui.say("Downloading ${p.tracks.count { it.isStreaming && !app.downloads.isDownloaded(it) }} songs…")
                                menu = false
                            },
                        )
                        DropdownMenuItem(text = { Text("Delete playlist") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { confirmDelete = true; menu = false })
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PlaylistCover(p, 200.dp, 22.dp)
                Spacer(Modifier.height(14.dp))
                Text(p.name, fontFamily = Serif, fontSize = 34.sp, lineHeight = 36.sp, color = SigilColors.bone, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "${p.tracks.size} songs" + if (total > 0) " · ${formatClock(total)}" else "",
                    color = SigilColors.fog, fontSize = 14.sp,
                )
            }
        }
        if (p.tracks.isEmpty()) item {
            EmptyState("Empty playlist", "Use ⋮ → Add to playlist on any song.", Modifier.height(240.dp))
        } else {
            item { PlayShuffle(p.tracks, player) }
            itemsIndexed(p.tracks, key = { i, t -> "$i-${t.key}" }) { i, track ->
                TrackRow(track, player, onRemove = { library.removeFromPlaylist(p.id, i) }) { player.play(p.tracks, i) }
            }
        }
    }

    if (renaming) NameDialog("Rename playlist", p.name, "Save", onDismiss = { renaming = false }) { name ->
        library.renamePlaylist(p.id, name)
        renaming = false
    }
    if (confirmDelete) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmDelete = false },
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text("Delete “${p.name}”?", color = SigilColors.bone) },
        text = { Text("The songs stay in your favorites and downloads.", color = SigilColors.fog) },
        confirmButton = {
            TextButton(onClick = { confirmDelete = false; library.deletePlaylist(p.id); onBack() }) { Text("Delete", color = Color(0xFFFF8A80)) }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = SigilColors.fog) } },
    )
}
