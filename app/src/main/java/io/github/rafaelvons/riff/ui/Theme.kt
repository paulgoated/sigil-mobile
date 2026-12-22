package io.github.rafaelvons.riff.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.rafaelvons.riff.R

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
        val request = ImageRequest.Builder(context).data(url).size(128).allowHardware(false).build()
        val result = SingletonImageLoader.get(context).execute(request)
        if (result is SuccessResult) {
            val bitmap = result.image.toBitmap()
            val palette = Palette.from(bitmap).generate()
            val swatch = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.dominantSwatch
            if (swatch != null) target = Color(swatch.rgb)
            // average brightness, for the "Auto (album)" theme mode
            val small = android.graphics.Bitmap.createScaledBitmap(bitmap, 16, 16, true)
            var sum = 0f
            for (x in 0 until 16) for (y in 0 until 16) {
                val p = small.getPixel(x, y)
                sum += (0.2126f * android.graphics.Color.red(p) + 0.7152f * android.graphics.Color.green(p) + 0.0722f * android.graphics.Color.blue(p)) / 255f
            }
            light = sum / 256f
        }
    }
    val animated by animateColorAsState(target, tween(600), label = "accent")
    return CoverColors(animated, light)
}

@Composable
fun AmbientGlow(accent: Color, strength: Float = 0.24f, drawBase: Boolean = true) {
    val base = SigilColors.base
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                if (drawBase) drawRect(base)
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

@Composable
fun Artwork(url: String?, modifier: Modifier = Modifier, size: Dp? = null, radius: Dp = 10.dp) {
    val shape = rounded(radius)
    val base = if (size != null) modifier.size(size) else modifier.aspectRatio(1f)
    SubcomposeAsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = base.clip(shape).background(SigilColors.raise),
        error = { Placeholder() },
        loading = { Placeholder() },
    )
}

@Composable
private fun Placeholder() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = SigilColors.fog)
    }
}

