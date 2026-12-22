package com.evertrail.gymcoach

import com.evertrail.gymcoach.domain.workout.AssistedBodyweightMath
import com.evertrail.gymcoach.domain.workout.EquipmentLoadSnapper
import com.evertrail.gymcoach.domain.workout.ForgottenWorkoutGuard
import com.evertrail.gymcoach.domain.workout.RoutineTemplateDiffEngine
import com.evertrail.gymcoach.domain.workout.SupersetFlowEngine
import com.evertrail.gymcoach.domain.workout.WeightTypoGuard
import com.evertrail.gymcoach.tracker.EquipmentKind
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.GymPlace
import com.evertrail.gymcoach.tracker.MuscleGroup
import com.evertrail.gymcoach.tracker.RoutineExerciseSlot
import com.evertrail.gymcoach.tracker.RoutineTemplate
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

class M1GymFloorTest {

    private fun makeSet(
        id: String,
        weightKg: Double = 60.0,
        reps: Int = 8,
        setType: SetType = SetType.WORKING,
        completed: Boolean = false,
        completedAtMs: Long? = null
    ) = WorkoutSet(
        id = id,
        setIndex = 0,
        setType = setType,
        weightKg = weightKg,
        reps = reps,
        completed = completed,
        completedAtMs = completedAtMs
    )

    private fun makeEx(
        id: String,
        exerciseId: String,
        sets: List<WorkoutSet>,
        restSeconds: Int = 90,
        supersetGroupId: String? = null,
        swappedFrom: String? = null
    ) = WorkoutExercise(
        id = id,
        exerciseId = exerciseId,
        orderIndex = 0,
        restSeconds = restSeconds,
        supersetGroupId = supersetGroupId,
        swappedFromExerciseId = swappedFrom,
        sets = sets
    )

    @Test
    fun supersetFlow_singleSet_firesRestNormally() {
        val s1 = makeSet("s1", completed = true)
        val ex = makeEx("e1", "bench_press", listOf(s1, makeSet("s2")), restSeconds = 120)
        val step = SupersetFlowEngine.onSetCompleted(listOf(ex), 0, s1)
        assertTrue(step.shouldFireRest)
        assertEquals(120, step.restSeconds)
        assertEquals(0, step.nextExerciseIndex)
        assertTrue(step.roundCompleted)
    }

    @Test
    fun supersetFlow_twoExercises_advancesThenRestsAtEndOfRound() {
        val a1 = makeSet("a1", completed = true)
        val b1Open = makeSet("b1", completed = false)
        val exA = makeEx("eA", "bench_press", listOf(a1, makeSet("a2")), restSeconds = 90, supersetGroupId = "A")
        val exB = makeEx("eB", "barbell_row", listOf(b1Open, makeSet("b2")), restSeconds = 120, supersetGroupId = "A")

        // Completing A1 moves to B1 with NO rest.
        val afterA1 = SupersetFlowEngine.onSetCompleted(listOf(exA, exB), 0, a1)
        assertFalse(afterA1.shouldFireRest)
        assertEquals(0, afterA1.restSeconds)
        assertEquals(1, afterA1.nextExerciseIndex)
        assertFalse(afterA1.roundCompleted)

        // Completing B1 catches up the round -> fires max group rest (120s) and cycles back to A.
        val b1Done = b1Open.copy(completed = true)
        val exBDone = exB.copy(sets = listOf(b1Done, makeSet("b2")))
        val afterB1 = SupersetFlowEngine.onSetCompleted(listOf(exA, exBDone), 1, b1Done)
        assertTrue(afterB1.shouldFireRest)
        assertEquals(120, afterB1.restSeconds)
        assertEquals(0, afterB1.nextExerciseIndex)
        assertTrue(afterB1.roundCompleted)
    }

