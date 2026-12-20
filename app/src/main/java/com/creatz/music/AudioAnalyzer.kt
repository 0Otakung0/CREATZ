package com.creatz.music

import android.content.Context
import android.media.MediaCodec
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.creatz.music.analysis.TrackAnalyzer
import com.creatz.music.analysis.StreamingResampler
import java.nio.ByteOrder

data class AudioAnalysisResult(
    val key: String, val mode: String, val bpm: Int,
    val keyConfidence: Int, val bpmConfidence: Int, val camelot: String = ""
) { val keyLabel: String get() = "$key $mode" }

/** Offline BeatSense analysis using bounded PCM chunks; decoded tracks are not retained in memory. */
object AudioAnalyzer {
    private const val TARGET_RATE = 11025
    private const val MAX_ANALYSIS_SECONDS = 12 * 60

    fun analyze(context: Context, uri: Uri): AudioAnalysisResult {
        val analyzer = TrackAnalyzer(TARGET_RATE)
        var pcm = ShortArray(0)
        val decoded = decodeMono(context, uri) { samples, count ->
            if (pcm.size < count) pcm = ShortArray(count)
            for (i in 0 until count) pcm[i] = (samples[i] * 32767f).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            analyzer.feed(pcm, count)
        }
        require(decoded >= TARGET_RATE * 8) { "Please choose an audio file at least 8 seconds long." }
        val result = analyzer.result()
        val tempo = result.bpm ?: error("Could not find a reliable tempo in this audio.")
        val key = result.key ?: error("Could not estimate the musical key in this audio.")
        val parts = key.name.split(' ')
        return AudioAnalysisResult(
            key = parts.firstOrNull() ?: "Unknown",
            mode = if (key.minor) "Minor" else "Major",
            bpm = tempo.toInt(),
            keyConfidence = (key.confidence * 100).toInt().coerceIn(0, 100),
            bpmConfidence = (result.confidence * 100).toInt().coerceIn(0, 100),
            camelot = key.camelot
        )
    }

    /** Stream decoder output and resample with a phase accumulator to avoid per-buffer drift. */
    private fun decodeMono(context: Context, uri: Uri, onSamples: (FloatArray, Int) -> Unit): Int {
        val extractor = MediaExtractor()
        var total = 0
        try {
            extractor.setDataSource(context, uri, null)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = i; format = candidate; break
                }
            }
            require(track >= 0 && format != null) { "No supported audio track was found." }
            extractor.selectTrack(track)
            val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            try {
                codec.configure(format, null, null, 0); codec.start()
                val info = MediaCodec.BufferInfo()
                var inputDone = false; var outputDone = false
                var sourceRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
                val resampler = StreamingResampler(TARGET_RATE)
                var monoBuffer = FloatArray(0)
                while (!outputDone) {
                    if (!inputDone) {
                        val inputIndex = codec.dequeueInputBuffer(10000)
                        if (inputIndex >= 0) {
                            val input = codec.getInputBuffer(inputIndex)!!
                            input.clear()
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
                    when (val out = codec.dequeueOutputBuffer(info, 10000)) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            sourceRate = codec.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = codec.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            val outputFormat = codec.outputFormat
                            pcmEncoding = if (outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            } else {
                                AudioFormat.ENCODING_PCM_16BIT
                            }
                        }
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        else -> if (out >= 0) {
                            val output = codec.getOutputBuffer(out)
                            if (output != null && info.size > 0) {
                                output.position(info.offset); output.limit(info.offset + info.size)
                                val buffer = output.slice().order(ByteOrder.LITTLE_ENDIAN)
                                require(sourceRate > 0 && channels > 0) { "Invalid decoded audio format." }
                                val bytesPerSample = when (pcmEncoding) {
                                    AudioFormat.ENCODING_PCM_16BIT -> 2
                                    AudioFormat.ENCODING_PCM_FLOAT -> 4
                                    else -> error("Unsupported decoded PCM encoding: $pcmEncoding")
                                }
                                val bytesPerFrame = bytesPerSample * channels
                                require(info.size % bytesPerFrame == 0) {
                                    "Decoded audio contains an incomplete PCM frame."
                                }
                                val frameCount = info.size / bytesPerFrame
                                val capacity = ((frameCount.toLong() * TARGET_RATE + sourceRate - 1) / sourceRate + 1)
                                    .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                                if (monoBuffer.size < capacity) monoBuffer = FloatArray(capacity)
                                val mono = monoBuffer
                                var written = 0
                                while (buffer.remaining() >= bytesPerFrame) {
                                    var sum = 0f
                                    repeat(channels) {
                                        val sample = when (pcmEncoding) {
                                            AudioFormat.ENCODING_PCM_16BIT -> buffer.short / 32768f
                                            AudioFormat.ENCODING_PCM_FLOAT -> buffer.float
                                            else -> error("Unsupported decoded PCM encoding: $pcmEncoding")
                                        }
                                        sum += sample.takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
                                    }
                                    resampler.push(sum / channels, sourceRate) { sample ->
                                        mono[written++] = sample
                                    }
                                }
                                if (written > 0) {
                                    onSamples(mono, written); total += written
                                    require(total <= TARGET_RATE * MAX_ANALYSIS_SECONDS) {
                                        "Audio is longer than the 12-minute analysis limit."
                                    }
                                }
                            }
                            outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            codec.releaseOutputBuffer(out, false)
                        }
                    }
                }
            } finally {
                runCatching { codec.stop() }; codec.release()
            }
        } finally { extractor.release() }
        return total
    }
}
