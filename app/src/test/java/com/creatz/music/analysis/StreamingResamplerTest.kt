package com.creatz.music.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingResamplerTest {
    private fun resample(samples: FloatArray, chunkSize: Int): List<Float> {
        val resampler = StreamingResampler(11025)
        val output = mutableListOf<Float>()
        var offset = 0
        while (offset < samples.size) {
            val end = minOf(offset + chunkSize, samples.size)
            for (index in offset until end) {
                resampler.push(samples[index], 48000, { output.add(it) })
            }
            offset = end
        }
        return output
    }

    @Test fun outputCountIsStableAcrossDecoderChunkBoundaries() {
        val samples = FloatArray(48000) { index -> (index % 101) / 100f - 0.5f }

        val oneChunk = resample(samples, samples.size)
        val smallChunks = resample(samples, 997)

        assertEquals(11025, oneChunk.size)
        assertEquals(oneChunk.size, smallChunks.size)
        for (index in oneChunk.indices) {
            assertEquals(oneChunk[index], smallChunks[index], 0.000001f)
        }
    }

    @Test fun downsamplingPreservesConstantSignalLevel() {
        val output = resample(FloatArray(48000) { 0.25f }, 1024)

        assertEquals(11025, output.size)
        assertTrue(output.all { kotlin.math.abs(it - 0.25f) < 0.0001f })
    }
}
