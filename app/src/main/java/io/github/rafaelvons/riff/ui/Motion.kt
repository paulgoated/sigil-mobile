package io.github.rafaelvons.riff.ui

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

// How Sigil moves. Everything that moves is read while drawing or placing, never while composing, so a frame
// costs a new position of what's already drawn. Android's "Remove animations" turns all of it off by itself.

/** A spring by how many seconds it takes to respond, and how much it holds back: 1 doesn't bounce. */
fun <T> springy(response: Float, damping: Float, threshold: T? = null): SpringSpec<T> {
    val pace = (2 * PI / response).toFloat()
    return spring(damping, pace * pace, threshold)
}

/** Where between 0 and 1 this is on the way from [start] to [end]. */
internal fun Float.along(start: Float, end: Float) = ((this - start) / (end - start)).coerceIn(0f, 1f)

// ───────────────────────── presses ─────────────────────────

/** Rows and cards light up while they're pressed. */
data class Highlight(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource) { pressed ->
        drawContent()
        if (pressed > 0f) drawRect(color, alpha = pressed.coerceAtMost(1f))
    }
}

/** Buttons give way while they're pressed, and spring back. */
data object Squeeze : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource) { pressed ->
        if (pressed == 0f) drawContent() else scale(1f - 0.08f * pressed) { this@PressNode.drawContent() }
    }
}

/** Only made once something is touched, so long lists don't pay for it. */
private class PressNode(private val source: InteractionSource, private val paint: ContentDrawScope.(pressed: Float) -> Unit) : Modifier.Node(), DrawModifierNode {
    private val pressed = Animatable(0f)
    private var moving: Job? = null

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect {
                val to = when (it) {
                    is PressInteraction.Press -> 1f
                    is PressInteraction.Release, is PressInteraction.Cancel -> 0f
                    else -> return@collect
                }
                moving?.cancel()
                moving = launch {
                    // A quick tap is still seen.
                    if (to == 0f && pressed.value < 0.6f) pressed.animateTo(0.6f, springy(0.12f, 1f))
                    pressed.animateTo(to, springy(if (to == 1f) 0.2f else 0.34f, 0.72f))
                }
            }
        }
    }

    override fun ContentDrawScope.draw() = paint(pressed.value)
}

// ───────────────────────── the player growing out of its bar ─────────────────────────

/**
 * Now Playing grows out of the mini player and goes back into it. [at] is how far, from 0 to 1. A finger can take hold of it
 * anywhere on the way, and lets go of it with its own speed.
 */
class Morph(private val scope: CoroutineScope, open: Boolean) {
    val at: Animatable<Float, AnimationVector1D> = Animatable(if (open) 1f else 0f)

    /** Where the mini player and its cover are, in the window. */
    var bar: Rect by mutableStateOf(Rect.Zero)
        private set
    var cover: Rect by mutableStateOf(Rect.Zero)
        private set
    var barCorner by mutableStateOf(0f)

    /** A finger has hold of it, so it's shown however little it's open. */
    var taken by mutableStateOf(false)

    /** The speed a finger lets go of it with, for the next time it opens. */
    var toss = 0f

    private fun settled() = at.value == 0f && !at.isRunning
    internal fun placedBar(r: Rect) { if (settled() || bar == Rect.Zero) bar = r }
    internal fun placedCover(r: Rect) { if (settled() || cover == Rect.Zero) cover = r }

    fun go(open: Boolean, speed: Float = 0f) = scope.launch { at.animateTo(if (open) 1f else 0f, springy(if (open) 0.5f else 0.42f, 0.86f, 0.0005f), speed) }

    fun drag(to: Float) = scope.launch { at.snapTo(to.coerceIn(0f, 1f)) }
}

/** Null where Now Playing just is there. */
val LocalMorph = staticCompositionLocalOf<Morph?> { null }

internal class Grown(private val rect: Rect, private val corner: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rounded(RoundRect(rect, CornerRadius(corner)))
}

/** The whole of Now Playing, cut to a shape between the mini player and the screen. */
fun Modifier.grows(morph: Morph?): Modifier = if (morph == null) this else graphicsLayer {
    val p = morph.at.value
    if (p >= 1f || morph.bar == Rect.Zero || size.isUnspecified) return@graphicsLayer
    val rect = lerp(morph.bar, size.toRect(), p.coerceAtLeast(0f))
    alpha = p.along(0f, 0.1f)
    shape = Grown(rect, lerp(morph.barCorner, 40.dp.toPx(), p.along(0f, 0.5f)))
    clip = true
}

/** What isn't in the mini player comes in on the way. */
fun Modifier.arrives(morph: Morph?): Modifier = if (morph == null) this else graphicsLayer {
    val p = morph.at.value
    if (p >= 1f) return@graphicsLayer
    alpha = p.along(0.35f, 0.92f)
    translationY = 90.dp.toPx() * (1f - p.coerceAtLeast(0f))
}

/** The cover flies from the mini player to its place here. */
@Composable
fun Modifier.flies(morph: Morph?, corner: Dp): Modifier {
    if (morph == null) return this
    val home = remember { mutableStateOf(Rect.Zero) }
    return onGloballyPositioned { home.value = Rect(it.positionInRoot(), it.size.toSize()) }.graphicsLayer {
        val p = morph.at.value
        val to = home.value
        val from = morph.cover
        if (p >= 1f || to.isEmpty || from.isEmpty) return@graphicsLayer
        val small = from.width / to.width
        val s = lerp(small, 1f, p)
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = s
        scaleY = lerp(from.height / to.height, 1f, p)
        translationX = (from.left - to.left) * (1f - p)
        translationY = (from.top - to.top) * (1f - p)
        if (p > 0.97f) return@graphicsLayer // it has its own corners, and a shadow, from there on
        shape = Grown(Rect(Offset.Zero, size), lerp(9.dp.toPx() / small, corner.toPx(), p.coerceIn(0f, 1f)))
        clip = true
    }
}

// ───────────────────────── phones that can't keep up ─────────────────────────

/** Whether this phone draws the richest effects in time. If frames keep coming late, glass stops bending light and is only blurred. */
object Smooth {
    var rich by mutableStateOf(true)
        private set

    private var frames = 0
    private var late = 0f
    private val main = Handler(Looper.getMainLooper())
    private val aside by lazy { Handler(HandlerThread("frames").apply { start() }.looper) }

    /** Android tells how long each frame took, only when there is one, on a thread of its own. */
    private val listener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
        // The first ones after the start are slow on any phone.
        if (++frames < 90) return@OnFrameMetricsAvailableListener
        late += ((if (metrics.getMetric(FrameMetrics.TOTAL_DURATION) > 34_000_000L) 1f else 0f) - late) * 0.05f
        if (late > 0.75f) main.post { rich = false }
    }

    fun watch(window: Window) { if (rich) runCatching { window.addOnFrameMetricsAvailableListener(listener, aside) } }

    fun leave(window: Window) { runCatching { window.removeOnFrameMetricsAvailableListener(listener) } }
}
