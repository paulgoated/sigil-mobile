package io.github.rafaelvons.riff.ui

import androidx.compose.ui.semantics.stateDescription
import kotlin.math.PI
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.LyricLine
import io.github.rafaelvons.riff.data.LyricsService
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.Translator
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.data.toLrc
import io.github.rafaelvons.riff.playback.PlayerConnection
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Lyrics for a track: your own (edited/synced) first, then LRCLIB. */
class LyricsState {
    var lines by mutableStateOf<List<LyricLine>?>(null)
    var missing by mutableStateOf(false)
    var custom by mutableStateOf(false)
}

@Composable
fun rememberLyrics(track: Track): LyricsState {
    val state = remember(track.key) { LyricsState() }
    LaunchedEffect(track.key, Ui.lyricsVersion) {
        val app = SigilApp.instance
        val mine = app.customLyrics.get(track)
        if (mine != null) {
            state.lines = LyricsService.parseAny(mine)
            state.custom = true
            state.missing = false
            return@LaunchedEffect
        }
        state.custom = false
        val found = runCatching { LyricsService.fetch(app.http, track) }.getOrNull()
        if (found.isNullOrEmpty()) { state.missing = true; state.lines = null } else { state.missing = false; state.lines = found }
    }
    return state
}

/**
 * Player position that moves every frame between the player's 250 ms updates, for smooth karaoke.
 * Read it while drawing or in a derived state: anything else that reads it is composed anew on every frame.
 */
@Composable
fun rememberSmoothPosition(player: PlayerConnection): State<Double> {
    val state = remember { mutableDoubleStateOf(player.position) }
    var value by state
    LaunchedEffect(player, player.isPlaying) {
        if (!player.isPlaying) snapshotFlow { player.position }.collect { value = it }
        var base = player.position
        var baseAt = System.nanoTime()
        while (true) {
            withFrameMillis { }
            val now = System.nanoTime()
            if (player.position != base) { base = player.position; baseAt = now }
            value = base + (now - baseAt) / 1e9
        }
    }
    return state
}

/** Translations for the lines, or null while off / loading / unavailable. */
@Composable
fun rememberTranslation(lines: List<LyricLine>?, enabled: Boolean): List<String>? {
    val app = SigilApp.instance
    var result by remember(lines, enabled, app.settings.translateTo) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(lines, enabled, app.settings.translateTo) {
        if (!enabled || lines.isNullOrEmpty()) return@LaunchedEffect
        val got = Translator.translate(app.http, lines.map { it.text }, app.settings.translateTo)
        if (got == null) Ui.say("Couldn't translate these lyrics right now.")
        result = got
    }
    return result
}

/** The line that's being sung, or -1 before the first one. */
internal fun activeLine(lines: List<LyricLine>, position: Double) = lines.indexOfLast { (it.time ?: Double.MAX_VALUE) <= position + 0.15 }

/** How much of line [i] has been sung, from 0 to 1. Lyrics only say when a line starts, so this goes by its length. */
internal fun sung(lines: List<LyricLine>, i: Int, position: Double): Float {
    val start = lines[i].time ?: return 1f
    val next = lines.getOrNull(i + 1)?.time ?: (start + 6.0)
    val takes = min(next - start, max(1.2, lines[i].text.length * 0.075 + 0.6))
    return ((position - start) / takes).toFloat().coerceIn(0f, 1f)
}

/**
 * The scrolling lyrics. Synced lines highlight in time; with word fill on, the current
 * line fills word by word (timed by letters, since LRC only has line times). No glow.
 */
