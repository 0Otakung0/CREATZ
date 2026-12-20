package com.creatz.music

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.creatz.music.analysis.Fft
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.exp
import kotlin.math.pow

/**
 * Time-based perceptual smoothing for the artwork glow.
 * Fast attack keeps beats visible; slower release avoids flicker between FFT hops.
 */
internal fun smoothVisualizerBand(previous: Float, target: Float, deltaSeconds: Float): Float {
    val safePrevious = previous.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    val safeTarget = target.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    // Boost quiet passages slightly and use a quicker attack so transients are visible.
    val perceptualTarget = (safeTarget * 1.85f).coerceIn(0f, 1f).pow(0.72f)
    // A slightly longer attack/release gives the halo a fluid, continuous bloom
    // rather than a hard edge that jitters on individual FFT hops.
    val timeConstant = if (perceptualTarget > safePrevious) 0.055f else 0.19f
    val delta = deltaSeconds.coerceIn(0.001f, 0.05f)
    val amount = (1f - exp(-delta / timeConstant)).coerceIn(0f, 1f)
    return (safePrevious + (perceptualTarget - safePrevious) * amount).coerceIn(0f, 1f)
}

/** Immutable frequency-band snapshots consumed by the artwork glow. */
internal object AudioVisualizerState {
    private const val BAR_COUNT = 32
    private val latest = AtomicReference(FloatArray(BAR_COUNT))
    fun snapshot(): FloatArray = latest.get().copyOf()
    fun copySnapshotInto(destination: FloatArray) {
        require(destination.size == BAR_COUNT)
        latest.get().copyInto(destination)
    }
    internal fun publish(values: FloatArray) { latest.set(values) }
    fun clear() { latest.set(FloatArray(BAR_COUNT)) }
}

/**
 * Transparent PCM observer using a bounded 1024-sample FFT and 512-sample hop.
 * The input samples are averaged to mono, Hann-windowed, and mapped to 32
 * nonlinearly spaced, low-frequency-weighted bands. No audio is retained beyond the ring.
 */
@UnstableApi
internal class VisualizerAudioProcessor : BaseAudioProcessor() {
    private companion object {
        const val FFT_SIZE = 1024
        const val HOP_SIZE = 512
        const val BAND_COUNT = 32
    }

    private val fft = Fft(FFT_SIZE)
    private val ring = FloatArray(FFT_SIZE)
    private val real = DoubleArray(FFT_SIZE)
    private val imaginary = DoubleArray(FFT_SIZE)
    private val window = DoubleArray(FFT_SIZE) { i ->
        0.5 - 0.5 * kotlin.math.cos(2.0 * Math.PI * i / (FFT_SIZE - 1))
    }
    // Assign each positive-frequency FFT bin to exactly one logarithmic band.
    // Edge-based ranges can collapse to duplicate integer bins at low frequencies.
    private val bandForBin = IntArray(FFT_SIZE / 2) { index ->
        val position = index.toDouble() / (FFT_SIZE / 2 - 1)
        (sqrt(position) * (BAND_COUNT - 1))
            .roundToInt().coerceIn(0, BAND_COUNT - 1)
    }
    // Reused on the audio thread to avoid two short-lived arrays per FFT hop.
    private val bandSums = DoubleArray(BAND_COUNT)
    private val bandCounts = IntArray(BAND_COUNT)

    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private var writeIndex = 0
    private var samplesSinceTransform = 0
    private var samplesSeen = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        channels = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        return if (
            (encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT) &&
            channels > 0 && inputAudioFormat.sampleRate > 0
        ) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val bytes = inputBuffer.remaining()
        val analysis = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frameCount = bytes / (channels * bytesPerSample)

        for (frame in 0 until frameCount) {
            var mono = 0f
            repeat(channels) {
                val sample = if (encoding == C.ENCODING_PCM_FLOAT) analysis.float
                    else analysis.short / 32768f
                mono += sample.coerceIn(-1f, 1f)
            }
            ring[writeIndex] = (mono / channels).coerceIn(-1f, 1f)
            writeIndex = (writeIndex + 1) % FFT_SIZE
            samplesSeen = (samplesSeen + 1).coerceAtMost(FFT_SIZE)
            samplesSinceTransform++
            if (samplesSeen >= FFT_SIZE && samplesSinceTransform >= HOP_SIZE) {
                samplesSinceTransform = 0
                publishSpectrum()
            }
        }

        // Keep playback bit-transparent: forward every original PCM byte unchanged.
        val output = replaceOutputBuffer(bytes)
        output.put(inputBuffer)
        output.flip()
    }

    private fun publishSpectrum() {
        for (i in 0 until FFT_SIZE) {
            val sample = ring[(writeIndex + i) % FFT_SIZE]
            real[i] = sample * window[i]
            imaginary[i] = 0.0
        }
        fft.transform(real, imaginary)

        bandSums.fill(0.0)
        bandCounts.fill(0)
        for (bin in 1..(FFT_SIZE / 2)) {
            val band = bandForBin[bin - 1]
            bandSums[band] += sqrt(real[bin] * real[bin] + imaginary[bin] * imaginary[bin])
            bandCounts[band]++
        }
        val bands = FloatArray(BAND_COUNT) { band ->
            val average = if (bandCounts[band] == 0) 0.0 else bandSums[band] / bandCounts[band]
            (sqrt(average) * 2.8).toFloat().coerceIn(0f, 1f)
        }
        AudioVisualizerState.publish(bands)
    }

    override fun onFlush() = resetAnalysis()

    override fun onReset() {
        channels = 0
        encoding = C.ENCODING_INVALID
        resetAnalysis()
    }

    private fun resetAnalysis() {
        ring.fill(0f)
        real.fill(0.0)
        imaginary.fill(0.0)
        writeIndex = 0
        samplesSinceTransform = 0
        samplesSeen = 0
        AudioVisualizerState.clear()
    }
}

/** Installs the passive PCM observer into the same sink used by ExoPlayer. */
@UnstableApi
internal class VisualizerRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    private val visualizerProcessor = VisualizerAudioProcessor()
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioOutputPlaybackParams: Boolean
    ): AudioSink = DefaultAudioSink.Builder(context)
        .setEnableFloatOutput(enableFloatOutput)
        .setAudioProcessors(arrayOf(visualizerProcessor))
        .build()
}
