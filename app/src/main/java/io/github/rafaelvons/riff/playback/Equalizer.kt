@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package io.github.rafaelvons.riff.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import io.github.rafaelvons.riff.data.Core
import io.github.rafaelvons.riff.data.Settings
import java.nio.ByteBuffer

/** Live audio settings shared between the UI and the audio thread. */
object AudioFx {
    val bandLabels: List<String> by lazy { Core.ask("equalizer.bandLabels") }
    val presets: Map<String, List<Float>> by lazy { Core.ask("equalizer.presets") }

    @Volatile var enabled = false
    @Volatile var gains = FloatArray(10)
    @Volatile var preampDb = 0f
    @Volatile var normalize = false
    /** Bumped on every change so the audio thread knows to pass the settings on. */
    @Volatile var version = 0

    fun apply(s: Settings) {
        enabled = s.eqEnabled
        gains = s.eqGains.toFloatArray()
        preampDb = s.preamp
        normalize = s.normalize
        version++
    }
}

/** Runs the equalizer and loudness leveling of core/src/equalizer.rs inside ExoPlayer's audio pipeline. */
class EqualizerProcessor : BaseAudioProcessor() {
    /** The equalizer in Rust, from the first flush until the reset. */
    private var eq = 0L
    private var seenVersion = -1

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        // Anything other than 16-bit PCM just passes through untouched.
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val out = replaceOutputBuffer(bytes)
        out.put(inputBuffer)
        out.flip()
        val version = AudioFx.version
        if (seenVersion != version) {
            seenVersion = version
            Core.equalizerSet(eq, AudioFx.enabled, AudioFx.gains, AudioFx.preampDb, AudioFx.normalize)
        }
        Core.equalizerProcess(eq, out, bytes)
    }

    override fun onFlush() {
        if (eq == 0L) {
            eq = Core.equalizerNew()
            seenVersion = -1
        }
        // Also forgets the sound before a seek.
        Core.equalizerConfigure(eq, inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
    }

    override fun onReset() {
        Core.equalizerFree(eq)
        eq = 0L
    }
}
