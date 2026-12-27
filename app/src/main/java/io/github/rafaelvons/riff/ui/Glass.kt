package io.github.rafaelvons.riff.ui

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.flow.map

/** What's behind the glass. Compose can't read the pixels below a panel, so they're recorded here and drawn again in it. */
class GlassBackdrop(internal val layer: GraphicsLayer) {
    internal var place by mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy())
}

/** The backdrop for [glass], or null where panels are solid. */
val LocalGlass = compositionLocalOf<GlassBackdrop?> { null }

/** Room to leave at the end of lists, which run on below the glass bars. */
val LocalBottomInset = staticCompositionLocalOf { 0.dp }

/** Blur needs Android 12; bending light at the edges needs 13. */
val glassSupported = Build.VERSION.SDK_INT >= 31

@Composable
fun rememberGlassBackdrop(on: Boolean): GlassBackdrop? {
    val layer = rememberGraphicsLayer()
    return remember(layer, on) { if (on && glassSupported) GlassBackdrop(layer) else null }
}

/** Records this for the panels in front of it, while there are [any]. Those have to be next to it, not inside. */
fun Modifier.behindGlass(glass: GlassBackdrop?, any: () -> Boolean = { true }): Modifier = if (glass == null) this else this
    .onGloballyPositioned { glass.place = it }
    .drawWithContent {
        if (!any()) return@drawWithContent drawContent()
        glass.layer.record { this@drawWithContent.drawContent() }
        drawLayer(glass.layer)
    }

/** Text and icons on glass. Always opaque: the color behind them is only as calm as the glass makes it. */
val SigilColors.onGlass: Color @Composable get() = LocalLook.current.bone.copy(alpha = 1f)

/** The accent if it can be told apart on glass, otherwise the text color. */
val SigilColors.glassAccent: Color
    @Composable get() {
        val look = LocalLook.current
        return remember(look) {
            val limit = glassLimit(look)
            val tint = if (look.dark) lerp(look.accent, Color.White, 0.2f) else lerp(look.accent, Color.Black, 0.2f)
            val a = tint.luminance()
            if (ratio(a, limit) >= 3f && (a > limit) == look.dark) tint else look.bone.copy(alpha = 1f)
        }
    }

private fun ratio(a: Float, b: Float) = (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)

/** The brightest (dark looks) or darkest (light looks) glass may get for text to keep a contrast of 4.5, and some to spare. */
internal fun glassLimit(look: Look): Float {
    val text = look.bone.copy(alpha = 1f).luminance() + 0.05f
    return if (look.dark) text / 5.2f - 0.05f else (text * 5.2f - 0.05f).coerceAtMost(1f)
}

/** The least tint that keeps [glassLimit] on anything, for glass without the shader. */
internal fun glassTint(look: Look): Float {
    val worst = if (look.dark) Color.White else Color.Black
    return (50..100).map { it / 100f }.first { a ->
        val l = look.pane.copy(alpha = a).compositeOver(worst).luminance()
        a == 1f || if (look.dark) l <= glassLimit(look) else l >= glassLimit(look)
    }
}

/**
 * A panel of glass: a clear rim that bends what's behind it, red and blue a little differently, around a frosted middle
 * for text. Brightness is evened out where text would get hard to read. [thick] glass is for menus and sheets.
 * Without a backdrop, or in solid looks, it's a plain card.
 */
