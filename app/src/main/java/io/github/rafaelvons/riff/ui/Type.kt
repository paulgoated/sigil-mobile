package io.github.rafaelvons.riff.ui

import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.R

/** One file holds every weight of Inter. [cut] is the text size its shapes are made for, 14 to 32. */
@OptIn(ExperimentalTextApi::class)
private fun weight(weight: FontWeight, cut: Float) = Font(
    R.font.inter, weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight), FontVariation.Setting("opsz", cut)),
)

private val inter = FontFamily(weight(FontWeight.Medium, 14f), weight(FontWeight.SemiBold, 14f), weight(FontWeight.Bold, 32f))
private val instrumentSerif = FontFamily(Font(R.font.instrument_serif))

/** Inter, semibold and close together, at the sizes Material uses. */
val SigilType: Typography = Typography().run {
    fun TextStyle.sigil() = copy(fontFamily = inter, fontWeight = FontWeight.SemiBold, lineHeight = 1.3.em, letterSpacing = (-0.035).em)
    fun TextStyle.title() = copy(fontFamily = inter, fontWeight = FontWeight.Bold, lineHeight = 1.14.em, letterSpacing = (-0.05).em)
    Typography(
        displayLarge = displayLarge.title(), displayMedium = displayMedium.title(), displaySmall = displaySmall.title(),
        headlineLarge = headlineLarge.title(), headlineMedium = headlineMedium.title(), headlineSmall = headlineSmall.title(),
        titleLarge = titleLarge.title(), titleMedium = titleMedium.sigil(), titleSmall = titleSmall.sigil(),
        bodyLarge = bodyLarge.sigil(), bodyMedium = bodyMedium.sigil(), bodySmall = bodySmall.sigil(),
        labelLarge = labelLarge.sigil(), labelMedium = labelMedium.sigil(), labelSmall = labelSmall.sigil(),
    )
}

/** Big words: pages, songs, lyrics. Instrument Serif is an option for them; it's lighter and looks smaller, so it gets more room. */
@Composable
@ReadOnlyComposable
fun titleStyle(size: Int, serif: Boolean = LocalLook.current.serif): TextStyle =
    if (serif) SigilType.titleLarge.copy(fontFamily = instrumentSerif, fontWeight = FontWeight.Normal, fontSize = (size * 1.16f).sp, letterSpacing = 0.em)
    else SigilType.titleLarge.copy(fontSize = size.sp)

/** The name of a page or of a part of one. */
@Composable
fun Title(text: String, size: Int, modifier: Modifier = Modifier, color: Color = SigilColors.bone, lines: Int = Int.MAX_VALUE) =
    Text(text, modifier.semantics { heading() }, color = color, style = titleStyle(size), maxLines = lines, overflow = TextOverflow.Ellipsis)
