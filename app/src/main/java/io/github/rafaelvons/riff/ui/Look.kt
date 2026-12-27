@file:SuppressLint("RestrictedApi")

package io.github.rafaelvons.riff.ui

import android.annotation.SuppressLint
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.google.android.material.color.utilities.SchemeExpressive
import com.google.android.material.color.utilities.SchemeFidelity
import com.google.android.material.color.utilities.SchemeMonochrome
import com.google.android.material.color.utilities.SchemeNeutral
import com.google.android.material.color.utilities.SchemeTonalSpot
import com.google.android.material.color.utilities.SchemeVibrant
import io.github.rafaelvons.riff.data.Appearance

/** Everything the screens need to draw the current look. */
data class Look(
    val dark: Boolean,
    val base: Color,
    /** Cards. */
    val raise: Color,
    /** What glass is tinted with, and the color of bars that aren't glass. */
    val pane: Color,
    val line: Color,
    val bone: Color,
    val fog: Color,
    val accent: Color,
    val onAccent: Color,
    val warn: Color,
    /** Something was done or works. */
    val good: Color,
    /** Buttons that delete. */
    val danger: Color,
    val serif: Boolean,
    val corners: Float,
    val panel: Float,
    val glow: Float,
    val highlight: Boolean,
    val performance: Boolean,
)

val LocalLook = staticCompositionLocalOf { buildLook(Appearance(), true, Color(0xFFB9A4FF), null).first }

/** The current look's colors. Reading them inside a composable follows theme changes. */
object SigilColors {
    val base: Color @Composable @ReadOnlyComposable get() = LocalLook.current.base
    val raise: Color @Composable @ReadOnlyComposable get() = LocalLook.current.raise
    val line: Color @Composable @ReadOnlyComposable get() = LocalLook.current.line
    val bone: Color @Composable @ReadOnlyComposable get() = LocalLook.current.bone
    val fog: Color @Composable @ReadOnlyComposable get() = LocalLook.current.fog
    val warn: Color @Composable @ReadOnlyComposable get() = LocalLook.current.warn
    val good: Color @Composable @ReadOnlyComposable get() = LocalLook.current.good
    val danger: Color @Composable @ReadOnlyComposable get() = LocalLook.current.danger
    val onAccent: Color @Composable @ReadOnlyComposable get() = LocalLook.current.onAccent
}

/** Puts a look to use, with Sigil's text styles. */
@Composable
fun SigilTheme(look: Look, scheme: ColorScheme, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLook provides look, LocalAccent provides look.accent) {
        MaterialTheme(colorScheme = scheme, typography = SigilType, content = content)
    }

/** A corner radius scaled by the Corners setting. */
@Composable
@ReadOnlyComposable
fun rounded(dp: Dp) = RoundedCornerShape(dp * LocalLook.current.corners)

/** A pill shape that turns into a rounded rectangle when corners are set sharp. */
@Composable
@ReadOnlyComposable
fun pill() = RoundedCornerShape(percent = (50 * LocalLook.current.corners.coerceAtMost(1f)).toInt())

/** The accent for a look: from the cover, the wallpaper, or picked, shaped by intensity and brightness. */
fun accentFor(a: Appearance, cover: Color, system: Color?, dark: Boolean): Color {
    val hsl = FloatArray(3)
    when (a.accentSource) {
        "custom" -> { hsl[0] = a.hue; hsl[1] = 0.7f; hsl[2] = 0.6f }
        "system" -> ColorUtils.colorToHSL((system ?: cover).toArgb(), hsl)
        else -> ColorUtils.colorToHSL(cover.toArgb(), hsl)
    }
    hsl[1] = if (a.accentSource == "custom") a.intensity else (hsl[1] * a.intensity / 0.5f).coerceIn(0f, 1f)
    hsl[2] = if (dark) 0.45f + 0.4f * a.brightness else 0.22f + 0.36f * a.brightness
    return Color(ColorUtils.HSLToColor(hsl))
}

