package io.github.rafaelvons.riff.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import io.github.rafaelvons.riff.R
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.Wave
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** Accent: from the current look (artwork, wallpaper or picked). */
val LocalAccent = compositionLocalOf { Color.White }

/** Colors from the current cover: a vivid swatch for the accent, and how bright the cover is. */
data class CoverColors(val accent: Color, val luminance: Float)

@Composable
fun rememberCoverColors(url: String?): CoverColors {
    val context = LocalContext.current
    var target by remember { mutableStateOf(Color(0xFFB9A4FF)) }
    var light by remember { mutableStateOf(0.2f) }
    LaunchedEffect(url) {
        if (url.isNullOrEmpty()) { light = 0.2f; return@LaunchedEffect }
        val bitmap = smallCover(context, url, 128) ?: return@LaunchedEffect
        strongest(bitmap)?.let { target = it }
        // average brightness, for the "Auto (album)" theme mode
        val small = Bitmap.createScaledBitmap(bitmap, 16, 16, true)
        var sum = 0f
        for (x in 0 until 16) for (y in 0 until 16) {
            val p = small.getPixel(x, y)
            sum += (0.2126f * android.graphics.Color.red(p) + 0.7152f * android.graphics.Color.green(p) + 0.0722f * android.graphics.Color.blue(p)) / 255f
        }
        light = sum / 256f
    }
    val animated by animateColorAsState(target, tween(600), label = "accent")
    return CoverColors(animated, light)
}

private suspend fun smallCover(context: Context, url: String, size: Int): Bitmap? {
    val request = ImageRequest.Builder(context).data(url).size(size).allowHardware(false).build()
    return (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
}

private fun strongest(cover: Bitmap): Color? {
    val palette = Palette.from(cover).generate()
    val swatch = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.darkVibrantSwatch ?: palette.dominantSwatch
    return swatch?.let { Color(it.rgb) }
}

/** The strongest color of a cover, for what's drawn around it. */
@Composable
fun rememberTone(url: String?): Color {
    val context = LocalContext.current
    val none = LocalLook.current.accent
    val tone by produceState(url?.let { tones[it] }, url) { value = url?.let { u -> tones[u] ?: smallCover(context, u, 96)?.let { withContext(Dispatchers.Default) { strongest(it) } }?.also { tones[u] = it } } }
    return tone ?: none
}

private val tones = object : LinkedHashMap<String, Color>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Color>?) = size > 64
}

@Composable
fun AmbientGlow(accent: Color, strength: Float = 0.24f) {
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = strength), Color.Transparent),
                        center = Offset(0f, 0f),
                        radius = size.maxDimension * 0.75f,
                    )
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(accent.copy(alpha = strength * 0.7f), Color.Transparent),
                        center = Offset(size.width, size.height),
                        radius = size.maxDimension * 0.8f,
                    )
                )
            }
    )
}

// ───────────────────────── covers ─────────────────────────

/** YouTube puts black bars above and below its pictures to make them 4:3. This fills with what's between them. */
private val PastTheBars = object : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor {
        val scale = maxOf(dstSize.width / srcSize.width, dstSize.height / (srcSize.height * 0.75f))
        return ScaleFactor(scale, scale)
    }
}

private fun cropFor(url: String?) = if (url != null && "/hqdefault" in url) PastTheBars else ContentScale.Crop

/** A cover that fills whatever space it gets. */
@Composable
fun CoverImage(url: String?, modifier: Modifier = Modifier) =
    AsyncImage(url, contentDescription = null, contentScale = cropFor(url), modifier = modifier)

/** Where there may be a sharper version of a cover, for when it's shown large. */
internal fun sharper(url: String): String = when {
    "googleusercontent.com/" in url -> url.replace(Regex("=w\\d+-h\\d+"), "=w1200-h1200")
    "i.ytimg.com/" in url -> url.replace("/hqdefault", "/maxresdefault")
    else -> url
}

/** A cover across the whole screen: the one from the lists first, then a sharper one if there is any. Without one it's the logo. */
@Composable
fun BigCover(url: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Box(modifier) {
        LogoLight(Modifier.matchParentSize())
        CoverImage(url, Modifier.matchParentSize())
        val sharp = url?.let(::sharper)
        if (sharp != null && sharp != url) AsyncImage(
            remember(sharp) { ImageRequest.Builder(context).data(sharp).crossfade(true).build() },
            contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
        )
    }
}

/** The logo in the accent's light. */
@Composable
private fun LogoLight(modifier: Modifier) {
    val look = LocalLook.current
    val logo = painterResource(R.drawable.sigil)
    Canvas(modifier.background(look.base)) {
        drawRect(Brush.radialGradient(listOf(look.accent.copy(alpha = 0.5f), look.accent.copy(alpha = 0f)), Offset(size.width / 2, 0f), size.maxDimension))
        val side = size.minDimension * 0.55f
        translate((size.width - side) / 2, size.height * 0.42f - side / 2) {
            with(logo) { draw(Size(side, side), alpha = 0.34f, colorFilter = ColorFilter.tint(look.bone)) }
        }
    }
}

