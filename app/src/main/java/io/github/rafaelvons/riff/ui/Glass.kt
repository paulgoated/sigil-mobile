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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toIntSize

/** What's behind the glass. Compose can't read the pixels below a panel, so they're recorded here and drawn again in it. */
class GlassBackdrop(internal val layer: GraphicsLayer) {
    internal var origin by mutableStateOf(Offset.Zero)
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

/** Records this for the panels in front of it. Those have to be next to it, not inside. */
fun Modifier.behindGlass(glass: GlassBackdrop?): Modifier = if (glass == null) this else this
    .onGloballyPositioned { glass.origin = it.positionInRoot() }
    .drawWithContent {
        glass.layer.record { this@drawWithContent.drawContent() }
        drawLayer(glass.layer)
    }

/** Text and icons on glass. Always opaque: the color behind them is only as calm as the glass makes it. */
val SigilColors.onGlass: Color @Composable get() = LocalLook.current.bone.copy(alpha = 1f)

/** The accent if it can be told apart on glass, otherwise the text color. */
val SigilColors.glassAccent: Color
    @Composable get() {
        val look = LocalLook.current
        val limit = glassLimit(look)
        val a = look.accent.luminance()
        return if (ratio(a, limit) >= 3f && (a > limit) == look.dark) look.accent else onGlass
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
        val l = look.base.copy(alpha = a).compositeOver(worst).luminance()
        a == 1f || if (look.dark) l <= glassLimit(look) else l >= glassLimit(look)
    }
}

/**
 * A panel of glass: what's behind it is blurred, richer in color and bent at the rim, red and blue
 * a little differently. Brightness is evened out where text would get hard to read.
 * Without glass it's a solid panel.
 */
@Composable
fun Modifier.glass(shape: RoundedCornerShape): Modifier {
    val look = LocalLook.current
    val backdrop = LocalGlass.current
    if (backdrop == null || Build.VERSION.SDK_INT < 31) {
        return clip(shape).background(MaterialTheme.colorScheme.surfaceContainer).border(0.5.dp, look.line, shape)
    }
    val pane = rememberGraphicsLayer()
    val shader = remember { if (Build.VERSION.SDK_INT >= 33) glassShader() else null }
    val tint = remember(look) { look.base.copy(alpha = if (shader != null) 0.3f else glassTint(look)) }
    val limit = remember(look) { glassLimit(look) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    // The effect is only made again when the panel changes, not every time what's behind it moves.
    var made by remember(look) { mutableStateOf<Size?>(null) }
    return this
        .shadow(10.dp, shape, clip = false)
        .clip(shape)
        .onGloballyPositioned { origin = it.positionInRoot() }
        .drawWithContent {
            if (made != size) {
                val radius = shape.topStart.toPx(size, this).coerceAtMost(size.minDimension / 2)
                pane.renderEffect = if (shader != null && Build.VERSION.SDK_INT >= 33) {
                    bent(shader, size, radius, 22.dp.toPx(), 20.dp.toPx(), 6.dp.toPx(), tint, limit, look.dark)
                } else blurred(14.dp.toPx())
                made = size
            }
            pane.record(size.toIntSize()) {
                drawRect(look.base)
                translate(backdrop.origin.x - origin.x, backdrop.origin.y - origin.y) { drawLayer(backdrop.layer) }
            }
            drawLayer(pane)
            if (shader == null) drawRect(tint)
            drawContent()
            val glint = if (look.dark) 0.55f else 0.95f
            drawOutline(
                shape.createOutline(size, layoutDirection, this),
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = glint), 0.32f to Color.White.copy(alpha = 0.08f),
                    0.62f to Color.White.copy(alpha = 0.05f), 1f to Color.White.copy(alpha = 0.6f),
                    start = Offset.Zero, end = Offset(size.width, size.height),
                ),
                style = Stroke(2.dp.toPx()), // half of it is outside the shape
            )
        }
}

