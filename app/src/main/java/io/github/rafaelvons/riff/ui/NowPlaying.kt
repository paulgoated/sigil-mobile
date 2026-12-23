package io.github.rafaelvons.riff.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import kotlin.math.abs
import kotlinx.coroutines.launch
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.PlayerConnection

private enum class View { COVER, LYRICS, QUEUE }

/** What there's room for in the window. */
private class Fit(
    /** Large buttons and generous gaps. */
    val big: Boolean,
    /** The title goes between the buttons at the top, because it doesn't fit above the controls. */
    val titleOnTop: Boolean,
    /** Not even the controls fit, such as in a small split-screen window. */
    val scroll: Boolean,
)

@Composable
fun NowPlayingScreen(player: PlayerConnection, onClose: () -> Unit) {
    val track = player.current ?: return
    var view by rememberSaveable { mutableStateOf(View.COVER) }
    var up by remember { mutableStateOf(true) } // where the pages move when the view changes
    var showAudio by rememberSaveable { mutableStateOf(false) }
    var translate by rememberSaveable { mutableStateOf(false) }
    var editLyrics by remember { mutableStateOf(false) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    val lyrics = rememberLyrics(track)
    val translation = rememberTranslation(lyrics.lines, translate && view == View.LYRICS)
    val soft = rememberSoftCover(track.artwork)
    val look = LocalLook.current
    fun show(next: View, upwards: Boolean = next != View.COVER) { up = upwards; view = next }
    fun back() { if (view == View.COVER) onClose() else show(View.COVER) }
    BackHandler(enabled = view != View.COVER) { show(View.COVER) }

    val chips: @Composable () -> Unit = {
        LyricChip("Translate", translate) { translate = !translate }
        LyricChip("Edit", null) { editLyrics = true }
    }
    SigilTheme(remember(look) { look.onCover() }, MaterialTheme.colorScheme) {
        // Taps stay on this screen. Not with clickable, which TalkBack would read as one big button.
        val covered = if (fullscreen || editLyrics) Modifier.clearAndSetSemantics { } else Modifier
        BoxWithConstraints(Modifier.fillMaxSize().then(covered).pointerInput(Unit) { detectTapGestures { } }) {
            SoftBackdrop(soft)
            // Also keeps clear of the camera cutout, which is at the side in landscape.
            val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
            val bars = insets.asPaddingValues()
            val height = maxHeight - bars.calculateTopPadding() - bars.calculateBottomPadding()
            val wide = maxWidth > maxHeight && maxWidth >= 560.dp
            val half = maxOf(maxWidth / 2, 330.dp) // never too little for the buttons
            val touch = LocalMinimumInteractiveComponentSize.current
            val density = LocalDensity.current
            fun lines(size: Int) = with(density) { size.sp.toDp() }
            // What's left once the top bar and the smaller controls have their place.
            val room = height - touch * 3 - lines(16) - 86.dp
            val title = maxOf(touch, lines(54))

            /** [list]: something to read that goes above the controls. */
            fun fit(list: Boolean) = Fit(
                big = !list && room >= title + if (wide) 48.dp else 150.dp,
                titleOnTop = list || room < title,
                scroll = room < if (list) 90.dp else 0.dp,
            )

            val pane: @Composable (View, Modifier) -> Unit = { shown, modifier ->
                when (shown) {
                    View.COVER -> Box(modifier.padding(PageSide), Alignment.Center) { Cover(track, player) }
                    View.QUEUE -> Queue(player, modifier)
                    View.LYRICS -> Column(modifier.padding(horizontal = PageSide)) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                            chips()
                            LyricChip("Full screen", null) { fullscreen = true }
                        }
                        LyricsPane(player, lyrics, translation, Modifier.weight(1f))
                    }
                }
            }
            val top: @Composable (Boolean) -> Unit = { withTitle -> TopBar(track, withTitle, view == View.COVER, ::back) { showAudio = true } }
            val controls: @Composable (Fit) -> Unit = { fit ->
                Column(Modifier.fillMaxWidth().padding(horizontal = PageSide)) {
                    if (!fit.titleOnTop) TitleRow(track, player.audioFormat)
                    Scrubber(player, Modifier.padding(top = if (fit.big) 4.dp else 0.dp))
                    Transport(player, fit.big, Modifier.padding(vertical = if (fit.big) 12.dp else 0.dp))
                    Switches(player, view) { show(if (view == it) View.COVER else it) }
                }
            }

            if (wide) Row(Modifier.fillMaxSize().windowInsetsPadding(insets)) {
                val fit = fit(list = false)
                AnimatedContent(view, Modifier.weight(1f).fillMaxHeight(), { fadeIn() togetherWith fadeOut() }, label = "view") { pane(it, Modifier.fillMaxSize()) }
                Column(Modifier.width(half).fillMaxHeight().then(if (fit.scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
                    top(fit.titleOnTop)
                    if (!fit.scroll) Spacer(Modifier.weight(1f))
                    controls(fit)
                    if (fit.big) Spacer(Modifier.weight(1f)) else Spacer(Modifier.height(8.dp))
                }
            } else AnimatedContent(
                view,
                Modifier.fillMaxSize().swipes(enabled = view != View.QUEUE && !fit(view != View.COVER).scroll) { upwards ->
                    // Up goes to the lyrics and from there on to the cover again, down goes back.
                    if (view == View.LYRICS) show(View.COVER, upwards) else if (upwards) show(View.LYRICS)
                },
                {
                    if (initialState == View.QUEUE || targetState == View.QUEUE) fadeIn() togetherWith fadeOut()
                    else {
                        val from = if (up) 1 else -1
                        slideInVertically(tween(480, easing = GLIDE)) { it * from } togetherWith slideOutVertically(tween(480, easing = GLIDE)) { -it * from }
                    }
                }, label = "view",
            ) { shown ->
                val poster = shown == View.LYRICS && height >= 560.dp && lyrics.lines?.any { it.time != null } != false
                val list = shown != View.COVER
                val fit = fit(list)
                val peek = !list && room >= title + 330.dp
                if (poster) LyricsPoster(track, player, lyrics, translation, soft.strongest, ::back, { fullscreen = true }, chips)
                else Column(Modifier.fillMaxSize().then(if (fit.scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
                    if (list) Column(if (fit.scroll) Modifier.height(260.dp + touch) else Modifier.weight(1f)) {
                        Box(Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Top))) { top(true) }
                        pane(shown, Modifier.fillMaxWidth().weight(1f))
                    } else Box(if (fit.scroll) Modifier else Modifier.weight(1f)) {
                        if (!fit.titleOnTop) CoverAbove(track, Modifier.matchParentSize()) // else it's a strip behind the title
                        Box(Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Top))) { top(fit.titleOnTop) }
                    }
                    controls(fit)
                    if (peek) Peek(player, lyrics, Modifier.padding(top = 28.dp)) { show(it) }
                    else Spacer(Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Bottom)).height(if (fit.big) 16.dp else 8.dp))
                }
            }
        }
    }

    if (showAudio) Sheet({ showAudio = false }) { AudioSheet() }
    if (editLyrics) LyricsEditor(track, player, lyrics.lines) { editLyrics = false }
    if (fullscreen) FullscreenLyrics(track, player, lyrics, translation, soft) { fullscreen = false }
}

