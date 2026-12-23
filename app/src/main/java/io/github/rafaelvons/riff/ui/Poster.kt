package io.github.rafaelvons.riff.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.LyricLine
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.playback.PlayerConnection

/**
 * The lyrics as a poster: the line that's being sung in big words, below the cover, on the cover's strongest color.
 * How far the song is runs along the cover's lower edge.
 */
@Composable
fun LyricsPoster(
    track: Track, player: PlayerConnection, lyrics: LyricsState, translation: List<String>?, tone: Color,
    onBack: () -> Unit, onFullscreen: () -> Unit, chips: @Composable () -> Unit,
) {
    val look = LocalLook.current
    val library = SigilApp.instance.library
    val favorites by library.favorites.collectAsState()
    val fav = favorites.any { it.key == track.key }
    val paper = remember(tone, look.dark) {
        fun shade(dark: Float, light: Float) = tone.at(if (look.dark) dark else light)
        Brush.verticalGradient(0.3f to shade(0.045f, 0.62f), 0.65f to shade(0.022f, 0.7f), 1f to shade(0.008f, 0.8f))
    }
    val overCover = look.base.copy(alpha = 0.6f)
    val soft = look.bone.copy(alpha = 0.15f)

    BoxWithConstraints(Modifier.fillMaxSize().background(paper)) {
        val picture = (maxHeight - 400.dp).coerceIn(maxHeight * 0.34f, maxHeight * 0.53f)
        BigCover(track.artwork, Modifier.fillMaxWidth().height(picture).clip(posterEdge))
        Box(Modifier.fillMaxWidth().height(picture).drawWithCache {
            val edge = Path().apply { followEdge(size) }
            val measure = PathMeasure().apply { setPath(edge, false) }
            onDrawBehind {
                drawPath(edge, look.bone.copy(alpha = 0.28f), style = Stroke(3.dp.toPx()))
                val played = Path().also { measure.getSegment(0f, measure.length * player.progress, it) }
                drawPath(played, look.bone, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            }
        })
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp), Arrangement.SpaceBetween) {
            RoundButton(Glyphs.Down, "Back to the cover", iconSize = 23.dp, color = overCover, onClick = onBack)
            RoundButton(Glyphs.FullScreen, "Full screen", iconSize = 20.dp, color = overCover, onClick = onFullscreen)
        }
        Row(Modifier.fillMaxSize().padding(top = picture).navigationBarsPadding().padding(start = 24.dp, end = 18.dp, bottom = 20.dp), Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.weight(1f).fillMaxWidth().testTag("lyrics")) {
                    val lines = lyrics.lines
                    when {
                        lines != null -> CurrentLine(lines, player, translation, onFullscreen)
                        lyrics.missing -> Column(Modifier.padding(top = 8.dp)) {
                            Title("No lyrics found", 34)
                            Text("LRCLIB doesn't have this song. Tap Edit to add your own.", Modifier.padding(top = 6.dp), color = look.fog, fontSize = 15.sp)
                        }
                        else -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = look.bone)
                    }
                }
                Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { chips() }
                Text(track.artist, Modifier.padding(top = 10.dp), color = look.fog, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.title, color = look.bone, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.align(Alignment.Bottom), Arrangement.spacedBy(10.dp)) {
                RoundButton(if (fav) Glyphs.HeartOn else Glyphs.Heart, if (fav) "Remove from favorites" else "Add to favorites", size = 50.dp, iconSize = 22.dp, color = soft) {
                    library.toggleFavorite(track)
                }
                RoundButton(Glyphs.Previous, "Previous", size = 50.dp, iconSize = 28.dp, color = soft) { player.previous() }
                val loading = player.isLoading && !player.isPlaying
                RoundButton(
                    if (player.isPlaying) Glyphs.Pause else Glyphs.Play, if (loading) "Loading" else if (player.isPlaying) "Pause" else "Play",
                    size = 50.dp, iconSize = 26.dp, color = soft, busy = loading,
                ) { player.toggle() }
                RoundButton(Glyphs.Next, "Next", size = 50.dp, iconSize = 28.dp, color = soft) { player.next() }
            }
        }
    }
}

/** The curved lower edge of the cover, from left to right. */
private fun Path.followEdge(size: Size) {
    val (w, h) = size
    moveTo(0f, h * 0.947f)
    cubicTo(w * 0.487f, h * 0.991f, w * 0.867f, h * 0.884f, w, h * 0.68f)
}

private val posterEdge = GenericShape { size, _ ->
    followEdge(size)
    lineTo(size.width, 0f)
    lineTo(0f, 0f)
    close()
}

