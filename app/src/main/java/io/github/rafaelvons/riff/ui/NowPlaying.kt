package io.github.rafaelvons.riff.ui

import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.PlayerConnection
import kotlin.math.abs
import kotlinx.coroutines.launch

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
    val translation = rememberTranslation(lyrics.lines, translate && (view == View.LYRICS || fullscreen))
    val soft = rememberSoftCover(track.artwork)
    val morph = LocalMorph.current
    val app = LocalLook.current
    val look = remember(app, soft.strongest) { if (app.glass) app.onCover() else app.tinted(soft.strongest) }
    fun show(next: View, upwards: Boolean = next != View.COVER) { up = upwards; view = next }
    fun back() { if (view == View.COVER) onClose() else show(View.COVER) }
    BackHandler(enabled = view != View.COVER) { show(View.COVER) }

    SigilTheme(look, MaterialTheme.colorScheme) {
        // Taps stay on this screen. Not with clickable, which TalkBack would read as one big button.
        val covered = if (fullscreen || editLyrics) Modifier.clearAndSetSemantics { } else Modifier
        val glass = rememberGlassBackdrop(look.glass)
        BoxWithConstraints(Modifier.fillMaxSize().grows(morph).then(covered).pointerInput(Unit) { detectTapGestures { } }) {
            if (look.glass) SoftBackdrop(soft, Modifier.behindGlass(glass)) else Box(Modifier.fillMaxSize().background(look.base))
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

            val chips: @Composable () -> Unit = {
                LyricChip("Translate", translate) { translate = !translate }
                LyricChip("Edit", null) { editLyrics = true }
            }
            val pane: @Composable (View, Modifier) -> Unit = { shown, modifier ->
                when (shown) {
                    View.COVER -> Box(modifier.padding(PageSide), Alignment.Center) { Cover(track, player) }
                    View.QUEUE -> Queue(player, modifier)
                    View.LYRICS -> Column(modifier.padding(horizontal = PageSide)) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                            chips()
                            if (!wide || fit(list = false).titleOnTop) LyricChip("Full screen", null) { fullscreen = true }
                        }
                        LyricsPane(player, lyrics, translation, Modifier.weight(1f))
                    }
                }
            }
            val top: @Composable (Boolean) -> Unit = { withTitle -> TopBar(track, withTitle, view == View.COVER, ::back) { fullscreen = true } }
            val side = Modifier.padding(horizontal = if (look.glass) 24.dp else PageSide)
            val switches: @Composable () -> Unit = {
                Switches(player, view, Modifier.padding(horizontal = if (look.glass) 18.dp else 12.dp), { showAudio = true }) { show(if (view == it) View.COVER else it) }
            }

            CompositionLocalProvider(LocalGlass provides glass) {
                if (wide) Row(Modifier.fillMaxSize().windowInsetsPadding(insets)) {
                    val fit = fit(list = false)
                    AnimatedContent(view, Modifier.weight(1f).fillMaxHeight(), { fadeIn() togetherWith fadeOut() }, label = "view") { pane(it, Modifier.fillMaxSize()) }
                    Column(Modifier.width(half).fillMaxHeight().arrives(morph).then(if (fit.scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
                        top(fit.titleOnTop)
                        if (!fit.scroll) Spacer(Modifier.weight(1f))
                        if (!fit.titleOnTop) TitleRow(track, player.audioFormat, side)
                        Scrubber(player, side.padding(top = if (fit.big) 4.dp else 0.dp))
                        Transport(player, fit.big, Modifier.padding(vertical = if (fit.big) 12.dp else 0.dp))
                        switches()
                        if (fit.big) Spacer(Modifier.weight(1f)) else Spacer(Modifier.height(8.dp))
                    }
                } else AnimatedContent(
                    view,
                    Modifier.fillMaxSize().swipes(view != View.QUEUE && !fit(view != View.COVER).scroll, morph.takeIf { view == View.COVER }, onClose) { upwards ->
                        // Up goes to the lyrics and from there on to the cover again, down goes back.
                        if (view == View.LYRICS) show(View.COVER, upwards) else if (upwards) show(View.LYRICS)
                    },
                    {
                        if (initialState == View.QUEUE || targetState == View.QUEUE) fadeIn(springy(0.36f, 1f)) togetherWith fadeOut(springy(0.24f, 1f))
                        else {
                            val from = if (up) 1 else -1
                            slideInVertically(springy(0.55f, 0.95f)) { it * from } togetherWith slideOutVertically(springy(0.55f, 0.95f)) { -it * from }
                        }
                    }, label = "view",
                ) { shown ->
                    val poster = shown == View.LYRICS && height >= 560.dp && lyrics.lines?.any { it.time != null } != false
                    val list = shown != View.COVER
                    val fit = fit(list)
                    val peek = !list && room >= title + 330.dp
                    if (poster) LyricsPoster(track, player, lyrics, translation, soft.strongest, ::back, { fullscreen = true }, chips)
                    // What's left over goes between the parts.
                    else Column(Modifier.fillMaxSize().then(if (fit.scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier), Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
                        val upper = Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Top))
                        if (list) Column(if (fit.scroll) Modifier.height(260.dp + touch) else Modifier.weight(1f)) {
                            Box(upper) { top(true) }
                            pane(shown, Modifier.fillMaxWidth().weight(1f))
                        } else if (fit.titleOnTop) Box(upper.arrives(morph)) { top(true) }
                        else if (look.glass) Column(Modifier.weight(1f, fill = false), horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(upper.arrives(morph)) { top(false) }
                            Box(Modifier.weight(1f, fill = false).padding(start = 24.dp, end = 24.dp, top = 10.dp)) { Cover(track, player) }
                        } else Box(Modifier.weight(1f, fill = false).fillMaxWidth().layout { m, c ->
                            val p = m.measure(Constraints.fixed(c.maxWidth, minOf(c.maxWidth, c.maxHeight)))
                            layout(p.width, p.height) { p.place(0, 0) }
                        }) {
                            CoverAbove(track, Modifier.matchParentSize().flies(morph, 0.dp))
                            Box(upper.arrives(morph)) { top(false) }
                        }
                        val part = Modifier.arrives(morph)
                        if (!fit.titleOnTop) TitleRow(track, player.audioFormat, part.then(side).padding(top = if (fit.big) 12.dp else 0.dp))
                        Scrubber(player, part.then(side))
                        Transport(player, fit.big, part.padding(vertical = if (fit.big) 8.dp else 0.dp))
                        if (peek && look.glass) SungNow(player, lyrics, part) { show(it) }
                        Box(part) { switches() }
                        if (peek && !look.glass) Peek(player, lyrics, part.padding(top = 12.dp)) { show(it) }
                        else Spacer(Modifier.windowInsetsPadding(insets.only(WindowInsetsSides.Bottom)).height(if (fit.big) 14.dp else 8.dp))
                    }
                }
            }
        }
        if (showAudio) Sheet({ showAudio = false }) { AudioSheet() }
        if (editLyrics) LyricsEditor(track, player, lyrics.lines) { editLyrics = false }
        AnimatedVisibility(fullscreen, enter = fadeIn(springy(0.36f, 1f)) + scaleIn(springy(0.44f, 0.9f), 0.94f), exit = fadeOut(springy(0.3f, 1f)) + scaleOut(springy(0.3f, 1f), 0.96f)) {
            FullscreenLyrics(track, player, lyrics, translation, soft, translate, { translate = !translate }) { fullscreen = false }
        }
    }
}

