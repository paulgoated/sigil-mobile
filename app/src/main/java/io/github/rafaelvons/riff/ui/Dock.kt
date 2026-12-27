package io.github.rafaelvons.riff.ui

import androidx.compose.ui.platform.LocalLayoutDirection
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import io.github.rafaelvons.riff.R
import io.github.rafaelvons.riff.data.Library
import io.github.rafaelvons.riff.playback.PlayerConnection
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The pages of the app. The last one shows the logo instead of an icon. */
enum class Tab(val label: String, val icon: ImageVector?) {
    HOME("Home", Glyphs.Home), SEARCH("Search", Glyphs.Search), LIBRARY("Library", Glyphs.Library), SIGIL("Sigil", null),
}

/** Folds the glass bar into one line while someone scrolls down, and back when they scroll up or reach the top. */
class DockFold(private val scope: CoroutineScope, private val step: Float, private val mayFold: () -> Boolean) : NestedScrollConnection {
    internal val at = Animatable(0f)
    var folded by mutableStateOf(false)
        private set
    private var way = 0f

    fun set(on: Boolean) {
        way = 0f
        if (folded == on) return
        folded = on
        scope.launch { at.animateTo(if (on) 1f else 0f, springy(0.42f, 0.82f)) }
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (available.y > 0.5f && consumed.y == 0f) set(false) // at the top
        else if (consumed.y != 0f) {
            if (way * consumed.y < 0f) way = 0f
            way += consumed.y
            if (way < -step && mayFold()) set(true) else if (way > step) set(false)
        }
        return Offset.Zero
    }
}

@Composable
fun rememberDockFold(glass: Boolean, searching: Boolean): DockFold {
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 26.dp.toPx() }
    val context = LocalContext.current
    val may = remember { mutableStateOf(true) }
    may.value = glass && !searching
    // Whoever hears the screen instead of seeing it keeps all tabs.
    val fold = remember { DockFold(scope, step) { may.value && context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled != true } }
    LaunchedEffect(glass, searching) { if (!glass || searching) fold.set(false) }
    return fold
}

private val Bar = 60.dp
private val Song = 56.dp
private val Gap = 8.dp
private val Side = 16.dp

/** How much of the screen's lower edge the dock takes, without the system's own bar there. */
fun dockHeight(glass: Boolean, song: Boolean, wide: Boolean) = when {
    glass -> Bar + (if (song && !wide) Song + Gap else 0.dp) + 12.dp
    else -> (if (song && !wide) 61.dp else 0.dp) + 63.dp
}

/**
 * The mini player and the tabs, at the bottom of every page. [last] is the page that was open before Search.
 * On glass they float: scrolling folds them into one line, and Search opens into the field itself.
 */
@Composable
fun Dock(player: PlayerConnection, tab: Tab, last: Tab, fold: DockFold, wide: Boolean, modifier: Modifier = Modifier, onOpen: () -> Unit, onTab: (Tab) -> Unit) {
    if (LocalLook.current.glass) GlassDock(player, tab, last, fold, wide, modifier, onOpen, onTab)
    else SolidDock(player, tab, wide, modifier, onOpen, onTab)
}

// ───────────────────────── glass ─────────────────────────

