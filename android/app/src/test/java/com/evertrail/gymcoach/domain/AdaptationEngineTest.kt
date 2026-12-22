package com.evertrail.gymcoach.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptationEngineTest {

    private val day = 86_400_000L
    private val now = 1_700_000_000_000L

    private fun set(
        weightKg: Double?,
        reps: Int?,
        rpe: Double? = null,
        setType: String = "working"
    ): SetPerformance = SetPerformance(weightKg, reps, rpe, setType)

    /** Session [daysAgo] days before [now] with the given sets. */
    private fun session(daysAgo: Long, vararg sets: SetPerformance): SessionPerformance =
        SessionPerformance(now - daysAgo * day, sets.toList())

    /** [count] identical working sets. */
    private fun sets(weightKg: Double?, reps: Int, count: Int = 3, rpe: Double? = null) =
        Array(count) { set(weightKg, reps, rpe) }

    private fun next(
        history: List<SessionPerformance>,
        incrementKg: Double = 2.5,
        targetSets: Int = 3,
        repsMin: Int = 8,
        repsMax: Int = 12,
        form: FormSignal = FormSignal(),
        readinessScore: Int? = null,
        deloadActive: Boolean = false
    ): NextTarget = AdaptationEngine.nextTarget(
        exerciseId = "barbell-bench-press",
        exerciseName = "Barbell Bench Press",
        incrementKg = incrementKg,
        targetSets = targetSets,
        repsMin = repsMin,
        repsMax = repsMax,
        history = history,
        form = form,
        readinessScore = readinessScore,
        deloadActive = deloadActive
    )

    // ---- no history ----

    @Test
    fun noHistoryHoldsAtNullWeight() {
        val target = next(emptyList())
        assertEquals(AdaptationAction.HOLD, target.action)
        assertNull(target.targetWeightKg)
        assertEquals(0.0, target.weightDeltaKg, 1e-9)
        assertEquals(8, target.targetRepsMin)
        assertEquals(12, target.targetRepsMax)
        assertEquals(3, target.targetSets)
        assertTrue(target.rationale.contains("start conservative", ignoreCase = true))
    }

    @Test
    fun warmupOnlyHistoryCountsAsNoHistory() {
        val target = next(
            listOf(session(1, set(40.0, 10, setType = "warmup"), set(60.0, 5, setType = "warmup")))
        )
        assertEquals(AdaptationAction.HOLD, target.action)
        assertNull(target.targetWeightKg)
    }

    // ---- double progression ----

    @Test
    fun toppingRangeAddsOneIncrementAndResetsReps() {
        val target = next(listOf(session(1, *sets(100.0, 12))))
        assertEquals(AdaptationAction.ADD_LOAD, target.action)
        assertEquals(102.5, target.targetWeightKg!!, 1e-9)
        assertEquals(2.5, target.weightDeltaKg, 1e-9)
        assertEquals(8, target.targetRepsMin)
        assertTrue(target.rationale.contains("+2.5kg"))
        assertTrue(target.rationale.contains("102.5 kg"))
    }

    @Test
    fun toppingRangeTwiceIsCalledOutInRationale() {
        // Passed oldest-first on purpose: history may be in any order.
        val target = next(
            listOf(
                session(8, *sets(100.0, 12)),
                session(1, *sets(100.0, 12))
            )
        )
        assertEquals(AdaptationAction.ADD_LOAD, target.action)
        assertTrue(target.rationale.contains("twice"))
    }

    @Test
    fun insideRangeAddsARepAtSameWeight() {
        val target = next(listOf(session(1, set(100.0, 10), set(100.0, 9), set(100.0, 9))))
        assertEquals(AdaptationAction.ADD_REP, target.action)
        assertEquals(100.0, target.targetWeightKg!!, 1e-9)
        assertEquals(0.0, target.weightDeltaKg, 1e-9)
        assertEquals(10, target.targetRepsMin) // weakest 9 + 1
        assertEquals(12, target.targetRepsMax)
    }

    @Test
    fun addRepGoalIsCappedAtRangeMax() {
        val target = next(listOf(session(1, set(100.0, 12), set(100.0, 12), set(100.0, 11))))
        assertEquals(AdaptationAction.ADD_REP, target.action)
        assertEquals(12, target.targetRepsMin)
    }

    @Test
    fun justBelowRangeHoldsAndRepeats() {
        val target = next(listOf(session(1, set(100.0, 8), set(100.0, 8), set(100.0, 7))))
        assertEquals(AdaptationAction.HOLD, target.action)
        assertEquals(100.0, target.targetWeightKg!!, 1e-9)
        assertEquals(0.0, target.weightDeltaKg, 1e-9)
    }

    @Test
    fun farBelowRangeReducesLoad() {
        val target = next(listOf(session(1, set(100.0, 8), set(100.0, 5), set(100.0, 4))))
        assertEquals(AdaptationAction.REDUCE_LOAD, target.action)
        // max(one increment, 5%) = 5 kg here.
        assertEquals(95.0, target.targetWeightKg!!, 1e-9)
        assertEquals(-5.0, target.weightDeltaKg, 1e-9)
    }

    @Test
    fun dumbbellIncrementIsNotRoundedAway() {
        val target = next(listOf(session(1, *sets(20.0, 12))), incrementKg = 1.25)
        assertEquals(AdaptationAction.ADD_LOAD, target.action)
        assertEquals(21.25, target.targetWeightKg!!, 1e-9)
        assertEquals(1.25, target.weightDeltaKg, 1e-9)
    }

    // ---- form gate ----

    @Test
    fun lowFormScoreBeatsDoubleProgression() {
        val target = next(
            listOf(session(1, *sets(100.0, 12))),
            form = FormSignal(latestScore = 62)
        )
        assertEquals(AdaptationAction.HOLD, target.action)
        assertEquals(100.0, target.targetWeightKg!!, 1e-9)
        assertTrue(target.rationale.contains("62"))
    }

    @Test
    fun recurringFaultBeatsDoubleProgression() {
        val target = next(
            listOf(session(1, *sets(100.0, 12))),
            form = FormSignal(latestScore = 88, recurringFault = "elbows flaring", faultOccurrences = 3)
        )
        assertEquals(AdaptationAction.HOLD, target.action)
        assertEquals(100.0, target.targetWeightKg!!, 1e-9)
        assertTrue(target.rationale.contains("elbows flaring"))
    }

    @Test
    fun singleFaultOccurrenceAndGoodScoreDoNotGate() {
        val target = next(
            listOf(session(1, *sets(100.0, 12))),
            form = FormSignal(latestScore = 85, recurringFault = "elbows flaring", faultOccurrences = 1)
        )
        assertEquals(AdaptationAction.ADD_LOAD, target.action)
        assertEquals(102.5, target.targetWeightKg!!, 1e-9)
    }

    // ---- deload ----

    @Test
    fun deloadBeatsFormReadinessAndProgression() {
        val target = next(
            listOf(session(1, *sets(100.0, 12, count = 4))),
            targetSets = 4,
            form = FormSignal(latestScore = 50, recurringFault = "hips shooting up", faultOccurrences = 4),
            readinessScore = 20,
            deloadActive = true
        )
        assertEquals(AdaptationAction.DELOAD, target.action)
        assertEquals(90.0, target.targetWeightKg!!, 1e-9) // -10%
        assertEquals(-10.0, target.weightDeltaKg, 1e-9)
        assertEquals(3, target.targetSets) // ~60% of 4, rounded up
        assertTrue(target.rationale.contains("Deload"))
    }

    @Test
    fun deloadRoundsToIncrementGridCappedAtTwoPointFive() {
        // 60 kg deadlift, 5 kg increment: -10% = 54 -> 55 on a 2.5 kg grid.
        val target = next(
            listOf(session(1, *sets(60.0, 5))),
            incrementKg = 5.0,
            repsMin = 3,
            repsMax = 5,
            deloadActive = true
        )
        assertEquals(AdaptationAction.DELOAD, target.action)
        assertEquals(55.0, target.targetWeightKg!!, 1e-9)
    }

    // ---- stall ----

    /** Prior best 100x10x3, then three flat sessions at 100x9x3. */
    private fun stalledHistory(): List<SessionPerformance> = listOf(
        session(22, *sets(100.0, 10)),
        session(15, *sets(100.0, 9)),
        session(8, *sets(100.0, 9)),
        session(1, *sets(100.0, 9))
    )

    @Test
    fun stallDeloadsTenPercent() {
        assertTrue(AdaptationEngine.isStalled(stalledHistory(), repsMin = 8))
        val target = next(stalledHistory())
        assertEquals(AdaptationAction.DELOAD, target.action)
        assertEquals(90.0, target.targetWeightKg!!, 1e-9)
        assertEquals(2, target.targetSets)
        assertTrue(target.rationale.contains("3 sessions"))
    }

    @Test
    fun stallWithRecurringFaultSuggestsVariation() {
        val target = next(
            stalledHistory(),
            form = FormSignal(latestScore = 74, recurringFault = "bar drifting forward", faultOccurrences = 2)
        )
        assertEquals(AdaptationAction.VARIATION, target.action)
        assertEquals(90.0, target.targetWeightKg!!, 1e-9)
        assertTrue(target.rationale.contains("bar drifting forward"))
        assertTrue(target.rationale.contains("variation", ignoreCase = true))
    }

    @Test
    fun earnedLoadIncreaseBreaksAStallInsteadOfDeloading() {
        // Same topped-out session repeated: technically stalled, but the
        // athlete earned +2.5 kg — that is the way out, not a deload.
        val history = listOf(
            session(22, *sets(100.0, 12)),
            session(15, *sets(100.0, 12)),
            session(8, *sets(100.0, 12)),
            session(1, *sets(100.0, 12))
        )
        assertTrue(AdaptationEngine.isStalled(history, repsMin = 8))
        val target = next(history)
        assertEquals(AdaptationAction.ADD_LOAD, target.action)
        assertEquals(102.5, target.targetWeightKg!!, 1e-9)
    }

    @Test
    fun progressingHistoryIsNotStalled() {
        val history = listOf(
            session(22, *sets(90.0, 10)),
            session(15, *sets(95.0, 10)),
            session(8, *sets(100.0, 10)),
            session(1, *sets(100.0, 10))
        )
        assertFalse(AdaptationEngine.isStalled(history, repsMin = 8))
    }

    @Test
    fun stallNeedsAPriorBestToCompareAgainst() {
        // Only 3 sessions, however flat, is not enough data.
        val history = listOf(
            session(15, *sets(100.0, 9)),
            session(8, *sets(100.0, 9)),
            session(1, *sets(100.0, 9))
        )
        assertFalse(AdaptationEngine.isStalled(history, repsMin = 8))
        assertEquals(AdaptationAction.ADD_REP, next(history).action)
    }

    @Test
    fun sessionsBelowRangeFloorAreNotAStall() {
        // Never reaching 8 reps is a too-heavy problem, handled by the
        // below-range rule, not a stall deload.
        val history = listOf(
            session(22, *sets(100.0, 10)),
            session(15, *sets(100.0, 6)),
            session(8, *sets(100.0, 6)),
            session(1, *sets(100.0, 6))
        )
        assertFalse(AdaptationEngine.isStalled(history, repsMin = 8))
    }

    // ---- readiness ----

    @Test
    fun lowReadinessReducesLoadAndDropsASet() {
        val target = next(listOf(session(1, *sets(100.0, 12))), readinessScore = 30)
        assertEquals(AdaptationAction.REDUCE_LOAD, target.action)
        assertEquals(92.5, target.targetWeightKg!!, 1e-9) // -7.5%
        assertEquals(2, target.targetSets)
        assertTrue(target.rationale.contains("30"))
    }

    @Test
    fun middlingReadinessHoldsDespiteToppingRange() {
        val target = next(listOf(session(1, *sets(100.0, 12))), readinessScore = 50)
        assertEquals(AdaptationAction.HOLD, target.action)
        assertEquals(100.0, target.targetWeightKg!!, 1e-9)
        assertTrue(target.rationale.contains("50"))
    }

    @Test
    fun highOrUnknownReadinessDoesNotBlockProgression() {
        val history = listOf(session(1, *sets(100.0, 12)))
        assertEquals(AdaptationAction.ADD_LOAD, next(history, readinessScore = 85).action)
        assertEquals(AdaptationAction.ADD_LOAD, next(history, readinessScore = null).action)
    }

    // ---- RPE ----

    @Test
    fun nearMaximalRpeHolds() {
        val target = next(
            listOf(session(1, set(100.0, 10, rpe = 9.5), set(100.0, 10, rpe = 10.0), set(100.0, 9, rpe = 9.5)))
        )
        assertEquals(AdaptationAction.HOLD, target.action)
        assertEquals(100.0, target.targetWeightKg!!, 1e-9)
        assertTrue(target.rationale.contains("RPE"))
    }

    @Test
    fun nearMaximalRpeBelowRangeReduces() {
        val target = next(
            listOf(session(1, set(100.0, 8, rpe = 10.0), set(100.0, 7, rpe = 10.0), set(100.0, 7, rpe = 9.5)))
        )
        assertEquals(AdaptationAction.REDUCE_LOAD, target.action)
        assertEquals(95.0, target.targetWeightKg!!, 1e-9)
    }

    @Test
    fun easyRpeWithRepsHitAddsLoadEarly() {
        // Bottom of the range, but RPE 7 across the board: progress now,
        // by a single increment.
        val target = next(listOf(session(1, *sets(100.0, 8, rpe = 7.0))))
        assertEquals(AdaptationAction.ADD_LOAD, target.action)
        assertEquals(102.5, target.targetWeightKg!!, 1e-9)
        assertEquals(2.5, target.weightDeltaKg, 1e-9)
        assertTrue(target.rationale.contains("RPE 7"))
    }

    @Test
    fun grindingBelowRangeReducesEvenWhenNotFarBelow() {
        val target = next(
            listOf(session(1, set(100.0, 8, rpe = 9.0), set(100.0, 7, rpe = 9.0), set(100.0, 7, rpe = 9.0)))
        )
        assertEquals(AdaptationAction.REDUCE_LOAD, target.action)
        assertEquals(95.0, target.targetWeightKg!!, 1e-9)
    }

    // ---- bodyweight ----

    @Test
    fun bodyweightProgressesRepsOnly() {
        val target = next(listOf(session(1, set(null, 10), set(null, 10), set(null, 9))))
        assertEquals(AdaptationAction.ADD_REP, target.action)
        assertNull(target.targetWeightKg)
        assertEquals(0.0, target.weightDeltaKg, 1e-9)
        assertEquals(10, target.targetRepsMin)
    }

    @Test
    fun bodyweightToppingRangeExtendsRepTarget() {
        val target = next(listOf(session(1, *sets(0.0, 12))))
        assertEquals(AdaptationAction.ADD_REP, target.action)
        assertNull(target.targetWeightKg)
        assertEquals(13, target.targetRepsMin)
        assertEquals(14, target.targetRepsMax)
    }

    @Test
    fun bodyweightBelowRangeHolds() {
        val target = next(listOf(session(1, set(null, 8), set(null, 6), set(null, 5))))
        assertEquals(AdaptationAction.HOLD, target.action)
        assertNull(target.targetWeightKg)
    }

    @Test
    fun bodyweightLowReadinessDropsASet() {
        val target = next(listOf(session(1, *sets(null, 12))), readinessScore = 25)
        assertEquals(AdaptationAction.HOLD, target.action)
        assertNull(target.targetWeightKg)
        assertEquals(2, target.targetSets)
    }

    @Test
    fun bodyweightDeloadCutsSets() {
        val target = next(
            listOf(session(1, *sets(null, 12, count = 4))),
            targetSets = 4,
            deloadActive = true
        )
        assertEquals(AdaptationAction.DELOAD, target.action)
        assertNull(target.targetWeightKg)
        assertEquals(3, target.targetSets)
    }

    // ---- volume adjustment ----

    @Test
    fun volumeBelowMinimumAddsWhenRecovered() {
        assertEquals(2, AdaptationEngine.volumeAdjustment(6, 80, "intermediate"))
        assertEquals(1, AdaptationEngine.volumeAdjustment(8, 70, "intermediate"))
        // Beginners grow one set at a time even when well below minimum.
        assertEquals(1, AdaptationEngine.volumeAdjustment(3, 85, "beginner"))
        // Advanced landmarks are higher: 9 sets is well below their minimum.
        assertEquals(2, AdaptationEngine.volumeAdjustment(9, 70, "advanced"))
    }

    @Test
    fun volumeBelowMinimumDoesNotAddWhenUnrecovered() {
        assertEquals(0, AdaptationEngine.volumeAdjustment(6, 30, "intermediate"))
        assertEquals(0, AdaptationEngine.volumeAdjustment(6, 50, "intermediate"))
        assertEquals(0, AdaptationEngine.volumeAdjustment(6, null, "intermediate"))
    }

    @Test
    fun volumeAboveMaximumTrimsWhenReadinessLow() {
        assertEquals(-3, AdaptationEngine.volumeAdjustment(24, 30, "intermediate"))
        assertEquals(-2, AdaptationEngine.volumeAdjustment(24, 50, "intermediate"))
        assertEquals(-2, AdaptationEngine.volumeAdjustment(24, null, "intermediate"))
        // Clearly recovered at high volume: hold, don't trim.
        assertEquals(0, AdaptationEngine.volumeAdjustment(24, 85, "intermediate"))
    }

    @Test
    fun volumeInsideLandmarksMostlyHolds() {
        assertEquals(0, AdaptationEngine.volumeAdjustment(12, 70, "intermediate"))
        assertEquals(1, AdaptationEngine.volumeAdjustment(12, 85, "intermediate")) // room to grow
        assertEquals(0, AdaptationEngine.volumeAdjustment(18, 85, "intermediate")) // near ceiling
        assertEquals(-1, AdaptationEngine.volumeAdjustment(18, 50, "intermediate"))
        assertEquals(-2, AdaptationEngine.volumeAdjustment(18, 30, "intermediate"))
        assertEquals(-1, AdaptationEngine.volumeAdjustment(12, 30, "intermediate"))
    }
}
