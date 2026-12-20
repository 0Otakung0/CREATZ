package com.creatz.music

import org.junit.Assert.assertEquals
import org.junit.Test

class MainActivityStateTest {
    @Test fun restoresEverySupportedNavigationDestination() {
        assertEquals(0, normalizeSessionPage(0))
        assertEquals(1, normalizeSessionPage(1))
        assertEquals(2, normalizeSessionPage(2))
        assertEquals(4, normalizeSessionPage(4))
    }

    @Test fun invalidOrLegacyNavigationDestinationFallsBackToHome() {
        assertEquals(0, normalizeSessionPage(3))
        assertEquals(0, normalizeSessionPage(-1))
        assertEquals(0, normalizeSessionPage(99))
    }
    @Test fun invalidRestoredProjectAndTrackSelectionsFallBackSafely() {
        val projects = listOf(
            Project(name = "Album", genre = "", concept = "", songs = listOf(Song("Track 1")))
        )

        assertEquals(-1, normalizeProjectSelection(-1, projects.size))
        assertEquals(-1, normalizeProjectSelection(4, projects.size))
        assertEquals(0, normalizeProjectSelection(0, projects.size))
        assertEquals(-1, normalizeTrackSelection(3, projects, 0))
        assertEquals(-1, normalizeTrackSelection(0, projects, -1))
        assertEquals(0, normalizeTrackSelection(0, projects, 0))
    }

}
