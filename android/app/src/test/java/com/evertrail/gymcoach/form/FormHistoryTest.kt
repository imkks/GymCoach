package com.evertrail.gymcoach.form

import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.domain.FormConfidence
import com.evertrail.gymcoach.domain.FormHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormHistoryTest {

    private var nextId = 0

    private fun analysis(
        createdAt: Long,
        score: Int? = null,
        topFault: String? = null,
        setEntryId: String? = null,
        deleted: Boolean = false
    ): FormAnalysisEntity = FormAnalysisEntity(
        id = "fa-${nextId++}",
        setEntryId = setEntryId,
        exerciseId = "ex-1",
        exerciseKey = "squat",
        source = "upload",
        score = score,
        repCount = 5,
        topFault = topFault,
        confidence = 0.9,
        resultJson = "{}",
        videoUri = null,
        createdAt = createdAt,
        updatedAt = createdAt,
        deletedAt = if (deleted) createdAt + 1 else null
    )

    // ---- summarize: empty / single -------------------------------------

    @Test
    fun `summarize empty list`() {
        val s = FormHistory.summarize(emptyList())
        assertEquals(0, s.count)
        assertNull(s.latestScore)
        assertNull(s.bestScore)
        assertNull(s.averageScore)
        assertNull(s.trendDelta)
        assertNull(s.recurringFault)
        assertEquals(0, s.recurringFaultCount)
    }

    @Test
    fun `summarize single scored analysis`() {
        val s = FormHistory.summarize(listOf(analysis(100, score = 72, topFault = "Knees cave in")))
        assertEquals(1, s.count)
        assertEquals(72, s.latestScore)
        assertEquals(72, s.bestScore)
        assertEquals(72, s.averageScore)
        assertNull(s.trendDelta)
        assertEquals("Knees cave in", s.recurringFault)
        assertEquals(1, s.recurringFaultCount)
    }

    @Test
    fun `summarize ignores soft-deleted and counts unscored`() {
        val s = FormHistory.summarize(
            listOf(
                analysis(100, score = 60),
                analysis(200, score = null),                 // counted, not scored
                analysis(300, score = 99, deleted = true)    // ignored entirely
            )
        )
        assertEquals(2, s.count)
        assertEquals(60, s.latestScore)
        assertEquals(60, s.bestScore)
        assertEquals(60, s.averageScore)
        assertNull(s.trendDelta) // only one scored
    }

    @Test
    fun `summarize sorts by createdAt regardless of input order`() {
        val s = FormHistory.summarize(
            listOf(
                analysis(300, score = 90),
                analysis(100, score = 50),
                analysis(200, score = 70)
            )
        )
        assertEquals(90, s.latestScore)
        assertEquals(90, s.bestScore)
        assertEquals(70, s.averageScore)
    }

    // ---- summarize: trend ----------------------------------------------

    @Test
    fun `trend with two scored is latest minus earliest`() {
        val s = FormHistory.summarize(
            listOf(analysis(100, score = 55), analysis(200, score = 80))
        )
        assertEquals(25, s.trendDelta)
    }

    @Test
    fun `trend with three scored is latest minus earliest`() {
        // Middle score must not dilute: 90 - 50, not an averaged window.
        val s = FormHistory.summarize(
            listOf(
                analysis(100, score = 50),
                analysis(200, score = 51),
                analysis(300, score = 90)
            )
        )
        assertEquals(40, s.trendDelta)
    }

    @Test
    fun `trend with six scored is avg last three minus avg first three`() {
        val scores = listOf(40, 50, 60, 70, 80, 90) // first avg 50, last avg 80
        val s = FormHistory.summarize(
            scores.mapIndexed { i, score -> analysis(100L * (i + 1), score = score) }
        )
        assertEquals(30, s.trendDelta)
    }

    @Test
    fun `trend can be negative and rounds window averages`() {
        // first3 avg = (81+80+80)/3 = 80.33, last3 avg = (60+61+60)/3 = 60.33 -> -20
        val scores = listOf(81, 80, 80, 60, 61, 60)
        val s = FormHistory.summarize(
            scores.mapIndexed { i, score -> analysis(100L * (i + 1), score = score) }
        )
        assertEquals(-20, s.trendDelta)
    }

    // ---- summarize: recurring fault ------------------------------------

    @Test
    fun `recurring fault is the most common non-blank fault`() {
        val s = FormHistory.summarize(
            listOf(
                analysis(100, score = 50, topFault = "Heels lift"),
                analysis(200, score = 55, topFault = "Knees cave in"),
                analysis(300, score = 60, topFault = "Heels lift"),
                analysis(400, score = 65, topFault = "  "),   // blank: ignored
                analysis(500, score = 70, topFault = null)    // absent: ignored
            )
        )
        assertEquals("Heels lift", s.recurringFault)
        assertEquals(2, s.recurringFaultCount)
    }

    @Test
    fun `recurring fault tie goes to the most recently occurring fault`() {
        val s = FormHistory.summarize(
            listOf(
                analysis(100, score = 50, topFault = "Heels lift"),
                analysis(200, score = 55, topFault = "Knees cave in"),
                analysis(300, score = 60, topFault = "Heels lift"),
                analysis(400, score = 65, topFault = "Knees cave in")
            )
        )
        // Both occur twice; "Knees cave in" occurred most recently.
        assertEquals("Knees cave in", s.recurringFault)
        assertEquals(2, s.recurringFaultCount)
    }

    @Test
    fun `recurring fault trims whitespace before grouping`() {
        val s = FormHistory.summarize(
            listOf(
                analysis(100, score = 50, topFault = " Heels lift "),
                analysis(200, score = 55, topFault = "Heels lift")
            )
        )
        assertEquals("Heels lift", s.recurringFault)
        assertEquals(2, s.recurringFaultCount)
    }

    // ---- latestScoreBySet ----------------------------------------------

    @Test
    fun `latestScoreBySet keeps most recent scored analysis per set`() {
        val map = FormHistory.latestScoreBySet(
            listOf(
                analysis(100, score = 50, setEntryId = "set-a"),
                analysis(300, score = 85, setEntryId = "set-a"), // newer wins
                analysis(200, score = 70, setEntryId = "set-b"),
                analysis(400, score = null, setEntryId = "set-b"), // unscored: no overwrite
                analysis(500, score = 99, setEntryId = null),      // unlinked: skipped
                analysis(600, score = 10, setEntryId = "set-a", deleted = true) // deleted: skipped
            )
        )
        assertEquals(mapOf("set-a" to 85, "set-b" to 70), map)
    }

    @Test
    fun `latestScoreBySet empty input`() {
        assertTrue(FormHistory.latestScoreBySet(emptyList()).isEmpty())
    }

    // ---- FormConfidence -------------------------------------------------

    @Test
    fun `confidence is null when no reps`() {
        assertNull(FormConfidence.derive(0, 0, 0, 0, 0))
        assertNull(FormConfidence.derive(0, 10, 10, 0, 0))
    }

    @Test
    fun `confidence is 1 for full coverage, 3 plus reps, no penalties`() {
        assertEquals(1.0, FormConfidence.derive(5, 20, 20, 0, 0)!!, 1e-9)
        assertEquals(1.0, FormConfidence.derive(3, 9, 9, 0, 0)!!, 1e-9)
    }

    @Test
    fun `confidence discounts few reps`() {
        assertEquals(0.8, FormConfidence.derive(1, 4, 4, 0, 0)!!, 1e-9)
        assertEquals(0.9, FormConfidence.derive(2, 8, 8, 0, 0)!!, 1e-9)
    }

    @Test
    fun `confidence scales with checklist coverage`() {
        // Half the checks measured, plenty of reps -> 0.5.
        assertEquals(0.5, FormConfidence.derive(6, 10, 20, 0, 0)!!, 1e-9)
        // Nothing measured -> 0.
        assertEquals(0.0, FormConfidence.derive(6, 0, 20, 0, 0)!!, 1e-9)
    }

    @Test
    fun `confidence penalizes not-measured checks and warnings`() {
        // 1.0 - 2*0.05 - 1*0.03 = 0.87
        assertEquals(0.87, FormConfidence.derive(5, 20, 20, 2, 1)!!, 1e-9)
    }

    @Test
    fun `confidence uses neutral coverage when no checklist data`() {
        assertEquals(0.5, FormConfidence.derive(4, 0, 0, 0, 0)!!, 1e-9)
    }

    @Test
    fun `confidence is clamped to 0 and 1`() {
        // Penalties far outweigh coverage.
        assertEquals(0.0, FormConfidence.derive(1, 1, 10, 20, 20)!!, 1e-9)
        // Defensive: measured > total cannot push it above 1.
        assertEquals(1.0, FormConfidence.derive(5, 30, 20, 0, 0)!!, 1e-9)
        // Negative penalty counts are treated as zero.
        assertEquals(1.0, FormConfidence.derive(5, 20, 20, -3, -2)!!, 1e-9)
    }

    @Test
    fun `confidence stays within bounds across inputs`() {
        for (reps in 1..8) {
            for (measured in 0..20 step 4) {
                for (nm in 0..6 step 2) {
                    for (warn in 0..6 step 2) {
                        val c = FormConfidence.derive(reps, measured, 20, nm, warn)!!
                        assertTrue("c=$c", c in 0.0..1.0)
                    }
                }
            }
        }
    }
}
