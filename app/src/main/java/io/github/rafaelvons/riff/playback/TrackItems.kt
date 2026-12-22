package io.github.rafaelvons.riff.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import io.github.rafaelvons.riff.data.CloudClient
import io.github.rafaelvons.riff.data.Track

private const val EXTRA_TRACK = "riff.track"

/** A queue entry. The stream URI is filled in by the service (see [PlaybackService]). */
fun Track.toMediaItem(): MediaItem {
    val extras = Bundle().apply { putString(EXTRA_TRACK, CloudClient.json.encodeToString(Track.serializer(), this@toMediaItem)) }
    val meta = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
        .setArtworkUri(artwork?.let(Uri::parse))
        .setIsPlayable(true)
        .setIsBrowsable(false)
        .setExtras(extras)
        .build()
    return MediaItem.Builder().setMediaId(key).setMediaMetadata(meta).build()
}

fun MediaItem.toTrack(): Track? =
    mediaMetadata.extras?.getString(EXTRA_TRACK)?.let {
        runCatching { CloudClient.json.decodeFromString(Track.serializer(), it) }.getOrNull()
    }
