package io.github.rafaelvons.riff.data

/**
 * Where songs come from. [DeviceBackend] does everything on the phone (default);
 * [CloudClient] uses the optional cloud server.
 */
interface Backend {
    val isLocal: Boolean
    suspend fun search(query: String, source: Source): List<Track>
    suspend fun related(track: Track): List<Track>
    /** URI handed to ExoPlayer. On-device tracks use riff://source/id and are resolved lazily. */
    fun streamUri(track: Track): String
    fun prefetch(track: Track)
    /** Plain-language reason a track failed to play. */
    suspend fun diagnose(track: Track): String
}