/** Builds the look and the Material color scheme for [a]. */
fun buildLook(a: Appearance, dark: Boolean, cover: Color, system: Color?): Pair<Look, ColorScheme> {
    val accent = accentFor(a, cover, system, dark)
    val black = dark && a.amoled
    val look: Look
    val scheme: ColorScheme
    if (a.palette == "classic") {
        val base = if (black) Color.Black else if (dark) Color(0xFF111015) else Color(0xFFF5F2ED)
        val bone = if (black) Color(0xFFF6F4F8) else if (dark) Color(0xFFEEE9E3) else Color(0xFF18161C)
        val fog = if (black) Color(0xFFA09DA6) else if (dark) Color(0xFFA19CA8) else Color(0xFF6E6874)
        look = Look(
            dark = dark, base = base,
            raise = if (black) Color(0x1AE6DCFF) else if (dark) Color(0x12FFFFFF) else Color(0x0D000000),
            pane = if (black) Color(0xFF26242A) else base,
            line = if (dark) Color(0x16FFFFFF) else Color(0x17000000),
            bone = readable(bone, base, a.textOpacity), fog = readable(fog, base, a.textOpacity),
            accent = accent, onAccent = onColor(accent), warn = if (dark) Color(0xFFFFB066) else Color(0xFF9A4B00),
            good = if (dark) Color(0xFF7BD88F) else Color(0xFF1E6B34), danger = if (dark) Color(0xFFFF8A80) else Color(0xFFB3261E),
            serif = a.displayFont == "serif", corners = a.corners, panel = a.panelOpacity,
            glow = if (a.performance) 0f else a.glow, highlight = a.highlight, performance = a.performance,
        )
        val c1 = if (dark) Color(0xFF19181E) else Color(0xFFEAE6E0)
        val c2 = if (dark) Color(0xFF211F26) else Color(0xFFE4DFD8)
        val c3 = if (dark) Color(0xFF2A2830) else Color(0xFFDDD8D0)
        scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = bone, onPrimary = base, background = base, surface = base, onSurface = bone, onBackground = bone,
            surfaceVariant = c2, onSurfaceVariant = fog, surfaceContainerLowest = base, surfaceContainerLow = c1,
            surfaceContainer = c1, surfaceContainerHigh = c2, surfaceContainerHighest = c3,
            secondaryContainer = c3, onSecondaryContainer = bone, outline = fog, outlineVariant = look.line,
        )
    } else {
        val ds = dynamicScheme(a.palette, accent, dark)
        val m = MaterialDynamicColors()
        fun c(dc: com.google.android.material.color.utilities.DynamicColor) = Color(dc.getArgb(ds))
        val base = if (black) Color.Black else c(m.surface())
        val primary = c(m.primary())
        look = Look(
            dark = dark, base = base,
            raise = c(m.surfaceContainerHigh()).copy(alpha = 0.75f),
            pane = if (black) c(m.surfaceContainerHigh()) else base,
            line = c(m.outlineVariant()).copy(alpha = 0.55f),
            bone = readable(c(m.onSurface()), base, a.textOpacity), fog = readable(c(m.onSurfaceVariant()), base, a.textOpacity),
            accent = primary, onAccent = c(m.onPrimary()), warn = if (dark) Color(0xFFFFB066) else Color(0xFF9A4B00),
            good = if (dark) Color(0xFF7BD88F) else Color(0xFF1E6B34), danger = if (dark) Color(0xFFFF8A80) else Color(0xFFB3261E),
            serif = a.displayFont == "serif", corners = a.corners, panel = a.panelOpacity,
            glow = if (a.performance) 0f else a.glow, highlight = a.highlight, performance = a.performance,
        )
        scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = primary, onPrimary = c(m.onPrimary()),
            primaryContainer = c(m.primaryContainer()), onPrimaryContainer = c(m.onPrimaryContainer()),
            secondary = c(m.secondary()), onSecondary = c(m.onSecondary()),
            secondaryContainer = c(m.secondaryContainer()), onSecondaryContainer = c(m.onSecondaryContainer()),
            tertiary = c(m.tertiary()), onTertiary = c(m.onTertiary()),
            background = base, onBackground = c(m.onSurface()),
            surface = base, onSurface = c(m.onSurface()),
            surfaceVariant = c(m.surfaceVariant()), onSurfaceVariant = c(m.onSurfaceVariant()),
            surfaceContainerLowest = if (black) Color.Black else c(m.surfaceContainerLowest()),
            surfaceContainerLow = c(m.surfaceContainerLow()), surfaceContainer = c(m.surfaceContainer()),
            surfaceContainerHigh = c(m.surfaceContainerHigh()), surfaceContainerHighest = c(m.surfaceContainerHighest()),
            outline = c(m.outline()), outlineVariant = c(m.outlineVariant()),
            inverseSurface = c(m.inverseSurface()), inverseOnSurface = c(m.inverseOnSurface()),
        )
    }
    return look to scheme
}

