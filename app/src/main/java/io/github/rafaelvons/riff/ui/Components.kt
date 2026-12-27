package io.github.rafaelvons.riff.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.Wave
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.PlayerConnection
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** How far pages stay from the sides of the screen. */
val PageSide = 20.dp

/** The row at the top of a page, with its buttons. */
private val BarHeight = 52.dp

// ───────────────────────── pages ─────────────────────────

/**
 * A page that scrolls on below the floating bars. Its buttons stay at the top, and its large [title] moves up
 * between them once it scrolls away. A [head] is there instead of that title, and a [hero] takes the place of that title, from the very top of the screen.
 */
@Composable
fun Page(
    title: String, onBack: (() -> Unit)? = null, buttons: (@Composable RowScope.() -> Unit)? = null, head: (@Composable () -> Unit)? = null,
    hero: (@Composable () -> Unit)? = null, heroEnd: Dp = 44.dp, content: LazyListScope.() -> Unit,
) {
    val state = rememberLazyListState()
    val look = LocalLook.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val density = LocalDensity.current
    // 0 while the large title is in sight, 1 once it has moved into the bar. Only read while drawing.
    val moved = remember(state, heroEnd, density) {
        val from = with(density) { (if (hero == null && onBack != null) 50.dp + heroEnd - 44.dp else heroEnd).toPx() }
        val over = with(density) { 40.dp.toPx() };
        { if (state.firstVisibleItemIndex > 0) 1f else state.firstVisibleItemScrollOffset.toFloat().along(from - over / 2, from + over / 2) }
    }
    LaunchedEffect(state) { Ui.backToTop.collect { state.animateScrollToItem(0) } }
    val glass = rememberGlassBackdrop(look.glass)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().behindGlass(glass), state,
            contentPadding = PaddingValues(top = if (hero != null) 0.dp else top + 6.dp, bottom = LocalBottomInset.current + 24.dp),
        ) {
            item {
                if (hero != null) hero()
                else if (head != null) Box(Modifier.heightIn(min = BarHeight)) { head() }
                else Column(Modifier.graphicsLayer { alpha = 1f - moved() }) {
                    if (onBack != null) Spacer(Modifier.height(BarHeight))
                    Box(Modifier.heightIn(min = if (onBack == null) BarHeight else 44.dp).padding(start = PageSide, end = if (onBack == null && buttons != null) 84.dp else PageSide), Alignment.CenterStart) {
                        Title(title, 34, lines = 2)
                    }
                }
            }
            content()
        }
        Box(
            Modifier.fillMaxWidth().height(top + BarHeight + 22.dp).graphicsLayer { alpha = moved() }
                .drawBehind { drawRect(Brush.verticalGradient(0f to look.base, 0.62f to look.base.copy(alpha = 0.86f), 1f to look.base.copy(alpha = 0f))) },
        )
        CompositionLocalProvider(LocalGlass provides glass) {
            Box(Modifier.fillMaxWidth().padding(top = top + 2.dp).height(BarHeight).padding(horizontal = 12.dp)) {
                if (onBack != null) BarButton(Glyphs.Back, "Back", Modifier.align(Alignment.CenterStart), onClick = onBack)
                Text(
                    title,
                    Modifier.align(Alignment.Center).padding(horizontal = 96.dp).graphicsLayer {
                        val p = moved()
                        alpha = p
                        translationY = (1f - p) * 14.dp.toPx()
                    }.clearAndSetSemantics {},
                    color = look.bone, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (buttons != null) Row(Modifier.align(Alignment.CenterEnd), Arrangement.spacedBy(2.dp), Alignment.CenterVertically, content = buttons)
            }
        }
    }
}

/** A button that floats over a page: glass, or only its icon in solid looks. */
@Composable
fun BarButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 44.dp, iconSize: Dp = 22.dp, tint: Color = SigilColors.bone.copy(alpha = 1f), onClick: () -> Unit) = Box(
    modifier.clickable(interactionSource = null, indication = Squeeze, role = Role.Button, onClick = onClick).minimumInteractiveComponentSize()
        .size(size).then(if (LocalLook.current.glass) Modifier.glass(pill()) else Modifier),
    Alignment.Center,
) { Icon(icon, label, Modifier.size(iconSize), tint = tint) }

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Title(text, if (LocalLook.current.glass) 22 else 18, modifier.padding(start = PageSide, end = PageSide, top = 28.dp, bottom = 10.dp))

/** A rounded surface that belongs together. In solid looks it has a thin line around it. */
@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val look = LocalLook.current
    val shape = rounded(if (look.glass) 24.dp else 14.dp)
    val shaped = modifier.clip(shape).background(look.card).then(if (look.glass) Modifier else Modifier.border(1.dp, look.line, shape))
    Box(if (onClick != null) shaped.clickable(role = Role.Button, onClick = onClick) else shaped, propagateMinConstraints = true) { content() }
}

