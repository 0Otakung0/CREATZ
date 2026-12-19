package com.creatz.music

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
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
}
