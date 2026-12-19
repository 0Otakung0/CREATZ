package com.creatz.music

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class AudioAnalysisResult(
    val key: String,
    val mode: String,
    val bpm: Int,
    val keyConfidence: Int,
    val bpmConfidence: Int
) {
    val keyLabel: String get() = "$key $mode"
}

/**
 * Offline audio analysis. Decodes the selected audio track with Android's
 * platform codec, then estimates tempo from the onset envelope and key from
 * a chroma profile. Results are estimates, not guaranteed ground truth.
 */
object AudioAnalyzer {
    private const val TARGET_RATE = 11025
    private val noteNames = arrayOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
    private val majorProfile = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
    private val minorProfile = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)

    fun analyze(context: Context, uri: Uri): AudioAnalysisResult {
        val samples = decodeMono(context, uri)
        require(samples.size >= TARGET_RATE * 8) { "Please choose an audio file at least 8 seconds long." }
        val bpmResult = detectBpm(samples)
        val keyResult = detectKey(samples)
        return AudioAnalysisResult(
            key = noteNames[keyResult.first],
            mode = if (keyResult.second) "Major" else "Minor",
            bpm = bpmResult.first,
            keyConfidence = keyResult.third,
            bpmConfidence = bpmResult.second
        )
    }

    private fun decodeMono(context: Context, uri: Uri): FloatArray {
        val extractor = MediaExtractor()
        val chunks = ArrayList<FloatArray>()
        var total = 0
        try {
            extractor.setDataSource(context, uri, null)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = i
                    format = candidate
                    break
                }
            }
            require(track >= 0 && format != null) { "No supported audio track was found." }
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val codec = MediaCodec.createDecoderByType(mime)
            try {
                codec.configure(format, null, null, 0)
                codec.start()
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                var sourceRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var sourceFrameIndex = 0L
                var nextTargetPosition = 0.0
                var previousMono = 0f
                while (!outputDone) {
                    if (!inputDone) {
                        val inputIndex = codec.dequeueInputBuffer(10000)
                        if (inputIndex >= 0) {
                            val input = codec.getInputBuffer(inputIndex)!!
                            val size = extractor.readSampleData(input, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(inputIndex, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    when (val outputIndex = codec.dequeueOutputBuffer(info, 10000)) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFormat = codec.outputFormat
                            sourceRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        else -> if (outputIndex >= 0) {
                            val output = codec.getOutputBuffer(outputIndex)
                            if (output != null && info.size > 0) {
                                output.position(info.offset)
                                output.limit(info.offset + info.size)
                                val buffer = output.slice().order(ByteOrder.LITTLE_ENDIAN)
                                val safeChannels = max(1, channels)
                                val frameCount = info.size / (2 * safeChannels)
                                val estimatedOutput = (frameCount.toDouble() * TARGET_RATE / sourceRate.coerceAtLeast(1)).toInt() + 2
                                val resampled = FloatArray(estimatedOutput.coerceAtLeast(1))
                                var write = 0
                                repeat(frameCount) {
                                    var sum = 0f
                                    repeat(safeChannels) { sum += buffer.short.toFloat() / 32768f }
                                    val currentMono = sum / safeChannels
                                    while (nextTargetPosition <= sourceFrameIndex.toDouble() && write < resampled.size) {
                                        val fraction = if (sourceFrameIndex == 0L) 0.0 else
                                            (nextTargetPosition - (sourceFrameIndex - 1).toDouble()).coerceIn(0.0, 1.0)
                                        val interpolated = previousMono + (currentMono - previousMono) * fraction.toFloat()
                                        resampled[write++] = interpolated
                                        nextTargetPosition += sourceRate.toDouble() / TARGET_RATE
                                    }
                                    previousMono = currentMono
                                    sourceFrameIndex++
                                }
                                if (write > 0) {
                                    val trimmed = resampled.copyOf(write)
                                    chunks.add(trimmed)
                                    total += trimmed.size
                                    require(total <= TARGET_RATE * 60 * 12) { "Audio is longer than the 12-minute analysis limit." }
                                }
                            }
                            outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            codec.releaseOutputBuffer(outputIndex, false)
                        }
                    }
                }
            } finally {
                runCatching { codec.stop() }
                codec.release()
            }
        } finally {
            extractor.release()
        }
        return FloatArray(total).also { result ->
            var offset = 0
            chunks.forEach { chunk -> chunk.copyInto(result, offset); offset += chunk.size }
        }
    }

    private fun detectBpm(samples: FloatArray): Pair<Int, Int> {
        val hop = 256
        val frameCount = samples.size / hop
        require(frameCount >= 8) { "Not enough audio data to estimate tempo." }

        // RMS onset envelope: positive energy changes emphasize attacks over sustained notes.
        val rms = DoubleArray(frameCount)
        for (frame in 0 until frameCount) {
            val start = frame * hop
            val end = min(start + hop, samples.size)
            var energy = 0.0
            for (i in start until end) {
                val value = samples[i].toDouble()
                energy += value * value
            }
            rms[frame] = sqrt(energy / (end - start).coerceAtLeast(1))
        }

        val envelope = DoubleArray(frameCount)
        var mean = 0.0
        for (i in 1 until frameCount) {
            // Blend the current rise with a small amount of local RMS to reduce isolated codec spikes.
            val onset = max(0.0, rms[i] - rms[i - 1])
            envelope[i] = onset
            mean += onset
        }
        mean /= frameCount.coerceAtLeast(1)
        var variance = 0.0
        for (i in envelope.indices) {
            envelope[i] = max(0.0, envelope[i] - mean * 0.5)
            variance += envelope[i] * envelope[i]
        }
        if (variance <= 1e-12) return 0 to 0

        val minLag = (60.0 * TARGET_RATE / (hop * 200.0)).toInt().coerceAtLeast(1)
        val maxLag = (60.0 * TARGET_RATE / (hop * 60.0)).toInt().coerceAtMost(frameCount / 2)
        if (maxLag <= minLag) return 0 to 0

        val correlations = DoubleArray(maxLag + 1)
        for (lag in minLag..maxLag) {
            var cross = 0.0
            var leftEnergy = 0.0
            var rightEnergy = 0.0
            for (i in 0 until frameCount - lag) {
                val a = envelope[i]
                val b = envelope[i + lag]
                cross += a * b
                leftEnergy += a * a
                rightEnergy += b * b
            }
            val denominator = sqrt(leftEnergy * rightEnergy)
            correlations[lag] = if (denominator > 1e-12) cross / denominator else 0.0
        }

        var bestLag = minLag
        var best = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            if (correlations[lag] > best) {
                best = correlations[lag]
                bestLag = lag
            }
        }
        if (best <= 0.0) return 0 to 0

        // Parabolic interpolation around the peak gives finer tempo resolution than integer-hop lags.
        val left = correlations.getOrElse(bestLag - 1) { correlations[bestLag] }
        val center = correlations[bestLag]
        val right = correlations.getOrElse(bestLag + 1) { correlations[bestLag] }
        val curvature = left - 2.0 * center + right
        val adjustment = if (kotlin.math.abs(curvature) > 1e-12) {
            (0.5 * (left - right) / curvature).coerceIn(-0.5, 0.5)
        } else 0.0
        val refinedLag = bestLag + adjustment
        val rawBpm = 60.0 * TARGET_RATE / (refinedLag * hop)
        val normalizedBpm = when {
            rawBpm < 75.0 -> rawBpm * 2.0
            rawBpm > 150.0 -> rawBpm / 2.0
            else -> rawBpm
        }.coerceIn(60.0, 200.0)

        // Confidence compares the selected peak with other distinct local peaks, not adjacent bins.
        var secondPeak = 0.0
        for (lag in minLag..maxLag) {
            val value = correlations[lag]
            val isLocalPeak = value >= correlations.getOrElse(lag - 1) { Double.NEGATIVE_INFINITY } &&
                value >= correlations.getOrElse(lag + 1) { Double.NEGATIVE_INFINITY }
            if (isLocalPeak && kotlin.math.abs(lag - bestLag) > 2 && value > secondPeak) secondPeak = value
        }
        val confidence = (((best - secondPeak) / best) * 100.0).toInt().coerceIn(0, 100)
        return normalizedBpm.toInt() to confidence
    }

    private fun detectKey(samples: FloatArray): Triple<Int, Boolean, Int> {
        // Longer windows improve low-frequency resolution. Evenly spaced windows cover the
        // whole track instead of analyzing only its intro. A fixed frame budget keeps
        // processing predictable even for long recordings.
        val windowSize = 8192
        if (samples.size < windowSize) throw IllegalArgumentException("Not enough audio data to estimate the key.")
        val maxStart = samples.size - windowSize
        val analysisSpan = maxStart
        val frameCount = min(32, (analysisSpan / windowSize + 1).coerceAtLeast(1))
        val hann = DoubleArray(windowSize) { i ->
            0.5 - 0.5 * cos(2.0 * PI * i / (windowSize - 1))
        }
        val frequencies = DoubleArray(60)
        val coefficients = DoubleArray(60)
        val weights = DoubleArray(60)
        for (octave in 0 until 5) {
            for (note in 0 until 12) {
                val index = octave * 12 + note
                val midi = 36 + note + octave * 12 // C2 through B6
                val frequency = 440.0 * 2.0.pow((midi - 69) / 12.0)
                frequencies[index] = frequency
                coefficients[index] = 2.0 * cos(2.0 * PI * frequency / TARGET_RATE)
                weights[index] = 1.0 / (1.0 + octave * 0.12)
            }
        }

        val chroma = DoubleArray(12)
        var validFrames = 0
        for (frame in 0 until frameCount) {
            val start = if (frameCount == 1) 0 else (frame.toLong() * analysisSpan / (frameCount - 1)).toInt()
            val spectrum = DoubleArray(12)
            for (index in frequencies.indices) {
                val energy = goertzel(samples, start, windowSize, hann, coefficients[index])
                spectrum[index % 12] += energy * weights[index]
            }
            val total = spectrum.sum()
            if (total > 1e-12) {
                for (note in 0 until 12) chroma[note] += spectrum[note] / total
                validFrames++
            }
        }
        require(validFrames > 0) { "Not enough tonal content to estimate the key." }

        // Normalize chroma and use centered cosine similarity against major/minor key profiles.
        val average = DoubleArray(12) { chroma[it] / validFrames }
        val chromaMean = average.average()
        val centeredChroma = DoubleArray(12) { average[it] - chromaMean }
        val chromaNorm = sqrt(centeredChroma.sumOf { it * it })
        if (chromaNorm <= 1e-12) return Triple(0, true, 0)

        var bestScore = Double.NEGATIVE_INFINITY
        var runnerUp = Double.NEGATIVE_INFINITY
        var bestRoot = 0
        var bestMajor = true
        for (root in 0 until 12) {
            for (major in listOf(true, false)) {
                val profile = if (major) majorProfile else minorProfile
                val profileMean = profile.average()
                var dot = 0.0
                var profileEnergy = 0.0
                for (i in 0 until 12) {
                    val value = profile[i] - profileMean
                    dot += centeredChroma[(i + root) % 12] * value
                    profileEnergy += value * value
                }
                val score = if (profileEnergy > 1e-12) dot / (chromaNorm * sqrt(profileEnergy)) else -1.0
                if (score > bestScore) {
                    runnerUp = bestScore
                    bestScore = score
                    bestRoot = root
                    bestMajor = major
                } else if (score > runnerUp) {
                    runnerUp = score
                }
            }
        }
        val confidence = (((bestScore - runnerUp).coerceAtLeast(0.0)) * 100.0).toInt().coerceIn(0, 100)
        return Triple(bestRoot, bestMajor, confidence)
    }

    private fun goertzel(
        data: FloatArray,
        offset: Int,
        size: Int,
        window: DoubleArray,
        coefficient: Double
    ): Double {
        var q1 = 0.0
        var q2 = 0.0
        for (i in 0 until size) {
            val q0 = data[offset + i] * window[i] + coefficient * q1 - q2
            q2 = q1
            q1 = q0
        }
        return max(0.0, q1 * q1 + q2 * q2 - coefficient * q1 * q2)
    }

    private fun Double.pow(power: Double): Double = kotlin.math.exp(ln(this) * power)
}
