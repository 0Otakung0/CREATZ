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
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Small immutable snapshots consumed by the Now Playing artwork glow.
 * Values are normalized frequency-band magnitudes in the range 0..1.
 */
internal object AudioVisualizerState {
    private const val BAR_COUNT = 32
    private val latest = AtomicReference(FloatArray(BAR_COUNT))

    fun snapshot(): FloatArray = latest.get().copyOf()

    internal fun publish(values: FloatArray) {
        latest.set(values)
    }

    fun clear() {
        latest.set(FloatArray(BAR_COUNT))
    }
}

/**
 * Transparent PCM observer with a bounded 1024-sample FFT window.
 * It averages channels to mono, applies a Hann window and publishes 32
 * logarithmically spaced frequency bands every 256 samples.
 */
@UnstableApi
internal class VisualizerAudioProcessor : BaseAudioProcessor() {
    private companion object {
        const val FFT_SIZE = 1024
        const val HOP_SIZE = 256
        const val BAND_COUNT = 32
    }

    private val fft = Fft(FFT_SIZE)
    private val ring = FloatArray(FFT_SIZE)
    private val real = DoubleArray(FFT_SIZE)
    private val imaginary = DoubleArray(FFT_SIZE)
    private val window = DoubleArray(FFT_SIZE) { i ->
        0.5 - 0.5 * kotlin.math.cos(2.0 * Math.PI * i / (FFT_SIZE - 1))
    }
    private val bandEdges = IntArray(BAND_COUNT + 1) { band ->
        val fraction = band.toDouble() / BAND_COUNT
        (1.0 * exp(ln((FFT_SIZE / 2.0).coerceAtLeast(2.0)) * fraction))
            .toInt().coerceIn(1, FFT_SIZE / 2)
    }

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
        val bytesPerFrame = channels * bytesPerSample
        val frameCount = bytes / bytesPerFrame

        for (frame in 0 until frameCount) {
            var mono = 0f
            repeat(channels) {
                val sample = if (encoding == C.ENCODING_PCM_FLOAT) {
                    analysis.float
                } else {
                    analysis.short / 32768f
                }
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

        // Pass the original PCM bytes through without modification.
        val output = replaceOutputBuffer(bytes)
        output.put(inputBuffer)
        output.flip()
    }

    private fun publishSpectrum() {
        // writeIndex points to the oldest sample after the ring has filled.
        for (i in 0 until FFT_SIZE) {
            val sample = ring[(writeIndex + i) % FFT_SIZE]
            real[i] = sample * window[i]
            imaginary[i] = 0.0
        }
        fft.transform(real, imaginary)

        val bands = FloatArray(BAND_COUNT)
        for (band in 0 until BAND_COUNT) {
            val start = bandEdges[band].coerceAtLeast(1)
            val end = bandEdges[band + 1].coerceAtLeast(start + 1).coerceAtMost(FFT_SIZE / 2)
            var sum = 0.0
            var count = 0
            for (bin in start until end) {
                val magnitude = sqrt(real[bin] * real[bin] + imaginary[bin] * imaginary[bin])
                sum += magnitude
                count++
            }
            val average = if (count == 0) 0.0 else sum / count
            // Hann-windowed FFT magnitude -> gentle perceptual compression.
            bands[band] = (sqrt(average) * 2.8).toFloat().coerceIn(0f, 1f)
        }
        AudioVisualizerState.publish(bands)
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        resetAnalysis()
    }

    override fun onReset() {
        channels = 0
        encoding = C.ENCODING_INVALID
        resetAnalysis()
    }

    private fun resetAnalysis() {
        ring.fill(0f)
        writeIndex = 0
        samplesSinceTransform = 0
        samplesSeen = 0
        real.fill(0.0)
        imaginary.fill(0.0)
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
    ): AudioSink {
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
            .setAudioProcessors(arrayOf(visualizerProcessor))
            .build()
    }
}
