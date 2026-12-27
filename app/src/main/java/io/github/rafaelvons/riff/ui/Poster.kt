package io.github.rafaelvons.riff.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.LyricLine
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.PlayerConnection
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.map

/**
 * The lyrics as a poster: the line that's being sung in big words, below the cover, on the cover's strongest color.
 * How far the song is runs along the cover's lower edge, which also moves it.
 */
@Composable
fun LyricsPoster(
    track: Track, player: PlayerConnection, lyrics: LyricsState, translation: List<String>?, tone: Color,
    onBack: () -> Unit, onFullscreen: () -> Unit, chips: @Composable () -> Unit,
) {
    val app = LocalLook.current
    // Words and bars take the cover's own light, on its own dark (the other way round in light looks).
    val ink = remember(tone, app.dark) { tone.at(if (app.dark) 0.8f else 0.02f) }
    val sheet = remember(tone, app.dark) { tone.at(if (app.dark) 0.022f else 0.7f) }
    val look = remember(app, ink) { app.copy(base = sheet, bone = ink, fog = ink.copy(alpha = 0.8f), card = ink.copy(alpha = 0.12f), raise = ink.copy(alpha = 0.14f), tray = ink.copy(alpha = 0.14f), line = ink.copy(alpha = 0.2f), accent = ink, onAccent = sheet) }
    val paper = remember(tone, app.dark) {
        fun shade(dark: Float, light: Float) = tone.at(if (app.dark) dark else light)
        Brush.verticalGradient(0.3f to shade(0.045f, 0.62f), 0.65f to shade(0.022f, 0.7f), 1f to shade(0.008f, 0.8f))
    }
    val glass = rememberGlassBackdrop(look.glass)

    SigilTheme(look, MaterialTheme.colorScheme) {
        CompositionLocalProvider(LocalGlass provides glass) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val picture = (maxHeight * 0.38f).coerceIn(maxHeight * 0.3f, maxOf(maxHeight * 0.3f, maxHeight - 380.dp)) // the words need the rest
                Box(Modifier.fillMaxSize().behindGlass(glass).background(paper)) {
                    BigCover(track.artwork, Modifier.fillMaxWidth().height(picture).clip(posterEdge))
                }
                CurvedScrubber(player, Modifier.fillMaxWidth().height(picture))
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    PosterButton(Glyphs.Down, "Back to the cover", onBack)
                    Box(Modifier.weight(1f), Alignment.Center) {
                        Column(
                            Modifier.then(if (look.glass) Modifier.glass(pill()) else Modifier.background(sheet.copy(alpha = 0.9f), rounded(10.dp))).heightIn(min = 44.dp).padding(horizontal = 18.dp, vertical = 3.dp),
                            Arrangement.Center, Alignment.CenterHorizontally,
                        ) {
                            Text(track.title, color = look.bone, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, color = look.bone, fontSize = 12.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    PosterButton(Glyphs.FullScreen, "Full screen", onFullscreen)
                }
                Column(Modifier.fillMaxSize().padding(top = picture).navigationBarsPadding().padding(start = PageSide, end = PageSide, bottom = 12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), Arrangement.SpaceBetween) {
                        val times = LocalTextStyle.current.copy(fontSize = 13.sp, fontFeatureSettings = "tnum")
                        val at by remember(player) { derivedStateOf { player.position.toLong().toDouble() } } // changes once a second
                        Text(formatClock(at), color = look.bone, style = times)
                        Text(if (player.duration > 0) "-" + formatClock((player.duration - at).coerceAtLeast(0.0)) else "--:--", color = look.bone, style = times)
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().testTag("lyrics")) {
                        val lines = lyrics.lines
                        when {
                            lines != null -> CurrentLine(lines, player, translation, onFullscreen)
                            lyrics.missing -> Column(Modifier.padding(top = 8.dp)) {
                                Title("No lyrics found", 34)
                                Text("LRCLIB doesn't have this song. Tap Edit to add your own.", Modifier.padding(top = 6.dp), color = look.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal)
                            }
                            else -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = look.bone)
                        }
                    }
                    Row(Modifier.padding(vertical = 4.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        chips()
                        LyricChip("All lines", null, onClick = onFullscreen)
                    }
                    Row(Modifier.fillMaxWidth().glass(if (look.glass) pill() else rounded(14.dp)).padding(horizontal = 6.dp, vertical = 5.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        HeartButton(track, color = Color.Transparent, size = 48.dp, tint = look.bone)
                        SkipButton(Glyphs.Previous, "Previous", -1, 48.dp, 26.dp) { player.previous() }
                        val loading = player.isLoading && !player.isPlaying
                        RoundButton(
                            if (player.isPlaying) Glyphs.Pause else Glyphs.Play, if (loading) "Loading" else if (player.isPlaying) "Pause" else "Play",
                            size = 56.dp, iconSize = 28.dp, color = look.bone, tint = sheet, busy = loading, swaps = true, shape = pill(),
                        ) { player.toggle() }
                        SkipButton(Glyphs.Next, "Next", 1, 48.dp, 26.dp) { player.next() }
                        RoundButton(
                            Glyphs.Shuffle, "Shuffle", Modifier.semantics { stateDescription = if (player.shuffle) "On" else "Off" },
                            size = 48.dp, iconSize = 22.dp, color = if (player.shuffle) look.bone.copy(alpha = 0.22f) else Color.Transparent,
                        ) { player.toggleShuffle() }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterButton(icon: ImageVector, label: String, onClick: () -> Unit) =
    if (LocalLook.current.glass) BarButton(icon, label, onClick = onClick) else RoundButton(icon, label, color = SigilColors.base.copy(alpha = 0.9f), onClick = onClick)

/** How far the song is, along the cover's lower edge. A press on the line or close to it, and a finger that follows it, moves the song. */
@Composable
private fun CurvedScrubber(player: PlayerConnection, modifier: Modifier) {
    val look = LocalLook.current
    var dragging by remember { mutableStateOf<Float?>(null) }
    val thick = animateFloatAsState(if (dragging != null) 1f else 0f, springy(0.3f, 0.78f), label = "line")
    BoxWithConstraints(
        modifier
            .semantics {
                contentDescription = "Position in the song"
                stateDescription = formatClock(player.position)
                progressBarRangeInfo = ProgressBarRangeInfo(player.progress, 0f..1f)
                setProgress { to -> (player.duration > 0).also { if (it) player.seekTo(to.coerceIn(0f, 1f) * player.duration) } }
            }
            .pointerInput(player) {
                val spots = edgeSpots(size.toSize())
                fun nearest(at: Offset) = spots.indices.minBy { (spots[it] - at).getDistanceSquared() }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val first = nearest(down.position)
                    if (player.duration <= 0 || (spots[first] - down.position).getDistance() > 30.dp.toPx()) return@awaitEachGesture
                    down.consume()
                    dragging = first / (spots.size - 1f)
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            val to = nearest(change.position) / (spots.size - 1f)
                            change.consume()
                            if (!change.pressed) { player.seekTo(to.toDouble() * player.duration); break }
                            dragging = to
                        }
                    } finally { dragging = null }
                }
            }
            .drawWithCache {
                val edge = Path().apply { followEdge(size) }
                val measure = PathMeasure().apply { setPath(edge, false) }
                val played = Path()
                onDrawBehind {
                    drawPath(edge, look.bone.copy(alpha = 0.28f), style = Stroke(3.dp.toPx()))
                    val end = measure.length * (dragging ?: player.progress)
                    played.rewind()
                    measure.getSegment(0f, end, played)
                    drawPath(played, look.bone, style = Stroke(4.dp.toPx() + 3.dp.toPx() * thick.value, cap = StrokeCap.Round))
                    drawCircle(look.bone, 7.dp.toPx() + 4.dp.toPx() * thick.value, measure.getPosition(end))
                }
            },
    ) {
        // The time a finger is at, above it.
        val at = dragging ?: return@BoxWithConstraints
        val (spots, half) = with(LocalDensity.current) { edgeSpots(Size(maxWidth.toPx(), maxHeight.toPx())) to 36.dp }
        val spot = with(LocalDensity.current) { spots[(at * (spots.size - 1)).roundToInt()].let { DpOffset(it.x.toDp(), it.y.toDp()) } }
        Text(
            formatClock(at * player.duration),
            Modifier.offset((spot.x - half).coerceIn(12.dp, maxWidth - half * 2 - 12.dp), spot.y - 66.dp).width(half * 2)
                .clip(pill()).background(look.base.copy(alpha = 0.75f)).padding(vertical = 7.dp),
            color = look.bone, fontSize = 16.sp, textAlign = TextAlign.Center, maxLines = 1,
        )
    }
}

/** Points along the edge, the same distance from each other. */
private fun edgeSpots(size: Size): List<Offset> {
    val measure = PathMeasure().apply { setPath(Path().apply { followEdge(size) }, false) }
    return List(241) { measure.getPosition(measure.length * it / 240f) }
}

/** The curved lower edge of the cover, from left to right. */
private fun Path.followEdge(size: Size) {
    val (w, h) = size
    moveTo(0f, h * 0.8f)
    cubicTo(w * 0.14f, h * 0.9f, w * 0.26f, h * 0.99f, w * 0.4f, h * 0.99f)
    cubicTo(w * 0.62f, h * 0.99f, w * 0.74f, h * 0.76f, w, h * 0.77f)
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
                    Modifier.sungWords({ layout }, measurer, bone, bone.copy(alpha = 0.62f), lift = fill, come = { come.value }) {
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
                    next, follows.padding(top = 8.dp), color = bone.copy(alpha = 0.75f), fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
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
