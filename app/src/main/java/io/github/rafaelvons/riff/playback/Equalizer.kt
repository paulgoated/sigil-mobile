@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import io.github.rafaelvons.riff.data.Settings
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

/** Live audio settings shared between the UI and the audio thread. */
object AudioFx {
    val bands = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val bandLabels = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    val presets: Map<String, List<Float>> = linkedMapOf(
        "Flat" to List(10) { 0f },
        "Bass boost" to listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
        "Bass & treble" to listOf(5f, 4f, 2f, 0f, -1f, -1f, 0f, 2f, 4f, 5f),
        "Vocal" to listOf(-2f, -2f, -1f, 1f, 3f, 4f, 3f, 1f, 0f, -1f),
        "Treble" to listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f),
        "Pop" to listOf(-1f, 1f, 3f, 4f, 3f, 0f, -1f, -1f, 1f, 2f),
        "Rock" to listOf(4f, 3f, 2f, 0f, -1f, 0f, 2f, 3f, 4f, 4f),
        "Electronic" to listOf(5f, 4f, 1f, 0f, -2f, 1f, 0f, 1f, 4f, 5f),
        "Acoustic" to listOf(3f, 3f, 2f, 1f, 1f, 1f, 2f, 3f, 2f, 1f),
        "Night" to listOf(-3f, -2f, -1f, 0f, 1f, 1f, 0f, -2f, -3f, -4f),
    )

    @Volatile var enabled = false
    @Volatile var gains = FloatArray(10)
    @Volatile var preampDb = 0f
    @Volatile var normalize = false
    /** Bumped on every change so the audio thread knows to recompute filters. */
    @Volatile var version = 0

    fun apply(s: Settings) {
        enabled = s.eqEnabled
        gains = s.eqGains.toFloatArray()
        preampDb = s.preamp
        normalize = s.normalize
        version++
    }
}

/**
 * 10-band peaking equalizer + preamp + gentle loudness leveling, run inside ExoPlayer's
 * audio pipeline on 16-bit PCM.
 */
class EqualizerProcessor : BaseAudioProcessor() {
    private var sampleRate = 44100
    private var channels = 2
    private var seenVersion = -1

    // biquad coefficients per band
    private val b0 = DoubleArray(10); private val b1 = DoubleArray(10); private val b2 = DoubleArray(10)
    private val a1 = DoubleArray(10); private val a2 = DoubleArray(10)
    private val active = BooleanArray(10)
    // filter state per channel per band
    private var z1 = Array(2) { DoubleArray(10) }
    private var z2 = Array(2) { DoubleArray(10) }
    private var preamp = 1.0

    // leveling
    private var envelope = 0.1
    private var levelGain = 1.0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Anything other than 16-bit PCM just passes through untouched.
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) return AudioProcessor.AudioFormat.NOT_SET
        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        z1 = Array(channels) { DoubleArray(10) }
        z2 = Array(channels) { DoubleArray(10) }
        seenVersion = -1
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        if (seenVersion != AudioFx.version) recompute()
        val out = replaceOutputBuffer(remaining)
        val eq = AudioFx.enabled
        val level = AudioFx.normalize
        if (!eq && !level) {
            out.put(inputBuffer)
            out.flip()
            return
        }
        val inBuf = inputBuffer.order(ByteOrder.LITTLE_ENDIAN)
        val frames = remaining / (2 * channels)
        // leveling: slow envelope follower aiming for about -16 dBFS RMS, limited to ±9 dB
        val attack = exp(-1.0 / (0.4 * sampleRate))
        val release = exp(-1.0 / (3.0 * sampleRate))
        val target = 0.16
        for (f in 0 until frames) {
            var peak = 0.0
            for (ch in 0 until channels) {
                var x = inBuf.short.toDouble() / 32768.0
                if (eq) {
                    x *= preamp
                    val s1 = z1[ch]; val s2 = z2[ch]
                    for (b in 0 until 10) {
                        if (!active[b]) continue
                        val y = b0[b] * x + s1[b]
                        s1[b] = b1[b] * x - a1[b] * y + s2[b]
                        s2[b] = b2[b] * x - a2[b] * y
                        x = y
                    }
                }
                if (level) x *= levelGain
                // soft clip instead of harsh digital clipping
                val ax = abs(x)
                if (ax > 0.9) x = (if (x < 0) -1.0 else 1.0) * (0.9 + 0.1 * tanh((ax - 0.9) / 0.1))
                out.putShort((max(-1.0, min(1.0, x)) * 32767.0).toInt().toShort())
                peak = max(peak, abs(x))
            }
            if (level) {
                val coeff = if (peak > envelope) attack else release
                envelope = coeff * envelope + (1 - coeff) * peak
                val wanted = (target / max(envelope, 1e-4)).coerceIn(0.35, 2.8)
                levelGain += (wanted - levelGain) * 0.00002
            }
        }
        inBuf.position(inBuf.limit())
        out.flip()
    }

    private fun recompute() {
        seenVersion = AudioFx.version
        preamp = 10.0.pow(AudioFx.preampDb / 20.0)
        val g = AudioFx.gains
        for (b in 0 until 10) {
            val db = if (b < g.size) g[b].toDouble() else 0.0
            val f0 = AudioFx.bands[b].toDouble()
            if (abs(db) < 0.05 || f0 >= sampleRate / 2.0) {
                active[b] = false
                continue
            }
            active[b] = true
            // RBJ peaking EQ, Q ≈ 1.1 for octave-spaced bands
            val a = 10.0.pow(db / 40.0)
            val w0 = 2 * PI * f0 / sampleRate
            val alpha = sin(w0) / (2 * 1.1)
            val cosw = cos(w0)
            val a0 = 1 + alpha / a
            b0[b] = (1 + alpha * a) / a0
            b1[b] = (-2 * cosw) / a0
            b2[b] = (1 - alpha * a) / a0
            a1[b] = (-2 * cosw) / a0
            a2[b] = (1 - alpha / a) / a0
        }
    }

    override fun onFlush() {
        for (ch in z1.indices) { z1[ch].fill(0.0); z2[ch].fill(0.0) }
    }

    override fun onReset() {
        onFlush()
        envelope = 0.1
        levelGain = 1.0
    }
}
