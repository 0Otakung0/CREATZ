package com.creatz.music

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsParserTest {
    @Test fun qrcKeepsLineTimestampsAndRemovesInlineWordTiming() {
        val content = """
            [00:01.20]<00:01.20,00:00.30>Hello <00:01.50,00:00.40>world
            [00:02.00]<00:02.00,00:00.50>Second line
        """.trimIndent()

        val lines = LyricsParser.parse(content, "QRC")

        assertEquals(2, lines.size)
        assertEquals(1200L, lines[0].startMs)
        assertEquals("Hello world", lines[0].text)
        assertEquals(2000L, lines[1].startMs)
        assertEquals("Second line", lines[1].text)
    }

    @Test fun qrcMetadataLinesAreIgnored() {
        val content = "[ti:Example]\n[ar:Artist]\n[00:03.00]<00:03.00,00:00.40>Lyric"
        val lines = LyricsParser.parse(content, "QRC")
        assertEquals(1, lines.size)
        assertEquals(3000L, lines.single().startMs)
        assertEquals("Lyric", lines.single().text)
    }

    @Test fun qrcSupportsMillisecondOffsetAndDurationHeaders() {
        val content = """
            [1200,1800]<1200,300,0>Hello <1500,400,0>world
            [2000,900]<2000,500,0>Second line
            [ti:Ignored metadata]
        """.trimIndent()

        val lines = LyricsParser.parse(content, "QRC")

        assertEquals(2, lines.size)
        assertEquals(1200L, lines[0].startMs)
        assertEquals("Hello world", lines[0].text)
        assertEquals(2000L, lines[1].startMs)
        assertEquals("Second line", lines[1].text)
    }

    @Test fun qrcStillSupportsLrcStyleTimestampHeaders() {
        val content = "[00:01.20]<00:01.20,00:00.30>Hello"
        val lines = LyricsParser.parse(content, "QRC")
        assertEquals(1, lines.size)
        assertEquals(1200L, lines.single().startMs)
        assertEquals("Hello", lines.single().text)
    }

    @Test fun lrcRejectsInvalidSecondsAndTimestampOverflow() {
        val content = "[00:60.00]Invalid seconds\n[999999999999999999999:00]Overflow\n[01:02.50]Valid"
        val lines = LyricsParser.parse(content, "LRC")

        assertEquals(1, lines.size)
        assertEquals(62500L, lines.single().startMs)
        assertEquals("Valid", lines.single().text)
    }

    @Test fun lrcSupportsMultipleTimestampsOnOneLine() {
        val lines = LyricsParser.parse("[00:01.00][00:02.25]Repeated lyric", "LRC")

        assertEquals(2, lines.size)
        assertEquals(1000L, lines[0].startMs)
        assertEquals(2250L, lines[1].startMs)
        assertEquals("Repeated lyric", lines[0].text)
        assertEquals("Repeated lyric", lines[1].text)
    }

    @Test fun lrcKeepsValidTimestampWhenAnotherTimestampOnSameLineIsInvalid() {
        val lines = LyricsParser.parse("[00:60.00][00:02.50]Keep this line", "LRC")

        assertEquals(1, lines.size)
        assertEquals(2500L, lines.single().startMs)
        assertEquals("Keep this line", lines.single().text)
    }

    @Test fun lrcIgnoresUtf8ByteOrderMarkBeforeFirstTimestamp() {
        val lines = LyricsParser.parse("\uFEFF[00:01.25]First lyric", "LRC")

        assertEquals(1, lines.size)
        assertEquals(1250L, lines.single().startMs)
        assertEquals("First lyric", lines.single().text)
    }

    @Test fun ttmlPreservesParagraphTimingNestedTextAndLineBreaks() {
        val content = """
            <tt xmlns="http://www.w3.org/ns/ttml">
              <body><div>
                <p begin="00:00:01.250">First <span>timed</span><br/>line</p>
                <p begin="2.5s">Second line</p>
              </div></body>
            </tt>
        """.trimIndent()

        val lines = LyricsParser.parse(content, "TTML")

        assertEquals(2, lines.size)
        assertEquals(1250L, lines[0].startMs)
        assertEquals("First timed\nline", lines[0].text)
        assertEquals(2500L, lines[1].startMs)
        assertEquals("Second line", lines[1].text)
    }

}