/** The page gives way under a finger that moves up or down. [onSwipe] gets whether it went up, once it went far or fast enough. */
@Composable
private fun Modifier.swipes(enabled: Boolean, onSwipe: (up: Boolean) -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val shift = remember { Animatable(0f) }
    val swiped by rememberUpdatedState(onSwipe)
    return pointerInput(enabled) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val speed = VelocityTracker().apply { addPointerInputChange(down) }
            var dragging = false
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!dragging && change.isConsumed) break // a control on the page has this finger
                    speed.addPointerInputChange(change)
                    val moved = change.position - down.position
                    if (!dragging && moved.getDistance() > viewConfiguration.touchSlop) {
                        if (abs(moved.x) > abs(moved.y)) break
                        dragging = true
                    }
                    if (dragging) {
                        change.consume()
                        scope.launch { shift.snapTo(moved.y * 0.45f) }
                    }
                    if (!change.pressed) {
                        // Where the finger let go and where it was heading. draggable() leaves out the move that comes
                        // with letting go, and that is most of a quick flick when frames are slow.
                        val reach = moved.y + speed.calculateVelocity().y * 0.15f
                        if (dragging && reach * moved.y > 0f && abs(reach) > 72.dp.toPx()) swiped(moved.y < 0f)
                        break
                    }
                }
            } finally {
                if (dragging) scope.launch { shift.animateTo(0f, tween(420, easing = GLIDE)) }
            }
        }
    }.graphicsLayer { translationY = shift.value }
}

/** Buttons and text over a cover sit on this, so they can be seen on any. */
private val overCover: Color @Composable get() = SigilColors.base.copy(alpha = 0.6f)

