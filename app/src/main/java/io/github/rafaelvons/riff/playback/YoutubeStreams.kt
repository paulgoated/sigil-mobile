@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import io.github.rafaelvons.riff.data.DeviceBackend
import io.github.rafaelvons.riff.data.NewPipeDownloader
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.IOException

/**
 * Turns riff://source/id into the real stream request, following the rules YouTube's
 * streaming servers expect (the same ones the NewPipe app uses): POST with a tiny body,
 * the client's User-Agent, and web headers for web-client URLs.
 */
object YoutubeStreams {
    private val POST_BODY = byteArrayOf(0x78, 0)
    private const val YOUTUBE = "https://www.youtube.com"

    fun resolve(spec: DataSpec, device: DeviceBackend): DataSpec {
        if (spec.uri.scheme != "riff") return spec
        val source = spec.uri.host ?: throw IOException("Bad track address")
        val id = spec.uri.path?.trimStart('/') ?: throw IOException("Bad track address")
        val r = device.resolveBlocking(source, id)
        val headers = HashMap(spec.httpRequestHeaders)
        // The riff:// request travels along, so a refused address can be replaced (see renew).
        val builder = spec.buildUpon().setUri(Uri.parse(r.url)).setCustomData(spec)
        if (r.youtube) {
            headers["User-Agent"] = if (YoutubeParsingHelper.isVisionOsStreamingUrl(r.url))
                YoutubeParsingHelper.getVisionOsUserAgent(null) else NewPipeDownloader.USER_AGENT
            if (YoutubeParsingHelper.isWebStreamingUrl(r.url)) {
                headers["Origin"] = YOUTUBE
                headers["Referer"] = YOUTUBE
                headers["Sec-Fetch-Dest"] = "empty"
                headers["Sec-Fetch-Mode"] = "cors"
                headers["Sec-Fetch-Site"] = "cross-site"
            }
            builder.setHttpMethod(DataSpec.HTTP_METHOD_POST).setHttpBody(POST_BODY)
        } else {
            headers["User-Agent"] = NewPipeDownloader.USER_AGENT
        }
        return builder.setHttpRequestHeaders(headers).build()
    }

    /**
     * The same song from a new YouTube session. Null when it now comes as another file (a changed
     * quality setting, say), because that can't be continued from the middle.
     */
    fun renew(refused: DataSpec, device: DeviceBackend): DataSpec? {
        val song = refused.customData as? DataSpec ?: return null
        device.forget(song.uri.host.orEmpty(), song.uri.path.orEmpty().trimStart('/'))
        return resolve(song, device).takeIf { fresh ->
            listOf("itag", "clen", "lmt").all { fresh.uri.getQueryParameter(it) == refused.uri.getQueryParameter(it) }
        }
    }
}

/**
 * Reads googlevideo streams in 1 MB range requests, each tagged with an increasing `rn`
 * number like YouTube's own players. Big single requests get throttled or cut off.
 * Everything else passes straight through.
 *
 * About one YouTube session in five serves only the first megabyte and answers 403 to the rest.
 * An address that expired, or was made on another network, is refused the same way. [renew] then
 * returns the same file from a new session, and reading goes on where it stopped.
 */
class YoutubeChunkedDataSource(
    private val upstream: HttpDataSource,
    private val renew: (DataSpec) -> DataSpec?,
) : DataSource {
    private val unset = C.LENGTH_UNSET.toLong()
    private val chunkSize = 1L shl 20

    private var passthrough = false
    private var spec: DataSpec? = null
    private var position = 0L
    private var endExclusive = unset
    private var leftInChunk = 0L
    private var lastChunk = false
    private var upstreamOpen = false
    private var requestNumber = 0
    private var readThisChunk = 0L
    private var renewals = 0

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        passthrough = !(uri.host.orEmpty().endsWith("googlevideo.com") && uri.path.orEmpty().startsWith("/videoplayback"))
        if (passthrough) return upstream.open(dataSpec)
        spec = dataSpec
        position = dataSpec.position
        endExclusive = if (dataSpec.length != unset) position + dataSpec.length else unset
        lastChunk = false
        openChunk()
        return if (endExclusive != unset) endExclusive - dataSpec.position else unset
    }

    private fun openChunk() {
        val s = spec ?: throw IOException("Not opened")
        val want = if (endExclusive != unset) minOf(chunkSize, endExclusive - position) else chunkSize
        if (want <= 0) {
            leftInChunk = 0
            lastChunk = true
            return
        }
        val uri = s.uri.buildUpon().appendQueryParameter("rn", (requestNumber++).toString()).build()
        val got = try {
            upstream.open(s.buildUpon().setUri(uri).setPosition(position).setLength(want).build())
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            if (e.responseCode == 416) { leftInChunk = 0; lastChunk = true; return }
            if (e.responseCode != 403 || renewals == MAX_RENEWALS) throw e
            renewals++
            spec = renew(s) ?: throw e
            return openChunk()
        }
        renewals = 0
        upstreamOpen = true
        readThisChunk = 0
        leftInChunk = if (got == unset) want else got
        if (leftInChunk < want) lastChunk = true
        if (endExclusive != unset && position + leftInChunk >= endExclusive) lastChunk = true
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (passthrough) return upstream.read(buffer, offset, length)
        if (length == 0) return 0
        while (true) {
            if (leftInChunk <= 0) {
                closeUpstream()
                if (lastChunk) return C.RESULT_END_OF_INPUT
                openChunk()
                if (leftInChunk <= 0) return C.RESULT_END_OF_INPUT
            }
            val n = upstream.read(buffer, offset, minOf(length.toLong(), leftInChunk).toInt())
            if (n == C.RESULT_END_OF_INPUT) {
                // The server ended this chunk early: carry on from where it stopped,
                // unless it sent nothing at all, which means the stream is over.
                if (readThisChunk == 0L) lastChunk = true
                leftInChunk = 0
                continue
            }
            position += n
            readThisChunk += n
            leftInChunk -= n
            return n
        }
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        closeUpstream()
        spec = null
    }

    private fun closeUpstream() {
        if (upstreamOpen || passthrough) {
            upstreamOpen = false
            upstream.close()
        }
    }

    private companion object {
        /** New sessions tried in a row before giving up. */
        const val MAX_RENEWALS = 8
    }
}
