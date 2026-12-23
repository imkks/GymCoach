package com.evertrail.gymcoach.feature.workout

import com.evertrail.gymcoach.data.UnitSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetLoggingGuardTest {

    // ---- Sanitizing ----

    @Test
    fun sanitizeWeightRejectsNonPositiveAndNonFinite() {
        assertNull(SetLoggingGuard.sanitizeWeightKg(null))
        assertNull(SetLoggingGuard.sanitizeWeightKg(0.0))
        assertNull(SetLoggingGuard.sanitizeWeightKg(-60.0))
        assertNull(SetLoggingGuard.sanitizeWeightKg(Double.NaN))
        assertNull(SetLoggingGuard.sanitizeWeightKg(Double.POSITIVE_INFINITY))
        assertEquals(62.5, SetLoggingGuard.sanitizeWeightKg(62.5)!!, 0.0)
    }

    @Test
    fun sanitizeRepsRejectsZeroAndNegative() {
        assertNull(SetLoggingGuard.sanitizeReps(null))
        assertNull(SetLoggingGuard.sanitizeReps(0))
        assertNull(SetLoggingGuard.sanitizeReps(-3))
        assertEquals(8, SetLoggingGuard.sanitizeReps(8))
    }

    @Test
    fun sanitizeRpeClampsToHalfStepScale() {
        assertNull(SetLoggingGuard.sanitizeRpe(null))
        assertNull(SetLoggingGuard.sanitizeRpe(0.0))
        assertEquals(8.5, SetLoggingGuard.sanitizeRpe(8.5)!!, 0.0)
        assertEquals(8.5, SetLoggingGuard.sanitizeRpe(8.4)!!, 0.0)
        assertEquals(10.0, SetLoggingGuard.sanitizeRpe(88.0)!!, 0.0)
        assertEquals(1.0, SetLoggingGuard.sanitizeRpe(0.4)!!, 0.0)
    }

    // ---- Typo suspicion ----

    @Test
    fun absurdWeightAndRepsAlwaysFlag() {
        assertEquals(
            SetLoggingGuard.Suspicion.ABSURD_WEIGHT,
            SetLoggingGuard.suspicion(1000.0, 5, null, null)
        )
        assertEquals(
            SetLoggingGuard.Suspicion.ABSURD_REPS,
            SetLoggingGuard.suspicion(60.0, 500, null, null)
        )
    }

    @Test
    fun extraZeroJumpFlagsAgainstPreviousTop() {
        // 60 kg last time, 600 typed now.
        assertEquals(
            SetLoggingGuard.Suspicion.HEAVY_JUMP,
            SetLoggingGuard.suspicion(600.0, 8, 60.0, 8)
        )
    }

    @Test
    fun normalProgressionAndFirstSessionDoNotFlag() {
        assertNull(SetLoggingGuard.suspicion(65.0, 8, 60.0, 8))
        assertNull(SetLoggingGuard.suspicion(100.0, 5, 90.0, 5))
        // No history: only absolute absurdity flags.
        assertNull(SetLoggingGuard.suspicion(180.0, 3, null, null))
        // Light exercise doubling is not a typo (small absolute jump).
        assertNull(SetLoggingGuard.suspicion(15.0, 12, 5.0, 12))
        // Bodyweight set.
        assertNull(SetLoggingGuard.suspicion(null, 15, null, 12))
    }

    @Test
    fun repJumpFlagsOnlyWhenExtreme() {
        assertEquals(
            SetLoggingGuard.Suspicion.REP_JUMP,
            SetLoggingGuard.suspicion(40.0, 80, 40.0, 10)
        )
        assertNull(SetLoggingGuard.suspicion(40.0, 14, 40.0, 10))
    }

    // ---- Sequencing ----

    @Test
    fun nextSetTypeAfterDropOrFailureIsWorking() {
        assertEquals("warmup", SetLoggingGuard.nextSetTypeAfter("warmup"))
        assertEquals("working", SetLoggingGuard.nextSetTypeAfter("working"))
        assertEquals("working", SetLoggingGuard.nextSetTypeAfter("drop"))
        assertEquals("working", SetLoggingGuard.nextSetTypeAfter("failure"))
        assertEquals("working", SetLoggingGuard.nextSetTypeAfter(null))
    }

    @Test
    fun ghostFillOnlyFillsBlanks() {
        assertEquals(
            60.0 to 8,
            SetLoggingGuard.fillBlanksFromGhost(null, null, 60.0, 8)
        )
        assertEquals(
            62.5 to 8,
            SetLoggingGuard.fillBlanksFromGhost(62.5, null, 60.0, 8)
        )
        assertEquals(
            62.5 to 6,
            SetLoggingGuard.fillBlanksFromGhost(62.5, 6, 60.0, 8)
        )
        assertEquals(
            null to null,
            SetLoggingGuard.fillBlanksFromGhost(null, null, null, null)
        )
    }

    @Test
    fun restStartsOnlyAfterLastSupersetPartner() {
        assertTrue(SetLoggingGuard.shouldStartRest("a", null))
        assertTrue(SetLoggingGuard.shouldStartRest("a", emptyList()))
        assertTrue(SetLoggingGuard.shouldStartRest("b", listOf("a", "b")))
        assertEquals(
            false,
            SetLoggingGuard.shouldStartRest("a", listOf("a", "b"))
        )
    }

    // ---- Rest timer math ----

    @Test
    fun remainingRestRoundsUpAndClampsAtZero() {
        assertEquals(90, SetLoggingGuard.remainingRestSec(90_000L, 0L))
        assertEquals(90, SetLoggingGuard.remainingRestSec(89_500L, 0L))
        assertEquals(1, SetLoggingGuard.remainingRestSec(1L, 0L))
        assertEquals(0, SetLoggingGuard.remainingRestSec(0L, 0L))
        assertEquals(0, SetLoggingGuard.remainingRestSec(0L, 60_000L))
    }

    // ---- Units ----

    @Test
    fun lbEntryStoresKgAndRoundTrips() {
        val storedKg = SetLoggingGuard.fromDisplayWeight(225.0, UnitSystem.LB)
        assertEquals(102.058, storedKg, 0.01)
        assertEquals(
            "225",
            SetLoggingGuard.formatDisplayWeight(storedKg, UnitSystem.LB)
        )
        assertEquals(
            225.0,
            SetLoggingGuard.toDisplayWeight(storedKg, UnitSystem.LB),
            0.001
        )
    }

    @Test
    fun kgDisplayIsUnchanged() {
        assertEquals(62.5, SetLoggingGuard.fromDisplayWeight(62.5, UnitSystem.KG), 0.0)
        assertEquals("62.5", SetLoggingGuard.formatDisplayWeight(62.5, UnitSystem.KG))
        assertEquals("60", SetLoggingGuard.formatDisplayWeight(60.0, UnitSystem.KG))
        assertEquals("kg", SetLoggingGuard.unitLabel(UnitSystem.KG))
        assertEquals("lb", SetLoggingGuard.unitLabel(UnitSystem.LB))
    }
}
