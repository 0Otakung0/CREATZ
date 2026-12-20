package com.creatz.music.analysis

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Streaming mono resampler with fractional linear interpolation and a lightweight
 * two-pole low-pass before downsampling. State is retained across decoder buffers.
 */
internal class StreamingResampler(private val targetRate: Int) {
    private var phase = 0L
    private var previous = 0f
    private var hasPrevious = false
    private var sourceRate = 0
    private var alpha = 1f
    private var lowPass1 = 0f
    private var lowPass2 = 0f

    init {
        require(targetRate > 0) { "Target sample rate must be positive." }
    }

    fun push(sample: Float, sourceRate: Int, emit: (Float) -> Unit) {
        require(sourceRate > 0) { "Source sample rate must be positive." }
        var rateChanged = false
        if (this.sourceRate != sourceRate) {
            if (this.sourceRate > 0) {
                phase = (phase.toDouble() * sourceRate / this.sourceRate).toLong()
                    .coerceIn(0L, sourceRate.toLong() - 1L)
            }
            this.sourceRate = sourceRate
            rateChanged = true
            // A pair of one-pole stages gives inexpensive attenuation above the new Nyquist
            // frequency without allocating buffers or adding decoder-thread work spikes.
            val ratio = (targetRate.toDouble() / sourceRate).coerceAtMost(1.0)
            alpha = (1.0 - exp(-2.0 * PI * 0.45 * ratio)).toFloat().coerceIn(0.0f, 1.0f)
        }

        val filtered = if (sourceRate > targetRate) {
            // Prime the filter from the first sample (and after a rate change) to avoid
            // an artificial fade-in transient at the start of every decoded stream.
            if (!hasPrevious || rateChanged) {
                lowPass1 = sample
                lowPass2 = sample
            } else {
                lowPass1 += alpha * (sample - lowPass1)
                lowPass2 += alpha * (lowPass1 - lowPass2)
            }
            lowPass2
        } else {
            sample
        }

        if (!hasPrevious || rateChanged) {
            previous = filtered
            hasPrevious = true
        }

        val phaseBefore = phase
        var accumulated = phase + targetRate.toLong()
        var crossing = 1L
        while (accumulated >= sourceRate) {
            val fraction = ((crossing * sourceRate - phaseBefore).toDouble() / targetRate)
                .toFloat().coerceIn(0.0f, 1.0f)
            emit(previous + (filtered - previous) * fraction)
            accumulated -= sourceRate.toLong()
            crossing++
        }
        phase = accumulated
        previous = filtered
    }

    /** Exposed internally for deterministic DSP tests; no production allocation. */
    internal fun reset() {
        phase = 0L
        previous = 0f
        hasPrevious = false
        sourceRate = 0
        alpha = 1f
        lowPass1 = 0f
        lowPass2 = 0f
    }
}
