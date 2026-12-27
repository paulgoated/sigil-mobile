@file:SuppressLint("RestrictedApi")

package io.github.rafaelvons.riff.ui

import android.annotation.SuppressLint
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.utilities.DynamicColor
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
import kotlinx.coroutines.flow.map

/** Everything the screens need to draw the current look. */
data class Look(
    val dark: Boolean,
    /** Glass bars and menus over plain content. Otherwise everything is solid, with thin lines around it. */
    val glass: Boolean,
    val base: Color,
    /** Cards, and bars that aren't glass. */
    val card: Color,
    /** What stands out on a card, such as the chosen one of a few. */
    val raise: Color,
    /** What a choice slides in, and buttons on glass looks. */
    val tray: Color,
    /** What glass is tinted with. */
    val pane: Color,
    val line: Color,
    val bone: Color,
    val fog: Color,
    val accent: Color,
    val onAccent: Color,
    /** A quiet version of the accent, to put it on. */
    val soft: Color,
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
    /** See [Appearance]. */
    val refraction: Float,
    val frost: Float,
    val fringe: Float,
    val edge: Float,
)

val LocalLook = staticCompositionLocalOf { buildLook(Appearance(), true, Color(0xFFB9A4FF), null).first }

/** The current look's colors. Reading them inside a composable follows theme changes. */
object SigilColors {
    val base: Color @Composable @ReadOnlyComposable get() = LocalLook.current.base
    val card: Color @Composable @ReadOnlyComposable get() = LocalLook.current.card
    val raise: Color @Composable @ReadOnlyComposable get() = LocalLook.current.raise
    val tray: Color @Composable @ReadOnlyComposable get() = LocalLook.current.tray
    /** Behind the icon or word of a button. */
    val button: Color @Composable @ReadOnlyComposable get() = LocalLook.current.run { if (glass) tray else raise }
    val line: Color @Composable @ReadOnlyComposable get() = LocalLook.current.line
    val bone: Color @Composable @ReadOnlyComposable get() = LocalLook.current.bone
    val fog: Color @Composable @ReadOnlyComposable get() = LocalLook.current.fog
    val warn: Color @Composable @ReadOnlyComposable get() = LocalLook.current.warn
    val good: Color @Composable @ReadOnlyComposable get() = LocalLook.current.good
    val danger: Color @Composable @ReadOnlyComposable get() = LocalLook.current.danger
    val accent: Color @Composable @ReadOnlyComposable get() = LocalLook.current.accent
    val onAccent: Color @Composable @ReadOnlyComposable get() = LocalLook.current.onAccent
}

/** Puts a look to use, with Sigil's text styles. */
@Composable
fun SigilTheme(look: Look, scheme: ColorScheme, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLook provides look, LocalAccent provides look.accent) {
        MaterialTheme(colorScheme = scheme, typography = SigilType) {
            CompositionLocalProvider(LocalIndication provides remember(look.bone) { Highlight(look.bone.copy(alpha = 0.09f)) }, content = content)
        }
    }

/** A corner radius scaled by the Corners setting. */
@Composable
@ReadOnlyComposable
fun rounded(dp: Dp) = RoundedCornerShape(dp * LocalLook.current.corners)

/** A pill shape that turns into a rounded rectangle when corners are set sharp. */
@Composable
@ReadOnlyComposable
fun pill() = RoundedCornerShape(percent = (50 * LocalLook.current.corners.coerceAtMost(1f)).toInt())

