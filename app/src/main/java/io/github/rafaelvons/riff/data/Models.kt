package io.github.rafaelvons.riff.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.io.IOException

@Serializable
enum class Source(val label: String) {
    @SerialName("ytm") YTM("YT Music"),
    @SerialName("yt") YT("YouTube"),
    @SerialName("sc") SC("SoundCloud"),
    @SerialName("local") LOCAL("On this phone");

    val wire: String = name.lowercase()

    companion object {
        fun fromWire(s: String): Source? = entries.firstOrNull { it.wire == s }

        /** The sources you can search. */
        val searchable: List<Source> get() = listOf(YTM, YT, SC)
    }
}

@Serializable
data class Track(
    val id: String,
    val source: Source,
    val title: String,
    val artist: String,
    val album: String? = null,
    val duration: Double? = null,
    val artwork: String? = null,
    /** File type for songs on the phone (FLAC, MP3…). */
    val format: String? = null,
) {
    /** Unique across sources; [id] alone can collide between YouTube and YT Music. */
    @Transient val key: String = "${source.wire}:$id"

    /** YouTube ids can seed the YT Music radio used for autoplay. */
    val supportsRadio: Boolean get() = source == Source.YT || source == Source.YTM

    val isStreaming: Boolean get() = source != Source.LOCAL
}

fun formatClock(seconds: Double?): String {
    if (seconds == null || seconds.isNaN() || seconds < 0) return "--:--"
    val s = seconds.toLong()
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)
    else "%d:%02d".format(s / 60, s % 60)
}

@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val tracks: List<Track> = emptyList(),
    val created: Long = System.currentTimeMillis(),
)

/** A song that won't play however often it's tried, such as a private video. The message is for people. */
class Unplayable(message: String) : IOException(message)

/** This error and what caused it. */
fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { it.cause }.take(10)