/** The line that's being sung, as big as fits, with its translation and the line after it. */
@Composable
private fun CurrentLine(lines: List<LyricLine>, player: PlayerConnection, translation: List<String>?, onClick: () -> Unit) {
    val fill = SigilApp.instance.settings.karaokeWords
    val position = rememberSmoothPosition(player)
    val active by remember(lines) { derivedStateOf { activeLine(lines, position.value) } }
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val bone = SigilColors.bone
    // Not clipped: the old line leaves over the edge.
    BoxWithConstraints(Modifier.fillMaxSize().clickable(onClickLabel = "Show all lyrics", onClick = onClick)) {
        val density = LocalDensity.current
        val width = maxWidth
        // Room for two lines of translation and two of the next line. The next line goes first when there's little.
        val below = with(density) { 21.sp.toDp() * 2 + 8.dp }
        val withNext = maxHeight - below * (if (translation != null) 2 else 1) >= 120.dp
        val height = maxHeight - below * ((if (translation != null) 1 else 0) + (if (withNext) 1 else 0))
        AnimatedContent(
            active,
            // The old line leaves upwards; the words of the new one come in by themselves.
            transitionSpec = { fadeIn(tween(1)) togetherWith fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 9 } using SizeTransform(clip = false) },
            label = "line",
        ) { i ->
            val text = lines.getOrNull(i)?.text?.ifBlank { null } ?: "♪"
            val words = with(density) { rememberWords(text, width.roundToPx(), height.roundToPx(), minOf(width * 0.2f, 92.dp).toSp()) }
            var layout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
            val come = remember { Animatable(0f) }
            LaunchedEffect(Unit) { come.animateTo(1f, tween(ENTRY_MS, easing = LinearEasing)) }
            val follows = Modifier.graphicsLayer {
                val f = GLIDE.transform(((come.value - 0.15f) / 0.6f).coerceIn(0f, 1f))
                alpha = f
                translationY = (1f - f) * 12.dp.toPx()
            }
            Column(Modifier.fillMaxSize()) {
                Text(
                    remember(text, words, bone) { karaoke(text, 1f, bone, bone, words.sizes) },
                    Modifier.sungWords({ layout }, measurer, bone, bone.copy(alpha = 0.5f), lift = fill, come = { come.value }) {
                        if (fill && i >= 0) sung(lines, i, position.value) else 1f
                    },
                    color = bone, style = words.style, overflow = TextOverflow.Ellipsis, onTextLayout = { layout = it },
                )
                val other = translation?.getOrNull(i)
                if (!other.isNullOrBlank() && other != text) Text(
                    other, follows.padding(top = 8.dp), color = bone.copy(alpha = 0.9f), fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                val next = lines.getOrNull(i + 1)?.text
                if (withNext && !next.isNullOrBlank()) Text(
                    next, follows.padding(top = 8.dp), color = bone.copy(alpha = 0.7f), fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private class Words(val sizes: List<TextUnit>, val style: TextStyle)

/** How big each word of [text] can be to fill the space without breaking one: short words small, the others in turns. */
@Composable
private fun rememberWords(text: String, width: Int, height: Int, biggest: TextUnit): Words {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val title = titleStyle(40)
    return remember(text, width, height, biggest, title) {
        val words = words(text)
        val turns = listOf(1f, 0.64f, 1f, 0.86f)
        val long = words.any { it.value.trim().length > 3 }
        var turn = 0
        val shares = words.map { if (long && it.value.trim().length <= 3) 0.56f else turns[turn++ % turns.size] }
        val largest = shares.maxOrNull() ?: 1f
        fun at(scale: Float): Words {
            val size = biggest * scale
            return Words(shares.map { size * (it / largest) }, title.copy(fontSize = size, lineHeight = size * 1.05f))
        }
        (0..10).map { at(1f - it * 0.06f) }.firstOrNull { w ->
            val drawn = measurer.measure(karaoke(text, 1f, Color.White, Color.White, w.sizes), w.style, constraints = Constraints(maxWidth = width))
            drawn.size.height <= height && words.all { m ->
                val end = m.range.first + m.value.trimEnd().length - 1
                drawn.getLineForOffset(m.range.first) == drawn.getLineForOffset(end) || m.value.any(::breaksAnywhere)
            }
        } ?: at(0.4f)
    }
}

/** Chinese, Japanese and Thai don't put spaces between words, so their lines may break inside of what looks like one. */
private fun breaksAnywhere(c: Char) = c in '\u0E00'..'\u0E7F' || c in '\u2E80'..'\u9FFF' || c in '\uAC00'..'\uD7AF'