/** Null if the phone won't take it, which leaves plain blur. */
@RequiresApi(33)
private fun glassShader() = runCatching { RuntimeShader(GLASS) }.onFailure { Log.w("Sigil", "Glass shader failed", it) }.getOrNull()

@RequiresApi(31)
private fun blurred(radius: Float) = RenderEffect.createColorFilterEffect(
    ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.5f) }),
    RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP),
).asComposeRenderEffect()

@RequiresApi(33)
private fun bent(
    shader: RuntimeShader, size: Size, radius: Float, bezel: Float, strength: Float, blur: Float, tint: Color, limit: Float, dark: Boolean,
): androidx.compose.ui.graphics.RenderEffect {
    shader.setFloatUniform("size", size.width, size.height)
    shader.setFloatUniform("radius", radius)
    shader.setFloatUniform("bezel", bezel)
    shader.setFloatUniform("strength", strength)
    shader.setFloatUniform("tint", tint.red, tint.green, tint.blue, tint.alpha)
    shader.setFloatUniform("limit", limit)
    shader.setFloatUniform("dark", if (dark) 1f else 0f)
    return RenderEffect.createChainEffect(
        RenderEffect.createRuntimeShaderEffect(shader, "content"),
        RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP),
    ).asComposeRenderEffect()
}

private const val GLASS = """
uniform shader content;
uniform float2 size;
uniform float radius, bezel, strength, limit, dark;
uniform float4 tint;

float light(float3 c) { return dot(pow(c, float3(2.2)), float3(0.2126, 0.7152, 0.0722)); }

half4 main(float2 p) {
    // How far inside the rounded rectangle, and which way the nearest edge is.
    float2 c = p - size * 0.5;
    float2 q = abs(c) - (size * 0.5 - radius);
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    float2 n = (q.x > 0.0 && q.y > 0.0) ? normalize(q) : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    n *= float2(c.x < 0.0 ? -1.0 : 1.0, c.y < 0.0 ? -1.0 : 1.0);
    float t = clamp(1.0 + d / bezel, 0.0, 1.0);
    float2 off = -n * t * t * strength;
    half4 red = content.eval(p + off * 1.18);
    half4 green = content.eval(p + off);
    half4 blue = content.eval(p + off * 0.82);
    float3 g = float3(red.r, green.g, blue.b);

    g = clamp(mix(float3(dot(g, float3(0.2126, 0.7152, 0.0722))), g, 1.7), 0.0, 1.0);
    g = mix(g, tint.rgb, tint.a);
    // A soft light from the top left.
    g = mix(g, float3(1.0), 0.14 * clamp(1.0 - length(p / size * float2(1.0, 1.4)), 0.0, 1.0));

    // Keeps text readable on any cover, without graying what is calm enough already.
    float l = light(g);
    if (dark > 0.5) {
        if (l > limit) g *= pow(limit / l, 1.0 / 2.2);
    } else if (l < limit) {
        float a = pow(l, 1.0 / 2.2);
        g = mix(g, float3(1.0), (pow(limit, 1.0 / 2.2) - a) / (1.0 - a));
    }
    return half4(half3(g), 1.0);
}
"""

data class GlassTab(val label: String, val icon: ImageVector? = null)

/** A floating bar with a few places to go to. */
@Composable
fun GlassTabs(tabs: List<GlassTab>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(
        modifier.fillMaxWidth().glass(pill()).padding(5.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { i, tab ->
            val on = i == selected
            val color = if (on) SigilColors.onAccent else SigilColors.onGlass
            Column(
                Modifier
                    .weight(1f)
                    .clip(pill())
                    .background(if (on) LocalAccent.current else Color.Transparent)
                    .selectable(on, role = Role.Tab) { onSelect(i) }
                    .heightIn(min = 48.dp)
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (tab.icon != null) Icon(tab.icon, null, tint = color, modifier = Modifier.size(24.dp))
                Text(
                    tab.label, color = color, fontSize = if (tab.icon != null) 12.sp else 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
