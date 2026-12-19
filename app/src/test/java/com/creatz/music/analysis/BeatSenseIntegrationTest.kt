package com.creatz.music.analysis

import org.junit.Assert.assertEquals
import org.junit.Test

class BeatSenseIntegrationTest {
    @Test fun camelotMappingIncludesKnownKeys() {
        assertEquals("8A", KeyDetector.camelot(9, true))
        assertEquals("8B", KeyDetector.camelot(0, false))
    }
    @Test fun tempoDetectorFindsSynthetic120BpmPulse() {
        val rate = 11025
        val detector = TempoDetector(rate)
        val samples = ShortArray(rate * 10)
        for (beat in 0 until samples.size step rate / 2) {
            for (i in beat until minOf(beat + 180, samples.size)) {
                samples[i] = (12000.0 * (1.0 - (i - beat).toDouble() / 180.0)).toInt().toShort()
            }
        }
        var offset = 0
        while (offset < samples.size) {
            val count = minOf(4096, samples.size - offset)
            detector.feed(samples.copyOfRange(offset, offset + count), count)
            offset += count
        }
        assertEquals(120.0, detector.estimate(80.0, 160.0)!!.bpm, 2.0)
    }
    @Test fun streamingResamplerUpsamplesWithoutDroppingOutputSamples() {
        val targetRate = 11025
        val sourceRate = 8000
        val resampler = StreamingResampler(targetRate)
        var outputCount = 0
        repeat(sourceRate) { resampler.push(0.25f, sourceRate) { outputCount++ } }
        assertEquals(targetRate, outputCount)
    }

    @Test fun streamingResamplerDownsamplesAcrossArbitraryChunks() {
        val targetRate = 11025
        val sourceRate = 48000
        val resampler = StreamingResampler(targetRate)
        var outputCount = 0
        for (chunkSize in intArrayOf(1234, 10000, 20000, 16766)) {
            repeat(chunkSize) { resampler.push(-0.25f, sourceRate) { outputCount++ } }
        }
        assertEquals(targetRate, outputCount)
    }

}