/**
 * The page gives way under a finger that moves up or down. [onSwipe] gets whether it went up, once it went far or fast enough.
 * With a [morph], a finger that moves down pulls the whole player back to the mini player instead.
 */
@Composable
private fun Modifier.swipes(enabled: Boolean, morph: Morph?, onClose: () -> Unit, onSwipe: (up: Boolean) -> Unit): Modifier {
    val scope = rememberCoroutineScope()
    val shift = remember { Animatable(0f) }
    val swiped by rememberUpdatedState(onSwipe)
    val closed by rememberUpdatedState(onClose)
    return pointerInput(enabled, morph) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val speed = VelocityTracker().apply { addPointerInputChange(down) }
            var dragging = false
            var closing = false
            var done = false
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!dragging && change.isConsumed) break // a control on the page has this finger
                    speed.addPointerInputChange(change)
                    val moved = change.position - down.position
                    if (!dragging && moved.getDistance() > viewConfiguration.touchSlop) {
                        if (abs(moved.x) > abs(moved.y)) break
                        dragging = true
                        closing = morph != null && moved.y > 0f
                    }
                    if (dragging) {
                        change.consume()
                        if (closing) morph?.drag(1f - moved.y / size.height) else scope.launch { shift.snapTo(moved.y * 0.45f) }
                    }
                    if (!change.pressed) {
                        // Where the finger let go and where it was heading. draggable() leaves out the move that comes
                        // with letting go, and that is most of a quick flick when frames are slow.
                        val pace = speed.calculateVelocity().y
                        val reach = moved.y + pace * 0.15f
                        if (closing && morph != null) {
                            if (morph.at.value < 0.7f || pace > 500.dp.toPx()) { done = true; morph.toss = -pace / size.height; closed() }
                        } else if (dragging && reach * moved.y > 0f && abs(reach) > 72.dp.toPx()) swiped(moved.y < 0f)
                        break
                    }
                }
            } finally {
                if (closing) { if (!done) morph?.go(true) } else if (dragging) scope.launch { shift.animateTo(0f, springy(0.4f, 0.86f)) }
            }
        }
    }.graphicsLayer { translationY = shift.value }
}

