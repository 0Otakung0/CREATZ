package com.creatz.music

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

data class LyricLine(
    val startMs: Long?,
    val text: String
)

object LyricsParser {
    fun parse(content: String, format: String): List<LyricLine> {
        if (content.isBlank()) return emptyList()
        return runCatching {
            when (format.uppercase()) {
                "LRC" -> parseLrc(content)
                "QRC" -> parseQrc(content)
                "TTML", "TTLM" -> parseTtml(content)
                else -> parsePlainText(content)
            }
        }.getOrElse { parsePlainText(content) }
    }

    private fun parsePlainText(content: String): List<LyricLine> =
        content.lineSequence()
            .map { it.trimEnd() }
            .filter { it.isNotBlank() }
            .map { LyricLine(null, it) }
            .toList()

    /**
     * QRC stores line timestamps like LRC and may add inline word timing tags.
     * The current player model is line-based, so preserve line timing and strip
     * word tags cleanly rather than displaying raw timing markup.
     */
    private fun parseQrc(content: String): List<LyricLine> {
        // QQ-style QRC uses [offsetMs,durationMs] at the start of each line,
        // while some exporters use the familiar LRC [mm:ss.xx] timestamp.
        // Keep both variants supported so importing one does not break the other.
        val qrcHeader = Regex("""^\s*\[(\d+)\s*,\s*\d+\](.*)$""")
        val wordTiming = Regex("""<[^>]*>""")
        val parsed = mutableListOf<LyricLine>()

        content.lineSequence().forEach { rawLine ->
            val match = qrcHeader.matchEntire(rawLine)
            if (match != null) {
                val startMs = match.groupValues[1].toLongOrNull()
                val text = match.groupValues[2].replace(wordTiming, "").trim()
                if (startMs != null && text.isNotBlank()) {
                    parsed += LyricLine(startMs.coerceAtLeast(0L), text)
                }
            } else {
                parsed += parseLrc(rawLine.replace(wordTiming, ""))
            }
        }
        return parsed.sortedBy { it.startMs ?: Long.MAX_VALUE }
    }

    private fun parseLrc(content: String): List<LyricLine> {
        val timestamp = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
        return content.lineSequence().flatMap { rawLine ->
            val matches = timestamp.findAll(rawLine).toList()
            if (matches.isEmpty()) {
                emptyList()
            } else {
                val lyric = rawLine.substring(matches.last().range.last + 1).trim()
                matches.flatMap { match ->
                    val minutes = match.groupValues[1].toLongOrNull() ?: return@flatMap emptyList()
                    val seconds = match.groupValues[2].toLongOrNull() ?: return@flatMap emptyList()
                    if (seconds !in 0L..59L) return@flatMap emptyList()
                    val fraction = match.groupValues[3]
                    val millis = when (fraction.length) {
                        1 -> (fraction.toLongOrNull() ?: 0L) * 100L
                        2 -> (fraction.toLongOrNull() ?: 0L) * 10L
                        3 -> fraction.toLongOrNull() ?: 0L
                        else -> 0L
                    }
                    val timestamp = runCatching {
                        Math.addExact(
                            Math.multiplyExact(Math.addExact(Math.multiplyExact(minutes, 60L), seconds), 1000L),
                            millis
                        )
                    }.getOrNull() ?: return@flatMap emptyList()
                    listOf(LyricLine(timestamp, lyric))
                }
            }
        }.sortedBy { it.startMs ?: Long.MAX_VALUE }.toList()
    }

    private fun parseTtml(content: String): List<LyricLine> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(content))
        val lines = mutableListOf<LyricLine>()
        var inParagraph = false
        var paragraphStart: Long? = null
        var paragraphEnd: Long? = null
        var paragraphText = StringBuilder()

        fun attribute(localName: String): String? {
            for (index in 0 until parser.attributeCount) {
                if (parser.getAttributeName(index).substringAfter(':').equals(localName, ignoreCase = true)) {
                    return parser.getAttributeValue(index)
                }
            }
            return null
        }

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tagName = parser.name.substringAfter(':')
                    if (inParagraph && tagName.equals("br", ignoreCase = true)) paragraphText.append('\n')
                    if (tagName.equals("p", ignoreCase = true)) {
                        inParagraph = true
                        paragraphStart = parseTtmlTime(attribute("begin"))
                        paragraphEnd = parseTtmlTime(attribute("end"))
                            ?: parseTtmlTime(attribute("dur"))?.let { duration ->
                                paragraphStart?.plus(duration)
                            }
                        paragraphText = StringBuilder()
                    }
                }
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                    if (inParagraph) paragraphText.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.substringAfter(':').equals("p", ignoreCase = true) && inParagraph) {
                        val text = paragraphText.toString().replace("\r\n", "\n")
                            .lines().map { it.replace(Regex("[\\t ]+"), " ").trim() }
                            .filter { it.isNotEmpty() }.joinToString("\n")
                        if (text.isNotBlank()) lines += LyricLine(paragraphStart, text)
                        inParagraph = false
                        paragraphStart = null
                        paragraphEnd = null
                    }
                }
            }
            event = parser.next()
        }
        return lines.sortedWith(compareBy { it.startMs ?: Long.MAX_VALUE })
    }

    private fun parseTtmlTime(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        val input = value.trim()
        val clock = Regex("""(?:(\d+):)?(\d{1,2}):(\d{2})(?:\.(\d+))?""").matchEntire(input)
        if (clock != null) {
            val hasHours = clock.groupValues[1].isNotEmpty()
            val hours = clock.groupValues[1].toLongOrNull() ?: 0L
            val minutes = clock.groupValues[2].toLongOrNull() ?: 0L
            val seconds = clock.groupValues[3].toLongOrNull() ?: 0L
            if (seconds !in 0L..59L || (hasHours && minutes !in 0L..59L)) return null
            val fraction = clock.groupValues[4]
            val fractionMs = when {
                fraction.isEmpty() -> 0L
                fraction.length >= 3 -> fraction.take(3).toLongOrNull() ?: 0L
                fraction.length == 2 -> (fraction.toLongOrNull() ?: 0L) * 10L
                else -> (fraction.toLongOrNull() ?: 0L) * 100L
            }
            return runCatching {
                Math.addExact(
                    Math.multiplyExact(Math.addExact(Math.multiplyExact(Math.addExact(Math.multiplyExact(hours, 60L), minutes), 60L), seconds), 1000L),
                    fractionMs
                )
            }.getOrNull()
        }
        val offset = Regex("""(\d+(?:\.\d+)?)(ms|s)""", RegexOption.IGNORE_CASE).matchEntire(input)
            ?: return null
        val amount = offset.groupValues[1].toDoubleOrNull() ?: return null
        return (if (offset.groupValues[2].equals("ms", true)) amount else amount * 1000.0)
            .toLong().coerceAtLeast(0L)
    }
}
