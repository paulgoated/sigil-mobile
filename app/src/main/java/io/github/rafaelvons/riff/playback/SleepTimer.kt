package io.github.rafaelvons.riff.playback

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** When the music stops by itself. The screens set it, and [PlaybackService] keeps to it. */
object SleepTimer {
    sealed interface Plan
    /** At this time of [SystemClock.elapsedRealtime]. [minutes] is how long it was set for. */
    data class At(val time: Long, val minutes: Int) : Plan {
        val left: Long get() = (time - SystemClock.elapsedRealtime()).coerceAtLeast(0)
    }
    /** Once the song that plays is over. */
    data object SongEnd : Plan

    /** The music gets quieter for this long before it stops. */
    const val FADE = 10_000L

    private val _plan = MutableStateFlow<Plan?>(null)
    val plan: StateFlow<Plan?> = _plan.asStateFlow()

    fun start(minutes: Int) { _plan.value = At(SystemClock.elapsedRealtime() + minutes * 60_000L, minutes) }

    fun untilSongEnds() { _plan.value = SongEnd }

    fun more(minutes: Int) {
        val p = _plan.value as? At ?: return
        _plan.value = At(p.time + minutes * 60_000L, p.minutes + minutes)
    }

    fun cancel() { _plan.value = null }

    /** How loud the music may be now, from 0 to 1. */
    internal fun volume(): Float = (_plan.value as? At)?.let { (it.left / FADE.toFloat()).coerceAtMost(1f) } ?: 1f
}
