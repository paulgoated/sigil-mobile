package io.github.rafaelvons.riff.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/** Line-by-line lyric translation through Google Translate's public web endpoint. */
object Translator {
    val languages = listOf(
        "id" to "Indonesian", "en" to "English", "ja" to "Japanese", "ko" to "Korean",
        "zh-CN" to "Chinese", "es" to "Spanish", "fr" to "French", "de" to "German",
        "ms" to "Malay", "th" to "Thai", "vi" to "Vietnamese", "tl" to "Filipino",
    )

    private val cache = HashMap<String, List<String>>()

    /** Returns one translation per input line, or null if it couldn't be matched up. */
    suspend fun translate(http: OkHttpClient, lines: List<String>, target: String): List<String>? = withContext(Dispatchers.IO) {
        val key = target + "\u0000" + lines.joinToString("\n")
        cache[key]?.let { return@withContext it }
        val out = mutableListOf<String>()
        // keep each request well under the endpoint's size limit
        for (chunk in chunkLines(lines, 3500)) {
            val body = FormBody.Builder().add("q", chunk.joinToString("\n")).build()
            val req = Request.Builder()
                .url("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$target&dt=t")
                .post(body)
                .header("User-Agent", NewPipeDownloader.USER_AGENT)
                .build()
            val text = runCatching { http.newCall(req).execute().use { it.body?.string() } }.getOrNull() ?: return@withContext null
            val parts = runCatching {
                CloudClient.json.parseToJsonElement(text).jsonArray[0].jsonArray
                    .joinToString("") { (it as JsonArray)[0].jsonPrimitive.content }
            }.getOrNull() ?: return@withContext null
            val got = parts.split("\n")
            if (got.size != chunk.size) return@withContext null
            out += got.map { it.trim() }
        }
        cache[key] = out
        out
    }

    private fun chunkLines(lines: List<String>, maxChars: Int): List<List<String>> {
        val chunks = mutableListOf<MutableList<String>>(mutableListOf())
        var size = 0
        for (l in lines) {
            if (size + l.length > maxChars && chunks.last().isNotEmpty()) {
                chunks += mutableListOf<String>()
                size = 0
            }
            chunks.last() += l
            size += l.length + 1
        }
        return chunks
    }
}
