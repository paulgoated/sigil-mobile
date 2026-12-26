package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.PlayerConnection
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** How far pages stay from the sides of the screen. */
val PageSide = 20.dp

// ───────────────────────── pages ─────────────────────────

/**
 * A page that scrolls on below the floating bars. It starts below the status bar, or behind it when it
 * opens with a [hero]; the status bar gets a backdrop of its own as soon as something else scrolls under it.
 */
@Composable
fun Page(modifier: Modifier = Modifier, state: LazyListState = rememberLazyListState(), hero: Boolean = false, content: LazyListScope.() -> Unit) {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // How solid that backdrop is. A hero's cover fades below it, before the text on the cover gets there.
    val covered by remember(state, hero) {
        derivedStateOf {
            val first = state.layoutInfo.visibleItemsInfo.firstOrNull()
            when {
                state.firstVisibleItemIndex > 0 -> 1f
                !hero -> if (state.firstVisibleItemScrollOffset > 0) 1f else 0f
                first == null || first.size == 0 -> 0f
                else -> (state.firstVisibleItemScrollOffset / (first.size * 0.3f)).coerceAtMost(1f)
            }
        }
    }
    LaunchedEffect(state) { Ui.backToTop.collect { state.animateScrollToItem(0) } }
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(), state,
            contentPadding = PaddingValues(top = if (hero) 0.dp else top + 10.dp, bottom = LocalBottomInset.current + 24.dp),
            content = content,
        )
        if (covered > 0f) Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(SigilColors.base.copy(alpha = 0.86f * covered)))
    }
}

/** The first line of a page: its name, and buttons on the right. */
@Composable
fun PageHeader(title: String, onBack: (() -> Unit)? = null, buttons: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = PageSide - 2.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            RoundButton(Glyphs.Back, "Back", onClick = onBack)
            Spacer(Modifier.width(10.dp))
        }
        Title(title, if (onBack == null) 34 else 28, Modifier.weight(1f).padding(horizontal = 2.dp), lines = 2)
        buttons()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Title(text, 18, modifier.padding(start = PageSide, end = PageSide, top = 26.dp, bottom = 10.dp))

/** A rounded surface that belongs together. */
@Composable
fun Card(modifier: Modifier = Modifier, radius: Dp = 26.dp, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val shaped = modifier.clip(rounded(radius)).background(SigilColors.raise)
    Box(if (onClick != null) shaped.clickable(role = Role.Button, onClick = onClick) else shaped, propagateMinConstraints = true) { content() }
}

// ───────────────────────── buttons ─────────────────────────

/** A round button with an icon. What can be tapped is never smaller than fingers need, however small it's drawn. */
@Composable
fun RoundButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 21.dp,
    color: Color = SigilColors.raise,
    tint: Color = SigilColors.bone,
    enabled: Boolean = true,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier.clip(pill()).clickable(enabled = enabled, role = Role.Button, onClick = onClick).minimumInteractiveComponentSize()
            .size(size).clip(pill()).background(color),
        Alignment.Center,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(iconSize).semantics { contentDescription = label }, color = tint, strokeWidth = 2.dp)
        else Icon(icon, label, Modifier.size(iconSize).alpha(if (enabled) 1f else 0.4f), tint = tint)
    }
}

/** A pill with a word on it. [main] is the button its page is about. */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    main: Boolean = false,
    enabled: Boolean = true,
    label: String? = null,
    onClick: () -> Unit,
) {
    val look = LocalLook.current
    val color = if (!main) look.bone.copy(alpha = 0.14f) else if (look.highlight) look.accent else look.bone.copy(alpha = 0.93f)
    val ink = if (!main) look.bone else if (look.highlight) look.onAccent else look.base
    Row(
        modifier.clip(pill()).clickable(enabled = enabled, role = Role.Button, onClick = onClick).minimumInteractiveComponentSize()
            .clip(pill()).background(color).heightIn(min = 44.dp).padding(start = if (icon != null) 16.dp else 18.dp, end = 19.dp)
            .alpha(if (enabled) 1f else 0.5f).then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp), tint = ink)
            Spacer(Modifier.width(7.dp))
        }
        Text(text, color = ink, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Play and Shuffle for a list of songs. */
@Composable
fun PlayShuffle(tracks: List<Track>, player: PlayerConnection, modifier: Modifier = Modifier) {
    Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Pill("Play", icon = Glyphs.Play, main = true) { player.play(tracks) }
        Pill("Shuffle", icon = Glyphs.Shuffle) { player.play(tracks.shuffled()) }
    }
}

// ───────────────────────── songs ─────────────────────────

// Each looks at one song alone, so a list isn't drawn again when something happens to another song.

