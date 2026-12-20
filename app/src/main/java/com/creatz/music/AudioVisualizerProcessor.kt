package com.creatz.music

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.ceil

/**
 * Small, allocation-bounded snapshot consumed by the Now Playing UI.
 * Values are normalized peak levels in the range 0..1.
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
 * Observes decoded PCM16 while passing the exact samples through unchanged.
 * Analysis is deliberately limited to 32 peak buckets per decoder buffer.
 */
@UnstableApi
internal class VisualizerAudioProcessor : BaseAudioProcessor() {
    private var channels = 0
    private var encoding = C.ENCODING_INVALID

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        channels = inputAudioFormat.channelCount
        encoding = inputAudioFormat.encoding
        return if (
            (encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT) &&
            channels > 0 &&
            inputAudioFormat.sampleRate > 0
        ) {
            inputAudioFormat
        } else {
            AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        val bytes = inputBuffer.remaining()
        val analysisBuffer = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        val bytesPerFrame = channels * 2
        val frameCount = bytes / bytesPerFrame
        if (frameCount > 0) {
            val bars = FloatArray(32)
            val framesPerBar = ceil(frameCount / 32.0).toInt().coerceAtLeast(1)
            for (frame in 0 until frameCount) {
                var channelLevel = 0f
                repeat(channels) {
                    channelLevel += abs(analysisBuffer.short / 32768f)
                }
                val level = channelLevel / channels
                val bucket = (frame / framesPerBar).coerceAtMost(bars.lastIndex)
                if (level > bars[bucket]) bars[bucket] = level
            }
            AudioVisualizerState.publish(bars)
        }

        // The processor is transparent: copy all bytes unchanged to Media3 output.
        val output = replaceOutputBuffer(bytes)
        output.put(inputBuffer)
        output.flip()
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        AudioVisualizerState.clear()
    }

    override fun onReset() {
        channels = 0
        encoding = C.ENCODING_INVALID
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