@Composable
private fun TopBar(track: Track, withTitle: Boolean, atCover: Boolean, onBack: () -> Unit, onAudio: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
        RoundButton(Glyphs.Down, if (atCover) "Close" else "Back to the cover", iconSize = 23.dp, color = overCover, onClick = onBack)
        if (withTitle) {
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(track.title, color = SigilColors.bone, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = SigilColors.fog, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FavoriteButton(track)
            MoreButton(track)
        } else Box(Modifier.weight(1f), Alignment.Center) {
            val offline = SigilApp.instance.downloads.tracks.collectAsState().value.any { it.key == track.key }
            Text(
                if (offline) "${track.source.label} · offline" else track.source.label,
                Modifier.clip(pill()).background(overCover).padding(horizontal = 13.dp, vertical = 6.dp),
                color = SigilColors.bone, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        val equalizer = SigilApp.instance.settings.eqEnabled
        RoundButton(
            Glyphs.Audio, "Audio", Modifier.semantics { if (equalizer) stateDescription = "Equalizer on" },
            color = overCover, tint = if (equalizer) LocalAccent.current else SigilColors.bone, onClick = onAudio,
        )
    }
}

/** The cover from edge to edge, fading away at the bottom. */
@Composable
private fun CoverAbove(track: Track, modifier: Modifier) {
    Crossfade(track.artwork, modifier.fadeAlong(Brush.verticalGradient(0.64f to Color.Black, 1f to Color.Transparent)), label = "cover") {
        BigCover(it, Modifier.fillMaxSize().testTag("cover"))
    }
    Box(modifier.background(Brush.verticalGradient(0f to SigilColors.base.copy(alpha = 0.5f), 0.25f to SigilColors.base.copy(alpha = 0f))))
}

/** The artwork as the largest square that fits. */
@Composable
private fun Cover(track: Track, player: PlayerConnection) {
    val accent = LocalAccent.current
    val scale by animateFloatAsState(if (player.isPlaying) 1f else 0.93f, spring(dampingRatio = 0.7f, stiffness = 300f), label = "art")
    Artwork(
        track.artwork,
        radius = 28.dp,
        modifier = Modifier
            .testTag("cover")
            .aspectRatio(1f)
            .scale(scale)
            .shadow(30.dp, rounded(28.dp), ambientColor = accent, spotColor = accent),
    )
}

/** Title and artist, with the kind of sound next to whichever leaves room for it. */
@Composable
private fun TitleRow(track: Track, format: String?) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Layout(
            content = {
                Title(track.title, 25, lines = 1)
                Text(track.artist, color = SigilColors.fog, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (format != null) Text(
                    format, Modifier.border(1.5.dp, SigilColors.bone.copy(alpha = 0.5f), rounded(7.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
                    color = SigilColors.bone.copy(alpha = 0.9f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = Modifier.weight(1f),
        ) { parts, constraints ->
            val width = constraints.maxWidth
            val gap = 9.dp.roundToPx()
            val badge = parts.getOrNull(2)?.measure(Constraints(maxWidth = width / 2))
            val taken = if (badge == null) 0 else badge.width + gap
            val byTitle = parts[0].maxIntrinsicWidth(Constraints.Infinity) + taken <= width
            val title = parts[0].measure(Constraints(maxWidth = width))
            val artist = parts[1].measure(Constraints(maxWidth = if (byTitle) width else width - taken))
            layout(width, title.height + artist.height) {
                title.placeRelative(0, 0)
                artist.placeRelative(0, title.height)
                if (badge == null) return@layout
                if (byTitle) badge.placeRelative(title.width + gap, (title.height - badge.height) / 2)
                else badge.placeRelative(artist.width + gap, title.height + (artist.height - badge.height) / 2)
            }
        }
        FavoriteButton(track)
        MoreButton(track)
    }
}

@Composable
private fun FavoriteButton(track: Track) {
    val library = SigilApp.instance.library
    val favorites by library.favorites.collectAsState()
    val fav = favorites.any { it.key == track.key }
    RoundButton(
        if (fav) Glyphs.HeartOn else Glyphs.Heart, if (fav) "Remove from favorites" else "Add to favorites",
        color = SigilColors.bone.copy(alpha = if (fav) 0.26f else 0.13f),
    ) { library.toggleFavorite(track) }
}

/** Playlists and downloads. Has a ring around it while the song downloads. */
@Composable
private fun MoreButton(track: Track) {
    val app = SigilApp.instance
    val downloaded by app.downloads.tracks.collectAsState()
    val progress by app.downloads.progress.collectAsState()
    val p = progress[track.key]
    val done = downloaded.any { it.key == track.key }
    var menu by remember { mutableStateOf(false) }
    Box(contentAlignment = Alignment.Center) {
        RoundButton(Glyphs.More, if (p != null) "More, downloading" else "More") { menu = true }
        if (p != null) CircularProgressIndicator(progress = { p }, modifier = Modifier.size(44.dp), color = SigilColors.bone, strokeWidth = 2.dp, trackColor = Color.Transparent)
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

/** How far the song is. The bar gets thicker while it's held. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Scrubber(player: PlayerConnection, modifier: Modifier = Modifier) {
    val text = SigilColors.bone
    var dragging by remember { mutableStateOf<Float?>(null) }
    val total = player.duration.coerceAtLeast(1.0)
    val shown = dragging?.let { it * total } ?: player.position
    val thick by animateDpAsState(if (dragging != null) 12.dp else 7.dp, label = "bar")
    val times = LocalTextStyle.current.copy(fontSize = 13.sp, fontFeatureSettings = "tnum") // digits of one width don't jump about
    // The times are close to the bar, within the space it leaves for fingers.
    Box(modifier.height(LocalMinimumInteractiveComponentSize.current + with(LocalDensity.current) { 16.sp.toDp() } - 10.dp)) {
        Slider(
            value = dragging ?: player.progress,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { player.seekTo(it * total) }
                dragging = null
            },
            modifier = Modifier.semantics { contentDescription = "Position in the song"; stateDescription = formatClock(shown) },
            thumb = {},
            track = { state ->
                // Material keeps 4 dp free for a thumb. The bar uses them, so it lines up with the title and the times.
                val wider = Modifier.layout { bar, room ->
                    val free = 4.dp.roundToPx()
                    val drawn = bar.measure(Constraints.fixedWidth(room.maxWidth + free))
                    layout(room.maxWidth, drawn.height) { drawn.place(-free / 2, 0) }
                }
                Box(wider.height(thick).clip(pill()).background(text.copy(alpha = 0.26f))) {
                    Box(Modifier.fillMaxWidth(state.value).fillMaxHeight().clip(pill()).background(text))
                }
            },
        )
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            Text(formatClock(shown), color = text, style = times)
            val message = player.error ?: if (player.isLoading && !player.isPlaying) "Fetching…" else ""
            Text(message, Modifier.weight(1f).padding(horizontal = 12.dp), color = text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(if (player.duration > 0) "-" + formatClock((player.duration - shown).coerceAtLeast(0.0)) else "--:--", color = text, style = times)
        }
    }
}

@Composable
private fun Transport(player: PlayerConnection, big: Boolean, modifier: Modifier = Modifier) {
    val size = if (big) 76.dp else 64.dp
    val icon = if (big) 58.dp else 42.dp
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(if (big) 28.dp else 20.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        RoundButton(Glyphs.Previous, "Previous", size = size, iconSize = icon, color = Color.Transparent) { player.previous() }
        val loading = player.isLoading && !player.isPlaying
        RoundButton(
            if (player.isPlaying) Glyphs.Pause else Glyphs.Play, if (loading) "Loading" else if (player.isPlaying) "Pause" else "Play",
            size = size, iconSize = icon * 0.94f, color = Color.Transparent, busy = loading,
        ) { player.toggle() }
        RoundButton(Glyphs.Next, "Next", size = size, iconSize = icon, color = Color.Transparent) { player.next() }
    }
}

/** How the queue plays on the left, what this screen shows on the right. */
@Composable
private fun Switches(player: PlayerConnection, view: View, onView: (View) -> Unit) {
    val group = Modifier.clip(pill()).background(SigilColors.bone.copy(alpha = 0.13f)).padding(horizontal = 2.dp)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        Row(group) {
            IconSwitch(Glyphs.Shuffle, "Shuffle", player.shuffle) { player.toggleShuffle() }
            val repeat = player.repeatMode
            IconSwitch(
                if (repeat == Player.REPEAT_MODE_ONE) Glyphs.RepeatOne else Glyphs.Repeat, "Repeat", repeat != Player.REPEAT_MODE_OFF,
                when (repeat) { Player.REPEAT_MODE_ONE -> "This song"; Player.REPEAT_MODE_ALL -> "All songs"; else -> "Off" },
            ) { player.cycleRepeat() }
        }
        Row(group) {
            IconSwitch(Glyphs.Lyrics, "Lyrics", view == View.LYRICS) { onView(View.LYRICS) }
            IconSwitch(Glyphs.Queue, "Queue", view == View.QUEUE) { onView(View.QUEUE) }
        }
    }
}

/** Filled while on. A change of tint alone could get lost on a cover. */
@Composable
private fun IconSwitch(icon: ImageVector, label: String, on: Boolean, state: String = if (on) "On" else "Off", onClick: () -> Unit) {
    Box(
        Modifier.clip(pill()).clickable(role = Role.Button, onClick = onClick).semantics { stateDescription = state }.minimumInteractiveComponentSize()
            .size(50.dp, 42.dp).clip(pill()).background(if (on) SigilColors.bone.copy(alpha = 0.93f) else Color.Transparent),
        Alignment.Center,
    ) { Icon(icon, label, Modifier.size(21.dp), tint = if (on) SigilColors.base else SigilColors.bone) }
}

/** [on] is null for chips that do something instead of switching on and off. */
@Composable
private fun LyricChip(label: String, on: Boolean?, onClick: () -> Unit) {
    val lit = on == true
    Box(
        Modifier
            .clip(pill())
            .then(if (on == null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.toggleable(on, role = Role.Switch) { onClick() })
            .minimumInteractiveComponentSize()
            .clip(pill())
            .background(SigilColors.bone.copy(alpha = if (lit) 0.93f else 0.15f))
            .heightIn(min = 44.dp)
            .padding(horizontal = 17.dp),
        Alignment.Center,
    ) { Text(label, color = if (lit) SigilColors.base else SigilColors.bone, fontSize = 14.sp, maxLines = 1) }
}

/** The top of the next page, at the edge of the screen: the line that's being sung, or the next song when there are no lyrics. */
@Composable
private fun Peek(player: PlayerConnection, lyrics: LyricsState, modifier: Modifier, open: (View) -> Unit) {
    val bone = SigilColors.bone
    val lines = lyrics.lines
    val next = player.upNext.firstOrNull()?.track
    val shape = rounded(26.dp).copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))
    Box(modifier.fillMaxWidth().padding(horizontal = PageSide)) {
        // The card behind it. Only what looks out above is drawn, because the one in front is see-through.
        Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(10.dp).clipToBounds()) {
            Box(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).fillMaxWidth().height(60.dp).clip(shape).background(bone.copy(alpha = 0.08f)))
        }
        Column(
            Modifier.padding(top = 10.dp).fillMaxWidth().clip(shape).background(bone.copy(alpha = 0.13f))
                .clickable(role = Role.Button) { open(if (lyrics.missing) View.QUEUE else View.LYRICS) }
                .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 18.dp).windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom)),
        ) {
            Text(if (lyrics.missing) "Up next" else "Lyrics", color = bone, fontSize = 12.sp)
            Text(
                when {
                    lyrics.missing -> AnnotatedString(next?.let { "${it.title} · ${it.artist}" } ?: "Similar songs")
                    lines == null -> AnnotatedString("Looking for lyrics…")
                    else -> {
                        val i = activeLine(lines, player.position).coerceAtLeast(0)
                        karaoke(lines[i].text, sung(lines, i, player.position), bone, bone.copy(alpha = 0.68f))
                    }
                },
                Modifier.padding(top = 2.dp), color = bone, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LyricsPane(player: PlayerConnection, lyrics: LyricsState, translation: List<String>?, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().testTag("lyrics"), Alignment.Center) {
        val lines = lyrics.lines
        when {
            lines != null -> LyricsList(lines, player, translation)
            lyrics.missing -> EmptyState("No lyrics found", "LRCLIB doesn't have this song. Tap Edit to add your own.")
            else -> CircularProgressIndicator(color = LocalAccent.current)
        }
    }
}

@Composable
private fun Queue(player: PlayerConnection, modifier: Modifier) {
    LazyColumn(modifier.fadeEdges(24.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        player.current?.let { now ->
            item { SectionTitle("Now playing") }
            item { TrackRow(now, player) {} }
        }
        item { SectionTitle(if (player.shuffle) "Up next, shuffled" else "Up next") }
        if (player.upNext.isEmpty()) item {
            Text("Sigil will add similar songs when the queue runs out.", Modifier.padding(horizontal = PageSide), color = SigilColors.fog, fontSize = 14.sp)
        }
        items(player.upNext) { q ->
            TrackRow(q.track, player, removeLabel = "Remove from queue", onRemove = { player.remove(q) }) { player.jumpTo(q) }
        }
    }
}
