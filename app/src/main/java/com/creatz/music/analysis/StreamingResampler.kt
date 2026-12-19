package com.creatz.music.analysis

/**
 * Streaming zero-order-hold resampler for mono analysis PCM.
 *
 * The phase accumulator emits the correct average number of target samples even when
 * upsampling (targetRate > sourceRate); it keeps its fractional phase across decoder buffers.
 */
internal class StreamingResampler(private val targetRate: Int) {
    private var phase = 0L

    init {
        require(targetRate > 0) { "Target sample rate must be positive." }
    }

    fun push(sample: Float, sourceRate: Int, emit: (Float) -> Unit) {
        require(sourceRate > 0) { "Source sample rate must be positive." }
        phase += targetRate.toLong()
        while (phase >= sourceRate) {
            emit(sample)
            phase -= sourceRate.toLong()
        }
    }
}
