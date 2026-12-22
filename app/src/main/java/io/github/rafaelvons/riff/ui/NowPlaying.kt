package io.github.rafaelvons.riff.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.media3.common.Player
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.PlayerConnection

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(player: PlayerConnection, onClose: () -> Unit) {
    val track = player.current
    val accent = LocalAccent.current
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showAudio by rememberSaveable { mutableStateOf(false) }
    var translate by rememberSaveable { mutableStateOf(false) }
    var editLyrics by remember { mutableStateOf(false) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }

    // Taps stay on this screen. Not with clickable, which TalkBack would read as one big button.
    Box(Modifier.fillMaxSize().background(SigilColors.base).pointerInput(Unit) { detectTapGestures { } }) {
        // Blurred artwork wash behind everything (blur needs Android 12+, otherwise it's just dimmed).
        AsyncImage(
            model = track?.artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().then(
                SigilApp.instance.settings.appearance.let { a ->
                    if (a.performance || a.npBlur < 1f) Modifier else Modifier.blur(a.npBlur.dp)
                }
            ),
            alpha = 0.5f,
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(accent.copy(alpha = 0.18f), Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.75f)))
            )
        )

        if (track == null) {
            IconButton(onClick = onClose, modifier = Modifier.statusBarsPadding()) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = SigilColors.bone)
            }
            return@Box
        }

        // Also keeps clear of the camera cutout, which is at the side in landscape.
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
            val wide = maxWidth > maxHeight && maxWidth >= 560.dp
            val short = maxHeight < 600.dp
            val touch = LocalMinimumInteractiveComponentSize.current
            val density = LocalDensity.current
            fun lines(size: Int) = with(density) { size.sp.toDp() }
            // What's left between the top bar and the scrubber.
            val room = maxHeight - touch * 3 - lines(18) - if (short) 72.dp else 116.dp
            val titleRoom = lines(if (short) 50 else 90) + 8.dp
            val lyricsBelow = showLyrics && !wide
            val titleOnTop = room < titleRoom || (lyricsBelow && room < 300.dp)
            // Even the controls don't fit, such as in a small split-screen window.
            val scroll = room < 0.dp || (lyricsBelow && room < touch + 90.dp)

            val lyricsPane: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LyricChip("Translate", Icons.Rounded.Translate, translate) { translate = !translate }
                        LyricChip("Edit", Icons.Rounded.Edit, null) { editLyrics = true }
                        LyricChip("Full screen", Icons.Rounded.Fullscreen, null) { fullscreen = true }
                    }
                    LyricsPane(track, player, translate, Modifier.weight(1f))
                }
            }
            val side: @Composable (Modifier, @Composable (Modifier) -> Unit) -> Unit = { modifier, middle ->
                Column(modifier.then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
                    TopBar(track, player, titleOnTop, short, onClose) { showAudio = true }
                    middle(if (scroll) Modifier.height(if (lyricsBelow) 240.dp else 0.dp) else Modifier.weight(1f))
                    Scrubber(player, Modifier.padding(top = if (short) 0.dp else 12.dp))
                    Controls(player, short)
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = if (short) 0.dp else 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { showLyrics = !showLyrics }) {
                            Icon(Icons.Rounded.Lyrics, if (showLyrics) "Hide lyrics" else "Show lyrics", tint = if (showLyrics) accent else SigilColors.fog)
                        }
                        DownloadButton(track)
                        IconButton(onClick = { Ui.addToPlaylist = track }) {
                            Icon(Icons.Rounded.PlaylistAdd, "Add to playlist", tint = SigilColors.fog)
                        }
                        IconButton(onClick = { showQueue = true }) {
                            Icon(Icons.Rounded.QueueMusic, "Up next", tint = SigilColors.fog)
                        }
                    }
                }
            }

            if (wide) {
                Row(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    AnimatedContent(showLyrics, Modifier.weight(1f).fillMaxHeight(), { fadeIn() togetherWith fadeOut() }, label = "lyrics") { lyrics ->
                        if (lyrics) lyricsPane(Modifier.fillMaxSize())
                        else Box(Modifier.fillMaxSize().padding(vertical = 12.dp), Alignment.Center) { Cover(track, player) }
                    }
                    side(Modifier.weight(1f).fillMaxHeight()) { modifier ->
                        Box(modifier, Alignment.BottomStart) { if (!titleOnTop) TitleRow(track, short) }
                    }
                }
            } else {
                side(Modifier.fillMaxSize().padding(horizontal = 24.dp)) { modifier ->
                    AnimatedContent(showLyrics, modifier, { fadeIn() togetherWith fadeOut() }, label = "lyrics") { lyrics ->
                        if (lyrics) Column(Modifier.fillMaxSize()) {
                            if (!titleOnTop) Row(Modifier.padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Artwork(track.artwork, size = 60.dp, radius = 12.dp)
                                TitleRow(track, short = true, Modifier.padding(start = 14.dp))
                            }
                            lyricsPane(Modifier.weight(1f))
                        } else if (!titleOnTop) Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                            // The cover takes what's left, or goes when that's too little to see anything.
                            BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth(), Alignment.Center) {
                                if (maxHeight >= 64.dp) Cover(track, player)
                            }
                            Spacer(Modifier.height(if (short) 12.dp else 28.dp))
                            TitleRow(track, short)
                        }
                    }
                }
            }
        }
    }

    if (showQueue) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }, containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow) {
            QueueSheet(player)
        }
    }
    if (showAudio) {
        ModalBottomSheet(onDismissRequest = { showAudio = false }, containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow) {
            AudioSheet()
        }
    }
    if (track != null && editLyrics) {
        val lyrics = rememberLyrics(track)
        LyricsEditor(track, player, lyrics.lines) { editLyrics = false }
    }
    if (track != null && fullscreen) {
        FullscreenLyrics(track, player, translate) { fullscreen = false }
    }
}