/** A button at the top: glass, or a small dark tile that can be seen on any cover. */
@Composable
private fun TopButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val look = LocalLook.current
    if (look.glass) BarButton(icon, label, onClick = onClick) else RoundButton(icon, label, color = look.card.copy(alpha = 0.92f), onClick = onClick)
}

@Composable
private fun TopBar(track: Track, withTitle: Boolean, atCover: Boolean, onBack: () -> Unit, onFullscreen: () -> Unit) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        TopButton(Glyphs.Down, if (atCover) "Close" else "Back to the cover", onBack)
        if (withTitle) {
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(track.title, color = look.bone, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = look.fog, fontSize = 13.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            HeartButton(track)
            MoreButton(track)
        } else {
            Box(Modifier.weight(1f), Alignment.Center) {
                Text(
                    if (isDownloaded(track)) "${track.source.label} · offline" else track.source.label,
                    if (look.glass) Modifier else Modifier.background(look.card.copy(alpha = 0.92f), rounded(8.dp)).padding(horizontal = 11.dp, vertical = 6.dp),
                    color = look.bone, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            TopButton(Glyphs.FullScreen, "Full screen", onFullscreen)
        }
    }
}

/** The cover from edge to edge. */
@Composable
private fun CoverAbove(track: Track, modifier: Modifier) =
    Crossfade(track.artwork, modifier, springy(0.4f, 1f), label = "cover") { BigCover(it, Modifier.fillMaxSize().testTag("cover")) }

/** The artwork as the largest square that fits. It breathes out while the song is paused. */
@Composable
private fun Cover(track: Track, player: PlayerConnection) {
    val look = LocalLook.current
    val morph = LocalMorph.current
    val breath = animateFloatAsState(if (player.isPlaying || !look.glass) 1f else 0.84f, springy(0.52f, 0.62f), label = "cover")
    val corner = if (look.glass) 16.dp else 8.dp
    val shape = rounded(corner)
    Crossfade(
        track.artwork,
        Modifier.testTag("cover").aspectRatio(1f).flies(morph, corner).graphicsLayer {
            val p = morph?.at?.value ?: 1f
            scaleX = 1f + (breath.value - 1f) * p.coerceIn(0f, 1f)
            scaleY = scaleX
            shadowElevation = if (look.glass) 26.dp.toPx() * p.along(0.97f, 1f) else 0f
            this.shape = shape
            clip = true
        },
        springy(0.4f, 1f), label = "cover",
    ) { BigCover(it, Modifier.fillMaxSize()) }
}

/** Title and artist, with the kind of sound next to whichever leaves room for it. */
@Composable
private fun TitleRow(track: Track, format: String?, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Layout(
            content = {
                Title(track.title, 23, lines = 1)
                Text(track.artist, color = look.fog, fontSize = 17.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (format != null) Text(
                    format, (if (look.glass) Modifier.background(look.raise, rounded(5.dp)) else Modifier.border(1.dp, look.fog, rounded(4.dp))).padding(horizontal = 6.dp, vertical = 1.dp),
                    color = look.bone, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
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
        val quiet = if (look.glass) SigilColors.button else Color.Transparent
        HeartButton(track, color = quiet)
        MoreButton(track, quiet)
    }
}

/** Playlists, downloads and the sleep timer. Has a ring around it while the song downloads. */
@Composable
private fun MoreButton(track: Track, color: Color = SigilColors.button) {
    val p = downloadProgress(track)
    var menu by remember { mutableStateOf(false) }
    var sleep by rememberSaveable { mutableStateOf(false) }
    Box(contentAlignment = Alignment.Center) {
        RoundButton(Glyphs.More, if (p != null) "More, downloading" else "More", color = color) { menu = true }
        if (p != null) CircularProgressIndicator(progress = { p }, modifier = Modifier.size(44.dp), color = SigilColors.bone, strokeWidth = 2.dp, trackColor = Color.Transparent)
        if (menu) {
            val timer = sleepSummary()
            Menu(
                listOfNotNull(
                    Item("Add to playlist", Glyphs.AddToList) { Ui.addToPlaylist = track }, downloadItem(track),
                    Item(if (timer == "Off") "Sleep timer" else "Sleep timer · $timer", Glyphs.Moon) { sleep = true },
                ), track,
            ) { menu = false }
        }
        if (sleep) Sheet({ sleep = false }) { SleepSheet() }
    }
}

/** How far the song is. The bar gets thicker while it's held. Only drawn again as the song goes on, and the times once a second. */
@Composable
private fun Scrubber(player: PlayerConnection, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val text = look.bone
    var dragging by remember { mutableStateOf<Float?>(null) }
    val total = player.duration.coerceAtLeast(1.0)
    val shown by remember(player) { derivedStateOf { (dragging?.let { it * player.duration.coerceAtLeast(1.0) } ?: player.position).toLong().toDouble() } }
    val thick = animateFloatAsState(if (dragging != null) 1f else 0f, springy(0.3f, 0.78f), label = "bar")
    val times = LocalTextStyle.current.copy(fontSize = 13.sp, fontFeatureSettings = "tnum") // digits of one width don't jump about
    val touch = LocalMinimumInteractiveComponentSize.current
    val filled = if (look.glass) text else look.accent
    val empty = if (look.glass) text.copy(alpha = 0.26f) else look.line
    val round = look.corners.coerceAtMost(1f)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // The times are close to the bar, within the space it leaves for fingers.
    Box(modifier.fillMaxWidth().height(touch + with(LocalDensity.current) { 16.sp.toDp() } - 10.dp)) {
        Spacer(
            Modifier.fillMaxWidth().height(touch).semantics {
                contentDescription = "Position in the song"
                stateDescription = formatClock(shown)
                progressBarRangeInfo = ProgressBarRangeInfo(player.progress, 0f..1f)
                setProgress { to -> (player.duration > 0).also { if (it) player.seekTo(to.coerceIn(0f, 1f) * player.duration) } }
            }.pointerInput(player, total, rtl) {
                fun at(x: Float) = (x / size.width).coerceIn(0f, 1f).let { if (rtl) 1f - it else it }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (player.duration <= 0) return@awaitEachGesture
                    down.consume()
                    dragging = at(down.position.x)
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) { player.seekTo(at(change.position.x).toDouble() * total); break }
                            dragging = at(change.position.x)
                        }
                    } finally { dragging = null }
                }
            }.drawBehind {
                val high = (if (look.glass) 7.dp else 5.dp).toPx() + 8.dp.toPx() * thick.value
                val y = (size.height - high) / 2
                val corner = CornerRadius(high / 2 * round)
                val far = size.width * (dragging ?: player.progress).coerceIn(0f, 1f)
                drawRoundRect(empty, Offset(0f, y), Size(size.width, high), corner)
                if (far > 0f) drawRoundRect(filled, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - far else 0f, y), Size(far, high), corner)
            },
        )
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            val quiet = if (look.glass) text else look.fog
            Text(formatClock(shown), color = quiet, style = times)
            val message = player.error ?: if (player.isLoading && !player.isPlaying) "Fetching…" else ""
            Text(message, Modifier.weight(1f).padding(horizontal = 12.dp), color = text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            Text(if (player.duration > 0) "-" + formatClock((player.duration - shown).coerceAtLeast(0.0)) else "--:--", color = quiet, style = times)
        }
    }
}

