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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import coil3.compose.AsyncImage
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.PlayerConnection

private enum class View(val label: String) { COVER("Cover"), LYRICS("Lyrics"), QUEUE("Queue") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(player: PlayerConnection, onClose: () -> Unit) {
    val track = player.current
    val settings = SigilApp.instance.settings
    var view by rememberSaveable { mutableStateOf(View.COVER) }
    var showAudio by rememberSaveable { mutableStateOf(false) }
    var translate by rememberSaveable { mutableStateOf(false) }
    var editLyrics by remember { mutableStateOf(false) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val glass = rememberGlassBackdrop(settings.glass && !settings.appearance.performance)

    // Taps stay on this screen. Not with clickable, which TalkBack would read as one big button.
    BoxWithConstraints(Modifier.fillMaxSize().background(SigilColors.base).pointerInput(Unit) { detectTapGestures { } }) {
        val wide = maxWidth > maxHeight && maxWidth >= 560.dp
        var panelTop by remember { mutableStateOf(0f) }
        CoverBackdrop(track, blur = wide || view != View.COVER, calm = view != View.COVER, if (wide) 0f else panelTop, Modifier.behindGlass(glass))

        if (track == null) {
            IconButton(onClick = onClose, modifier = Modifier.statusBarsPadding()) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = SigilColors.bone)
            }
            return@BoxWithConstraints
        }

        CompositionLocalProvider(LocalGlass provides glass) {
            // Also keeps clear of the camera cutout, which is at the side in landscape.
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))) {
                val short = maxHeight < 600.dp
                val gap = if (short) 6.dp else 12.dp
                val touch = LocalMinimumInteractiveComponentSize.current
                val density = LocalDensity.current
                fun lines(size: Int) = with(density) { size.sp.toDp() }
                // What's left between the top bar and the controls.
                val room = maxHeight - touch * 3 - lines(18) - 10.dp - gap * 6 - if (short) 64.dp else 88.dp
                val titleRoom = maxOf(touch, lines(if (short) 50 else 90))
                val below = !wide && view != View.COVER
                val titleOnTop = below || room < titleRoom
                // Even the controls don't fit, such as in a small split-screen window.
                val scroll = room < 0.dp || (below && room < touch + 90.dp)

                val pane: @Composable (View, Modifier) -> Unit = { shown, modifier ->
                    when (shown) {
                        View.COVER -> if (wide) Box(modifier, Alignment.Center) { Cover(track, player) } else Spacer(modifier)
                        View.QUEUE -> Queue(player, modifier)
                        View.LYRICS -> Column(modifier) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LyricChip("Translate", Icons.Rounded.Translate, translate) { translate = !translate }
                                LyricChip("Edit", Icons.Rounded.Edit, null) { editLyrics = true }
                                LyricChip("Full screen", Icons.Rounded.Fullscreen, null) { fullscreen = true }
                            }
                            LyricsPane(track, player, translate, Modifier.weight(1f))
                        }
                    }
                }
                val animated: @Composable (Modifier) -> Unit = { modifier ->
                    AnimatedContent(view, modifier, { fadeIn() togetherWith fadeOut() }, label = "view") { pane(it, Modifier.fillMaxSize()) }
                }
                val side: @Composable (Modifier, @Composable (Modifier) -> Unit) -> Unit = { modifier, middle ->
                    Column(
                        modifier.then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(bottom = gap),
                        verticalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        TopBar(track, player, titleOnTop, short, onClose) { showAudio = true }
                        middle(if (scroll) Modifier.fillMaxWidth().height(if (below) 240.dp else 0.dp) else Modifier.fillMaxWidth().weight(1f))
                        Column(Modifier.fillMaxWidth().onGloballyPositioned { panelTop = it.positionInRoot().y }.glass(rounded(28.dp)).padding(horizontal = 14.dp, vertical = gap)) {
                            if (!titleOnTop) TitleRow(track, short)
                            Scrubber(player)
                            Controls(player, short)
                        }
                        GlassTabs(View.entries.map { GlassTab(it.label) }, view.ordinal) { view = View.entries[it] }
                    }
                }

                if (wide) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        animated(Modifier.weight(1f).fillMaxHeight().padding(vertical = gap))
                        // Half, but never too little for five buttons.
                        side(Modifier.width(maxOf((this@BoxWithConstraints.maxWidth - 52.dp) / 2, 290.dp)).fillMaxHeight()) { Spacer(it) }
                    }
                } else side(Modifier.fillMaxSize().padding(horizontal = 12.dp)) { animated(it) }
            }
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

