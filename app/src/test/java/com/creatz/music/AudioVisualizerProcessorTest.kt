package com.creatz.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class AudioVisualizerProcessorTest {

    @Test
    fun pcm16IsPassedThroughAndProducesLevels() {
        val processor = VisualizerAudioProcessor()
        val format = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT)
        processor.configure(format)
        processor.flush()

        val input = ByteBuffer.allocateDirect(64 * 2 * 2).order(ByteOrder.nativeOrder())
        repeat(64) {
            input.putShort(16_384.toShort())
            input.putShort((-16_384).toShort())
        }
        input.flip()
        val expectedBytes = input.remaining()

        processor.queueInput(input)
        val output = processor.output

        assertEquals(expectedBytes, output.remaining())
        while (output.hasRemaining()) {
            assertEquals(16_384.toShort(), output.short)
            assertEquals((-16_384).toShort(), output.short)
        }
        assertTrue(AudioVisualizerState.snapshot().any { it > 0.45f })
    }

    @Test
    fun floatPcmIsPassedThroughAndProducesLevels() {
        val processor = VisualizerAudioProcessor()
        val format = AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_FLOAT)
        processor.configure(format)
        processor.flush()

        val input = ByteBuffer.allocateDirect(64 * 2 * 4).order(ByteOrder.nativeOrder())
        repeat(64) {
            input.putFloat(0.75f)
            input.putFloat(-0.75f)
        }
        input.flip()
        val expectedBytes = input.remaining()

        processor.queueInput(input)
        val output = processor.output

        assertEquals(expectedBytes, output.remaining())
        while (output.hasRemaining()) {
            assertEquals(0.75f, output.float, 0.0001f)
            assertEquals(-0.75f, output.float, 0.0001f)
        }
        assertTrue(AudioVisualizerState.snapshot().any { it > 0.70f })
    }
}