/** Buttons: pills on glass, rounded rectangles in solid looks. */
@Composable
@ReadOnlyComposable
fun buttonShape() = if (LocalLook.current.glass) pill() else rounded(10.dp)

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
fun buildLook(a: Appearance, dark: Boolean, cover: Color, system: Color?, glass: Boolean = true): Pair<Look, ColorScheme> {
    val wish = accentFor(a, cover, system, dark)
    val black = dark && a.amoled
    val own = a.palette == "classic"
    val ds = dynamicScheme(if (own) "neutral" else a.palette, wish, dark)
    val m = MaterialDynamicColors()
    fun c(dc: DynamicColor) = Color(dc.getArgb(ds))
    fun pick(glassDark: Long, solidDark: Long, glassLight: Long, solidLight: Long) =
        Color(if (dark) { if (glass) glassDark else solidDark } else if (glass) glassLight else solidLight)

    val base = when {
        black -> Color.Black
        own -> pick(0xFF000000, 0xFF0D0F10, 0xFFFFFFFF, 0xFFF6F7F7)
        else -> c(m.surface())
    }
    val card = if (own) pick(0xFF1C1C1E, 0xFF15181A, 0xFFF2F2F5, 0xFFFFFFFF) else c(if (dark || glass) m.surfaceContainer() else m.surfaceContainerLowest())
    val raise = if (own) pick(0xFF48484B, 0xFF1F2326, 0xFFFFFFFF, 0xFFECEFEF) else c(if (dark || !glass) m.surfaceContainerHighest() else m.surfaceContainerLowest())
    val tray = if (own) pick(0xFF2C2C2F, 0xFF15181A, 0xFFE3E3E8, 0xFFFFFFFF) else c(m.surfaceContainerHigh())
    val text = if (own) pick(0xFFFFFFFF, 0xFFF1F3F4, 0xFF111113, 0xFF14181A) else c(m.onSurface())
    val quiet = if (own) pick(0xFFA6A6AD, 0xFFA0A8AD, 0xFF5D5D64, 0xFF59646A) else c(m.onSurfaceVariant())
    val line = if (own) pick(0xFF303034, 0xFF2A2F32, 0xFFDADADF, 0xFFDBE0E1) else c(m.outlineVariant()).copy(alpha = 0.55f)
    // The accent is on words too, so it has to be readable on the page and its cards.
    val accent = (if (own) wish else c(m.primary())).readableOn(listOf(base, card), dark)
    val onAccent = onColor(accent)
    val soft = accent.copy(alpha = if (dark) 0.22f else 0.16f).compositeOver(base)
    // With a picture behind everything, cards let some of it through.
    val picture = a.bgImage != null || a.coverBackground
    val look = Look(
        dark = dark, glass = glass, base = base, card = if (picture) card.copy(alpha = a.panelOpacity) else card, raise = raise, tray = tray,
        pane = if (own) { if (dark) Color(0xFF26262B) else Color.White } else c(m.surfaceContainerHigh()),
        line = line, bone = readable(text, listOf(base, card), a.textOpacity), fog = readable(quiet, listOf(base, card), a.textOpacity),
        accent = accent, onAccent = onAccent, soft = soft,
        warn = if (dark) Color(0xFFFFB066) else Color(0xFF8A4300), good = if (dark) Color(0xFF7BD88F) else Color(0xFF1E6B34),
        danger = if (dark) Color(0xFFFF9C8A) else Color(0xFFA33A22),
        serif = a.displayFont == "serif", corners = a.corners, panel = a.panelOpacity,
        glow = if (a.performance || black) 0f else a.glow, highlight = a.highlight, performance = a.performance,
        refraction = a.refraction, frost = a.frost, fringe = a.fringe, edge = a.edge,
    )
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = accent, onPrimary = onAccent, primaryContainer = soft, onPrimaryContainer = text,
        secondary = accent, onSecondary = onAccent, secondaryContainer = raise, onSecondaryContainer = text, tertiary = accent, onTertiary = onAccent,
        background = base, onBackground = text, surface = base, onSurface = text, surfaceVariant = tray, onSurfaceVariant = quiet, surfaceTint = accent,
        surfaceContainerLowest = base, surfaceContainerLow = card, surfaceContainer = card, surfaceContainerHigh = card, surfaceContainerHighest = tray,
        outline = quiet, outlineVariant = line, inverseSurface = text, inverseOnSurface = base,
    )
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
private fun readable(text: Color, backgrounds: List<Color>, opacity: Float): Color {
    var a = opacity
    while (a < 1f && backgrounds.any { contrast(text.copy(alpha = a), it) < 4.5 }) a += 0.02f
    return text.copy(alpha = a.coerceAtMost(1f))
}

/** This color, or a lighter one (darker in light looks) that can be read on all of [backgrounds]. */
private fun Color.readableOn(backgrounds: List<Color>, dark: Boolean): Color {
    val worst = if (dark) backgrounds.maxOf { it.luminance() } else backgrounds.minOf { it.luminance() }
    val enough = if (dark) (worst + 0.05f) * 4.7f - 0.05f else (worst + 0.05f) / 4.7f - 0.05f
    return if (if (dark) luminance() < enough else luminance() > enough) at(enough) else this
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

/** This look with the accent in the color of a cover. */
internal fun Look.tinted(tone: Color): Look {
    val tint = tone.readableOn(listOf(base, card.copy(alpha = 1f)), dark)
    return copy(accent = tint, onAccent = onColor(tint), soft = tint.copy(alpha = if (dark) 0.22f else 0.16f).compositeOver(base))
}

/** This look on the blurred cover, with text and accent that can be read wherever they are on it. */
internal fun Look.onCover(): Look {
    val worst = Color.Gray.at(softLimit(dark))
    val text = bone.copy(alpha = 1f)
    val tint = (0..20).map { lerp(accent, text, it / 20f) }.firstOrNull { contrast(it, worst) >= 4.5 } ?: text
    return copy(
        bone = text, fog = readable(text, listOf(worst), 0.78f),
        card = text.copy(alpha = 0.1f), raise = text.copy(alpha = 0.13f), tray = text.copy(alpha = 0.13f), line = text.copy(alpha = 0.16f),
        accent = tint, onAccent = onColor(tint),
    )
}