private fun dynamicScheme(palette: String, seed: Color, dark: Boolean): DynamicScheme {
    val hct = Hct.fromInt(seed.toArgb())
    return when (palette) {
        "expressive" -> SchemeExpressive(hct, dark, 0.0)
        "vibrant" -> SchemeVibrant(hct, dark, 0.0)
        "neutral" -> SchemeNeutral(hct, dark, 0.0)
        "fidelity" -> SchemeFidelity(hct, dark, 0.0)
        "monochrome" -> SchemeMonochrome(hct, dark, 0.0)
        else -> SchemeTonalSpot(hct, dark, 0.0)
    }
}

/** Sigil's near-black or white, whichever is easier to read on [c]. Mid tones need full black. */
private fun onColor(c: Color): Color {
    val best = listOf(Color(0xFF111015), Color.White).maxBy { contrast(it, c) }
    return if (contrast(best, c) >= 4.5) best else Color.Black
}

/** From 1 (the same) to 21. Text needs 4.5, large text and icons 3. */
internal fun contrast(text: Color, background: Color) = ColorUtils.calculateContrast(text.toArgb(), background.toArgb())

/** Text at the chosen opacity, or a little more where it would get too hard to read. */
private fun readable(text: Color, background: Color, opacity: Float): Color {
    var a = opacity
    while (a < 1f && contrast(text.copy(alpha = a), background) < 4.5) a += 0.02f
    return text.copy(alpha = a.coerceAtMost(1f))
}

/** This color, darker or lighter until it's as bright as [target] (0 to 1). */
internal fun Color.at(target: Float): Color {
    val darker = luminance() > target
    val end = if (darker) 0f else 1f
    fun mixed(t: Float) = Color(red + (end - red) * t, green + (end - green) * t, blue + (end - blue) * t)
    var short = 0f
    var enough = 1f
    repeat(10) {
        val t = (short + enough) / 2
        if (if (darker) mixed(t).luminance() <= target else mixed(t).luminance() >= target) enough = t else short = t
    }
    return mixed(enough)
}

/** The blurred cover behind Now Playing never gets brighter than this, or darker in light looks: see [soften]. */
internal fun softLimit(dark: Boolean) = if (dark) 0.075f else 0.42f

/** This look on the blurred cover, with text and accent that can be read wherever they are on it. */
internal fun Look.onCover(): Look {
    val worst = Color.Gray.at(softLimit(dark))
    val text = bone.copy(alpha = 1f)
    val tint = (0..20).map { lerp(accent, text, it / 20f) }.firstOrNull { contrast(it, worst) >= 4.5 } ?: text
    return copy(
        bone = text, fog = readable(text, worst, 0.78f), raise = text.copy(alpha = 0.13f), line = text.copy(alpha = 0.16f),
        accent = tint, onAccent = onColor(tint),
    )
}