@Composable
fun Modifier.glass(shape: RoundedCornerShape, thick: Boolean = false): Modifier {
    val look = LocalLook.current
    val backdrop = LocalGlass.current
    if (backdrop == null || !look.glass || Build.VERSION.SDK_INT < 31) {
        val solid = remember(look) { if (look.glass) look.pane.copy(alpha = maxOf(look.panel, glassTint(look))) else look.card }
        return clip(shape).background(solid).border(1.dp, look.line, shape)
    }
    val middle = rememberGraphicsLayer()
    val rim = rememberGraphicsLayer()
    val rich = Smooth.rich && Build.VERSION.SDK_INT >= 33 && Shaders.ready
    val tint = remember(look, rich, thick) { look.pane.copy(alpha = if (!rich) glassTint(look) else if (thick) 0.66f else 0.46f) }
    val limit = remember(look) { glassLimit(look) }
    var place by remember { mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy()) }
    // Effects are only made again when the panel changes, not every time what's behind it moves.
    val made = remember(look, rich, thick) { arrayOf<Any?>(null) }
    return this
        .shadow(if (look.dark) 12.dp else 8.dp, shape, clip = false)
        .clip(shape)
        .onGloballyPositioned { place = it }
        .drawWithContent {
            val behind = backdrop.place
            val here = place
            if (behind == null || here == null || !behind.isAttached || !here.isAttached || size.isEmpty()) return@drawWithContent drawContent()
            val at = behind.localPositionOf(here, Offset.Zero)
            if (made[0] != size) {
                val radius = shape.topStart.toPx(size, this).coerceAtMost(size.minDimension / 2)
                val frost = (if (thick) look.frost * 2.4f + 6f else look.frost).dp.toPx()
                if (rich && Build.VERSION.SDK_INT >= 33) {
                    val bezel = 18.dp.toPx().coerceAtMost(size.minDimension / 2)
                    middle.renderEffect = Shaders.middle(size, radius, density, frost, tint, limit, look.dark)
                    rim.renderEffect = Shaders.rim(size, radius, bezel, look.refraction * 42.dp.toPx(), look.fringe, tint.copy(alpha = 0.3f))
                } else middle.renderEffect = blurred(maxOf(frost, 9.dp.toPx()) * 1.6f)
                made[0] = size
            }
            val behindIt: DrawScope.() -> Unit = {
                drawRect(look.base)
                translate(-at.x, -at.y) { drawLayer(backdrop.layer) }
            }
            if (rich) {
                rim.record(size.toIntSize(), behindIt)
                drawLayer(rim)
            }
            middle.record(size.toIntSize(), behindIt)
            drawLayer(middle)
            if (!rich) drawRect(tint)
            drawContent()
            val glint = look.edge * if (look.dark) 1f else 1.3f
            drawOutline(
                shape.createOutline(size, layoutDirection, this),
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = glint.coerceAtMost(1f)), 0.34f to Color.White.copy(alpha = 0.2f * glint),
                    0.66f to Color.White.copy(alpha = 0.12f * glint), 1f to Color.White.copy(alpha = 0.7f * glint),
                    start = Offset.Zero, end = Offset(size.width, size.height),
                ),
                style = Stroke(2.dp.toPx()), // half of it is outside the shape
            )
            if (!look.dark) drawOutline(shape.createOutline(size, layoutDirection, this), Color.Black.copy(alpha = 0.1f), style = Stroke(1.dp.toPx()))
        }
}

@RequiresApi(31)
private fun blurred(radius: Float) = RenderEffect.createColorFilterEffect(
    ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.6f) }),
    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP),
).asComposeRenderEffect()

/** Compiled once for the whole app: an effect keeps the values it was made with. */
private object Shaders {
    private var middle: Any? = null
    private var rim: Any? = null

    /** False if the phone won't take them, which leaves plain blur. */
    val ready: Boolean by lazy {
        Build.VERSION.SDK_INT >= 33 && runCatching { middle = RuntimeShader(MIDDLE); rim = RuntimeShader(RIM) }
            .onFailure { Log.w("Sigil", "Glass shader failed", it) }.isSuccess
    }

