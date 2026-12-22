package com.evertrail.gymcoach.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadinessTest {
    @Test fun perfectDayScores100() {
        assertEquals(100, Readiness.score(sleep = 5, soreness = 1, energy = 5))
        assertEquals(ReadinessBand.PEAK, Readiness.band(100))
    }

    @Test fun worstDayScores0() {
        assertEquals(0, Readiness.score(sleep = 1, soreness = 5, energy = 1))
        assertEquals(ReadinessBand.LOW, Readiness.band(0))
    }

    @Test fun middleDayIsModerate() {
        val s = Readiness.score(3, 3, 3)
        assertEquals(50, s)
        assertEquals(ReadinessBand.MODERATE, Readiness.band(s))
    }

    @Test fun sleepWeighsMost() {
        val goodSleep = Readiness.score(5, 3, 3)
        val goodEnergy = Readiness.score(3, 3, 5)
        assertTrue(goodSleep > goodEnergy)
    }

    @Test fun inputsClamped() {
        assertEquals(100, Readiness.score(99, -3, 42))
        assertEquals(0, Readiness.score(-1, 99, 0))
    }

    @Test fun bandBoundaries() {
        assertEquals(ReadinessBand.LOW, Readiness.band(39))
        assertEquals(ReadinessBand.MODERATE, Readiness.band(40))
        assertEquals(ReadinessBand.MODERATE, Readiness.band(59))
        assertEquals(ReadinessBand.GOOD, Readiness.band(60))
        assertEquals(ReadinessBand.GOOD, Readiness.band(79))
        assertEquals(ReadinessBand.PEAK, Readiness.band(80))
    }

    @Test fun modifiersByBand() {
        assertEquals(0.90, Readiness.intensityModifier(20), 0.001)
        assertEquals(0.95, Readiness.intensityModifier(50), 0.001)
        assertEquals(1.0, Readiness.intensityModifier(70), 0.001)
        assertEquals(1.025, Readiness.intensityModifier(90), 0.001)
        assertEquals(0.70, Readiness.volumeModifier(20), 0.001)
        assertEquals(1.10, Readiness.volumeModifier(90), 0.001)
    }

    @Test fun suggestionsNonBlank() {
        for (s in listOf(10, 50, 70, 95)) assertTrue(Readiness.suggestion(s).isNotBlank())
    }
}
