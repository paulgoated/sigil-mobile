@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder

/**
 * The order songs play in while shuffle is on; [order] holds positions in the queue.
 * ExoPlayer's own order puts added songs at random places, also among those that already played,
 * where they'd never be heard. Here they go to the end.
 */
class PlayOrder(private val order: List<Int> = emptyList()) : ShuffleOrder {
    private val places = IntArray(order.size).also { order.forEachIndexed { place, i -> it[i] = place } }

    override fun getLength() = order.size
    override fun getNextIndex(index: Int) = order.getOrElse(places[index] + 1) { C.INDEX_UNSET }
    override fun getPreviousIndex(index: Int) = order.getOrElse(places[index] - 1) { C.INDEX_UNSET }
    override fun getFirstIndex() = order.firstOrNull() ?: C.INDEX_UNSET
    override fun getLastIndex() = order.lastOrNull() ?: C.INDEX_UNSET

    override fun cloneAndInsert(insertionIndex: Int, insertionCount: Int): ShuffleOrder {
        val added = (insertionIndex until insertionIndex + insertionCount).toList()
        // A whole new queue is mixed; see shuffleFromHere for where it starts.
        if (order.isEmpty()) return PlayOrder(added.shuffled())
        return PlayOrder(order.map { if (it >= insertionIndex) it + insertionCount else it } + added)
    }

    override fun cloneAndRemove(indexFrom: Int, indexToExclusive: Int): ShuffleOrder {
        val count = indexToExclusive - indexFrom
        return PlayOrder(order.filter { it !in indexFrom until indexToExclusive }.map { if (it >= indexToExclusive) it - count else it })
    }

    override fun cloneAndClear(): ShuffleOrder = PlayOrder()
}

/** Queue positions of the songs after [current], in the order they'll play. Leaves out repeats. */
fun Timeline.upcoming(current: Int, shuffle: Boolean): List<Int> {
    if (current !in 0 until windowCount) return emptyList()
    return generateSequence(current) { i ->
        getNextWindowIndex(i, Player.REPEAT_MODE_OFF, shuffle).takeIf { it != C.INDEX_UNSET }
    }.drop(1).toList()
}

/** Mixes the queue again with the current song first, so every other song is still to come. */
fun ExoPlayer.shuffleFromHere() {
    if (mediaItemCount == 0) return
    val now = currentMediaItemIndex
    setShuffleOrder(PlayOrder(listOf(now) + ((0 until mediaItemCount) - now).shuffled()))
}

/** Puts a song right after the current one, also when shuffle is on. */
fun ExoPlayer.playNext(item: MediaItem) {
    val now = currentMediaItemIndex
    val at = now + 1
    val order = currentTimeline.let { t ->
        generateSequence(t.getFirstWindowIndex(true).takeIf { it != C.INDEX_UNSET }) { i ->
            t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true).takeIf { it != C.INDEX_UNSET }
        }.toList()
    }
    addMediaItem(at, item)
    if (order.isEmpty()) return
    val shifted = order.map { if (it >= at) it + 1 else it }
    val place = shifted.indexOf(now) + 1
    setShuffleOrder(PlayOrder(shifted.take(place) + at + shifted.drop(place)))
}