    @Test
    fun supersetFlow_threeExercisesGiantSet_cyclesInOrder() {
        val a1 = makeSet("a1", completed = true)
        val exA = makeEx("eA", "a", listOf(a1, makeSet("a2")), restSeconds = 60, supersetGroupId = "G")
        val exB = makeEx("eB", "b", listOf(makeSet("b1"), makeSet("b2")), restSeconds = 75, supersetGroupId = "G")
        val exC = makeEx("eC", "c", listOf(makeSet("c1"), makeSet("c2")), restSeconds = 105, supersetGroupId = "G")

        val step1 = SupersetFlowEngine.onSetCompleted(listOf(exA, exB, exC), 0, a1)
        assertFalse(step1.shouldFireRest)
        assertEquals(1, step1.nextExerciseIndex)

        val b1 = makeSet("b1", completed = true)
        val exBDone = exB.copy(sets = listOf(b1, makeSet("b2")))
        val step2 = SupersetFlowEngine.onSetCompleted(listOf(exA, exBDone, exC), 1, b1)
        assertFalse(step2.shouldFireRest)
        assertEquals(2, step2.nextExerciseIndex)

        val c1 = makeSet("c1", completed = true)
        val exCDone = exC.copy(sets = listOf(c1, makeSet("c2")))
        val step3 = SupersetFlowEngine.onSetCompleted(listOf(exA, exBDone, exCDone), 2, c1)
        assertTrue(step3.shouldFireRest)
        assertEquals(105, step3.restSeconds)
        assertEquals(0, step3.nextExerciseIndex)
    }

    @Test
    fun supersetFlow_warmupSkipsRestAndRotation() {
        val w1 = makeSet("w1", setType = SetType.WARMUP, completed = true)
        val exA = makeEx("eA", "bench_press", listOf(w1, makeSet("a1")), restSeconds = 120, supersetGroupId = "A")
        val exB = makeEx("eB", "row", listOf(makeSet("b1")), restSeconds = 120, supersetGroupId = "A")

        val step = SupersetFlowEngine.onSetCompleted(listOf(exA, exB), 0, w1)
        assertFalse(step.shouldFireRest)
        assertEquals(0, step.restSeconds)
        assertEquals(0, step.nextExerciseIndex)
    }

    @Test
    fun weightTypoGuard_catchesTenXTypoAndAllowsNormalProgression() {
        val hist = listOf(
            WorkoutSession(
                id = "h1",
                name = "Push",
                startedAtMs = 1_000L,
                finishedAtMs = 4_000L,
                exercises = listOf(
                    makeEx("e1", "bench_press", listOf(makeSet("s1", weightKg = 100.0, completed = true)))
                )
            )
        )

        val typo = WeightTypoGuard.check("bench_press", 1000.0, hist)
        assertNotNull(typo)
        assertEquals(100.0, typo!!.suggestedKg!!, 0.01)

        val normal = WeightTypoGuard.check("bench_press", 105.0, hist)
        assertNull(normal)

        val noHistTypo = WeightTypoGuard.check("new_lift", 450.0, emptyList())
        assertNotNull(noHistTypo)
        assertEquals(45.0, noHistTypo!!.suggestedKg!!, 0.01)
    }

    @Test
    fun forgottenWorkoutGuard_handlesNormalStaleAndPaused() {
        val base = 1_000_000_000L
        val hour = 3_600_000L
        val normal = WorkoutSession(
            id = "s_normal",
            name = "Push",
            startedAtMs = base,
            exercises = listOf(makeEx("e1", "bench", listOf(makeSet("w1", completed = true, completedAtMs = base + 15 * 60_000L))))
        )
        assertNull(ForgottenWorkoutGuard.check(normal, base + 45 * 60_000L))

        val lastSetAt = base + 30 * 60_000L
        val stale = WorkoutSession(
            id = "s_stale",
            name = "Push",
            startedAtMs = base,
            exercises = listOf(makeEx("e1", "bench", listOf(makeSet("w1", completed = true, completedAtMs = lastSetAt))))
        )
        val alert = ForgottenWorkoutGuard.check(stale, base + 4 * hour)
        assertNotNull(alert)
        assertEquals(lastSetAt, alert!!.suggestedFinishAtMs)

        val paused = stale.copy(pausedAtMs = base + 40 * 60_000L)
        assertNull(ForgottenWorkoutGuard.check(paused, base + 4 * hour))
        assertNotNull(ForgottenWorkoutGuard.check(paused, base + 7 * hour))
    }