@Composable
private fun GlassDock(player: PlayerConnection, tab: Tab, last: Tab, fold: DockFold, wide: Boolean, modifier: Modifier, onOpen: () -> Unit, onTab: (Tab) -> Unit) {
    val searching = tab == Tab.SEARCH
    val seek = remember { Animatable(if (searching) 1f else 0f) }
    LaunchedEffect(searching) { seek.animateTo(if (searching) 1f else 0f, springy(0.44f, 0.8f)) }
    val song = player.current != null
    // How far the tabs have shrunk to one.
    val small = { maxOf(if (wide) 0f else fold.at.value, seek.value) }
    Layout(
        content = {
            GlassTabs(if (searching) last else tab, small, searching || fold.folded && !wide, Modifier.glass(pill())) { chosen ->
                if (fold.folded && !searching && chosen == tab) fold.set(false) else onTab(chosen)
            }
            SearchButton(searching, seek) { fold.set(false); onTab(Tab.SEARCH) }
            if (song) MiniPlayer(player, Modifier.glass(rounded(30.dp)), { if (wide) 0f else fold.at.value * (1f - seek.value) }, onOpen)
        },
        modifier = modifier.padding(start = Side, end = Side, bottom = 12.dp).fillMaxWidth(),
    ) { parts, room ->
        val width = room.maxWidth
        val bar = Bar.roundToPx()
        val gap = Gap.roundToPx()
        val q = seek.value
        val f = if (wide) 0f else fold.at.value * (1f - q)
        fun way(from: Int, to: Int, by: Float) = lerp(from.toFloat(), to.toFloat(), by).roundToInt().coerceIn(1, width)
        val row = if (wide || !song) 0 else Song.roundToPx() + gap
        val tabsWide = way(if (wide) 300.dp.roundToPx() else width - bar - gap, bar, small()).coerceAtLeast(bar)
        val searchWide = way(bar, if (wide) 340.dp.roundToPx() else width - bar - gap, q).coerceAtLeast(bar)
        val tabs = parts[0].measure(Constraints.fixed(tabsWide, bar))
        val search = parts[1].measure(Constraints.fixed(searchWide, bar))
        val mini = parts.getOrNull(2)?.let {
            if (wide) it.measure(Constraints.fixed((width - tabsWide - searchWide - gap * 2).coerceAtLeast(bar), bar))
            else it.measure(Constraints.fixed(way(width, width - (bar + gap) * 2, f), way(Song.roundToPx(), bar, f)))
        }
        layout(width, row + bar) {
            tabs.placeRelative(0, row)
            search.placeRelative(width - searchWide, row)
            if (wide) mini?.placeRelative(tabsWide + gap, 0)
            else mini?.placeRelative(((bar + gap) * f).roundToInt(), (row * f).roundToInt())
        }
    }
}

/** Home, Library and Sigil. The mark behind the open one can be dragged, and it stretches as it goes. */
@Composable
private fun GlassTabs(selected: Tab, small: () -> Float, alone: Boolean, modifier: Modifier, onTab: (Tab) -> Unit) {
    val look = LocalLook.current
    val tabs = remember { Tab.entries - Tab.SEARCH }
    val chosen = tabs.indexOf(selected).coerceAtLeast(0)
    val scope = rememberCoroutineScope()
    val at = remember { Animatable(chosen.toFloat()) }
    val held = remember { Animatable(0f) }
    LaunchedEffect(chosen) { at.animateTo(chosen.toFloat(), springy(0.34f, 0.74f)) }
    val accent = SigilColors.glassAccent
    val ink = SigilColors.onGlass
    val round = look.corners.coerceAtMost(1f)
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val mark = ink.copy(alpha = if (look.dark) 0.17f else 0.1f)
    Layout(
        content = {
            tabs.forEach { t ->
                val on = t == selected
                val gone = alone && !on
                Box(
                    Modifier.graphicsLayer { if (!on) alpha = 1f - small().along(0f, 0.5f) }
                        .then(if (gone) Modifier.clearAndSetSemantics {} else Modifier.selectable(on, interactionSource = null, indication = Squeeze, role = Role.Tab) { onTab(t) }.semantics { contentDescription = t.label }),
                    Alignment.Center,
                ) { TabFace(t, if (on) accent else ink, on) { small() } }
            }
        },
        modifier = Modifier.graphicsLayer { scaleX = 1f + 0.035f * held.value; scaleY = scaleX }.then(modifier).selectableGroup()
            .pointerInput(alone, ltr) {
                if (alone) return@pointerInput
                val slot = { size.width.toFloat() / tabs.size }
                fun under(x: Float) = (if (ltr) x else size.width - x) / slot() - 0.5f
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
                    scope.launch { held.animateTo(1f, springy(0.28f, 0.7f)) }
                    var to = under(start.position.x)
                    val follow = springy<Float>(0.16f, 1f)
                    scope.launch { at.animateTo(to.coerceIn(0f, tabs.lastIndex.toFloat()), follow) }
                    horizontalDrag(start.id) {
                        it.consume()
                        to = under(it.position.x)
                        scope.launch { at.animateTo(to.coerceIn(0f, tabs.lastIndex.toFloat()), follow) }
                    }
                    val end = to.roundToInt().coerceIn(0, tabs.lastIndex)
                    scope.launch { held.animateTo(0f, springy(0.28f, 0.7f)) }
                    scope.launch { at.animateTo(end.toFloat(), springy(0.34f, 0.74f)) }
                    if (tabs[end] != selected) onTab(tabs[end])
                }
            }
            .padding(5.dp).drawBehind { mark(at.value, at.velocity, tabs.size, mark, size.height / 2 * round, 1f - small().along(0f, 0.6f)) },
    ) { parts, room ->
        // The tabs keep their size, and move to the middle of what's left of the bar.
        val p = small().coerceIn(0f, 1f)
        val whole = maxOf(room.maxWidth, 180.dp.roundToPx())
        val slot = whole / tabs.size
        val drawn = parts.map { it.measure(Constraints.fixed(slot, room.maxHeight)) }
        layout(room.maxWidth, room.maxHeight) {
            drawn.forEachIndexed { i, part ->
                val own = room.maxWidth * i / tabs.size + (room.maxWidth / tabs.size - slot) / 2
                part.placeRelative(lerp(own.toFloat(), (room.maxWidth - slot) / 2f, p).roundToInt(), 0)
            }
        }
    }
}