@Composable
private fun Transport(player: PlayerConnection, big: Boolean, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val size = if (big) 76.dp else 64.dp
    val icon = if (big) 44.dp else 36.dp
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(if (big) 26.dp else 20.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        SkipButton(Glyphs.Previous, "Previous", -1, size, icon) { player.previous() }
        val loading = player.isLoading && !player.isPlaying
        val solid = !look.glass
        RoundButton(
            if (player.isPlaying) Glyphs.Pause else Glyphs.Play, if (loading) "Loading" else if (player.isPlaying) "Pause" else "Play",
            size = size, iconSize = if (solid) icon * 0.82f else icon * 1.3f, color = if (solid) look.accent else Color.Transparent,
            tint = if (solid) look.onAccent else look.bone, busy = loading, swaps = true, shape = pill(),
        ) { player.toggle() }
        SkipButton(Glyphs.Next, "Next", 1, size, icon) { player.next() }
    }
}

/** Its icon gets a push the way it goes. */
@Composable
internal fun SkipButton(icon: ImageVector, label: String, way: Int, size: Dp, iconSize: Dp, tint: Color = SigilColors.bone, onClick: () -> Unit) {
    val push = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val pace = with(LocalDensity.current) { 260.dp.toPx() } * way
    Box(
        Modifier.clickable(interactionSource = null, indication = Squeeze, role = Role.Button) { scope.launch { push.animateTo(0f, springy(0.36f, 0.55f), pace) }; onClick() }
            .minimumInteractiveComponentSize().size(size),
        Alignment.Center,
    ) { Icon(icon, label, Modifier.size(iconSize).graphicsLayer { translationX = push.value }, tint = tint) }
}

