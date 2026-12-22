package io.github.rafaelvons.riff.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Sigil's logic, written in Rust (the `core` folder). Arguments and answers travel as JSON.
 * The names and types here are also in core/bridge/src/lib.rs: change them together.
 */
object Core {
    init { System.loadLibrary("sigil") }

    /** What Rust asks the app to do. Answers are `{"ok": …}` or `{"error": "…"}`; these never throw. */
    interface Host {
        fun http(request: ByteArray): ByteArray
        fun search(request: ByteArray): ByteArray
        fun progress(done: Int, total: Int)
    }

    @JvmStatic private external fun call(name: String, args: ByteArray, host: Host?): ByteArray

    @JvmStatic external fun libraryOpen(file: String): Long
    @JvmStatic private external fun libraryCall(library: Long, name: String, args: ByteArray): ByteArray

    @JvmStatic external fun equalizerNew(): Long
    @JvmStatic external fun equalizerFree(eq: Long)
    @JvmStatic external fun equalizerConfigure(eq: Long, sampleRate: Int, channels: Int)
    @JvmStatic external fun equalizerSet(eq: Long, enabled: Boolean, gains: FloatArray, preampDb: Float, normalize: Boolean)
    /** Changes the first [bytes] bytes of a direct buffer of 16-bit samples in place. */
    @JvmStatic external fun equalizerProcess(eq: Long, samples: ByteBuffer, bytes: Int)

    @Serializable
    private data class Answer(val ok: JsonElement = JsonNull, val error: String? = null)

    inline fun <reified T> json(value: T): JsonElement = CloudClient.json.encodeToJsonElement(value)

    /** Runs a function of the core. Blocks: anything that needs a [host] belongs off the main thread. */
    inline fun <reified T> ask(name: String, vararg args: Pair<String, JsonElement>, host: Host? = null): T =
        CloudClient.json.decodeFromJsonElement(ask(name, JsonObject(args.toMap()), host))

    fun ask(name: String, args: JsonObject, host: Host?): JsonElement = open(call(name, args.bytes(), host))

    fun askLibrary(library: Long, name: String, args: JsonObject): JsonElement = open(libraryCall(library, name, args.bytes()))

    private fun JsonElement.bytes() = toString().encodeToByteArray()

    private fun open(bytes: ByteArray): JsonElement {
        val answer = CloudClient.json.decodeFromString<Answer>(bytes.decodeToString())
        answer.error?.let { throw IOException(it) }
        return answer.ok
    }

    @Serializable
    private data class HttpRequest(val url: String, val headers: List<List<String>>, val body: String? = null)

    @Serializable
    private data class HttpResponse(val code: Int, val url: String, val body: String)

    @Serializable
    private data class Search(val query: String, val source: Source)

    /** Lends Rust the app's HTTP client, and the phone's search when there is a [device]. */
    class AppHost(
        private val http: OkHttpClient,
        private val device: Backend? = null,
        private val onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ) : Host {
        override fun http(request: ByteArray) = answer {
            val r = CloudClient.json.decodeFromString<HttpRequest>(request.decodeToString())
            val builder = Request.Builder().url(r.url)
            r.headers.forEach { (name, value) -> builder.header(name, value) }
            // As bytes, so OkHttp doesn't add a charset to the Content-Type.
            r.body?.let { builder.post(it.encodeToByteArray().toRequestBody()) }
            http.newCall(builder.build()).execute().use {
                json(HttpResponse(it.code, it.request.url.toString(), it.body?.string().orEmpty()))
            }
        }

        override fun search(request: ByteArray) = answer {
            val s = CloudClient.json.decodeFromString<Search>(request.decodeToString())
            val backend = device ?: throw IOException("Search isn't available here.")
            json(runBlocking { backend.search(s.query, s.source) })
        }

        override fun progress(done: Int, total: Int) = onProgress(done, total)

        private inline fun answer(block: () -> JsonElement): ByteArray {
            val answer = try {
                Answer(block())
            } catch (e: Exception) {
                Answer(error = e.message ?: "No connection.")
            }
            return json(answer).bytes()
        }
    }
}