/** Icon and name. The name goes as the bar gets [small], and the icon takes the middle. */
@Composable
private fun TabFace(tab: Tab, color: Color, on: Boolean, small: () -> Float) = Column(
    Modifier.graphicsLayer { translationY = 7.dp.toPx() * small().coerceIn(0f, 1f) }, horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(if (tab.icon != null) rememberVectorPainter(tab.icon) else painterResource(R.drawable.sigil), null, Modifier.size(if (tab.icon == null) 26.dp else 23.dp).layout { m, _ ->
        // The logo is drawn a little larger, in the same space.
        val p = m.measure(Constraints.fixed(if (tab.icon == null) 26.dp.roundToPx() else 23.dp.roundToPx(), if (tab.icon == null) 26.dp.roundToPx() else 23.dp.roundToPx()))
        layout(p.width, 23.dp.roundToPx()) { p.place(0, (23.dp.roundToPx() - p.height) / 2) }
    }, tint = color)
    Text(
        tab.label, Modifier.graphicsLayer { alpha = 1f - small().along(0f, 0.5f) }.clearAndSetSemantics {},
        color = color, fontSize = 11.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, softWrap = false,
    )
}

/** The round button that opens into the search field. */
@Composable
private fun SearchButton(open: Boolean, seek: Animatable<Float, *>, onOpen: () -> Unit) {
    val ink = SigilColors.onGlass
    Box(Modifier.glass(pill())) {
        if (open) SearchField(Modifier.padding(start = 50.dp, end = 6.dp).graphicsLayer { alpha = seek.value.along(0.4f, 1f) }.fillMaxSize(), ink)
        Box(
            Modifier.size(Bar).selectable(open, interactionSource = null, indication = Squeeze, role = Role.Tab, onClick = onOpen).semantics { contentDescription = "Search" }, Alignment.Center,
        ) { Icon(Glyphs.Search, null, Modifier.size(23.dp).graphicsLayer { translationX = -3.dp.toPx() * seek.value }, tint = ink) }
    }
}

/** Where songs and links are typed. */
@Composable
internal fun SearchField(modifier: Modifier, ink: Color) {
    val search = Ui.search
    val focus = LocalFocusManager.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            search.query, { search.query = it }, Modifier.weight(1f), singleLine = true,
            textStyle = LocalTextStyle.current.copy(color = ink, fontSize = 17.sp), cursorBrush = SolidColor(LocalAccent.current),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); Ui.find() }),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (search.query.isEmpty()) Text("Songs, artists, or a playlist link", color = ink.copy(alpha = 0.72f), fontSize = 16.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
            },
        )
        if (search.query.isNotEmpty()) RoundButton(Glyphs.Close, "Clear", size = 32.dp, iconSize = 18.dp, color = Color.Transparent, tint = ink) { search.query = "" }
    }
}

// ───────────────────────── solid ─────────────────────────