/** The cover behind everything. [calm] makes it quiet enough to read on, down to [panelTop] where the glass starts. */
@Composable
private fun CoverBackdrop(track: Track?, blur: Boolean, calm: Boolean, panelTop: Float, modifier: Modifier) {
    val a = SigilApp.instance.settings.appearance
    val look = LocalLook.current
    val blurs = blur && !a.performance && a.npBlur >= 1f && glassSupported
    Box(modifier.fillMaxSize().background(look.base)) {
        AmbientGlow(look.accent, strength = 0.6f, drawBase = false) // for songs without a cover
        AsyncImage(
            model = track?.artwork,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().then(if (blurs) Modifier.blur(a.npBlur.dp) else Modifier),
        )
        val few = if (blur) 0.3f else 0f
        val veil by animateFloatAsState(if (!calm) few else if (!look.dark) 0.9f else if (blurs) 0.78f else 0.88f, label = "veil")
        Box(
            Modifier.fillMaxSize().drawBehind {
                val strong = look.base.copy(alpha = veil)
                val top = panelTop / size.height
                if (top <= 0f || top >= 0.95f) drawRect(strong)
                else drawRect(Brush.verticalGradient(0f to strong, top to strong, top + 0.05f to look.base.copy(alpha = few.coerceAtMost(veil))))
            }
        )
    }
}

