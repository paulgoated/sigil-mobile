package io.github.rafaelvons.riff.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import coil3.compose.AsyncImage
import io.github.rafaelvons.riff.SigilApp
import io.github.rafaelvons.riff.data.LyricLine
import io.github.rafaelvons.riff.data.LyricsService
import io.github.rafaelvons.riff.data.Track
import io.github.rafaelvons.riff.data.Translator
import io.github.rafaelvons.riff.data.toLrc
import io.github.rafaelvons.riff.playback.PlayerConnection
import kotlin.math.max
import kotlin.math.min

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

/** Player position that moves every frame between the player's 250 ms updates, for smooth karaoke. */
@Composable
fun rememberSmoothPosition(player: PlayerConnection): Double {
    var value by remember { mutableDoubleStateOf(player.position) }
    LaunchedEffect(player) {
        var base = player.position
        var baseAt = System.nanoTime()
        while (true) {
            withFrameMillis { }
            val now = System.nanoTime()
            if (player.position != base) { base = player.position; baseAt = now }
            value = if (player.isPlaying) base + (now - baseAt) / 1e9 else player.position
        }
    }
    return value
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
    val active = if (!synced) -1 else lines.indexOfLast { (it.time ?: Double.MAX_VALUE) <= position + 0.15 }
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
    LaunchedEffect(active, browsing) {
        if (active < 0 || browsing) return@LaunchedEffect
        // Lines before the current one, as far as there's room: in landscape it would end up below the edge.
        val height = snapshotFlow { listState.layoutInfo.viewportSize.height }.first { it > 0 }
        val before = if (height < with(density) { (if (big) 560.dp else 400.dp).toPx() }) 0 else if (big) 1 else 2
        following++
        try { listState.animateScrollToItem((active - before).coerceAtLeast(0)) } finally { following-- }
    }
    val size: TextUnit = if (big) 40.sp else if (synced) 30.sp else 24.sp
    val dim = SigilColors.bone.copy(alpha = 0.64f)
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = if (big) 160.dp else 80.dp),
            horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start,
        ) {
            itemsIndexed(lines) { i, line ->
                val isActive = i == active
                val text: AnnotatedString = if (isActive && app.settings.karaokeWords && line.time != null) {
                    val next = lines.getOrNull(i + 1)?.time ?: (line.time + 6.0)
                    val sung = min(next - line.time, max(1.2, line.text.length * 0.075 + 0.6))
                    karaoke(line.text, ((position - line.time) / sung).toFloat().coerceIn(0f, 1f), SigilColors.bone, dim)
                } else AnnotatedString(line.text)
                val color = when {
                    !synced -> SigilColors.bone.copy(alpha = 0.85f)
                    isActive -> SigilColors.bone
                    i < active -> SigilColors.bone.copy(alpha = 0.52f)
                    else -> dim
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(rounded(12.dp))
                        .clickable(enabled = line.time != null, onClickLabel = "Play from here") { line.time?.let(player::seekTo); browsing = false }
                        .padding(vertical = if (big) 12.dp else 9.dp),
                    horizontalAlignment = if (center) Alignment.CenterHorizontally else Alignment.Start,
                ) {
                    Text(
                        text,
                        fontFamily = Serif,
                        fontSize = size,
                        lineHeight = size * 1.14f,
                        color = color,
                        textAlign = if (center) TextAlign.Center else TextAlign.Start,
                    )
                    val tr = translation?.getOrNull(i)
                    if (!tr.isNullOrBlank() && tr != line.text && line.text != "♪") {
                        Text(
                            tr,
                            fontSize = if (big) 18.sp else 15.sp,
                            color = if (isActive) accent.copy(alpha = 0.9f) else SigilColors.fog,
                            textAlign = if (center) TextAlign.Center else TextAlign.Start,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
        if (browsing && active >= 0) Button(
            onClick = { browsing = false },
            colors = ButtonDefaults.buttonColors(containerColor = SigilColors.bone, contentColor = SigilColors.base),
            modifier = Modifier.align(Alignment.BottomCenter).then(if (big) Modifier.navigationBarsPadding() else Modifier).padding(bottom = 8.dp),
        ) { Text("Back to current line") }
    }
}

/** How long lyrics stay where someone scrolled them while the song plays. */
private const val BROWSE_MS = 5000L

/** Colors words that have been sung; the word being sung fades in. */
private fun karaoke(text: String, progress: Float, on: Color, off: Color): AnnotatedString = buildAnnotatedString {
    val total = text.length.coerceAtLeast(1)
    val cut = progress * total
    var i = 0
    Regex("""\S+\s*""").findAll(text).forEach { m ->
        if (m.range.first > i) append(text.substring(i, m.range.first))
        val start = m.range.first.toFloat()
        val end = (m.range.last + 1).toFloat()
        val p = ((cut - start) / (end - start)).coerceIn(0f, 1f)
        withStyleSpan(SpanStyle(color = lerp(off, on, p))) { append(m.value) }
        i = m.range.last + 1
    }
    if (i < text.length) append(text.substring(i))
}

private inline fun AnnotatedString.Builder.withStyleSpan(style: SpanStyle, block: AnnotatedString.Builder.() -> Unit) {
    val index = pushStyle(style)
    try { block() } finally { pop(index) }
}

// ───────────────────────── fullscreen karaoke ─────────────────────────

@Composable
fun FullscreenLyrics(track: Track, player: PlayerConnection, translation: Boolean, onClose: () -> Unit) {
    val lyrics = rememberLyrics(track)
    val tr = rememberTranslation(lyrics.lines, translation)
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(SigilColors.base)) {
            AsyncImage(
                model = track.artwork, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(90.dp), alpha = 0.45f,
            )
            Box(Modifier.fillMaxSize().background(SigilColors.base.copy(alpha = if (LocalLook.current.dark) 0.55f else 0.8f)))
            val lines = lyrics.lines
            when {
                lines != null -> LyricsList(lines, player, tr, Modifier.padding(horizontal = 28.dp), big = true, center = true)
                lyrics.missing -> EmptyState("No lyrics", "Add your own with the edit button.")
                else -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = LocalAccent.current)
            }
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close", tint = SigilColors.bone) }
                Column(Modifier.weight(1f)) {
                    Text(track.title, color = SigilColors.bone, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(track.artist, color = SigilColors.fog, fontSize = 13.sp, maxLines = 1)
                }
                IconButton(onClick = { player.toggle() }) {
                    Icon(if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (player.isPlaying) "Pause" else "Play", tint = SigilColors.bone)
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

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(SigilColors.base).statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close", tint = SigilColors.bone) }
                Column(Modifier.weight(1f)) {
                    Text(if (syncing) "Tap to sync" else "Edit lyrics", fontFamily = Serif, fontSize = 30.sp, color = SigilColors.bone)
                    Text(track.title, color = SigilColors.fog, fontSize = 13.sp, maxLines = 1)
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
                    shape = rounded(14.dp),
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
                    Button(
                        onClick = {
                            app.customLyrics.save(track, text)
                            Ui.lyricsVersion++
                            Ui.say("Lyrics saved")
                            onClose()
                        },
                        enabled = text.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = SigilColors.bone, contentColor = SigilColors.base),
                    ) { Text("Save") }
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
                        times.getOrNull(i)?.let { io.github.rafaelvons.riff.data.formatClock(it) } ?: "",
                        color = accent, fontSize = 12.sp, modifier = Modifier.width(48.dp),
                    )
                    Text(
                        l,
                        fontFamily = Serif,
                        fontSize = if (i == next) 26.sp else 20.sp,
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
            }) { Icon(Icons.Rounded.Replay, "Start over", tint = SigilColors.fog) }
            IconButton(onClick = { player.toggle() }) {
                Icon(if (player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (player.isPlaying) "Pause" else "Play", tint = SigilColors.bone)
            }
            IconButton(enabled = times.isNotEmpty(), onClick = {
                times.removeAt(times.lastIndex)
                val back = times.lastOrNull() ?: 0.0
                player.seekTo((back - 1.0).coerceAtLeast(0.0))
            }) { Icon(Icons.Rounded.Undo, "Undo", tint = if (times.isNotEmpty()) SigilColors.bone else SigilColors.line) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text("Back", color = SigilColors.fog) }
            Button(
                onClick = {
                    val timed = lines.mapIndexed { i, l -> LyricLine(i, times.getOrNull(i), l) }
                    onSave(toLrc(timed))
                },
                enabled = times.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = SigilColors.bone, contentColor = SigilColors.base),
            ) { Text("Save") }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(88.dp)
                .clip(rounded(24.dp))
                .background(if (next < lines.size) accent else SigilColors.raise)
                .clickable(enabled = next < lines.size) { times.add((player.position - 0.1).coerceAtLeast(0.0)) },
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.TouchApp, null, tint = if (next < lines.size) SigilColors.onAccent else SigilColors.fog, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    if (next < lines.size) "Tap · line ${next + 1} of ${lines.size}" else "All lines timed — Save",
                    color = if (next < lines.size) SigilColors.onAccent else SigilColors.fog,
                    fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                )
            }
        }
    }
}