@Composable
fun isFavorite(track: Track): Boolean = has(SigilApp.instance.library.favoriteKeys, track)

@Composable
fun isDownloaded(track: Track): Boolean = has(SigilApp.instance.downloads.keys, track)

@Composable
private fun has(keys: StateFlow<Set<String>>, track: Track): Boolean =
    remember(keys, track.key) { keys.map { track.key in it }.distinctUntilChanged() }.collectAsState(track.key in keys.value).value

/** 0..1 while the song downloads. */
@Composable
fun downloadProgress(track: Track): Float? {
    val progress = SigilApp.instance.downloads.progress
    return remember(track.key) { progress.map { it[track.key] }.distinctUntilChanged() }.collectAsState(progress.value[track.key]).value
}

/** A song in a list. With a [number] it's one of a short list on Home, without the menu. */
@Composable
fun TrackRow(
    track: Track,
    player: PlayerConnection,
    number: Int? = null,
    side: Dp = PageSide,
    removeLabel: String = "Remove from playlist",
    onRemove: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val accent = LocalAccent.current
    val app = SigilApp.instance
    val favorite = isFavorite(track)
    val downloaded = isDownloaded(track)
    val downloading = downloadProgress(track)
    val isCurrent = player.current?.key == track.key

    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Play", onClick = onClick)
            .semantics { if (isCurrent) stateDescription = if (player.isPlaying) "Playing now" else "Paused" }
            .heightIn(min = 64.dp)
            .padding(start = side, end = if (number == null) side - 9.dp else side, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) Text("$number", Modifier.widthIn(min = 28.dp), color = SigilColors.fog, fontSize = 16.sp)
        Box {
            Artwork(track.artwork, size = 50.dp, radius = 13.dp)
            if (isCurrent) Box(Modifier.size(50.dp).clip(rounded(13.dp)).background(Color.Black.copy(alpha = 0.5f)), Alignment.Center) {
                Icon(if (player.isPlaying) Icons.Rounded.Equalizer else Icons.Rounded.Pause, null, tint = Color.White)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(track.title, color = if (isCurrent) accent else SigilColors.bone, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(track.artist, track.format, track.duration?.let(::formatClock)).joinToString(" · "),
                color = SigilColors.fog, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            downloading != null -> CircularProgressIndicator(
                progress = { downloading }, modifier = Modifier.size(16.dp).semantics { contentDescription = "Downloading" },
                color = accent, strokeWidth = 2.dp, trackColor = SigilColors.line,
            )
            downloaded -> Icon(Icons.Rounded.DownloadDone, "Downloaded", tint = SigilColors.fog, modifier = Modifier.size(16.dp))
        }
        if (favorite) Icon(Glyphs.HeartOn, "Favorite", tint = SigilColors.fog, modifier = Modifier.padding(start = 6.dp).size(13.dp))
        if (number == null) TrackMenu(track, player, removeLabel = removeLabel, onRemove = onRemove)
    }
}

/** Everything that can be done with a song besides playing it, behind a ⋯ button. */
@Composable
fun TrackMenu(
    track: Track,
    player: PlayerConnection,
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
    color: Color = SigilColors.raise,
    removeLabel: String = "",
    onRemove: (() -> Unit)? = null,
) {
    val app = SigilApp.instance
    val isFav = isFavorite(track)
    val isDownloaded = isDownloaded(track)
    val downloading = downloadProgress(track) != null
    var menu by remember { mutableStateOf(false) }

    @Composable
    fun Item(text: String, icon: ImageVector, action: () -> Unit) =
        DropdownMenuItem(text = { Text(text) }, leadingIcon = { Icon(icon, null) }, onClick = { menu = false; action() })

    Box(modifier) {
        RoundButton(Glyphs.More, "More for ${track.title}", size = size, iconSize = size * 0.56f, color = color) { menu = true }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            Item("Play next", Icons.Rounded.Subscriptions) { player.playNext(track) }
            Item("Add to queue", Icons.Rounded.QueueMusic) { player.addToQueue(track) }
            Item("Add to playlist", Icons.Rounded.PlaylistAdd) { Ui.addToPlaylist = track }
            Item(if (isFav) "Remove from favorites" else "Add to favorites", if (isFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder) {
                app.library.toggleFavorite(track)
            }
            if (track.isStreaming) Item(
                if (downloading) "Cancel download" else if (isDownloaded) "Remove download" else "Download",
                if (isDownloaded) Icons.Rounded.DeleteOutline else Icons.Rounded.Download,
            ) {
                if (downloading) app.downloads.cancel(track) else if (isDownloaded) app.downloads.remove(track) else app.downloads.download(track)
            }
            if (onRemove != null) Item(removeLabel, Icons.Rounded.RemoveCircleOutline, onRemove)
        }
    }
}