/** How the queue plays, what this screen shows, and how it all sounds. */
@Composable
private fun Switches(player: PlayerConnection, view: View, modifier: Modifier, onAudio: () -> Unit, onView: (View) -> Unit) {
    val glass = LocalLook.current.glass
    Row(modifier.fillMaxWidth().then(if (glass) Modifier.glass(pill()) else Modifier).padding(horizontal = if (glass) 5.dp else 0.dp, vertical = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        IconSwitch(Glyphs.Shuffle, "Shuffle", player.shuffle) { player.toggleShuffle() }
        val repeat = player.repeatMode
        IconSwitch(
            if (repeat == Player.REPEAT_MODE_ONE) Glyphs.RepeatOne else Glyphs.Repeat, "Repeat", repeat != Player.REPEAT_MODE_OFF,
            when (repeat) { Player.REPEAT_MODE_ONE -> "This song"; Player.REPEAT_MODE_ALL -> "All songs"; else -> "Off" },
        ) { player.cycleRepeat() }
        IconSwitch(Glyphs.Lyrics, "Lyrics", view == View.LYRICS) { onView(View.LYRICS) }
        IconSwitch(Glyphs.Queue, "Queue", view == View.QUEUE) { onView(View.QUEUE) }
        val equalizer = SigilApp.instance.settings.eqEnabled
        IconSwitch(Glyphs.Audio, "Audio", false, if (equalizer) "Equalizer on" else null, if (equalizer) SigilColors.accent else null, onAudio)
    }
}

/** Filled while on. A change of tint alone could get lost on a cover. */
@Composable
private fun IconSwitch(icon: ImageVector, label: String, on: Boolean, state: String? = if (on) "On" else "Off", tint: Color? = null, onClick: () -> Unit) {
    val look = LocalLook.current
    val lit = animateFloatAsState(if (on) 1f else 0f, springy(0.3f, 0.78f), label = "on")
    val fill = if (look.glass) look.bone.copy(alpha = 0.95f) else look.raise
    val round = if (look.glass) 24.dp else 10.dp
    Box(
        Modifier.clickable(interactionSource = null, indication = Squeeze, role = Role.Button, onClick = onClick).semantics { if (state != null) stateDescription = state }
            .minimumInteractiveComponentSize().size(48.dp).drawBehind {
                val p = lit.value
                if (p <= 0f) return@drawBehind
                val s = 0.7f + 0.3f * p
                drawRoundRect(fill, center - Offset(size.width, size.height) * (s / 2), size * s, CornerRadius(round.toPx() * look.corners.coerceAtMost(1f)), alpha = p.coerceIn(0f, 1f))
            },
        Alignment.Center,
    ) { Icon(icon, label, Modifier.size(22.dp), tint = tint ?: if (!on) look.bone else if (look.glass) look.base.copy(alpha = 1f) else look.accent) }
}

/** [on] is null for chips that do something instead of switching on and off. */
@Composable
internal fun LyricChip(label: String, on: Boolean?, ink: Color = SigilColors.bone, paper: Color = SigilColors.base, onClick: () -> Unit) {
    val lit = on == true
    val shape = buttonShape()
    Box(
        Modifier
            .then(
                if (on == null) Modifier.clickable(interactionSource = null, indication = Squeeze, role = Role.Button, onClick = onClick)
                else Modifier.toggleable(on, interactionSource = null, indication = Squeeze, role = Role.Switch) { onClick() },
            )
            .minimumInteractiveComponentSize()
            .then(if (lit) Modifier.background(ink, shape) else Modifier.border(1.dp, ink.copy(alpha = 0.5f), shape))
            .heightIn(min = 42.dp)
            .padding(horizontal = 17.dp),
        Alignment.Center,
    ) { Text(label, color = if (lit) paper else ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** What's sung right now, or what comes next when there are no lyrics. It only changes when the player tells its time, not on every frame. */
@Composable
private fun NowSung(player: PlayerConnection, lyrics: LyricsState, size: Int, modifier: Modifier = Modifier) {
    val bone = SigilColors.bone
    val lines = lyrics.lines
    val next = player.upNext.firstOrNull()?.track
    Text(
        when {
            lyrics.missing -> AnnotatedString(next?.let { "${it.title} · ${it.artist}" } ?: "Similar songs")
            lines.isNullOrEmpty() -> AnnotatedString("Looking for lyrics…")
            else -> {
                val i = activeLine(lines, player.position).coerceAtLeast(0)
                karaoke(lines[i].text, sung(lines, i, player.position), bone, bone.copy(alpha = 0.62f))
            }
        },
        modifier, color = bone, fontSize = size.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

/** That line in the middle, right above the bar. */
@Composable
private fun SungNow(player: PlayerConnection, lyrics: LyricsState, modifier: Modifier, open: (View) -> Unit) = Box(
    modifier.clickable(interactionSource = null, indication = Squeeze, onClickLabel = if (lyrics.missing) "Show the queue" else "Show the lyrics", role = Role.Button) {
        open(if (lyrics.missing) View.QUEUE else View.LYRICS)
    }.heightIn(min = 44.dp).padding(horizontal = 28.dp),
    Alignment.Center,
) { NowSung(player, lyrics, 17) }

/** The top of the next page, at the edge of the screen. */
@Composable
private fun Peek(player: PlayerConnection, lyrics: LyricsState, modifier: Modifier, open: (View) -> Unit) {
    val look = LocalLook.current
    Column(
        modifier.fillMaxWidth().background(look.card).drawBehind { drawRect(look.line, size = Size(size.width, 1.dp.toPx())) }
            .clickable(role = Role.Button) { open(if (lyrics.missing) View.QUEUE else View.LYRICS) }
            .padding(horizontal = PageSide, vertical = 12.dp).windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Bottom)),
    ) {
        Text(if (lyrics.missing) "Up next" else "Lyrics", color = look.fog, fontSize = 13.sp, fontWeight = FontWeight.Normal)
        NowSung(player, lyrics, 17, Modifier.padding(top = 2.dp))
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
            Text("Sigil will add similar songs when the queue runs out.", Modifier.padding(horizontal = PageSide), color = SigilColors.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal)
        }
        items(player.upNext) { q ->
            TrackRow(q.track, player, removeLabel = "Remove from queue", onRemove = { player.remove(q) }) { player.jumpTo(q) }
        }
    }
}