/** Lets this fade away along [brush], from black where it stays to transparent. */
fun Modifier.fadeAlong(brush: Brush): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent { drawContent(); drawRect(brush, blendMode = BlendMode.DstIn) }

/** Lets a list fade away at its top and bottom, instead of being cut off there. */
fun Modifier.fadeEdges(edge: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val share = (edge.toPx() / size.height).coerceAtMost(0.5f)
        drawRect(
            Brush.verticalGradient(0f to Color.Transparent, share to Color.Black, 1f - share to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }

@Composable
fun Artwork(url: String?, modifier: Modifier = Modifier, size: Dp? = null, radius: Dp = 10.dp) {
    Box((if (size != null) modifier.size(size) else modifier.aspectRatio(1f)).clip(rounded(radius)).background(SigilColors.tray), Alignment.Center) {
        if (url == null) Icon(Glyphs.Wave, null, Modifier.fillMaxSize(0.4f), tint = SigilColors.fog)
        CoverImage(url, Modifier.matchParentSize())
    }
}

// ───────────────────────── the cover as a background ─────────────────────────

/** A cover as nothing but its colors: a small blurred [picture] to stretch over the screen, and the [strongest] of them. */
class SoftCover(val picture: ImageBitmap?, val strongest: Color)

@Composable
fun rememberSoftCover(url: String?): SoftCover {
    val context = LocalContext.current
    val look = LocalLook.current
    val blur = SigilApp.instance.settings.appearance.npBlur
    val none = SoftCover(null, look.accent)
    val soft by produceState(none, url, blur, look.dark) {
        val cover = url?.let { smallCover(context, it, SOFT_SIZE) }
        value = if (cover == null) none else withContext(Dispatchers.Default) {
            val square = Bitmap.createScaledBitmap(cover, SOFT_SIZE, SOFT_SIZE, true)
            val pixels = IntArray(SOFT_SIZE * SOFT_SIZE)
            square.getPixels(pixels, 0, SOFT_SIZE, 0, 0, SOFT_SIZE, SOFT_SIZE)
            val soft = soften(pixels, SOFT_SIZE, 2 + (blur * 0.14f).toInt(), look.dark)
            SoftCover(Bitmap.createBitmap(soft, SOFT_SIZE, SOFT_SIZE, Bitmap.Config.ARGB_8888).asImageBitmap(), strongest(cover) ?: look.accent)
        }
    }
    return soft
}

private const val SOFT_SIZE = 96

/**
 * Blurs a square picture and makes its colors richer, then holds back what is brighter than [softLimit]
 * (or darker, in light looks). So text can be read on any cover, without a veil that would turn it gray.
 */
internal fun soften(pixels: IntArray, size: Int, radius: Int, dark: Boolean): IntArray {
    val planes = Array(3) { c -> FloatArray(pixels.size) { i -> (pixels[i] shr (16 - 8 * c) and 0xFF) / 255f } }
    val spare = FloatArray(pixels.size)
    // Averages each row into a column of the other, so doing it twice blurs both ways. Three times over looks like real blur.
    fun average(from: FloatArray, to: FloatArray) {
        for (y in 0 until size) {
            var sum = 0f
            for (k in -radius..radius) sum += from[y * size + k.coerceIn(0, size - 1)]
            for (x in 0 until size) {
                to[x * size + y] = sum / (2 * radius + 1)
                sum += from[y * size + minOf(x + radius + 1, size - 1)] - from[y * size + maxOf(x - radius, 0)]
            }
        }
    }
    for (plane in planes) repeat(3) { average(plane, spare); average(spare, plane) }
    val limit = softLimit(dark)
    return IntArray(pixels.size) { i ->
        val (r, g, b) = planes.map { it[i] }
        val gray = 0.2126f * r + 0.7152f * g + 0.0722f * b
        fun rich(v: Float) = (gray + (v - gray) * 1.35f).coerceIn(0f, 1f)
        val c = Color(rich(r), rich(g), rich(b))
        (if (c.luminance() > limit == dark) c.at(limit) else c).toArgb()
    }
}

/** [soft] over the whole screen, with its strongest color rising from below. */
@Composable
fun SoftBackdrop(soft: SoftCover, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    Crossfade(soft, modifier.background(look.base), tween(500), label = "backdrop") { cover ->
        val limit = softLimit(look.dark)
        val glow = cover.strongest.let { if (it.luminance() > limit == look.dark) it.at(limit) else it }
        Canvas(Modifier.fillMaxSize()) {
            cover.picture?.let { drawImage(it, dstSize = size.toIntSize(), filterQuality = FilterQuality.Medium) }
            drawRect(Brush.radialGradient(listOf(glow, glow.copy(alpha = 0f)), Offset(size.width / 2, size.height * 1.04f), size.maxDimension * if (cover.picture == null) 1.1f else 0.55f))
        }
    }
}
