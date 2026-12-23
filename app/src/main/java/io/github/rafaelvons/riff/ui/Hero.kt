package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The top of a page: a cover from edge to edge that fades away into the page, whatever that has behind it.
 * [content] goes on the faded part, and [top] over the cover, below the status bar.
 */
@Composable
fun Hero(cover: String?, top: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val base = SigilColors.base
    val window = with(LocalDensity.current) { (LocalConfiguration.current.screenHeightDp * LocalContext.current.resources.displayMetrics.density).toDp() }
    Box(
        Modifier.fillMaxWidth().heightIn(min = minOf(window * 0.55f, 480.dp)).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        Alignment.BottomStart,
    ) {
        BigCover(cover, Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to base.copy(alpha = 0.45f), 0.26f to base.copy(alpha = 0f))))
        Column(
            Modifier.fillMaxWidth().drawBehind {
                drawRect(shade(96.dp, Color.Black, Color.Black.copy(alpha = 0.3f), Color.Transparent), blendMode = BlendMode.DstIn)
            }.padding(start = PageSide, end = PageSide, top = 96.dp),
            content = content,
        )
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding().padding(horizontal = PageSide - 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, content = top,
        )
    }
}

/** Covers what's behind this with [base], more and more. Text that starts below the first [soft] can be read on any cover. */
fun Modifier.veil(base: Color, soft: Dp): Modifier = drawBehind {
    drawRect(shade(soft, base.copy(alpha = 0f), base.copy(alpha = 0.7f), base.copy(alpha = 0.9f)))
}

/** From [top] to [bottom], reaching [enough] where the first [soft] ends. */
private fun DrawScope.shade(soft: Dp, top: Color, enough: Color, bottom: Color) =
    Brush.verticalGradient(0f to top, (soft.toPx() / size.height).coerceIn(0f, 1f) to enough, 1f to bottom)