@Composable
fun LyricsList(
    lines: List<LyricLine>,
    player: PlayerConnection,
    translation: List<String>?,
    modifier: Modifier = Modifier,
    big: Boolean = false,
    center: Boolean = false,
) {
    val app = SigilApp.instance
    val accent = LocalAccent.current
    val position = rememberSmoothPosition(player)
    val synced = lines.any { it.time != null }
    val active by remember(lines) { derivedStateOf { activeLine(lines, position.value) } }
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    // Someone who scrolls the lyrics is reading them, so they stay put until a while after that.
    var browsing by remember(lines) { mutableStateOf(false) }
    var following by remember { mutableIntStateOf(0) } // our own scrolling; one may start before the last has ended
    LaunchedEffect(lines) {
        snapshotFlow { (listState.isScrollInProgress && following == 0) to player.isPlaying }.collectLatest { (byHand, playing) ->
            if (byHand) browsing = true
            else if (browsing && playing) { delay(BROWSE_MS); browsing = false }
        }
    }
    // Lines below the current one follow it a moment later, one after another. [wave] is the time since they set off.
    val wave = remember { Animatable(WAVE_S) }
    var step by remember { mutableFloatStateOf(0f) }
    val rich = Smooth.rich && !LocalLook.current.performance
    LaunchedEffect(active, browsing) {
        if (active < 0 || browsing) return@LaunchedEffect
        // Lines before the current one, as far as there's room: in landscape it would end up below the edge.
        val height = snapshotFlow { listState.layoutInfo.viewportSize.height }.first { it > 0 }
        val before = if (height < with(density) { (if (big) 560.dp else 400.dp).toPx() }) 0 else if (big) 1 else 2
        following++
        val to = (active - before).coerceAtLeast(0)
        try {
            val shown = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == to }
            if (shown != null) {
                step = if (rich) shown.offset.toFloat() else 0f
                if (rich) launch { wave.snapTo(0f); wave.animateTo(WAVE_S, tween((WAVE_S * 1000).toInt(), easing = LinearEasing)) }
                listState.animateScrollBy(shown.offset.toFloat(), springy(FOLLOW, FOLLOW_DAMPING))
            } else listState.animateScrollToItem(to)
        } finally { following-- }
    }
    val style = titleStyle(if (big) 34 else if (synced) 28 else 21)
    val dim = SigilColors.bone.copy(alpha = 0.64f)
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().fadeEdges(if (big) 72.dp else 24.dp),
            contentPadding = PaddingValues(vertical = if (big) 110.dp else 80.dp),
            horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            itemsIndexed(lines) { i, line ->
                val isActive = i == active
                val fills = isActive && app.settings.karaokeWords
                val bone = SigilColors.bone
                // The current line grows and brightens, the one before it steps back.
                val alpha = animateFloatAsState(
                    if (!synced) 0.85f else if (isActive) 1f else if (i < active) 0.6f else 0.64f,
                    if (fills) snap() else springy(0.5f, 1f), label = "alpha", // the words of a line that fills start out as dim as it was
                )
                val size = animateFloatAsState(if (isActive || !synced) 1f else 0.965f, springy(0.62f, 0.8f), label = "size")
                // Lines that aren't sung are a little out of focus, until someone reads them.
                val blur = animateFloatAsState(if (rich && glassSupported && synced && !isActive && !browsing) 1f else 0f, springy(0.5f, 1f), label = "blur")
                var layout by remember(line) { mutableStateOf<TextLayoutResult?>(null) }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = size.value
                            scaleY = scaleX
                            transformOrigin = TransformOrigin(if (center) 0.5f else 0f, 0.5f)
                            val late = (i - active).coerceIn(0, 8) * 0.045f
                            val time = wave.value
                            if (late > 0f && time < WAVE_S) translationY = step * (left(time - late) - left(time))
                            val soft = (blur.value * minOf(1.6f, 0.8f * abs(i - active)) * 4).roundToInt() / 4f // a new effect only every quarter
                            renderEffect = if (soft > 0f) BlurEffect(soft.dp.toPx(), soft.dp.toPx(), TileMode.Decal) else null
                        }
                        .clip(rounded(12.dp))
                        .clickable(enabled = line.time != null, onClickLabel = "Play from here") { line.time?.let(player::seekTo); browsing = false }
                        .padding(vertical = if (big) 12.dp else 9.dp),
                    horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    Text(
                        line.text,
                        Modifier.graphicsLayer { this.alpha = alpha.value; compositingStrategy = CompositingStrategy.ModulateAlpha }
                            .then(if (fills) Modifier.sungWords({ layout }, measurer, bone, dim, lift = true) { sung(lines, i, position.value) } else Modifier),
                        color = bone, style = style, textAlign = if (center) TextAlign.Center else TextAlign.Start, onTextLayout = { layout = it },
                    )
                    val tr = translation?.getOrNull(i)
                    if (!tr.isNullOrBlank() && tr != line.text && line.text != "♪") {
                        Text(
                            tr,
                            fontSize = if (big) 18.sp else 15.sp,
                            color = if (isActive) accent else SigilColors.fog,
                            textAlign = if (center) TextAlign.Center else TextAlign.Start,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
        if (browsing && active >= 0) Pill(
            "Back to current line", Modifier.align(Alignment.BottomCenter).then(if (big) Modifier.navigationBarsPadding() else Modifier).padding(bottom = 8.dp), main = true,
        ) { browsing = false }
    }
}

