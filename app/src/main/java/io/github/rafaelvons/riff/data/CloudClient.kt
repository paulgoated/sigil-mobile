package io.github.rafaelvons.riff.data

import io.github.rafaelvons.riff.data.Core.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.OkHttpClient

@Serializable
data class ServerHealth(val ok: Boolean, val yt_dlp: String? = null)

/** Talks to the cloud server running on the VPS. The work is in core/src/cloud.rs. */
class CloudClient(http: OkHttpClient, address: String, token: String) : Backend {

    override val isLocal = false

    companion object {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
        private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun from(settings: Settings, http: OkHttpClient): CloudClient? {
            val base = settings.baseUrl ?: return null
            if (settings.token.isBlank()) return null
            return CloudClient(http, base.toString(), settings.token)
        }
    }

    private val host = Core.AppHost(http)
    private val server = arrayOf("address" to json(address), "token" to json(token))

    private suspend inline fun <reified T> ask(name: String, vararg args: Pair<String, JsonElement>): T =
        withContext(Dispatchers.IO) { Core.ask(name, *server, *args, host = host) }

    suspend fun health(): ServerHealth = ask("cloud.health")

    override suspend fun search(query: String, source: Source): List<Track> =
        ask("cloud.search", "query" to json(query), "source" to json(source))

    override suspend fun related(track: Track): List<Track> = ask("cloud.related", "track" to json(track))

    override fun streamUri(track: Track): String = Core.ask("cloud.audioUrl", *server, "track" to json(track))

    /** Asks the server to start caching a track so it starts instantly later. */
    override fun prefetch(track: Track) {
        background.launch { runCatching { Core.ask<Unit?>("cloud.prefetch", *server, "track" to json(track), host = host) } }
    }

    /** ExoPlayer only reports "source error"; ask the server for its real reason. */
    override suspend fun diagnose(track: Track): String = ask("cloud.diagnose", "track" to json(track))
}
