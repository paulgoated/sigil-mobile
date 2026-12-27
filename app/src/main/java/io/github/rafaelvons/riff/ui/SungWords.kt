package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified

/** How long the words of a new line take to come in, all together. */
internal const val ENTRY_MS = 860

/** A word of a laid out line, or the part of it that's on one row. */
private class SungWord(val text: TextLayoutResult, val at: Offset, val from: Int, val length: Int, val rtl: Boolean)

private fun split(line: TextLayoutResult, measurer: TextMeasurer): List<SungWord> = buildList {
    val input = line.layoutInput
    val text = input.text.text
    for (m in words(text)) {
        val end = m.range.first + m.value.trimEnd().length
        var from = m.range.first
        while (from < end) {
            val row = line.getLineForOffset(from)
            val to = minOf(end, line.getLineEnd(row, visibleEnd = true)).coerceAtLeast(from + 1)
            val own = input.text.spanStyles.lastOrNull { from >= it.start && from < it.end }?.item?.fontSize
            val style = input.style.copy(
                fontSize = if (own != null && own.isSpecified) own else input.style.fontSize, lineHeight = TextUnit.Unspecified, textAlign = TextAlign.Start,
            )
            val word = measurer.measure(text.substring(from, to), style, softWrap = false, maxLines = 1)
            val rtl = line.getBidiRunDirection(from) == ResolvedTextDirection.Rtl
            val left = line.getBoundingBox(if (rtl) to - 1 else from).left
            add(SungWord(word, Offset(left, line.getLineBaseline(row) - word.firstBaseline), from, to - from, rtl))
            from = to
        }
    }
}

private fun smooth(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/**
 * Draws a line of lyrics word by word in place of the text itself. [progress] says how much of it has been sung, from 0 to 1: the
 * color runs through the letters with a soft edge and, with [lift], a word rises a little as it's sung. With [come], from 0 to 1,
 * the words come in one after another. Everything that moves is read while drawing, so nothing is composed or measured for it.
 */
internal fun Modifier.sungWords(
    layout: () -> TextLayoutResult?, measurer: TextMeasurer, on: Color, off: Color, lift: Boolean, come: () -> Float = { 1f }, progress: () -> Float,
): Modifier = drawWithCache {
    val line = layout()?.takeIf { !it.hasVisualOverflow }
    val words = line?.let { split(it, measurer) }.orEmpty()
    val letters = line?.layoutInput?.text?.length ?: 0
    val step = if (words.isEmpty()) 0f else minOf(0.055f, 0.3f / words.size)
    onDrawWithContent {
        if (words.isEmpty()) { drawContent(); return@onDrawWithContent }
        val sung = progress() * (letters + EDGE)
        val time = come() * ENTRY_MS / 1000f
        words.forEachIndexed { i, w ->
            val here = GLIDE.transform(((time - 0.1f - i * step) / 0.45f).coerceIn(0f, 1f))
            if (here == 0f) return@forEachIndexed
            val low = if (lift) 1f - smooth((sung - w.from) / (w.length + EDGE)) else 0f
            val at = w.at + Offset(0f, w.text.size.height * ((1f - here) * 0.28f + low * 0.04f))
            // Where the edge starts and ends in this word: sung before it, not sung after it.
            val end = (sung - w.from) / w.length
            val start = end - EDGE / w.length
            when {
                start >= 1f -> drawText(w.text, on, at, alpha = here)
                end <= 0f -> drawText(w.text, off, at, alpha = here)
                else -> {
                    val width = w.text.size.width.toFloat()
                    fun x(f: Float) = if (w.rtl) width * (1 - f) else width * f
                    drawText(w.text, Brush.linearGradient(listOf(on, off), Offset(x(start), 0f), Offset(x(end), 0f)), at, alpha = here)
                }
            }
        }
    }
}

/** How many letters wide the edge between sung and not sung is. */
private const val EDGE = 5f
