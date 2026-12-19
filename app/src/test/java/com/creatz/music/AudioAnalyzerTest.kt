package com.creatz.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin\nimport kotlin.math.pow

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

    @Test
    fun keyDetectorRecognizesMajorProgressionWithPositiveTuningOffset() {
        val result = AudioAnalyzer.detectKey(chordProgression(minor = false, tuningCents = 30))
        assertEquals("Expected C major root", 0, result.first)
        assertTrue("Expected major mode but detected minor", result.second)
    }

    @Test
    fun keyDetectorRecognizesMinorProgressionWithNegativeTuningOffset() {
        val result = AudioAnalyzer.detectKey(chordProgression(minor = true, tuningCents = -30))
        assertEquals("Expected A minor root", 9, result.first)
        assertTrue("Expected minor mode but detected major", !result.second)
    }

    private fun chordProgression(minor: Boolean, tuningCents: Double): FloatArray {
        val sampleRate = 11025
        val secondsPerChord = 3
        val samples = FloatArray(sampleRate * secondsPerChord * 4)
        val chords = if (minor) {
            arrayOf(intArrayOf(9, 0, 4), intArrayOf(2, 5, 9), intArrayOf(4, 7, 11), intArrayOf(9, 0, 4))
        } else {
            arrayOf(intArrayOf(0, 4, 7), intArrayOf(5, 9, 0), intArrayOf(7, 11, 2), intArrayOf(0, 4, 7))
        }
        val tuningRatio = 2.0.pow(tuningCents / 1200.0)
        for (sample in samples.indices) {
            val chordIndex = (sample / (sampleRate * secondsPerChord)).coerceAtMost(3)
            val time = sample.toDouble() / sampleRate
            var value = 0.0
            for (semitone in chords[chordIndex]) {
                val midi = 48 + semitone
                val fundamental = 440.0 * 2.0.pow((midi - 69) / 12.0) * tuningRatio
                for (harmonic in 1..4) {
                    value += sin(2.0 * PI * fundamental * harmonic * time) / (harmonic * harmonic)
                }
            }
            samples[sample] = (value * 0.12).toFloat()
        }
        return samples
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
