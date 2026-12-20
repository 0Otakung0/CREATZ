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

}
