package com.evertrail.gymcoach.domain

import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoggingMathTest {

    private val now = 1_700_000_000_000L
    private var nextId = 0

    private fun set(
        weightKg: Double?,
        reps: Int?,
        setType: String = "working",
        completed: Boolean = true,
        deleted: Boolean = false
    ): SetEntryEntity = SetEntryEntity(
        id = "set-${nextId++}",
        workoutExerciseId = "we-1",
        orderIndex = nextId,
        setType = setType,
        weightKg = weightKg,
        reps = reps,
        completedAt = if (completed) now else null,
        createdAt = now,
        updatedAt = now,
        deletedAt = if (deleted) now else null
    )

    private fun exercise(id: String, primaryMuscle: String): ExerciseEntity =
        ExerciseEntity(
            id = id,
            slug = id,
            name = id,
            primaryMuscle = primaryMuscle,
            createdAt = now,
            updatedAt = now
        )

    // ---- e1rmEpley ----

    @Test
    fun epleySingleRepIsTheWeight() {
        assertEquals(100.0, LoggingMath.e1rmEpley(100.0, 1)!!, 1e-9)
    }

    @Test
    fun epleyScalesWithReps() {
        // 100 x (1 + 10/30) = 133.33...
        assertEquals(133.333, LoggingMath.e1rmEpley(100.0, 10)!!, 0.001)
        // 60 x (1 + 5/30) = 70
        assertEquals(70.0, LoggingMath.e1rmEpley(60.0, 5)!!, 1e-9)
    }

    @Test
    fun epleyRejectsMissingOrNonPositiveInput() {
        assertNull(LoggingMath.e1rmEpley(null, 5))
        assertNull(LoggingMath.e1rmEpley(100.0, null))
        assertNull(LoggingMath.e1rmEpley(0.0, 5))
        assertNull(LoggingMath.e1rmEpley(-20.0, 5))
        assertNull(LoggingMath.e1rmEpley(100.0, 0))
    }

    // ---- volume ----

    @Test
    fun setVolumeIsWeightTimesRepsForCompletedSets() {
        assertEquals(500.0, LoggingMath.setVolumeKg(set(100.0, 5)), 1e-9)
        // Warmups count toward plain volume; callers filter if unwanted.
        assertEquals(200.0, LoggingMath.setVolumeKg(set(40.0, 5, setType = "warmup")), 1e-9)
    }

    @Test
    fun setVolumeIsZeroForIncompleteDeletedOrEmptySets() {
        assertEquals(0.0, LoggingMath.setVolumeKg(set(100.0, 5, completed = false)), 1e-9)
        assertEquals(0.0, LoggingMath.setVolumeKg(set(100.0, 5, deleted = true)), 1e-9)
        assertEquals(0.0, LoggingMath.setVolumeKg(set(null, 5)), 1e-9)
        assertEquals(0.0, LoggingMath.setVolumeKg(set(100.0, null)), 1e-9)
        assertEquals(0.0, LoggingMath.setVolumeKg(set(0.0, 5)), 1e-9)
    }

    @Test
    fun workoutVolumeSumsCountedSets() {
        val sets = listOf(
            set(100.0, 5),
            set(100.0, 5),
            set(60.0, 10),
            set(200.0, 1, completed = false)
        )
        assertEquals(1600.0, LoggingMath.workoutVolumeKg(sets), 1e-9)
        assertEquals(0.0, LoggingMath.workoutVolumeKg(emptyList()), 1e-9)
    }

    // ---- computePrs ----

    @Test
    fun prsFromWorkingDropAndFailureSets() {
        val prs = LoggingMath.computePrs(
            listOf(
                set(100.0, 5),                       // e1RM 116.67, volume 500
                set(110.0, 2),                       // heaviest, e1RM 117.33
                set(80.0, 12, setType = "drop"),     // e1RM 112, volume 960
                set(60.0, 20, setType = "failure")   // most reps, volume 1200
            )
        )
        assertEquals(110.0, prs.heaviestKg!!, 1e-9)
        assertEquals(117.333, prs.bestE1rmKg!!, 0.001)
        assertEquals(60.0 to 20, prs.mostRepsAtWeight)
        assertEquals(1200.0, prs.bestVolumeSetKg!!, 1e-9)
    }

    @Test
    fun prsIgnoreWarmupsIncompleteDeletedAndEmptySets() {
        val prs = LoggingMath.computePrs(
            listOf(
                set(200.0, 1, setType = "warmup"),
                set(190.0, 1, completed = false),
                set(180.0, 1, deleted = true),
                set(null, 10),
                set(100.0, null),
                set(90.0, 3)
            )
        )
        assertEquals(90.0, prs.heaviestKg!!, 1e-9)
        assertEquals(99.0, prs.bestE1rmKg!!, 1e-9)
        assertEquals(90.0 to 3, prs.mostRepsAtWeight)
        assertEquals(270.0, prs.bestVolumeSetKg!!, 1e-9)
    }

    @Test
    fun prsAreNullWhenNothingEligible() {
        val prs = LoggingMath.computePrs(listOf(set(40.0, 10, setType = "warmup")))
        assertNull(prs.heaviestKg)
        assertNull(prs.bestE1rmKg)
        assertNull(prs.mostRepsAtWeight)
        assertNull(prs.bestVolumeSetKg)
        assertEquals(prs, LoggingMath.computePrs(emptyList()))
    }

    @Test
    fun mostRepsTieBreaksTowardHeavierWeight() {
        val prs = LoggingMath.computePrs(listOf(set(50.0, 10), set(70.0, 10)))
        assertEquals(70.0 to 10, prs.mostRepsAtWeight)
    }

    // ---- newPrs ----

    @Test
    fun newPrsDetectHeaviestE1rmAndVolume() {
        val before = listOf(set(100.0, 5)) // heaviest 100, e1RM 116.67, volume 500
        val achievements = LoggingMath.newPrs(
            before,
            listOf(set(105.0, 5)), // heaviest 105, e1RM 122.5, volume 525
            "Barbell Bench Press"
        )
        assertEquals(
            listOf("heaviest", "e1rm", "volume"),
            achievements.map { it.kind }
        )
        assertEquals("Barbell Bench Press heaviest weight", achievements[0].label)
        assertEquals(105.0, achievements[0].value, 1e-9)
        assertEquals(122.5, achievements[1].value, 1e-9)
        assertEquals(525.0, achievements[2].value, 1e-9)
    }

    @Test
    fun newPrsEmptyWhenNothingBeaten() {
        val before = listOf(set(100.0, 5), set(110.0, 2))
        // Equal bests are not new records.
        assertTrue(
            LoggingMath.newPrs(before, listOf(set(110.0, 2)), "Squat").isEmpty()
        )
        assertTrue(
            LoggingMath.newPrs(before, listOf(set(90.0, 5)), "Squat").isEmpty()
        )
        // A heavy warmup never sets a record.
        assertTrue(
            LoggingMath.newPrs(
                before,
                listOf(set(150.0, 1, setType = "warmup")),
                "Squat"
            ).isEmpty()
        )
    }

    @Test
    fun newPrsEmptyWithoutPriorHistory() {
        // First session establishes the baseline.
        assertTrue(
            LoggingMath.newPrs(emptyList(), listOf(set(100.0, 5)), "Squat").isEmpty()
        )
        assertTrue(
            LoggingMath.newPrs(
                listOf(set(40.0, 10, setType = "warmup")),
                listOf(set(100.0, 5)),
                "Squat"
            ).isEmpty()
        )
    }

    @Test
    fun newPrsDetectMostRepsAtPreviouslyLiftedWeight() {
        val before = listOf(set(100.0, 5), set(120.0, 1))
        // 100x6: volume 600 > 500 and e1RM 120 > 116.67 also fire; reps too.
        val achievements = LoggingMath.newPrs(before, listOf(set(100.0, 6)), "Squat")
        val reps = achievements.single { it.kind == "reps" }
        assertEquals("Squat most reps at 100 kg", reps.label)
        assertEquals(6.0, reps.value, 1e-9)

        // Reps at a never-lifted weight are not a reps PR.
        val noRepsPr = LoggingMath.newPrs(before, listOf(set(80.0, 15)), "Squat")
        assertTrue(noRepsPr.none { it.kind == "reps" })
    }

    // ---- setsPerMuscle ----

    @Test
    fun setsPerMuscleCountsCompletedNonWarmupByPrimaryMuscle() {
        val counts = LoggingMath.setsPerMuscle(
            listOf(
                exercise("barbell-bench-press", "Chest") to listOf(
                    set(100.0, 5),
                    set(100.0, 5),
                    set(40.0, 10, setType = "warmup"),
                    set(100.0, 5, completed = false)
                ),
                exercise("incline-dumbbell-press", "Chest") to listOf(
                    set(30.0, 10, setType = "drop")
                ),
                exercise("barbell-curl", "Biceps") to listOf(
                    set(40.0, 8),
                    set(40.0, 8, deleted = true)
                ),
                exercise("plank", "Core") to emptyList()
            )
        )
        assertEquals(mapOf("Chest" to 3, "Biceps" to 1), counts)
        // Ordered by count descending.
        assertEquals(listOf("Chest", "Biceps"), counts.keys.toList())
    }

    // ---- plateCalculator ----

    @Test
    fun platesGreedyPerSide() {
        assertEquals(listOf(25.0, 15.0), LoggingMath.plateCalculator(100.0))
        assertEquals(listOf(20.0), LoggingMath.plateCalculator(60.0))
        assertEquals(
            listOf(25.0, 15.0, 1.25),
            LoggingMath.plateCalculator(102.5)
        )
        assertEquals(
            listOf(25.0, 25.0, 25.0, 25.0),
            LoggingMath.plateCalculator(220.0)
        )
    }

    @Test
    fun platesEmptyAtOrBelowBar() {
        assertEquals(emptyList<Double>(), LoggingMath.plateCalculator(20.0))
        assertEquals(emptyList<Double>(), LoggingMath.plateCalculator(15.0))
        assertEquals(emptyList<Double>(), LoggingMath.plateCalculator(Double.NaN))
    }

    @Test
    fun platesRespectCustomBarAndPlateSet() {
        assertEquals(
            listOf(20.0),
            LoggingMath.plateCalculator(55.0, barKg = 15.0)
        )
        assertEquals(
            listOf(10.0, 10.0),
            LoggingMath.plateCalculator(
                60.0,
                platesKg = listOf(10.0, 5.0)
            )
        )
        // Unmakeable exact target: greedy partial load not exceeding it.
        assertEquals(listOf(20.0), LoggingMath.plateCalculator(61.0))
    }

    // ---- formatDuration ----

    @Test
    fun formatDurationMinutesAndHours() {
        assertEquals("0:00", LoggingMath.formatDuration(0))
        assertEquals("0:45", LoggingMath.formatDuration(45))
        assertEquals("1:05", LoggingMath.formatDuration(65))
        assertEquals("59:59", LoggingMath.formatDuration(3599))
        assertEquals("1:00:00", LoggingMath.formatDuration(3600))
        assertEquals("1:02:05", LoggingMath.formatDuration(3725))
        assertEquals("0:00", LoggingMath.formatDuration(-30))
    }

    // ---- top-level delegating API ----

    @Test
    fun topLevelFunctionsDelegate() {
        assertEquals(70.0, e1rmEpley(60.0, 5)!!, 1e-9)
        assertEquals("1:05", formatDuration(65))
        assertEquals(listOf(20.0), plateCalculator(60.0))
        val prs: PersonalRecords = computePrs(listOf(set(100.0, 5)))
        assertEquals(100.0, prs.heaviestKg!!, 1e-9)
    }
}
