package com.creatz.music.analysis

import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class BeatSenseIntegrationTest {
    @Test fun camelotMappingIncludesKnownKeys() {
        assertEquals("8A", KeyDetector.camelot(9, true))
        assertEquals("8B", KeyDetector.camelot(0, false))
    }

    @Test fun keyMatcherRecognisesReferenceMajorAndMinorProfiles() {
        val major = KeyDetector.matchKey(KeyDetector.MAJOR_PROFILE)
        val minor = KeyDetector.matchKey(KeyDetector.MINOR_PROFILE)

        assertEquals("C major", major.name)
        assertEquals("C minor", minor.name)
        assertTrue(major.confidence > 0.9)
        assertTrue(minor.confidence > 0.9)
    }

    @Test fun silentAudioDoesNotProduceTempoOrKeyEstimates() {
        val rate = 11025
        val silence = ShortArray(rate * 8)
        val keyDetector = KeyDetector(rate)
        val tempoDetector = TempoDetector(rate)

        keyDetector.feed(silence, silence.size)
        tempoDetector.feed(silence, silence.size)

        assertNull(keyDetector.estimate())
        assertNull(tempoDetector.estimate())
    }

    @Test fun tempoDetectorIsIndependentOfInputChunkBoundaries() {
        val rate = 11025
        val samples = ShortArray(rate * 10)
        for (beat in 0 until samples.size step rate / 2) {
            for (i in beat until minOf(beat + 180, samples.size)) {
                samples[i] = (12000.0 * (1.0 - (i - beat).toDouble() / 180.0)).toInt().toShort()
            }
        }

        val whole = TempoDetector(rate)
        whole.feed(samples, samples.size)

        val chunked = TempoDetector(rate)
        var offset = 0
        val chunks = intArrayOf(1, 127, 2048, 777, 4096, 31)
        var chunkIndex = 0
        while (offset < samples.size) {
            val count = minOf(chunks[chunkIndex++ % chunks.size], samples.size - offset)
            chunked.feed(samples.copyOfRange(offset, offset + count), count)
            offset += count
        }

        val wholeEstimate = whole.estimate(80.0, 160.0)!!
        val chunkedEstimate = chunked.estimate(80.0, 160.0)!!
        assertEquals(wholeEstimate.bpm, chunkedEstimate.bpm, 0.0001)
        assertEquals(wholeEstimate.confidence, chunkedEstimate.confidence, 0.0001)
        assertEquals(whole.framesAnalysed, chunked.framesAnalysed)
    }

    @Test fun keyDetectorIsIndependentOfInputChunkBoundaries() {
        val rate = 11025
        val samples = ShortArray(rate * 8) { index ->
            val t = index.toDouble() / rate
            val chord = sin(2.0 * PI * 261.63 * t) +
                sin(2.0 * PI * 329.63 * t) + sin(2.0 * PI * 392.00 * t)
            (chord * 7000.0).toInt().toShort()
        }

        val whole = KeyDetector(rate, 0.0)
        whole.feed(samples, samples.size)

        val chunked = KeyDetector(rate, 0.0)
        var offset = 0
        val chunks = intArrayOf(1, 257, 4093, 89, 2048)
        var chunkIndex = 0
        while (offset < samples.size) {
            val count = minOf(chunks[chunkIndex++ % chunks.size], samples.size - offset)
            chunked.feed(samples.copyOfRange(offset, offset + count), count)
            offset += count
        }

        val wholeEstimate = whole.estimate()!!
        val chunkedEstimate = chunked.estimate()!!
        assertEquals(wholeEstimate.tonic, chunkedEstimate.tonic)
        assertEquals(wholeEstimate.minor, chunkedEstimate.minor)
        assertEquals(wholeEstimate.correlation, chunkedEstimate.correlation, 0.000001)
    }

    @Test fun tempoDetectorPreservesDecimationAcrossOddInputChunks() {
        val rate = 48000
        val samples = ShortArray(rate * 10)
        for (beat in 0 until samples.size step rate / 2) {
            for (i in beat until minOf(beat + 720, samples.size)) {
                samples[i] = (12000.0 * (1.0 - (i - beat).toDouble() / 720.0)).toInt().toShort()
            }
        }

        val whole = TempoDetector(rate)
        whole.feed(samples, samples.size)
        val chunked = TempoDetector(rate)
        var offset = 0
        val chunks = intArrayOf(1, 127, 2049, 777, 4095, 31)
        var index = 0
        while (offset < samples.size) {
            val count = minOf(chunks[index++ % chunks.size], samples.size - offset)
            chunked.feed(samples.copyOfRange(offset, offset + count), count)
            offset += count
        }

        val a = whole.estimate(80.0, 160.0)!!
        val b = chunked.estimate(80.0, 160.0)!!
        assertEquals(a.bpm, b.bpm, 0.0001)
        assertEquals(a.confidence, b.confidence, 0.0001)
        assertEquals(120.0, b.bpm, 2.0)
    }

    @Test fun keyDetectorPreservesDecimationAcrossOddInputChunks() {
        val rate = 48000
        val samples = ShortArray(rate * 8) { index ->
            val t = index.toDouble() / rate
            val chord = sin(2.0 * PI * 261.63 * t) +
                sin(2.0 * PI * 329.63 * t) + sin(2.0 * PI * 392.00 * t)
            (chord * 7000.0).toInt().toShort()
        }

        val whole = KeyDetector(rate, 0.0)
        whole.feed(samples, samples.size)
        val chunked = KeyDetector(rate, 0.0)
        var offset = 0
        val chunks = intArrayOf(1, 257, 4093, 89, 2048)
        var index = 0
        while (offset < samples.size) {
            val count = minOf(chunks[index++ % chunks.size], samples.size - offset)
            chunked.feed(samples.copyOfRange(offset, offset + count), count)
            offset += count
        }

        val a = whole.estimate()!!
        val b = chunked.estimate()!!
        assertEquals(a.tonic, b.tonic)
        assertEquals(a.minor, b.minor)
        assertEquals(a.correlation, b.correlation, 0.000001)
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

    @Test fun upsamplingUsesLinearInterpolationBetweenSourceSamples() {
        val resampler = StreamingResampler(16000)
        val output = mutableListOf<Float>()
        resampler.push(0f, 8000) { output += it }
        resampler.push(1f, 8000) { output += it }
        assertEquals(4, output.size)
        assertEquals(0f, output[0], 0.0001f)
        assertEquals(0f, output[1], 0.0001f)
        assertEquals(0.5f, output[2], 0.0001f)
        assertEquals(1f, output[3], 0.0001f)
    }

    @Test fun downsamplingAttenuatesFrequenciesAboveTargetNyquist() {
        val sourceRate = 48000
        val targetRate = 11025
        val frequency = 10000.0
        val resampler = StreamingResampler(targetRate)
        var sumSquares = 0.0
        var count = 0
        repeat(sourceRate) { index ->
            val sample = sin(2.0 * PI * frequency * index / sourceRate).toFloat()
            resampler.push(sample, sourceRate) {
                sumSquares += it * it
                count++
            }
        }
        val rms = sqrt(sumSquares / count)
        assertTrue("Aliased high-frequency energy should be attenuated; RMS was $rms", rms < 0.2)
        assertEquals(targetRate, count)
    }
    @Test fun analysisComponentsRejectInvalidConfigurationInsteadOfFailingLater() {
        assertThrows(IllegalArgumentException::class.java) { TempoDetector(0) }
        assertThrows(IllegalArgumentException::class.java) { TempoDetector(11025, 0.0) }
        assertThrows(IllegalArgumentException::class.java) { KeyDetector(0) }
        assertThrows(IllegalArgumentException::class.java) { KeyDetector(11025, -1.0) }
        assertThrows(IllegalArgumentException::class.java) { TrackAnalyzer(0) }
        assertThrows(IllegalArgumentException::class.java) { TrackAnalyzer(11025, 160.0, 80.0) }
    }

    @Test fun tempoHelpersRejectInvalidRangesAndValues() {
        assertThrows(IllegalArgumentException::class.java) { TempoDetector.fold(0.0, 80.0, 160.0) }
        assertThrows(IllegalArgumentException::class.java) { TempoDetector.fold(120.0, 0.0, 160.0) }
        assertThrows(IllegalArgumentException::class.java) { TempoDetector(11025).estimate(160.0, 80.0) }
        val foldedDown = TempoDetector.fold(120.0, 100.0, 110.0)
        val foldedUp = TempoDetector.fold(90.0, 100.0, 110.0)
        assertTrue(foldedDown >= 100.0 && foldedDown < 110.0)
        assertTrue(foldedUp > 109.0 && foldedUp < 110.0)
    }

    @Test fun fftRejectsBuffersShorterThanItsConfiguredSize() {
        val fft = Fft(8)
        assertThrows(IllegalArgumentException::class.java) {
            fft.transform(DoubleArray(7), DoubleArray(8))
        }
    }

    @Test fun analysisRejectsUnsupportedSampleRatesAndInvalidChunkLengths() {
        assertThrows(IllegalArgumentException::class.java) { TempoDetector(7999) }
        assertThrows(IllegalArgumentException::class.java) { KeyDetector(7999) }
        assertThrows(IllegalArgumentException::class.java) { TrackAnalyzer(7999) }

        val pcm = ShortArray(4)
        assertThrows(IllegalArgumentException::class.java) { TempoDetector(11025).feed(pcm, 5) }
        assertThrows(IllegalArgumentException::class.java) { KeyDetector(11025).feed(pcm, 5) }
        assertThrows(IllegalArgumentException::class.java) { TrackAnalyzer(11025).feed(pcm, 5) }
    }

    @Test fun tempoDetectorRejectsUnreasonablyLargeAnalysisWindows() {
        assertThrows(IllegalArgumentException::class.java) { TempoDetector(11025, 121.0) }
    }

}
