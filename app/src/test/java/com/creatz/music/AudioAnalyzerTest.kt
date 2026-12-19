package com.creatz.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class AudioAnalyzerTest {
    @Test
    fun fftPlacesBinCenteredSineAtExpectedFrequencyBin() {
        val size = 1024
        val expectedBin = 37
        val real = DoubleArray(size) { index -> sin(2.0 * PI * expectedBin * index / size) }
        val imaginary = DoubleArray(size)

        AudioAnalyzer.fftInPlace(real, imaginary)

        var peakBin = 1
        var peakEnergy = 0.0
        for (bin in 1 until size / 2) {
            val energy = real[bin] * real[bin] + imaginary[bin] * imaginary[bin]
            if (energy > peakEnergy) {
                peakEnergy = energy
                peakBin = bin
            }
        }
        assertEquals(expectedBin, peakBin)
        assertEquals(size.toDouble() * size / 4.0, peakEnergy, 0.001)
    }

    @Test
    fun fftImpulseHasFlatMagnitudeAcrossBins() {
        val size = 256
        val real = DoubleArray(size)
        val imaginary = DoubleArray(size)
        real[0] = 1.0

        AudioAnalyzer.fftInPlace(real, imaginary)

        for (bin in real.indices) {
            val magnitude = real[bin] * real[bin] + imaginary[bin] * imaginary[bin]
            assertEquals("Unexpected magnitude at bin $bin", 1.0, magnitude, 1e-9)
        }
    }

    @Test
    fun bpmDetectorDoesNotDoubleGenuineSlowTempo() {
        val expectedBpm = 70
        val samples = clickTrack(expectedBpm, seconds = 24)
        val detected = AudioAnalyzer.detectBpm(samples).first
        assertTrue("Expected about $expectedBpm BPM but detected $detected", kotlin.math.abs(expectedBpm - detected) <= 2)
    }

    @Test
    fun bpmDetectorDoesNotHalveGenuineFastTempo() {
        val expectedBpm = 180
        val samples = clickTrack(expectedBpm, seconds = 16)
        val detected = AudioAnalyzer.detectBpm(samples).first
        assertTrue("Expected about $expectedBpm BPM but detected $detected", kotlin.math.abs(expectedBpm - detected) <= 3)
    }

    private fun clickTrack(bpm: Int, seconds: Int): FloatArray {
        val sampleRate = 11025
        val samples = FloatArray(sampleRate * seconds)
        val interval = sampleRate * 60.0 / bpm
        var beat = 0
        while (beat * interval < samples.size) {
            val start = (beat * interval).toInt()
            // Keep each synthetic attack longer than the 256-sample RMS hop,
            // so the test measures tempo estimation rather than missed tiny clicks.
            for (i in 0 until minOf(sampleRate / 10, samples.size - start)) {
                samples[start + i] = (0.9 * kotlin.math.exp(-i / (sampleRate * 0.025))).toFloat()
            }
            beat++
        }
        return samples
    }
}