/** How far cards stay from the sides. */
val CardSide: Dp @Composable get() = if (LocalLook.current.glass) 16.dp else PageSide

/** A thin line under this, from [start] on. */
@Composable
fun Modifier.lineBelow(start: Dp = 0.dp, end: Dp = 0.dp): Modifier {
    val color = SigilColors.line
    return drawBehind { drawLine(color, Offset(start.toPx(), size.height), Offset(size.width - end.toPx(), size.height), 1.dp.toPx()) }
}

/** A line of a list that leads somewhere: icon, name, and a value on the right. */
@Composable
fun LinkRow(
    icon: ImageVector?, title: String, value: String?, modifier: Modifier = Modifier, body: String? = null, tint: Color = SigilColors.fog,
    forward: ImageVector = Glyphs.Forward, role: Role = Role.Button, description: String? = null, onClick: () -> Unit,
) = Row(
    Modifier.clickable(role = role, onClick = onClick).then(modifier).fillMaxWidth().heightIn(min = 54.dp).padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (icon != null) Icon(icon, null, Modifier.padding(end = 14.dp).size(21.dp), tint = tint)
    Column(Modifier.weight(1f)) {
        Text(title, color = SigilColors.bone, fontSize = 16.sp)
        if (body != null) Text(body, color = SigilColors.fog, fontSize = 13.sp, fontWeight = FontWeight.Normal)
    }
    if (value != null) Text(
        value, Modifier.padding(start = 10.dp).then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        color = SigilColors.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal, maxLines = 1,
    )
    Icon(forward, null, Modifier.padding(start = 6.dp).size(16.dp), tint = SigilColors.fog)
}

// ───────────────────────── buttons ─────────────────────────

/** A button with an icon. What can be tapped is never smaller than fingers need, however small it's drawn. */
@Composable
fun RoundButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 21.dp,
    color: Color = SigilColors.button,
    tint: Color = SigilColors.bone,
    enabled: Boolean = true,
    busy: Boolean = false,
    swaps: Boolean = false,
    shape: Shape = buttonShape(),
    onClick: () -> Unit,
) {
    Box(
        modifier.clickable(interactionSource = null, indication = Squeeze, enabled = enabled, role = Role.Button, onClick = onClick).minimumInteractiveComponentSize()
            .size(size).background(color, shape),
        Alignment.Center,
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(iconSize).semantics { contentDescription = label }, color = tint, strokeWidth = 2.dp)
        else if (swaps) SwappingIcon(icon, label, iconSize, tint)
        else Icon(icon, label, Modifier.size(iconSize).alpha(if (enabled) 1f else 0.4f), tint = tint)
    }
}

/** An icon that shrinks away when another takes its place, such as play and pause. */
@Composable
fun SwappingIcon(icon: ImageVector, label: String, size: Dp, tint: Color, modifier: Modifier = Modifier) = AnimatedContent(
    icon, modifier,
    { (fadeIn(tween(90)) + scaleIn(springy(0.3f, 0.72f), 0.5f)) togetherWith (fadeOut(tween(90)) + scaleOut(springy(0.24f, 1f), 0.5f)) }, label = "icon",
) { shown -> Icon(shown, if (shown == icon) label else null, Modifier.size(size), tint = tint) }

/** A heart that jumps when it's filled. */
@Composable
fun HeartButton(track: Track, modifier: Modifier = Modifier, size: Dp = 44.dp, iconSize: Dp = 22.dp, color: Color = SigilColors.button, tint: Color = SigilColors.bone) {
    val on = isFavorite(track)
    val jump = remember(track.key) { Animatable(1f) }
    var tapped by remember(track.key) { mutableStateOf(false) }
    LaunchedEffect(on) { if (on && tapped) { jump.snapTo(0.6f); jump.animateTo(1f, springy(0.34f, 0.42f), 9f) } }
    Box(
        modifier.clickable(interactionSource = null, indication = Squeeze, role = Role.Button) { tapped = true; SigilApp.instance.library.toggleFavorite(track) }
            .minimumInteractiveComponentSize().size(size).background(color, buttonShape()),
        Alignment.Center,
    ) {
        Icon(
            if (on) Glyphs.HeartOn else Glyphs.Heart, if (on) "Remove from favorites" else "Add to favorites",
            Modifier.size(iconSize).graphicsLayer { scaleX = jump.value; scaleY = jump.value }, tint = tint,
        )
    }
}

/** A button with a word on it. [main] is the button its page is about. */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    main: Boolean = false,
    enabled: Boolean = true,
    label: String? = null,
    color: Color? = null,
    ink: Color? = null,
    onClick: () -> Unit,
) {
    val look = LocalLook.current
    val shape = buttonShape()
    val back = color ?: if (!main) { if (look.glass) look.tray else Color.Transparent } else if (look.highlight) look.accent else look.bone.copy(alpha = 1f)
    val front = ink ?: if (!main) look.bone else if (look.highlight) look.onAccent else look.base
    Row(
        modifier.clickable(interactionSource = null, indication = Squeeze, enabled = enabled, role = Role.Button, onClick = onClick).minimumInteractiveComponentSize()
            .background(back, shape).then(if (main || look.glass || color != null) Modifier else Modifier.border(1.dp, look.line, shape))
            .heightIn(min = 44.dp).padding(start = if (icon != null) 15.dp else 18.dp, end = 18.dp)
            .alpha(if (enabled) 1f else 0.5f).then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp), tint = front)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = front, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Play and Shuffle for a list of songs. */
