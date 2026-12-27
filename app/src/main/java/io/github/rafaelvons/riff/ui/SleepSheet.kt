package io.github.rafaelvons.riff.ui

import android.text.format.DateFormat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.rafaelvons.riff.data.formatClock
import io.github.rafaelvons.riff.playback.SleepTimer
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The whole seconds until the music stops, or null when no time is set. Ticks only while it's on the screen. */
@Composable
private fun secondsLeft(plan: SleepTimer.Plan?): Long? {
    if (plan !is SleepTimer.At) return null
    var left by remember(plan) { mutableLongStateOf(plan.left) }
    LaunchedEffect(plan) {
        while (left > 0) {
            delay((left - 1) % 1000 + 1) // to the next whole second
            left = plan.left
        }
    }
    return (left + 999) / 1000
}

/** Such as "24 min", for a line that leads to the timer. */
@Composable
internal fun sleepSummary(): String {
    val plan by SleepTimer.plan.collectAsState()
    val left = secondsLeft(plan)
    return when {
        plan == null -> "Off"
        left == null -> "End of song"
        else -> spoken(((left + 59) / 60).toInt())
    }
}

private fun spoken(minutes: Int): String =
    listOfNotNull("${minutes / 60} h".takeIf { minutes >= 60 }, "${minutes % 60} min".takeIf { minutes % 60 > 0 || minutes < 60 }).joinToString(" ")

private const val SONG_END = 0
private const val CUSTOM = -1

/** Sets when the music stops by itself. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepSheet() {
    val plan by SleepTimer.plan.collectAsState()
    var custom by rememberSaveable { mutableStateOf(false) }
    var hours by rememberSaveable { mutableIntStateOf(1) }
    var minutes by rememberSaveable { mutableIntStateOf(30) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 32.dp), Arrangement.spacedBy(12.dp)) {
        val inside = Modifier.padding(horizontal = PageSide)
        Title("Sleep timer", 28, inside)
        plan?.let { Running(it, inside) }
            ?: Text("The music fades out and stops by itself, also with the screen off.", inside, color = SigilColors.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal)
        FlowRow(inside.selectableGroup(), Arrangement.spacedBy(8.dp)) {
            val now = plan
            for ((name, length) in listOf("30 min" to 30, "1 hour" to 60, "End of song" to SONG_END, "Custom" to CUSTOM)) {
                val on = when (length) {
                    CUSTOM -> custom
                    SONG_END -> !custom && now == SleepTimer.SongEnd
                    else -> !custom && (now as? SleepTimer.At)?.minutes == length
                }
                ChoiceChip(name, on) {
                    custom = length == CUSTOM
                    if (length == SONG_END) SleepTimer.untilSongEnds() else if (length > 0) SleepTimer.start(length)
                }
            }
        }
        if (custom) {
            Row(inside.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                Wheel("Hours", "h", 0..12, hours, Modifier.weight(1f)) { hours = it }
                Wheel("Minutes", "min", 0..59, minutes, Modifier.weight(1f)) { minutes = it }
            }
            val all = hours * 60 + minutes
            Pill(if (all > 0) "Start ${spoken(all)}" else "Start", inside.fillMaxWidth(), main = true, enabled = all > 0) {
                SleepTimer.start(all)
                custom = false
            }
        }
    }
}

/** How long it still takes, and what can be done about it. */
@Composable
private fun Running(plan: SleepTimer.Plan, modifier: Modifier) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    val context = LocalContext.current
    Column {
        val left = secondsLeft(plan)
        Text(
            if (left != null) formatClock(left.toDouble()) else "End of song", color = SigilColors.bone, fontSize = 44.sp, fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"), maxLines = 1,
        )
        val until = remember(plan) { if (plan is SleepTimer.At) DateFormat.getTimeFormat(context).format(Date(System.currentTimeMillis() + plan.left)) else null }
        Text(if (until != null) "The music stops at $until." else "The music stops when this song is over.", color = SigilColors.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal)
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        if (plan is SleepTimer.At) Pill("+10 min", Modifier.weight(1f), label = "10 minutes more") { SleepTimer.more(10) }
        Pill("Turn off", Modifier.weight(1f)) { SleepTimer.cancel() }
    }
}

/** Numbers to turn to the one that's wanted, which stands in the middle. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Wheel(label: String, unit: String, range: IntRange, value: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    val look = LocalLook.current
    val line = with(LocalDensity.current) { 28.sp.toDp() } + 12.dp
    val state = rememberLazyListState(value - range.first)
    val scope = rememberCoroutineScope()
    val changed by rememberUpdatedState(onChange)
    val linePx = with(LocalDensity.current) { line.toPx() }
    val at by remember(linePx) { derivedStateOf { (state.firstVisibleItemIndex + (state.firstVisibleItemScrollOffset / linePx).roundToInt()).coerceIn(0, range.last - range.first) } }
    LaunchedEffect(state) { snapshotFlow { at }.collect { changed(range.first + it) } }
    // At its end the wheel just stops. The sheet around it would take what's left of the move, and go down.
    val keep = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = available
            override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
        }
    }
    Box(
        modifier.clip(rounded(20.dp)).background(look.tray).clearAndSetSemantics {
            contentDescription = label
            stateDescription = "$value"
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat(), range.last - range.first - 1)
            setProgress { to ->
                val new = to.roundToInt().coerceIn(range)
                (new != value).also { if (it) scope.launch { state.scrollToItem(new - range.first) } }
            }
        },
        Alignment.Center,
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp).height(line).background(look.raise, rounded(14.dp)))
        LazyColumn(
            Modifier.nestedScroll(keep).fillMaxWidth().height(line * 3), state,
            contentPadding = PaddingValues(vertical = line), flingBehavior = rememberSnapFlingBehavior(state),
        ) {
            items(range.last - range.first + 1) { i ->
                Row(
                    Modifier.fillMaxWidth().height(line).graphicsLayer {
                        val off = abs(state.firstVisibleItemIndex + state.firstVisibleItemScrollOffset / linePx - i)
                        alpha = 1f - 0.65f * off.coerceAtMost(1f)
                    },
                    Arrangement.Center, Alignment.CenterVertically,
                ) {
                    Text("${range.first + i}", color = look.bone, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(" $unit", color = look.fog, fontSize = 15.sp, fontWeight = FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}