/** Sets off at once and takes its time to arrive. */
internal val GLIDE = CubicBezierEasing(0.25f, 0.1f, 0.1f, 1f)

private const val FOLLOW = 0.62f
private const val FOLLOW_DAMPING = 0.8f

/** How long all lines take to settle, in seconds. */
private const val WAVE_S = 1.5f

/** How much of the way is left [time] seconds after a spring like the one the list follows with was let go. */
private fun left(time: Float): Float {
    if (time <= 0f) return 1f
    val pace = (2 * PI / FOLLOW).toFloat()
    val swing = pace * sqrt(1f - FOLLOW_DAMPING * FOLLOW_DAMPING)
    return exp(-FOLLOW_DAMPING * pace * time) * (cos(swing * time) + FOLLOW_DAMPING * pace / swing * sin(swing * time))
}

/** How long lyrics stay where someone scrolled them while the song plays. */
private const val BROWSE_MS = 5000L

private val word = Regex("""\S+\s*""")

/** The words of a line, each with the space after it. */
internal fun words(text: String): List<MatchResult> = word.findAll(text).toList()

/** Colors words that have been sung; the word being sung fades in. With [sizes], each word has its own. */
internal fun karaoke(text: String, progress: Float, on: Color, off: Color, sizes: List<TextUnit>? = null): AnnotatedString = buildAnnotatedString {
    append(text)
    val cut = progress * text.length
    words(text).forEachIndexed { i, m ->
        val end = m.range.last + 1
        val p = ((cut - m.range.first) / (end - m.range.first)).coerceIn(0f, 1f)
        addStyle(SpanStyle(lerp(off, on, p), sizes?.getOrNull(i) ?: TextUnit.Unspecified), m.range.first, end)
    }
}

// ───────────────────────── fullscreen karaoke ─────────────────────────

@Composable
fun FullscreenLyrics(
    track: Track, player: PlayerConnection, lyrics: LyricsState, translation: List<String>?, soft: SoftCover, translate: Boolean, onTranslate: () -> Unit, onClose: () -> Unit,
) {
    val view = LocalView.current
    val look = LocalLook.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val glass = rememberGlassBackdrop(look.glass)
    FullPage(onClose) {
        if (look.glass) SoftBackdrop(soft, Modifier.behindGlass(glass)) else Box(Modifier.fillMaxSize().background(look.base))
        CompositionLocalProvider(LocalGlass provides glass) {
            val lines = lyrics.lines
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)))) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    BarButton(Glyphs.Close, "Close", iconSize = 20.dp, onClick = onClose)
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(track.title, color = SigilColors.bone, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(track.artist, color = SigilColors.fog, fontSize = 13.sp, fontWeight = FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BarButton(Glyphs.Globe, "Translate", Modifier.semantics { stateDescription = if (translate) "On" else "Off" }, tint = if (translate) LocalAccent.current else SigilColors.bone, onClick = onTranslate)
                    BarButton(if (player.isPlaying) Glyphs.Pause else Glyphs.Play, if (player.isPlaying) "Pause" else "Play") { player.toggle() }
                }
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    when {
                        lines != null -> LyricsList(lines, player, translation, Modifier.padding(horizontal = 24.dp).widthIn(max = 720.dp), big = true)
                        lyrics.missing -> EmptyState("No lyrics found", "LRCLIB doesn't have this song. Add your own with Edit.")
                        else -> CircularProgressIndicator(color = SigilColors.bone)
                    }
                }
            }
        }
    }
}

// ───────────────────────── editor + tap to sync ─────────────────────────