@Composable
private fun SolidDock(player: PlayerConnection, tab: Tab, wide: Boolean, modifier: Modifier, onOpen: () -> Unit, onTab: (Tab) -> Unit) {
    val look = LocalLook.current
    val line = look.line
    Box(Modifier.background(look.card.compositeOverBase(look)).drawBehind { drawLine(line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx() * 2) }.then(modifier).fillMaxWidth()) {
        if (wide) Row(Modifier.height(62.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { if (player.current != null) MiniPlayer(player, Modifier.height(62.dp), { 0f }, onOpen) }
            SolidTabs(tab, Modifier.width(320.dp), onTab)
        } else Column {
            if (player.current != null) MiniPlayer(player, Modifier.height(61.dp).lineBelow(), { 0f }, onOpen)
            SolidTabs(tab, Modifier.fillMaxWidth(), onTab)
        }
    }
}

/** The line above the open tab slides along. */
@Composable
private fun SolidTabs(selected: Tab, modifier: Modifier, onTab: (Tab) -> Unit) {
    val look = LocalLook.current
    val at = remember { Animatable(selected.ordinal.toFloat()) }
    LaunchedEffect(selected) { at.animateTo(selected.ordinal.toFloat(), springy(0.34f, 0.8f)) }
    Row(modifier.height(62.dp).selectableGroup().drawBehind {
        val slot = size.width / Tab.entries.size
        val more = slot * (kotlin.math.abs(at.velocity) * 0.03f).coerceAtMost(0.4f)
        val x = (if (layoutDirection == LayoutDirection.Ltr) at.value else Tab.entries.lastIndex - at.value) * slot
        drawRect(look.accent, Offset(x + 6.dp.toPx() - more / 2, 0f), Size(slot - 12.dp.toPx() + more, 2.dp.toPx()))
    }) {
        Tab.entries.forEach { t ->
            val on = t == selected
            Box(
                Modifier.weight(1f).height(62.dp).selectable(on, interactionSource = null, indication = Squeeze, role = Role.Tab) { onTab(t) }.semantics { contentDescription = t.label },
                Alignment.Center,
            ) { TabFace(t, if (on) look.bone.copy(alpha = 1f) else look.fog, on) { 0f } }
        }
    }
}

// ───────────────────────── the mini player ─────────────────────────

/** The song that's playing. A tap opens Now Playing, and a finger can pull it up. [folded]: how far it shares its line with the tabs. */
@Composable
private fun MiniPlayer(player: PlayerConnection, modifier: Modifier, folded: () -> Float, onOpen: () -> Unit) {
    Announce(player.error)
    val track = player.current ?: return
    val look = LocalLook.current
    val morph = LocalMorph.current
    val text = if (look.glass) SigilColors.onGlass else look.bone
    val quiet = if (look.glass) text.copy(alpha = 0.78f) else look.fog
    val corner = with(LocalDensity.current) { (if (look.glass) 28.dp else 0.dp).toPx() }
    var pulled by remember { mutableStateOf(0f) }
    val pull = rememberDraggableState { by ->
        val m = morph ?: return@rememberDraggableState
        pulled -= by
        m.drag(pulled / m.bar.top.coerceAtLeast(1f))
    }
    Row(
        modifier
            .onGloballyPositioned { morph?.run { barCorner = corner; placedBar(Rect(it.positionInRoot(), it.size.toSize())) } }
            .then(if (look.glass) Modifier else Modifier.drawBehind { drawRect(look.accent, size = Size(size.width * player.progress, 2.dp.toPx())) })
            .draggable(
                pull, Orientation.Vertical, enabled = morph != null, onDragStarted = { pulled = 0f; morph?.taken = true },
                onDragStopped = { speed ->
                    val m = morph ?: return@draggable
                    m.taken = false
                    if (speed < -500f || m.at.value > 0.3f && speed < 500f) { m.toss = -speed / m.bar.top.coerceAtLeast(1f); onOpen() } else m.go(false)
                },
            )
            .clickable(onClickLabel = "Open Now Playing", onClick = onOpen)
            .padding(start = if (look.glass) 11.dp else 12.dp, end = 6.dp),
        Arrangement.Start, Alignment.CenterVertically,
    ) {
        Artwork(
            track.artwork, Modifier.onGloballyPositioned { morph?.placedCover(Rect(it.positionInRoot(), it.size.toSize())) },
            size = if (look.glass) 38.dp else 44.dp, radius = if (look.glass) 9.dp else 6.dp,
        )
        Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
            Text(track.title, color = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(player.error ?: track.artist, color = quiet, fontSize = 13.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val loading = player.isLoading && !player.isPlaying
        RoundButton(
            if (player.isPlaying) Glyphs.Pause else Glyphs.Play, if (loading) "Loading" else if (player.isPlaying) "Pause" else "Play",
            iconSize = 24.dp, color = Color.Transparent, tint = text, busy = loading, swaps = true,
        ) { player.toggle() }
        RoundButton(
            Glyphs.Next, "Next",
            Modifier.layout { m, room ->
                val p = m.measure(room)
                val left = (p.width * (1f - folded().coerceIn(0f, 1f))).roundToInt()
                layout(left, p.height) { p.place(0, 0) }
            }.graphicsLayer { alpha = 1f - folded().along(0f, 0.6f) },
            iconSize = 24.dp, color = Color.Transparent, tint = text,
        ) { player.next() }
    }
}
