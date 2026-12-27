package io.github.rafaelvons.riff.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.formatClock
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Menus and sheets. They're part of the app's own window, because glass can't see into another one. */
class Overlays {
    internal val shown = mutableStateListOf<State<@Composable () -> Unit>>()
    val any: Boolean get() = shown.isNotEmpty()
}

val LocalOverlays = staticCompositionLocalOf<Overlays?> { null }

/** Shows [content] over the whole app, in the look of where it's called. */
@Composable
private fun OverAll(content: @Composable () -> Unit) {
    val overlays = LocalOverlays.current ?: return content()
    val look = LocalLook.current
    val scheme = MaterialTheme.colorScheme
    val latest = rememberUpdatedState<@Composable () -> Unit> { SigilTheme(look, scheme, content) }
    DisposableEffect(overlays) {
        overlays.shown += latest
        onDispose { overlays.shown -= latest }
    }
}

/** Where they're shown: last in the window, so over everything. */
@Composable
fun OverlayHost(overlays: Overlays) = overlays.shown.forEach { key(it) { it.value() } }

// ───────────────────────── sheets ─────────────────────────

/** A sheet that slides up from below. It follows a finger, and goes when it's pulled down. [onClose] comes once it's gone. */
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) = OverAll {
    val look = LocalLook.current
    val scope = rememberCoroutineScope()
    val down = remember { Animatable(1f) } // 0 is open, 1 is gone
    var height by remember { mutableFloatStateOf(1f) }
    val closed by rememberUpdatedState(onClose)
    fun close(speed: Float = 0f) { scope.launch { down.animateTo(1f, springy(0.36f, 1f, 0.002f), speed); closed() } }
    fun settle(speed: Float) {
        if (speed > 900f || down.value > 0.35f) close(speed / height) else scope.launch { down.animateTo(0f, springy(0.4f, 0.9f), speed / height) }
    }
    fun pull(by: Float) { scope.launch { down.snapTo((down.value + by / height).coerceIn(0f, 1f)) } }
    // The sheet follows a finger once what's in it is at its top.
    val scrolling = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (down.value <= 0f || available.y >= 0f || down.isRunning) return Offset.Zero
                pull(available.y)
                return Offset(0f, available.y)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                pull(available.y)
                return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (down.value <= 0f) return Velocity.Zero
                settle(available.y)
                return available
            }
        }
    }
    BackHandler { close() }
    LaunchedEffect(Unit) { down.animateTo(0f, springy(0.44f, 0.88f)) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = 0.5f * (1f - down.value).coerceIn(0f, 1f)) }
                .clickable(interactionSource = null, indication = null, onClickLabel = "Close") { close() },
        )
        val shape = if (look.glass) rounded(36.dp) else rounded(20.dp).copy(bottomStart = androidx.compose.foundation.shape.CornerSize(0.dp), bottomEnd = androidx.compose.foundation.shape.CornerSize(0.dp))
        Column(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .widthIn(max = 560.dp).fillMaxWidth().heightIn(max = maxHeight * 0.92f)
                .offset { IntOffset(0, (down.value.coerceAtLeast(0f) * height).roundToInt()) }
                .onSizeChanged { height = it.height.toFloat().coerceAtLeast(1f) }
                .semantics { paneTitle = "Sheet"; dismiss { close(); true } }
                .pointerInput(Unit) { detectTapGestures { } }
                .draggable(rememberDraggableState { pull(it) }, Orientation.Vertical, onDragStopped = { settle(it) })
                .nestedScroll(scrolling)
                .then(if (look.glass) Modifier.statusBarsPadding().navigationBarsPadding().padding(8.dp).glass(shape, thick = true) else Modifier.statusBarsPadding().clip(shape).background(look.card.compositeOverBase(look)).border(1.dp, look.line, shape).navigationBarsPadding()),
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 9.dp, bottom = 11.dp), Alignment.Center) {
                Box(Modifier.size(36.dp, 5.dp).clip(pill()).background(look.fog.copy(alpha = 0.6f)))
            }
            content { close() }
        }
    }
}

/** Opaque, also where cards let the background through. */
internal fun Color.compositeOverBase(look: Look): Color = copy(alpha = 1f).let { if (alpha > 0.5f) it else look.base }

// ───────────────────────── menus ─────────────────────────

/** One line of a menu. */
class Item(val text: String, val icon: ImageVector? = null, val bad: Boolean = false, val chosen: Boolean = false, val action: () -> Unit)

/**
 * A menu for the button it's placed next to, in the same Box. On glass it grows out of that button; in solid looks it's a
 * sheet. [onClose] comes once it's gone, and the chosen action right away.
 */
@Composable
fun Menu(items: List<Item>, track: Track? = null, onClose: () -> Unit) {
    if (!LocalLook.current.glass) return Sheet(onClose) { close ->
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 10.dp)) { MenuItems(items, track, PageSide, 54.dp, close) }
    }
    var button by remember { mutableStateOf<Rect?>(null) }
    // Takes no space, and finds out where the button is.
    Box(Modifier.layout { m, _ -> val p = m.measure(Constraints.fixed(0, 0)); layout(0, 0) { p.place(0, 0) } }.onGloballyPositioned { me ->
        me.parentLayoutCoordinates?.let { button = Rect(it.positionInRoot(), it.size.toSize()) }
    })
    val from = button ?: return
    OverAll { Popover(from, items, track, onClose) }
}

