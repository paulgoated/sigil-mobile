package io.github.rafaelvons.riff.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

class CloudException(message: String) : Exception(message)

@Serializable
data class ServerHealth(val ok: Boolean, val yt_dlp: String? = null)

@Serializable
private data class ErrorBody(val detail: String? = null, val error: String? = null)

/** Talks to the cloud server running on the VPS. */
class CloudClient(private val http: OkHttpClient, private val base: HttpUrl, private val token: String) : Backend {

    override val isLocal = false

    companion object {
        val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

        fun from(settings: Settings, http: OkHttpClient): CloudClient? {
            val base = settings.baseUrl ?: return null
            if (settings.token.isBlank()) return null
            return CloudClient(http, base, settings.token.trim())
        }
    }

    private fun url(path: String, vararg query: Pair<String, String>): HttpUrl {
        val b = base.newBuilder()
        path.split('/').filter { it.isNotEmpty() }.forEach { b.addPathSegment(it) }
        query.forEach { (k, v) -> b.addQueryParameter(k, v) }
        b.addQueryParameter("token", token)
        return b.build()
    }

    private suspend fun getText(url: HttpUrl): String = withContext(Dispatchers.IO) {
        val response = try {
            http.newCall(Request.Builder().url(url).build()).execute()
        } catch (e: IOException) {
            throw CloudException("Can't reach the server. Check the address and that the VPS is up.")
        }
        response.use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw CloudException(errorMessage(r.code, body))
            body
        }
    }

    private fun errorMessage(code: Int, body: String): String {
        if (code == 401) return "The token was rejected. Check it in Settings."
        val parsed = runCatching { json.decodeFromString<ErrorBody>(body) }.getOrNull()
        return parsed?.detail ?: parsed?.error ?: "Server error $code."
    }

    suspend fun health(): ServerHealth = json.decodeFromString(getText(url("api/health")))

    override suspend fun search(query: String, source: Source): List<Track> =
        json.decodeFromString(getText(url("api/search", "q" to query, "source" to source.wire, "limit" to "25")))

    override suspend fun related(track: Track): List<Track> =
        json.decodeFromString(getText(url("api/related/${track.id}")))

    fun audioUrl(source: String, id: String): String = url("api/audio/$source/$id.m4a").toString()

    fun audioUrl(track: Track): String = audioUrl(track.source.wire, track.id)

    override fun streamUri(track: Track): String = audioUrl(track)

    /** Asks the server to start caching a track so it starts instantly later. */
    override fun prefetch(track: Track) {
        val req = Request.Builder()
            .url(url("api/prefetch/${track.source.wire}/${track.id}"))
            .post(ByteArray(0).toRequestBody(null))
            .build()
        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {}
            override fun onResponse(call: Call, response: Response) { response.close() }
        })
    }

    /** ExoPlayer only reports "source error"; ask the server for its real reason. */
    override suspend fun diagnose(track: Track): String = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url(audioUrl(track)).header("Range", "bytes=0-1").build()
            http.newCall(req).execute().use { r ->
                if (r.isSuccessful) "The track loaded on the server but couldn't be played."
                else errorMessage(r.code, r.body?.string().orEmpty())
            }
        } catch (e: IOException) {
            "Can't reach the server."
        }
    }
}