    @RequiresApi(33)
    fun middle(size: Size, radius: Float, density: Float, frost: Float, tint: Color, limit: Float, dark: Boolean): androidx.compose.ui.graphics.RenderEffect {
        val s = middle as RuntimeShader
        s.setFloatUniform("size", size.width, size.height)
        s.setFloatUniform("radius", radius)
        s.setFloatUniform("rim", 2f * density, 13f * density)
        s.setFloatUniform("tint", tint.red, tint.green, tint.blue, tint.alpha)
        s.setFloatUniform("limit", limit)
        s.setFloatUniform("dark", if (dark) 1f else 0f)
        val effect = RenderEffect.createRuntimeShaderEffect(s, "content")
        return (if (frost < 1f) effect else RenderEffect.createChainEffect(effect, RenderEffect.createBlurEffect(frost, frost, Shader.TileMode.CLAMP))).asComposeRenderEffect()
    }

    @RequiresApi(33)
    fun rim(size: Size, radius: Float, bezel: Float, strength: Float, fringe: Float, tint: Color): androidx.compose.ui.graphics.RenderEffect {
        val s = rim as RuntimeShader
        s.setFloatUniform("size", size.width, size.height)
        s.setFloatUniform("radius", radius)
        s.setFloatUniform("bezel", bezel)
        s.setFloatUniform("strength", strength)
        s.setFloatUniform("fringe", fringe)
        s.setFloatUniform("tint", tint.red, tint.green, tint.blue, tint.alpha)
        return RenderEffect.createRuntimeShaderEffect(s, "content").asComposeRenderEffect()
    }
}

/** How far inside the rounded rectangle [p] is (below 0), and in n which way the nearest edge is. */
private const val EDGE_OF = """
uniform shader content;
uniform float2 size;
uniform float radius;

float edge(float2 p, out float2 n) {
    float2 c = p - size * 0.5;
    float2 q = abs(c) - (size * 0.5 - radius);
    n = (q.x > 0.0 && q.y > 0.0) ? normalize(q) : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    n *= float2(c.x < 0.0 ? -1.0 : 1.0, c.y < 0.0 ? -1.0 : 1.0);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}
"""

/** The frosted middle, fading out towards the rim. */
private const val MIDDLE = EDGE_OF + """
uniform float2 rim;
uniform float limit, dark;
uniform float4 tint;

float light(float3 c) { return dot(pow(c, float3(2.2)), float3(0.2126, 0.7152, 0.0722)); }

half4 main(float2 p) {
    float2 n;
    float a = smoothstep(rim.x, rim.y, -edge(p, n));
    if (a <= 0.0) return half4(0.0);
    float3 g = content.eval(p).rgb;
    g = clamp(mix(float3(dot(g, float3(0.2126, 0.7152, 0.0722))), g, 1.7), 0.0, 1.0);
    g = mix(g, tint.rgb, tint.a);
    // Keeps text readable on any cover, without graying what is calm enough already.
    float l = light(g);
    if (dark > 0.5) {
        if (l > limit) g *= pow(limit / l, 1.0 / 2.2);
    } else if (l < limit) {
        float b = pow(l, 1.0 / 2.2);
        g = mix(g, float3(1.0), (pow(limit, 1.0 / 2.2) - b) / (1.0 - b));
    }
    return half4(half3(g) * a, a);
}
"""

/** The clear rim, which works like a lens. The middle covers the rest, so nothing is worked out there. */
private const val RIM = EDGE_OF + """
uniform float bezel, strength, fringe;
uniform float4 tint;

half4 main(float2 p) {
    float2 n;
    float t = clamp(1.0 + edge(p, n) / bezel, 0.0, 1.0);
    if (t <= 0.0) return half4(tint.rgb, 1.0);
    float2 off = -n * t * t * strength;
    float3 g = float3(
        content.eval(clamp(p + off * (1.0 + fringe * 0.6), float2(0.0), size)).r,
        content.eval(clamp(p + off, float2(0.0), size)).g,
        content.eval(clamp(p + off * (1.0 - fringe * 0.6), float2(0.0), size)).b);
    return half4(half3(mix(g, tint.rgb, tint.a)), 1.0);
}
"""