/** Shows the song itself when it's not in the panel below. */
@Composable
private fun TopBar(track: Track, player: PlayerConnection, withTitle: Boolean, short: Boolean, onClose: () -> Unit, onAudio: () -> Unit) {
    val text = SigilColors.onGlass
    val close: @Composable () -> Unit = {
        IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Close", tint = text, modifier = Modifier.size(32.dp)) }
    }
    val buttons: @Composable () -> Unit = {
        MoreButton(track)
        IconButton(onClick = onAudio) {
            Icon(Icons.Rounded.Tune, "Audio", tint = if (SigilApp.instance.settings.eqEnabled) SigilColors.glassAccent else text)
        }
    }
    val top = Modifier.fillMaxWidth().padding(top = if (short) 0.dp else 4.dp)
    if (withTitle) Row(top.glass(rounded(24.dp)), verticalAlignment = Alignment.CenterVertically) {
        close()
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(track.title, color = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FavoriteButton(track)
        buttons()
    } else Row(top, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.glass(rounded(24.dp))) { close() }
        Box(Modifier.weight(1f).padding(horizontal = 8.dp), Alignment.Center) {
            Column(Modifier.glass(rounded(20.dp)).padding(horizontal = 14.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val offline = SigilApp.instance.downloads.tracks.collectAsState().value.any { it.key == track.key }
                Text(
                    if (offline) "${track.source.label} · offline" else track.source.label,
                    color = text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                player.audioFormat?.let { Text(it, color = text, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        Row(Modifier.glass(rounded(24.dp))) { buttons() }
    }
}

/** The artwork as the largest square that fits. */
@Composable
private fun Cover(track: Track, player: PlayerConnection) {
    val accent = LocalAccent.current
    val scale by animateFloatAsState(if (player.isPlaying) 1f else 0.9f, spring(dampingRatio = 0.7f, stiffness = 300f), label = "art")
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
private fun TitleRow(track: Track, short: Boolean) {
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(
                track.title, fontFamily = Serif, color = SigilColors.onGlass,
                fontSize = if (short) 24.sp else 32.sp, lineHeight = if (short) 28.sp else 34.sp,
                maxLines = if (short) 1 else 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.artist, color = SigilColors.onGlass,
                fontSize = if (short) 14.sp else 17.sp, lineHeight = if (short) 20.sp else 22.sp,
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
            .background(if (lit) accent else SigilColors.bone.copy(alpha = 0.08f))
            .then(
                if (on == null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier.toggleable(on, role = Role.Switch) { onClick() }
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (lit) SigilColors.onAccent else SigilColors.fog, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (lit) SigilColors.onAccent else SigilColors.fog, fontSize = 13.sp)
    }
}

/** Playlists and downloads. Turns into a ring while the song downloads. */
@Composable
private fun MoreButton(track: Track) {
    val app = SigilApp.instance
    val downloaded by app.downloads.tracks.collectAsState()
    val progress by app.downloads.progress.collectAsState()
    val p = progress[track.key]
    val done = downloaded.any { it.key == track.key }
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) {
            if (p != null) CircularProgressIndicator(
                progress = { p }, modifier = Modifier.size(22.dp).semantics { contentDescription = "More, downloading" },
                color = SigilColors.onGlass, strokeWidth = 2.dp, trackColor = SigilColors.line,
            )
            else Icon(Icons.Rounded.MoreVert, "More", tint = SigilColors.onGlass)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Add to playlist") }, leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) },
                onClick = { menu = false; Ui.addToPlaylist = track },
            )
            if (track.isStreaming) DropdownMenuItem(
                text = { Text(if (p != null) "Cancel download" else if (done) "Remove download" else "Download") },
                leadingIcon = { Icon(if (done) Icons.Rounded.DownloadDone else Icons.Rounded.Download, null) },
                onClick = {
                    menu = false
                    when {
                        p != null -> app.downloads.cancel(track)
                        done -> { app.downloads.remove(track); Ui.say("Download removed") }
                        else -> { app.downloads.download(track); Ui.say("Downloading…") }
                    }
                },
            )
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
            tint = if (fav) SigilColors.glassAccent else SigilColors.onGlass,
            modifier = Modifier.size(28.dp),
        )
    }
}

@Composable
private fun Scrubber(player: PlayerConnection) {
    val text = SigilColors.onGlass
    var dragging by remember { mutableStateOf<Float?>(null) }
    val total = player.duration.coerceAtLeast(1.0)
    val shown = dragging?.let { it * total } ?: player.position

    Column {
        Slider(
            value = dragging ?: player.progress,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { player.seekTo(it * total) }
                dragging = null
            },
            modifier = Modifier.semantics { contentDescription = "Position in the song" },
            colors = SliderDefaults.colors(
                thumbColor = text,
                activeTrackColor = SigilColors.glassAccent,
                inactiveTrackColor = text.copy(alpha = 0.25f),
            ),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatClock(shown), color = text, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            val error = player.error
            when {
                error != null -> Text(error, color = text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(4f, fill = false))
                player.isLoading && !player.isPlaying -> Text("Fetching…", color = text, fontSize = 12.sp)
            }
            Spacer(Modifier.weight(1f))
            Text(if (player.duration > 0) "-" + formatClock((player.duration - shown).coerceAtLeast(0.0)) else "--:--", color = text, fontSize = 12.sp)
        }
    }
}

@Composable
private fun Controls(player: PlayerConnection, short: Boolean) {
    val text = SigilColors.onGlass
    Row(Modifier.fillMaxWidth().padding(top = if (short) 0.dp else 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { player.toggleShuffle() }, colors = toggled(player.shuffle), modifier = Modifier.semantics { stateDescription = if (player.shuffle) "On" else "Off" }) {
            Icon(Icons.Rounded.Shuffle, "Shuffle")
        }
        IconButton(onClick = { player.previous() }, modifier = Modifier.size(if (short) 48.dp else 64.dp)) {
            Icon(Icons.Rounded.SkipPrevious, "Previous", tint = text, modifier = Modifier.size(40.dp))
        }
        Box(
            Modifier.size(if (short) 64.dp else 80.dp).clip(rounded(40.dp)).background(text).clickable(role = Role.Button) { player.toggle() },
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
            Icon(Icons.Rounded.SkipNext, "Next", tint = text, modifier = Modifier.size(40.dp))
        }
        IconButton(
            onClick = { player.cycleRepeat() },
            colors = toggled(player.repeatMode != Player.REPEAT_MODE_OFF),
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
            )
        }
    }
}

/** Filled while on. A change of tint alone could get lost on glass. */
@Composable
private fun toggled(on: Boolean) = IconButtonDefaults.iconButtonColors(
    containerColor = if (on) LocalAccent.current else Color.Transparent,
    contentColor = if (on) SigilColors.onAccent else SigilColors.onGlass,
)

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
private fun Queue(player: PlayerConnection, modifier: Modifier) {
    LazyColumn(modifier) {
        player.current?.let { now ->
            item { SectionTitle("Now playing", Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
            item { TrackRow(now, player) {} }
        }
        item { SectionTitle(if (player.shuffle) "Up next, shuffled" else "Up next", Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) }
        if (player.upNext.isEmpty()) item {
            Text("Sigil will add similar songs when the queue runs out.", color = SigilColors.fog, modifier = Modifier.padding(horizontal = 12.dp))
        }
        items(player.upNext) { q ->
            TrackRow(q.track, player, removeLabel = "Remove from queue", onRemove = { player.remove(q) }) { player.jumpTo(q) }
        }
    }
}