@Composable
private fun Popover(from: Rect, items: List<Item>, track: Track?, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val wide = remember { Animatable(0f) }
    val high = remember { Animatable(0f) }
    fun close() {
        scope.launch { wide.animateTo(0f, springy(0.26f, 1f, 0.01f)) }
        scope.launch { high.animateTo(0f, springy(0.26f, 1f, 0.01f)); onClose() }
    }
    LaunchedEffect(Unit) {
        launch { wide.animateTo(1f, springy(0.36f, 0.76f)) }
        launch { high.animateTo(1f, springy(0.44f, 0.8f)) }
    }
    BackHandler { close() }
    val safe = WindowInsets.safeDrawing
    val blurs = glassSupported && Smooth.rich
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().clickable(interactionSource = null, indication = null, onClickLabel = "Close") { close() })
        var full by remember { mutableStateOf(IntSize.Zero) }
        Layout(content = {
            Box(Modifier.graphicsLayer { alpha = high.value.along(0f, 0.3f) }.glass(rounded(30.dp), thick = true))
            // Laid out once at its full size, and cut to the glass while that grows.
            Column(
                Modifier.graphicsLayer {
                    val p = high.value.along(0.1f, 0.9f)
                    alpha = p
                    if (p >= 1f && wide.value >= 0.99f) return@graphicsLayer
                    shape = Grown(Rect(0f, 0f, lerp(from.width, full.width.toFloat(), wide.value), lerp(from.height, full.height.toFloat(), high.value)), 30.dp.toPx())
                    clip = true
                    val blur = 10.dp.toPx() * (1f - p)
                    renderEffect = if (blurs && blur > 0.5f) BlurEffect(blur, blur) else null
                }.semantics { paneTitle = "Menu" }.pointerInput(Unit) { detectTapGestures { } }.verticalScroll(rememberScrollState()).padding(vertical = 10.dp),
            ) { MenuItems(items, track, 18.dp, 46.dp, ::close) }
        }, Modifier.fillMaxSize()) { (glass, menu), room ->
            val gap = 14.dp.roundToPx()
            val width = MENU.roundToPx()
            val top = safe.getTop(this) + gap
            val bottom = room.maxHeight - safe.getBottom(this) - gap
            val content = menu.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = (bottom - top).coerceAtLeast(1)))
            full = IntSize(width, content.height)
            val x = (from.right - width).coerceIn(gap.toFloat(), maxOf(gap, room.maxWidth - width - gap).toFloat())
            val space = 6.dp.toPx()
            val y = (if (from.bottom + space + content.height <= bottom) from.bottom + space else from.top - space - content.height)
                .coerceIn(top.toFloat(), maxOf(top, bottom - content.height).toFloat())
            val pane = glass.measure(Constraints.fixed(
                lerp(from.width, width.toFloat(), wide.value).roundToInt().coerceAtLeast(1), lerp(from.height, content.height.toFloat(), high.value).roundToInt().coerceAtLeast(1),
            ))
            layout(room.maxWidth, room.maxHeight) {
                val at = IntOffset(lerp(from.left, x, wide.value).roundToInt(), lerp(from.top, y, high.value).roundToInt())
                pane.place(at)
                content.place(at)
            }
        }
    }
}

private val MENU = 282.dp

@Composable
private fun MenuItems(items: List<Item>, track: Track?, side: Dp, high: Dp, close: () -> Unit) {
    val look = LocalLook.current
    val line = Modifier.drawBehind { drawLine(look.line.copy(alpha = 1f), Offset(side.toPx(), 0f), Offset(size.width - side.toPx(), 0f), 1f) }
    if (track != null) Row(Modifier.fillMaxWidth().padding(start = side, end = side, top = 4.dp, bottom = 13.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Artwork(track.artwork, size = 48.dp, radius = 8.dp)
        Column(Modifier.weight(1f)) {
            Text(track.title, color = look.bone, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(track.artist, track.duration?.let(::formatClock)).joinToString(" · "), color = look.fog, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    items.forEachIndexed { i, item ->
        Row(
            Modifier.fillMaxWidth().then(if (track != null && i == 0 || !look.glass && i > 0) line else Modifier)
                .clickable(role = Role.Button) { close(); item.action() }.heightIn(min = high).padding(horizontal = side, vertical = 8.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            val ink = if (item.bad) look.danger else look.bone.copy(alpha = 1f)
            if (item.icon != null) Icon(item.icon, null, Modifier.size(21.dp), tint = if (item.bad || look.glass) ink else look.fog)
            Text(item.text, Modifier.weight(1f), color = ink, fontSize = 16.sp)
            if (item.chosen) Icon(Glyphs.Check, "Chosen", Modifier.size(18.dp), tint = look.accent)
        }
    }
}