@Composable
fun LyricsEditor(track: Track, player: PlayerConnection, current: List<LyricLine>?, onClose: () -> Unit) {
    val app = SigilApp.instance
    val accent = LocalAccent.current
    val initial = remember {
        app.customLyrics.get(track) ?: current?.let { lines ->
            if (lines.any { it.time != null }) toLrc(lines) else lines.joinToString("\n") { it.text }
        } ?: ""
    }
    var text by remember { mutableStateOf(initial) }
    var syncing by remember { mutableStateOf(false) }

    FullPage(onClose) {
        Column(Modifier.fillMaxSize().background(SigilColors.base).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundButton(Glyphs.Close, "Close", iconSize = 18.dp, onClick = onClose)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Title(if (syncing) "Tap to sync" else "Edit lyrics", 26)
                    Text(track.title, color = SigilColors.fog, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!syncing) {
                Text(
                    "Paste or type the lyrics, one line per line. Lines with [mm:ss.xx] times stay synced. Use Tap to sync to time them while the song plays.",
                    color = SigilColors.fog, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp),
                )
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = accent.copy(alpha = 0.6f), unfocusedBorderColor = SigilColors.line, cursorColor = accent),
                    shape = rounded(12.dp),
                )
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (app.customLyrics.has(track)) TextButton(onClick = {
                        app.customLyrics.save(track, "")
                        Ui.lyricsVersion++
                        Ui.say("Back to LRCLIB lyrics")
                        onClose()
                    }) { Text("Reset", color = SigilColors.danger) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { syncing = true }, enabled = text.isNotBlank()) { Text("Tap to sync", color = accent) }
                    Pill("Save", main = true, enabled = text.isNotBlank()) {
                        app.customLyrics.save(track, text)
                        Ui.lyricsVersion++
                        Ui.say("Lyrics saved")
                        onClose()
                    }
                }
            } else {
                TapSync(
                    lines = LyricsService.parseAny(text).map { it.text }.filter { it.isNotBlank() && it != "♪" }
                        .ifEmpty { text.lines().map { it.replace(Regex("""\[\d{1,2}:\d{2}(?:[.:]\d{1,3})?]"""), "").trim() }.filter { it.isNotBlank() } },
                    player = player,
                    onCancel = { syncing = false },
                ) { lrc ->
                    app.customLyrics.save(track, lrc)
                    Ui.lyricsVersion++
                    Ui.say("Synced lyrics saved")
                    onClose()
                }
            }
        }
    }
}

@Composable
private fun TapSync(lines: List<String>, player: PlayerConnection, onCancel: () -> Unit, onSave: (String) -> Unit) {
    val accent = LocalAccent.current
    val times = remember(lines) { mutableStateListOf<Double>() }
    var started by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val next = times.size
    LaunchedEffect(next) { listState.animateScrollToItem((next - 2).coerceAtLeast(0)) }

    Column(Modifier.fillMaxSize()) {
        Text(
            "Start the song, then tap the big button right as each line begins. Undo goes back a line.",
            color = SigilColors.fog, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp),
        )
        LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
            itemsIndexed(lines) { i, l ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        times.getOrNull(i)?.let(::formatClock) ?: "",
                        color = accent, fontSize = 12.sp, modifier = Modifier.width(48.dp),
                    )
                    Text(
                        l,
                        style = titleStyle(if (i == next) 24 else 18),
                        color = when {
                            i == next -> SigilColors.bone
                            i < next -> SigilColors.bone.copy(alpha = 0.5f)
                            else -> SigilColors.bone.copy(alpha = 0.6f)
                        },
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = {
                times.clear(); started++
                player.seekTo(0.0)
                if (!player.isPlaying) player.toggle()
            }) { Icon(Glyphs.Refresh, "Start over", tint = SigilColors.fog) }
            IconButton(onClick = { player.toggle() }) {
                Icon(if (player.isPlaying) Glyphs.Pause else Glyphs.Play, if (player.isPlaying) "Pause" else "Play", tint = SigilColors.bone)
            }
            IconButton(enabled = times.isNotEmpty(), onClick = {
                times.removeAt(times.lastIndex)
                val back = times.lastOrNull() ?: 0.0
                player.seekTo((back - 1.0).coerceAtLeast(0.0))
            }) { Icon(Glyphs.Undo, "Undo", tint = if (times.isNotEmpty()) SigilColors.bone else SigilColors.line) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text("Back", color = SigilColors.fog) }
            Pill("Save", main = true, enabled = times.isNotEmpty()) { onSave(toLrc(lines.mapIndexed { i, l -> LyricLine(i, times.getOrNull(i), l) })) }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(88.dp)
                .clip(rounded(if (LocalLook.current.glass) 24.dp else 14.dp))
                .background(if (next < lines.size) accent else SigilColors.raise)
                .clickable(enabled = next < lines.size) { times.add((player.position - 0.1).coerceAtLeast(0.0)) },
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (next < lines.size) "Tap · line ${next + 1} of ${lines.size}" else "All lines timed — Save",
                    color = if (next < lines.size) SigilColors.onAccent else SigilColors.fog,
                    fontSize = 17.sp,
                )
            }
        }
    }
}