@Composable
fun PlayShuffle(tracks: List<Track>, player: PlayerConnection, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Pill("Play", Modifier.weight(1f), icon = Glyphs.Play, main = true) { player.play(tracks) }
        Pill("Shuffle", Modifier.weight(1f), icon = Glyphs.Shuffle) { player.play(tracks.shuffled()) }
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

/** A song in a list. */
@Composable
fun TrackRow(
    track: Track,
    player: PlayerConnection,
    removeLabel: String = "Remove from playlist",
    onRemove: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val look = LocalLook.current
    val favorite = isFavorite(track)
    val downloaded = isDownloaded(track)
    val downloading = downloadProgress(track)
    val isCurrent = player.current?.key == track.key

    Row(
        Modifier
            .fillMaxWidth()
            .then(if (look.glass) Modifier.lineBelow(PageSide + 60.dp) else Modifier)
            .clickable(onClickLabel = "Play", onClick = onClick)
            .semantics { if (isCurrent) stateDescription = if (player.isPlaying) "Playing now" else "Paused" }
            .heightIn(min = 62.dp)
            .padding(start = PageSide, end = PageSide - 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Artwork(track.artwork, size = 48.dp, radius = 8.dp)
            if (isCurrent) Box(Modifier.size(48.dp).background(Color.Black.copy(alpha = 0.45f), rounded(8.dp)), Alignment.Center) {
                Icon(if (player.isPlaying) Glyphs.Wave else Glyphs.Pause, null, Modifier.size(22.dp), tint = Color.White)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(track.title, color = if (isCurrent) look.accent else look.bone, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(track.artist, track.format, track.duration?.let(::formatClock)).joinToString(" · "),
                color = look.fog, fontSize = 14.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            downloading != null -> CircularProgressIndicator(
                progress = { downloading }, modifier = Modifier.size(16.dp).semantics { contentDescription = "Downloading" },
                color = look.accent, strokeWidth = 2.dp, trackColor = look.line,
            )
            downloaded -> Icon(Glyphs.Downloaded, "Downloaded", Modifier.size(16.dp), tint = look.accent)
        }
        if (favorite) Icon(Glyphs.HeartOn, "Favorite", Modifier.padding(start = 8.dp).size(14.dp), tint = look.fog)
        TrackMenu(track, player, removeLabel = removeLabel, onRemove = onRemove)
    }
}

/** Everything that can be done with a song besides playing it, behind a ⋯ button. */
@Composable
fun TrackMenu(
    track: Track,
    player: PlayerConnection,
    modifier: Modifier = Modifier,
    color: Color = Color.Transparent,
    removeLabel: String = "",
    onRemove: (() -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        RoundButton(Glyphs.More, "More for ${track.title}", size = 40.dp, color = color) { menu = true }
        if (menu) TrackItems(track, player, removeLabel, onRemove) { menu = false }
    }
}

/** Only there while it's open, so a list of songs isn't slowed down by all their menus. */
@Composable
private fun TrackItems(track: Track, player: PlayerConnection, removeLabel: String, onRemove: (() -> Unit)?, onClose: () -> Unit) {
    val library = SigilApp.instance.library
    val favorite = isFavorite(track)
    Menu(
        listOfNotNull(
            Item("Play next", Glyphs.PlayNext) { player.playNext(track) },
            Item("Add to queue", Glyphs.AddToQueue) { player.addToQueue(track) },
            Item("Add to playlist", Glyphs.AddToList) { Ui.addToPlaylist = track },
            Item(if (favorite) "Remove from favorites" else "Add to favorites", if (favorite) Glyphs.HeartOn else Glyphs.Heart) { library.toggleFavorite(track) },
            downloadItem(track),
            onRemove?.let { Item(removeLabel, Glyphs.Trash, bad = true, action = it) },
        ), track, onClose,
    )
}

/** Null for songs that are on the phone anyway. */
@Composable
internal fun downloadItem(track: Track): Item? {
    val downloads = SigilApp.instance.downloads
    val done = isDownloaded(track)
    val going = downloadProgress(track) != null
    if (!track.isStreaming) return null
    return Item(if (going) "Cancel download" else if (done) "Remove download" else "Download", if (done) Glyphs.Trash else if (going) Glyphs.Close else Glyphs.Download) {
        when {
            going -> downloads.cancel(track)
            done -> { downloads.remove(track); Ui.say("Download removed") }
            else -> { downloads.download(track); Ui.say("Downloading…") }
        }
    }
}
