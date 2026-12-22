package com.evertrail.gymcoach

import com.evertrail.gymcoach.domain.planning.ProgrammeEngine
import com.evertrail.gymcoach.domain.planning.ScheduleEngine
import com.evertrail.gymcoach.domain.planning.ScheduleMode
import com.evertrail.gymcoach.domain.planning.StarterProgramGallery
import com.evertrail.gymcoach.domain.planning.TrainingSchedule
import com.evertrail.gymcoach.domain.progression.FullProgressionEngine
import com.evertrail.gymcoach.domain.progression.PrRecomputer
import com.evertrail.gymcoach.domain.progression.RepRangePrMatrix
import com.evertrail.gymcoach.domain.progression.SetSchemeBuilder
import com.evertrail.gymcoach.tracker.EquipmentKind
import com.evertrail.gymcoach.tracker.ExerciseCatalog
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.tracker.LinkedFormMetrics
import com.evertrail.gymcoach.tracker.LogMode
import com.evertrail.gymcoach.tracker.MuscleGroup
import com.evertrail.gymcoach.tracker.PrKind
import com.evertrail.gymcoach.tracker.ProgressionAction
import com.evertrail.gymcoach.tracker.ProgressionPolicy
import com.evertrail.gymcoach.tracker.RoutineExerciseSlot
import com.evertrail.gymcoach.tracker.RoutineTemplate
import com.evertrail.gymcoach.tracker.SetScheme
import com.evertrail.gymcoach.tracker.SetType
import com.evertrail.gymcoach.tracker.WorkoutExercise
import com.evertrail.gymcoach.tracker.WorkoutSession
import com.evertrail.gymcoach.tracker.WorkoutSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M2PlanningProgressionTest {

    private val place = GymPlace.COMMERCIAL_DEFAULT
    private val bench = ExerciseCatalog.findById("bb_bench_press")!!
    private val squat = ExerciseCatalog.findById("bb_back_squat")!!
    private val plank = ExerciseDef(
        id = "plank", name = "Plank", primaryMuscle = MuscleGroup.ABS,
        equipment = EquipmentKind.BODYWEIGHT, isBodyweight = true, logMode = LogMode.TIME
    )

    private fun session(
        id: String,
        ts: Long,
        ex: WorkoutExercise,
        isDeload: Boolean = false,
        noProg: Boolean = false
    ) = WorkoutSession(
        id = id, name = "Test", startedAtMs = ts, finishedAtMs = ts + 3600_000L,
        isDeload = isDeload, noProg = noProg, exercises = listOf(ex)
    )

    private fun setOf(
        w: Double,
        reps: Int,
        rir: Double? = 2.0,
        score: Int? = null,
        durSec: Int? = null,
        type: SetType = SetType.WORKING,
        left: Int? = null,
        right: Int? = null,
        id: String = "s_${System.nanoTime()}"
    ) = WorkoutSet(
        id = id, setIndex = 0, setType = type, weightKg = w, reps = reps,
        leftReps = left, rightReps = right, rir = rir,
        rpe = rir?.let { 10.0 - it },
        completed = true, completedAtMs = 1000L,
        durationSec = durSec,
        linkedForm = score?.let { LinkedFormMetrics(1L, it, reps) }
    )

    private fun cfg(
        exId: String = "bb_bench_press",
        sets: Int = 3,
        minR: Int = 6,
        maxR: Int = 8,
        policy: ProgressionPolicy = ProgressionPolicy.DOUBLE,
        rpeCap: Double? = null,
        tmKg: Double? = null,
        uni: Boolean = false
    ) = WorkoutExercise(
        id = "we", exerciseId = exId, orderIndex = 0,
        isUnilateral = uni, targetSets = sets, targetRepMin = minR, targetRepMax = maxR,
        progressionPolicy = policy, rpeCap = rpeCap, trainingMaxKg = tmKg
    )

    @Test
    fun progression_offLinearGreyskullDoubleSteady() {
        val cOff = cfg(policy = ProgressionPolicy.OFF)
        val hHit = listOf(session("1", 1000L, cOff.copy(sets = listOf(setOf(80.0, 8), setOf(80.0, 8), setOf(80.0, 8)))))
        assertEquals(ProgressionAction.KEEP, FullProgressionEngine.recommendNext(bench, cOff, hHit, place).action)

        val cLin = cfg(policy = ProgressionPolicy.LINEAR, minR = 5, maxR = 5)
        val hLin = listOf(session("1", 1000L, cLin.copy(sets = listOf(setOf(80.0, 5), setOf(80.0, 5), setOf(80.0, 5)))))
        val rLin = FullProgressionEngine.recommendNext(bench, cLin, hLin, place)
        assertEquals(ProgressionAction.ADD_WEIGHT, rLin.action)
        assertEquals(82.5, rLin.nextWeightKg!!, 0.01)

        // Greyskull: AMRAP >= 2x target triggers double jump (+5.0 kg)
        val cGs = cfg(policy = ProgressionPolicy.GREYSKULL, minR = 5, maxR = 5)
        val hGsDouble = listOf(session("1", 1000L, cGs.copy(sets = listOf(setOf(80.0, 5), setOf(80.0, 5), setOf(80.0, 10)))))
        assertEquals(85.0, FullProgressionEngine.recommendNext(bench, cGs, hGsDouble, place).nextWeightKg!!, 0.01)

        // Greyskull: 1 miss triggers -10% reset
        val hGsMiss = listOf(session("1", 1000L, cGs.copy(sets = listOf(setOf(80.0, 5), setOf(80.0, 4), setOf(80.0, 3)))))
        assertEquals(ProgressionAction.DELOAD_STALL, FullProgressionEngine.recommendNext(bench, cGs, hGsMiss, place).action)

        // Steady: targets minReps + 1 across all sets
        val cSt = cfg(policy = ProgressionPolicy.STEADY, minR = 6, maxR = 8)
        val hSt = listOf(session("1", 1000L, cSt.copy(sets = listOf(setOf(80.0, 8), setOf(80.0, 6), setOf(80.0, 6)))))
        val rSt = FullProgressionEngine.recommendNext(bench, cSt, hSt, place)
        assertEquals(ProgressionAction.ADD_REPS, rSt.action)
        assertEquals(7, rSt.nextRepTarget)
    }

    @Test
    fun progression_tripleUndulatingDensityLadderTimeWendlerAccumulation() {
        // Triple: reps hit -> add set (4 sets), then maxed sets -> add weight
        val cTri = cfg(sets = 3, minR = 6, maxR = 8, policy = ProgressionPolicy.TRIPLE)
        val hTri3 = listOf(session("1", 1000L, cTri.copy(sets = listOf(setOf(80.0, 8), setOf(80.0, 8), setOf(80.0, 8)))))
        assertEquals(4, FullProgressionEngine.recommendNext(bench, cTri, hTri3, place).nextSetTarget)
        val hTri5 = listOf(session("1", 1000L, cTri.copy(sets = (0 until 5).map { setOf(80.0, 8) })))
        val rTriUp = FullProgressionEngine.recommendNext(bench, cTri, hTri5, place)
        assertEquals(ProgressionAction.ADD_WEIGHT, rTriUp.action)
        assertEquals(3, rTriUp.nextSetTarget)

        // Undulating (DUP): 1st session done -> next is Moderate (90%)
        val cDup = cfg(minR = 5, maxR = 10, policy = ProgressionPolicy.UNDULATING)
        val hDup = listOf(session("1", 1000L, cDup.copy(sets = listOf(setOf(100.0, 5), setOf(100.0, 5), setOf(100.0, 5)))))
        val rDup = FullProgressionEngine.recommendNext(bench, cDup, hDup, place)
        assertTrue(rDup.why.contains("Moderate"))
        assertEquals(90.0, rDup.nextWeightKg!!, 0.5)

        // Density: hit total reps -> add weight
        val cDen = cfg(sets = 3, minR = 6, maxR = 8, policy = ProgressionPolicy.DENSITY)
        val hDen = listOf(session("1", 1000L, cDen.copy(sets = listOf(setOf(60.0, 10), setOf(60.0, 8), setOf(60.0, 6)))))
        assertEquals(ProgressionAction.ADD_WEIGHT, FullProgressionEngine.recommendNext(bench, cDen, hDen, place).action)

        // Ladder: not at top rung -> next rung
        val cLad = cfg(minR = 5, maxR = 8, policy = ProgressionPolicy.LADDER)
        val hLad = listOf(session("1", 1000L, cLad.copy(sets = listOf(setOf(70.0, 6), setOf(70.0, 5), setOf(70.0, 5)))))
        assertEquals(6, FullProgressionEngine.recommendNext(bench, cLad, hLad, place).nextRepTarget)

        // Time: bodyweight hold hits 30s -> +5s (35s)
        val cTime = cfg(exId = "plank", sets = 3, minR = 20, maxR = 30, policy = ProgressionPolicy.TIME)
        val hTime = listOf(session("1", 1000L, cTime.copy(sets = listOf(setOf(0.0, 0, durSec = 30), setOf(0.0, 0, durSec = 30), setOf(0.0, 0, durSec = 32)))))
        assertEquals(35, FullProgressionEngine.recommendNext(plank, cTime, hTime, place, targetDurationSec = 30).nextDurationSec)

        // Wendler 5/3/1: cycle 1 W1 (85%), cycle 2 W1 (+5 kg lower TM)
        val cW = cfg(exId = "bb_back_squat", sets = 3, minR = 1, maxR = 5, policy = ProgressionPolicy.WENDLER, tmKg = 100.0)
        val hW1 = listOf(session("1", 1000L, cW.copy(sets = listOf(setOf(85.0, 5)))))
        assertEquals(90.0, FullProgressionEngine.recommendNext(squat, cW, hW1, place).nextWeightKg!!, 0.5)
        val hW4 = (1..4).map { session("$it", it * 1000L, cW.copy(sets = listOf(setOf(85.0, 5)))) }
        val rW5 = FullProgressionEngine.recommendNext(squat, cW, hW4, place)
        assertTrue(rW5.why.contains("Cycle 2"))

        // Accumulation: ramps sets across weeks 1..4
        val cAcc = cfg(sets = 3, minR = 8, maxR = 10, policy = ProgressionPolicy.ACCUMULATION)
        val hAcc = listOf(session("1", 1000L, cAcc.copy(sets = listOf(setOf(70.0, 8), setOf(70.0, 8), setOf(70.0, 8)))))
        assertEquals(4, FullProgressionEngine.recommendNext(bench, cAcc, hAcc, place).nextSetTarget)
    }

    @Test
    fun progression_edgeCases_deloadUnilateralExtrasRpeCapAndFormOverlay() {
        val c = cfg(sets = 3, minR = 6, maxR = 8, policy = ProgressionPolicy.DOUBLE, rpeCap = 8.5)
        // RPE 9.5 > cap 8.5 holds load even when all reps hit
        val hCap = listOf(session("1", 1000L, c.copy(sets = listOf(setOf(80.0, 8, rir = 0.5), setOf(80.0, 8, rir = 0.5), setOf(80.0, 8, rir = 0.5)))))
        assertEquals(ProgressionAction.KEEP, FullProgressionEngine.recommendNext(bench, c, hCap, place).action)

        // Form < 65 overlay reduces weight even on DOUBLE policy
        val hBadForm = listOf(session("1", 1000L, c.copy(sets = listOf(setOf(80.0, 8, score = 58), setOf(80.0, 8, score = 85), setOf(80.0, 8, score = 85)))))
        assertEquals(ProgressionAction.REDUCE_FORM, FullProgressionEngine.recommendNext(bench, c, hBadForm, place).action)

        // Form 72 overlay holds load even when reps hit
        val hMidForm = listOf(session("1", 1000L, c.copy(sets = listOf(setOf(80.0, 8, score = 72), setOf(80.0, 8, score = 84), setOf(80.0, 8, score = 85)))))
        assertEquals(ProgressionAction.HOLD_FORM, FullProgressionEngine.recommendNext(bench, c, hMidForm, place).action)

        // Unilateral uses min(L, R) so L=8, R=6 is NOT a hit
        val cUni = cfg(sets = 2, minR = 6, maxR = 8, policy = ProgressionPolicy.DOUBLE, uni = true)
        val hUni = listOf(session("1", 1000L, cUni.copy(sets = listOf(setOf(20.0, 14, left = 8, right = 6), setOf(20.0, 14, left = 8, right = 6)))))
        assertEquals(ProgressionAction.ADD_REPS, FullProgressionEngine.recommendNext(bench, cUni, hUni, place).action)

        // Extra drop set and noProg deload session do not trigger stall
        val hCleanPlus = listOf(
            session("1", 1000L, c.copy(rpeCap = null, sets = listOf(setOf(80.0, 8), setOf(80.0, 8), setOf(80.0, 8), setOf(50.0, 3, type = SetType.DROP)))),
            session("2", 2000L, c.copy(rpeCap = null, sets = listOf(setOf(50.0, 4))), isDeload = true, noProg = true)
        )
        assertEquals(ProgressionAction.ADD_WEIGHT, FullProgressionEngine.recommendNext(bench, c.copy(rpeCap = null), hCleanPlus, place).action)
    }

    @Test
    fun setSchemeBuilder_generatesStraightTopBackoffAndPyramid() {
        val topSlot = RoutineExerciseSlot("bb_bench_press", targetSets = 3, targetRepMin = 6, targetRepMax = 10, setScheme = SetScheme.TOPSET_BACKOFF)
        val topSets = SetSchemeBuilder.buildWorkingSets(topSlot, 100.0, bench, place, 1000L, 0)
        assertEquals(3, topSets.size)
        assertEquals(SetType.TOP, topSets[0].setType)
        assertEquals(SetType.BACKOFF, topSets[1].setType)
        assertTrue(topSets[1].weightKg < topSets[0].weightKg)

        val pyrSlot = topSlot.copy(setScheme = SetScheme.PYRAMID)
        val pyrSets = SetSchemeBuilder.buildWorkingSets(pyrSlot, 100.0, bench, place, 1000L, 0)
        assertTrue(pyrSets[0].weightKg < pyrSets[2].weightKg)
    }

    @Test
    fun prRecomputer_andRepRangeMatrix_stayConsistentAfterEdits() {
        val s1 = session("s1", 1000L, cfg(sets = 1).copy(sets = listOf(setOf(80.0, 8, score = 84, id = "a"))))
        val s2 = session("s2", 2000L, cfg(sets = 1).copy(sets = listOf(setOf(90.0, 5, score = 88, id = "b"))))
        val recomputed = PrRecomputer.recomputeHistoryPrs(listOf(s2, s1))
        assertTrue(recomputed[1].exercises[0].sets[0].prBadges.contains(PrKind.WEIGHT))

        // Drop s2 weight to 70 -> no longer a weight PR
        val edited = listOf(s1, s2.copy(exercises = listOf(s2.exercises[0].copy(sets = listOf(setOf(70.0, 5, score = 80, id = "b"))))))
        val reEdited = PrRecomputer.recomputeHistoryPrs(edited)
        assertFalse(reEdited[1].exercises[0].sets[0].prBadges.contains(PrKind.WEIGHT))

        val matrix = RepRangePrMatrix.compute("bb_bench_press", recomputed)
        val rm5 = matrix.first { it.repBucket == 5 }
        val rm8 = matrix.first { it.repBucket == 8 }
        assertEquals(90.0, rm5.bestWeightKg!!, 0.01)
        assertEquals(88, rm5.bestFormScoreAtWeight)
        assertEquals(80.0, rm8.bestWeightKg!!, 0.01)
    }

    @Test
    fun scheduleEngine_handlesWeekdayMoveRotationAndDeloadControls() {
        val rA = RoutineTemplate("rA", "Upper")
        val rB = RoutineTemplate("rB", "Lower")
        val baseDay = 20_000L

        // Weekday grid + single-day move
        val wkSched = TrainingSchedule(
            mode = ScheduleMode.WEEKDAY_GRID,
            weekdayMap = mapOf(1 to "rA", 2 to "rB"),
            deloadEveryWeeks = 4,
            deloadAnchorEpochDay = baseDay
        )
        assertEquals("rA", ScheduleEngine.resolveDay(wkSched, listOf(rA, rB), baseDay, 1).routine?.id)
        val moved = ScheduleEngine.moveSingleDay(
            wkSched,
            ScheduleEngine.epochDayToDateKey(baseDay),
            ScheduleEngine.epochDayToDateKey(baseDay + 1),
            "rA"
        )
        assertTrue(ScheduleEngine.resolveDay(moved, listOf(rA, rB), baseDay, 1).isRest)
        assertEquals("rA", ScheduleEngine.resolveDay(moved, listOf(rA, rB), baseDay + 1, 2).routine?.id)

        // Rolling queue + advance
        val qSched = TrainingSchedule(
            mode = ScheduleMode.ROTATION_QUEUE,
            rotationIds = listOf("rA", TrainingSchedule.REST_TOKEN, "rB"),
            rotationIndex = 0
        )
        assertEquals("rA", ScheduleEngine.resolveDay(qSched, listOf(rA, rB)).routine?.id)
        val q1 = ScheduleEngine.advanceRotation(qSched)
        assertTrue(ScheduleEngine.resolveDay(q1, listOf(rA, rB)).isRest)
        val q2 = ScheduleEngine.advanceRotation(q1)
        assertEquals("rB", ScheduleEngine.resolveDay(q2, listOf(rA, rB)).routine?.id)

        // Deload cadence week 4 -> due, Shift +1 -> not due, Skip -> not due
        val wk4Day = baseDay + 21L
        assertTrue(ScheduleEngine.resolveDay(wkSched, listOf(rA, rB), wk4Day, 1).isDeloadWeek)
        assertFalse(ScheduleEngine.resolveDay(ScheduleEngine.shiftDeload(wkSched, 1), listOf(rA, rB), wk4Day, 1).isDeloadWeek)
        assertFalse(ScheduleEngine.resolveDay(ScheduleEngine.skipDeloadWeek(wkSched, 4), listOf(rA, rB), wk4Day, 1).isDeloadWeek)
    }

    @Test
    fun programmeEngine_andStarterGallery_areValid() {
        val tmpl = ProgrammeEngine.BUILT_IN_TEMPLATES.first()
        val w1 = ProgrammeEngine.resolveCurrentWeek(tmpl)
        assertNotNull(w1)
        val paused = ProgrammeEngine.togglePause(tmpl)
        assertNull(ProgrammeEngine.resolveCurrentWeek(paused))
        var p = tmpl
        repeat(tmpl.durationWeeks) { p = ProgrammeEngine.advanceWeek(p) }
        assertEquals(1, p.currentWeek)
        assertEquals(1, p.completedCycles)

        val validIds = ExerciseCatalog.ALL.map { it.id }.toSet()
        assertEquals(7, StarterProgramGallery.ALL.size)
        StarterProgramGallery.ALL.forEach { sp ->
            assertTrue("Empty routines in ${sp.name}", sp.routines.isNotEmpty())
            sp.routines.forEach { rt ->
                assertTrue("Empty slots in ${rt.name}", rt.slots.isNotEmpty())
                rt.slots.forEach { slot ->
                    assertTrue("Invalid exerciseId ${slot.exerciseId} in ${rt.name}", slot.exerciseId in validIds)
                }
            }
        }
    }
}
