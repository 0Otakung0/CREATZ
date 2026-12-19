package com.creatz.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsParserTest {
    @Test
    fun parsesLrcTimestampsAndFractionalPrecision() {
        val lyrics = """
            [ti:Night Drive]
            [ar:CREATZ]
            [00:01.2]First line
            [00:03.45]Second line
            [01:02.345]Third line
        """.trimIndent()

        val parsed = LyricsParser.parse(lyrics, "LRC")

        assertEquals(3, parsed.size)
        assertEquals(listOf("First line", "Second line", "Third line"), parsed.map { it.text })
        assertEquals(listOf(1200L, 3450L, 62345L), parsed.map { it.startMs })
    }

    @Test
    fun expandsMultipleTimestampsOnOneLrcLine() {
        val parsed = LyricsParser.parse(
            "[00:05.00][00:02.00]Repeated lyric",
            "LRC"
        )

        assertEquals(2, parsed.size)
        assertEquals(listOf(2000L, 5000L), parsed.map { it.startMs })
        assertTrue(parsed.all { it.text == "Repeated lyric" })
    }

    @Test
    fun sortsLrcLinesByTimestamp() {
        val parsed = LyricsParser.parse(
            "[00:08.00]Later\n[00:02.00]Earlier\n[00:05.00]Middle",
            "LRC"
        )

        assertEquals(listOf("Earlier", "Middle", "Later"), parsed.map { it.text })
        assertEquals(listOf(2000L, 5000L, 8000L), parsed.map { it.startMs })
    }

    @Test
    fun parsesPlainTextWithoutInventingTimestamps() {
        val parsed = LyricsParser.parse(
            "  First line  \n\nSecond line\n",
            "Plain Text"
        )

        assertEquals(listOf("  First line", "Second line"), parsed.map { it.text })
        assertTrue(parsed.all { it.startMs == null })
    }

    @Test
    fun blankLyricsReturnNoLines() {
        assertTrue(LyricsParser.parse("  \n ", "LRC").isEmpty())
    }
}