/** Shows the song itself when there's no other place for it. */
@Composable
private fun TopBar(track: Track, player: PlayerConnection, withTitle: Boolean, short: Boolean, onClose: () -> Unit, onAudio: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = if (short) 0.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = SigilColors.bone, modifier = Modifier.size(32.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (withTitle) {
                Text(track.title, color = SigilColors.bone, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = SigilColors.fog, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                if (!short) Text("Now playing", color = SigilColors.fog, fontSize = 12.sp)
                val offline = SigilApp.instance.downloads.tracks.collectAsState().value.any { it.key == track.key }
                Text(
                    if (offline) "${track.source.label} · offline" else track.source.label,
                    color = SigilColors.bone.copy(alpha = 0.8f), fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                player.audioFormat?.let { Text(it, color = SigilColors.fog, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        if (withTitle) FavoriteButton(track)
        IconButton(onClick = onAudio) {
            Icon(Icons.Rounded.Tune, "Audio", tint = if (SigilApp.instance.settings.eqEnabled) LocalAccent.current else SigilColors.fog)
        }
    }
}

/** The artwork as the largest square that fits. */
@Composable
private fun Cover(track: Track, player: PlayerConnection) {
    val accent = LocalAccent.current
    val scale by animateFloatAsState(if (player.isPlaying) 1f else 0.86f, spring(dampingRatio = 0.7f, stiffness = 300f), label = "art")
    Artwork(
        track.artwork,
        radius = 22.dp,
        modifier = Modifier
            .testTag("cover")
            .aspectRatio(1f)
            .scale(scale)
            .shadow(40.dp, rounded(22.dp), ambientColor = accent, spotColor = accent),
    )
}

@Composable
private fun TitleRow(track: Track, short: Boolean, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(
                track.title, fontFamily = Serif, color = SigilColors.bone,
                fontSize = if (short) 24.sp else 32.sp, lineHeight = if (short) 28.sp else 34.sp,
                maxLines = if (short) 1 else 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.artist, color = SigilColors.fog,
                fontSize = if (short) 14.sp else 18.sp, lineHeight = if (short) 20.sp else 22.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        FavoriteButton(track)
    }
}

/** [on] is null for chips that do something instead of switching on and off. */
@Composable
private fun LyricChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, on: Boolean?, onClick: () -> Unit) {
    val accent = LocalAccent.current
    val lit = on == true
    Row(
        Modifier
            .minimumInteractiveComponentSize()
            .clip(pill())
            .background(if (lit) accent.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f))
            .then(
                if (on == null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier.toggleable(on, role = Role.Switch) { onClick() }
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (lit) accent else SigilColors.fog, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (lit) SigilColors.bone else SigilColors.fog, fontSize = 13.sp)
    }
}

@Composable
private fun DownloadButton(track: Track) {
    val app = SigilApp.instance
    val accent = LocalAccent.current
    val downloaded by app.downloads.tracks.collectAsState()
    val progress by app.downloads.progress.collectAsState()
    val p = progress[track.key]
    val done = downloaded.any { it.key == track.key }
    IconButton(
        enabled = track.isStreaming,
        onClick = {
            when {
                p != null -> app.downloads.cancel(track)
                done -> { app.downloads.remove(track); Ui.say("Download removed") }
                else -> { app.downloads.download(track); Ui.say("Downloading…") }
            }
        },
    ) {
        when {
            p != null -> CircularProgressIndicator(progress = { p }, modifier = Modifier.size(22.dp).semantics { contentDescription = "Cancel download" }, color = accent, strokeWidth = 2.dp, trackColor = SigilColors.line)
            done -> Icon(Icons.Rounded.DownloadDone, "Remove download", tint = accent)
            track.isStreaming -> Icon(Icons.Rounded.Download, "Download", tint = SigilColors.fog)
            else -> Icon(Icons.Rounded.PhoneAndroid, "On this phone", tint = SigilColors.fog)
        }
    }
}

@Composable
private fun FavoriteButton(track: Track) {
    val library = SigilApp.instance.library
    val favorites by library.favorites.collectAsState()
    val fav = favorites.any { it.key == track.key }
    IconButton(onClick = { library.toggleFavorite(track) }) {
        Icon(
            if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if (fav) "Remove from favorites" else "Add to favorites",
            tint = if (fav) LocalAccent.current else SigilColors.fog,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun Scrubber(player: PlayerConnection, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    var dragging by remember { mutableStateOf<Float?>(null) }
    val total = player.duration.coerceAtLeast(1.0)
    val shown = dragging?.let { it * total } ?: player.position

    Column(modifier) {
        Slider(
            value = dragging ?: player.progress,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { player.seekTo(it * total) }
                dragging = null
            },
            modifier = Modifier.semantics { contentDescription = "Position in the song" },
            colors = SliderDefaults.colors(
                thumbColor = SigilColors.bone,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
            ),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatClock(shown), color = SigilColors.fog, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            val error = player.error
            when {
                error != null -> Text(error, color = SigilColors.warn, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(4f, fill = false))
                player.isLoading && !player.isPlaying -> Text("Fetching…", color = SigilColors.fog, fontSize = 12.sp)
            }
            Spacer(Modifier.weight(1f))
            Text(if (player.duration > 0) "-" + formatClock((player.duration - shown).coerceAtLeast(0.0)) else "--:--", color = SigilColors.fog, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Controls(player: PlayerConnection, short: Boolean) {
    val accent = LocalAccent.current
    Row(Modifier.fillMaxWidth().padding(top = if (short) 0.dp else 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { player.toggleShuffle() }, modifier = Modifier.semantics { stateDescription = if (player.shuffle) "On" else "Off" }) {
            Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (player.shuffle) accent else SigilColors.fog)
        }
        IconButton(onClick = { player.previous() }, modifier = Modifier.size(if (short) 48.dp else 64.dp)) {
            Icon(Icons.Rounded.SkipPrevious, "Previous", tint = SigilColors.bone, modifier = Modifier.size(40.dp))
        }
        Box(
            Modifier.size(if (short) 64.dp else 80.dp).clip(rounded(40.dp)).background(SigilColors.bone).clickable(role = Role.Button) { player.toggle() },
            contentAlignment = Alignment.Center,
        ) {
            if (player.isLoading && !player.isPlaying) {
                CircularProgressIndicator(Modifier.size(32.dp).semantics { contentDescription = "Loading" }, color = SigilColors.base, strokeWidth = 3.dp)
            } else {
                Icon(
                    if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (player.isPlaying) "Pause" else "Play",
                    tint = SigilColors.base,
                    modifier = Modifier.size(44.dp),
                )
            }
        }
        IconButton(onClick = { player.next() }, modifier = Modifier.size(if (short) 48.dp else 64.dp)) {
            Icon(Icons.Rounded.SkipNext, "Next", tint = SigilColors.bone, modifier = Modifier.size(40.dp))
        }
        IconButton(
            onClick = { player.cycleRepeat() },
            modifier = Modifier.semantics {
                stateDescription = when (player.repeatMode) {
                    Player.REPEAT_MODE_ONE -> "This song"
                    Player.REPEAT_MODE_ALL -> "All songs"
                    else -> "Off"
                }
            },
        ) {
            Icon(
                if (player.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                "Repeat",
                tint = if (player.repeatMode != Player.REPEAT_MODE_OFF) accent else SigilColors.fog,
            )
        }
    }
}

@Composable
private fun LyricsPane(track: Track, player: PlayerConnection, translate: Boolean, modifier: Modifier = Modifier) {
    val accent = LocalAccent.current
    val lyrics = rememberLyrics(track)
    val translation = rememberTranslation(lyrics.lines, translate)

    Box(modifier.fillMaxWidth().testTag("lyrics"), contentAlignment = Alignment.Center) {
        val current = lyrics.lines
        when {
            current != null -> LyricsList(current, player, translation)
            lyrics.missing -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No lyrics found", fontFamily = Serif, fontSize = 28.sp, color = SigilColors.bone)
                Text("LRCLIB doesn't have this song. Tap Edit to add your own.", color = SigilColors.fog, fontSize = 14.sp)
            }
            else -> CircularProgressIndicator(color = accent)
        }
    }
}

@Composable
private fun QueueSheet(player: PlayerConnection) {
    LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp)) {
        player.current?.let { now ->
            item { SectionTitle("Now playing", Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
            item { TrackRow(now, player) {} }
        }
        item { SectionTitle(if (player.shuffle) "Up next, shuffled" else "Up next", Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
        if (player.upNext.isEmpty()) item {
            Text("Sigil will add similar songs when the queue runs out.", color = SigilColors.fog, modifier = Modifier.padding(horizontal = 20.dp))
        }
        items(player.upNext) { q ->
            TrackRow(q.track, player, removeLabel = "Remove from queue", onRemove = { player.remove(q) }) { player.jumpTo(q) }
        }
    }
}
