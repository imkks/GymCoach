package com.evertrail.gymcoach.capture

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanCountdownTest {

    @Test
    fun `shows 3 then 2 then 1 across the countdown`() {
        assertEquals(3, scanCountdownNumber(0L))
        assertEquals(3, scanCountdownNumber(999L))
        assertEquals(2, scanCountdownNumber(1000L))
        assertEquals(2, scanCountdownNumber(1999L))
        assertEquals(1, scanCountdownNumber(2000L))
        assertEquals(1, scanCountdownNumber(2999L))
    }

    @Test
    fun `returns null once finished so capture starts and no zero renders`() {
        assertNull(scanCountdownNumber(SCAN_COUNTDOWN_MS))
        assertNull(scanCountdownNumber(SCAN_COUNTDOWN_MS + 5000L))
    }

    @Test
    fun `negative elapsed clamps to 3`() {
        assertEquals(3, scanCountdownNumber(-500L))
    }

    @Test
    fun `progress is clamped 0 to 1`() {
        assertEquals(0f, scanCountdownProgress(0L), 0.001f)
        assertEquals(0.5f, scanCountdownProgress(1500L), 0.001f)
        assertEquals(1f, scanCountdownProgress(99999L), 0.001f)
        assertTrue(scanCountdownProgress(-100L) >= 0f)
    }
}
