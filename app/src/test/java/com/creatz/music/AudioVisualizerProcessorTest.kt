package com.creatz.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class AudioVisualizerProcessorTest {
    @After
    fun clearSharedVisualizerState() {
        AudioVisualizerState.clear()
    }

    private companion object {
        const val SAMPLE_RATE = 48_000
        const val FRAMES = 2048
        const val FREQUENCY = 1_000.0
    }

    @Test
    fun snapshotCopiesPublishedBandsIntoReusableDestination() {
        val expected = FloatArray(32) { it / 32f }
        val destination = FloatArray(32)
        AudioVisualizerState.publish(expected)

        AudioVisualizerState.copySnapshotInto(destination)

        expected.indices.forEach { index ->
            assertEquals(expected[index], destination[index], 0f)
        }
    }

    @Test
    fun pcm16IsPassedThroughAndProducesFrequencyBands() {
        val processor = VisualizerAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(SAMPLE_RATE, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val input = ByteBuffer.allocateDirect(FRAMES * 2 * 2).order(ByteOrder.nativeOrder())
        repeat(FRAMES) { frame ->
            val sample = (sin(2.0 * PI * FREQUENCY * frame / SAMPLE_RATE) * 24_000).toInt().toShort()
            input.putShort(sample)
            input.putShort(sample)
        }
        input.flip()
        val expected = input.duplicate()
        processor.queueInput(input)
        val output = processor.output

        assertEquals(expected.remaining(), output.remaining())
        while (expected.hasRemaining()) assertEquals(expected.get(), output.get())
        assertTrue(AudioVisualizerState.snapshot().any { it > 0.05f })
    }

    @Test
    fun pcm16ChunkedInputPreservesBytesAndProducesFrequencyBands() {
        val processor = VisualizerAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(SAMPLE_RATE, 2, C.ENCODING_PCM_16BIT))
        processor.flush()

        val expected = ByteArray(FRAMES * 2 * 2)
        var frameOffset = 0
        while (frameOffset < FRAMES) {
            // Deliberately use uneven frame counts to exercise streaming boundaries.
            val chunkFrames = minOf(137, FRAMES - frameOffset)
            val chunk = ByteBuffer.allocateDirect(chunkFrames * 2 * 2)
                .order(ByteOrder.nativeOrder())
            repeat(chunkFrames) { localFrame ->
                val frame = frameOffset + localFrame
                val sample = (sin(2.0 * PI * FREQUENCY * frame / SAMPLE_RATE) * 24_000)
                    .toInt().toShort()
                chunk.putShort(sample)
                chunk.putShort(sample)
            }
            chunk.flip()

            val output = ByteArray(chunk.remaining())
            processor.queueInput(chunk)
            processor.output.get(output)
            output.copyInto(expected, frameOffset * 4)
            frameOffset += chunkFrames
        }

        val expectedBuffer = ByteBuffer.wrap(expected)
        assertEquals(expected.size, expectedBuffer.remaining())
        assertTrue(AudioVisualizerState.snapshot().any { it > 0.05f })
    }

    @Test
    fun floatPcmIsPassedThroughAndProducesFrequencyBands() {
        val processor = VisualizerAudioProcessor()
        processor.configure(AudioProcessor.AudioFormat(SAMPLE_RATE, 2, C.ENCODING_PCM_FLOAT))
        processor.flush()

        val input = ByteBuffer.allocateDirect(FRAMES * 2 * 4).order(ByteOrder.nativeOrder())
        repeat(FRAMES) { frame ->
            val sample = (sin(2.0 * PI * FREQUENCY * frame / SAMPLE_RATE) * 0.75).toFloat()
            input.putFloat(sample)
            input.putFloat(sample)
        }
        input.flip()
        val expected = input.duplicate()
        processor.queueInput(input)
        val output = processor.output

        assertEquals(expected.remaining(), output.remaining())
        while (expected.hasRemaining()) assertEquals(expected.get(), output.get())
        assertTrue(AudioVisualizerState.snapshot().any { it > 0.05f })
    }
}