    @Test
    fun routineTemplateDiffEngine_detectsSwapsAndIgnoresIdentical() {
        val routine = RoutineTemplate(
            id = "rt1",
            name = "Upper",
            splitTag = "UL",
            slots = listOf(
                RoutineExerciseSlot("bench_press", targetSets = 3),
                RoutineExerciseSlot("barbell_row", targetSets = 3)
            )
        )
        val identicalSession = WorkoutSession(
            id = "ws1",
            name = "Upper",
            routineId = "rt1",
            startedAtMs = 1000L,
            exercises = listOf(
                makeEx("e1", "bench_press", listOf(makeSet("1"), makeSet("2"), makeSet("3"))),
                makeEx("e2", "barbell_row", listOf(makeSet("4"), makeSet("5"), makeSet("6")))
            )
        )
        assertNull(RoutineTemplateDiffEngine.computeOffer(identicalSession, routine))

        val changedSession = WorkoutSession(
            id = "ws2",
            name = "Upper",
            routineId = "rt1",
            startedAtMs = 1000L,
            exercises = listOf(
                makeEx("e1", "incline_db_press", listOf(makeSet("1"), makeSet("2"), makeSet("3"), makeSet("4")), swappedFrom = "bench_press"),
                makeEx("e2", "barbell_row", listOf(makeSet("5"), makeSet("6"), makeSet("7")))
            )
        )
        val offer = RoutineTemplateDiffEngine.computeOffer(changedSession, routine)
        assertNotNull(offer)
        assertEquals("incline_db_press", offer!!.updatedRoutine.slots[0].exerciseId)
        assertEquals(4, offer.updatedRoutine.slots[0].targetSets)
    }

    @Test
    fun equipmentLoadSnapper_usesEzBarAndCustomMachineStacks() {
        val stack = listOf(5.0, 12.5, 20.0, 27.5, 35.0)
        val place = GymPlace(
            id = "home",
            name = "Home",
            barWeightKg = 20.0,
            barDefaults = mapOf("barbell" to 20.0, "ez_bar" to 10.0),
            stackWeights = mapOf("lat_pulldown" to stack)
        )
        val ezDef = ExerciseDef(
            id = "ez_curl",
            name = "EZ Curl",
            primaryMuscle = MuscleGroup.BICEPS,
            equipment = EquipmentKind.EZ_BAR
        )
        val latDef = ExerciseDef(
            id = "lat_pulldown",
            name = "Lat Pulldown",
            primaryMuscle = MuscleGroup.LATS,
            equipment = EquipmentKind.CABLE
        )

        assertEquals(10.0, EquipmentLoadSnapper.barWeightFor(ezDef, place), 0.001)
        assertEquals(20.0, EquipmentLoadSnapper.snapWeight(22.0, latDef, place), 0.001)
        assertEquals(27.5, EquipmentLoadSnapper.nextStackWeight(20.0, stack, stepUp = true), 0.001)
        assertEquals(12.5, EquipmentLoadSnapper.nextStackWeight(20.0, stack, stepUp = false), 0.001)
    }

    @Test
    fun assistedBodyweightMath_weightedAndAssisted() {
        assertEquals(100.0, AssistedBodyweightMath.effectiveLoadKg(20.0, 80.0, isBodyweight = true, isAssisted = false), 0.001)
        assertEquals(55.0, AssistedBodyweightMath.effectiveLoadKg(25.0, 80.0, isBodyweight = true, isAssisted = true), 0.001)
        assertEquals(0.0, AssistedBodyweightMath.effectiveLoadKg(100.0, 80.0, isBodyweight = true, isAssisted = true), 0.001)
        assertEquals(60.0, AssistedBodyweightMath.effectiveLoadKg(60.0, 80.0, isBodyweight = false, isAssisted = false), 0.001)
    }

    @Test
    fun workoutSession_durationSubtractsPausedTime() {
        val t0 = 1_000_000L
        val session = WorkoutSession(
            id = "s1",
            name = "Legs",
            startedAtMs = t0,
            pausedTotalMs = 10 * 60_000L,
            pausedAtMs = t0 + 30 * 60_000L
        )
        // 45 min elapsed wall clock, 10 min prior pause + 15 min active pause = 20 min active.
        assertEquals(20, session.durationMinutes(t0 + 45 * 60_000L))
    }

    @Test
    fun gymPlace_jsonRoundTripPreservesBarsAndStacks() {
        val original = GymPlace(
            id = "iron_gym",
            name = "Iron Works",
            barWeightKg = 20.0,
            barDefaults = mapOf("barbell" to 20.0, "ez_bar" to 10.0, "trap_bar" to 25.0),
            stackWeights = mapOf("cable_row" to listOf(7.5, 15.0, 22.5, 30.0))
        )
        val restored = GymPlace.fromJson(original.toJson())
        assertEquals(original.id, restored.id)
        assertEquals(10.0, restored.barDefaults["ez_bar"]!!, 0.001)
        assertEquals(25.0, restored.barDefaults["trap_bar"]!!, 0.001)
        assertEquals(listOf(7.5, 15.0, 22.5, 30.0), restored.stackWeights["cable_row"])
    }
}
