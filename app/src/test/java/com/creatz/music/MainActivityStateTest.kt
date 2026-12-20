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
}
