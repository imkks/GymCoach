package com.evertrail.gymcoach.domain

import com.evertrail.gymcoach.data.BodyMetricEntity
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.data.WorkoutEntity
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressMathTest {

    private val zone: ZoneId = ZoneId.of("UTC")
    private var nextId = 0

    private fun dayMillis(date: LocalDate, hour: Int = 12): Long =
        date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun exercise(
        id: String,
        name: String = id,
        primaryMuscle: String = "Chest",
        deleted: Boolean = false
    ): ExerciseEntity = ExerciseEntity(
        id = id,
        slug = id,
        name = name,
        primaryMuscle = primaryMuscle,
        createdAt = 1_000L,
        updatedAt = 1_000L,
        deletedAt = if (deleted) 2_000L else null
    )

    private fun timedSet(
        startedAt: Long,
        exercise: ExerciseEntity,
        weightKg: Double?,
        reps: Int?,
        setType: String = "working",
        completed: Boolean = true,
        deleted: Boolean = false
    ): ProgressMath.TimedSet = ProgressMath.TimedSet(
        workoutStartedAt = startedAt,
        exercise = exercise,
        set = SetEntryEntity(
            id = "set-${nextId++}",
            workoutExerciseId = "we-1",
            orderIndex = nextId,
            setType = setType,
            weightKg = weightKg,
            reps = reps,
            completedAt = if (completed) startedAt + 60_000L else null,
            createdAt = startedAt,
            updatedAt = startedAt,
            deletedAt = if (deleted) startedAt + 120_000L else null
        )
    )

    // ---- exerciseSeries ----

    @Test
    fun exerciseSeriesAggregatesPerSessionAndSortsAscending() {
        val bench = exercise("bench")
        val squat = exercise("squat", primaryMuscle = "Quads")
        val t1 = 1_000_000L
        val t2 = 2_000_000L
        val sets = listOf(
            // Session 2 listed first to prove sorting.
            timedSet(t2, bench, 110.0, 3),
            timedSet(t2, bench, 100.0, 8),
            timedSet(t1, bench, 100.0, 5),
            timedSet(t1, bench, 90.0, 10),
            // Noise: other exercise, warmup, incomplete, deleted.
            timedSet(t1, squat, 140.0, 5),
            timedSet(t1, bench, 200.0, 1, setType = "warmup"),
            timedSet(t2, bench, 200.0, 1, completed = false),
            timedSet(t2, bench, 200.0, 1, deleted = true)
        )

        val e1rm = ProgressMath.exerciseSeries(
            sets, "bench", ProgressMath.ExerciseMetric.E1RM
        )
        assertEquals(2, e1rm.size)
        assertEquals(t1, e1rm[0].timestamp)
        // max(100x5 -> 116.67, 90x10 -> 120)
        assertEquals(120.0, e1rm[0].value, 1e-9)
        assertEquals(t2, e1rm[1].timestamp)
        // max(110x3 -> 121, 100x8 -> 126.67)
        assertEquals(100.0 * (1.0 + 8.0 / 30.0), e1rm[1].value, 1e-9)

        val topSet = ProgressMath.exerciseSeries(
            sets, "bench", ProgressMath.ExerciseMetric.TOP_SET
        )
        assertEquals(listOf(100.0, 110.0), topSet.map { it.value })

        val volume = ProgressMath.exerciseSeries(
            sets, "bench", ProgressMath.ExerciseMetric.VOLUME
        )
        assertEquals(listOf(100.0 * 5 + 90.0 * 10, 110.0 * 3 + 100.0 * 8),
            volume.map { it.value })
    }

    @Test
    fun exerciseSeriesOmitsSessionsWithoutContributingSets() {
        val pullUp = exercise("pull-up", primaryMuscle = "Back")
        val sets = listOf(
            timedSet(1_000L, pullUp, null, 10),
            timedSet(2_000L, pullUp, 20.0, 5)
        )
        for (metric in ProgressMath.ExerciseMetric.entries) {
            val series = ProgressMath.exerciseSeries(sets, "pull-up", metric)
            assertEquals(metric.name, 1, series.size)
            assertEquals(2_000L, series[0].timestamp)
        }
        assertTrue(
            ProgressMath.exerciseSeries(sets, "missing", ProgressMath.ExerciseMetric.E1RM)
                .isEmpty()
        )
    }

    // ---- weeklyMuscleSets ----

    @Test
    fun weeklyMuscleSetsRespectsWindowBoundaries() {
        val bench = exercise("bench", primaryMuscle = "Chest")
        val row = exercise("row", primaryMuscle = "Back")
        val weekStart = dayMillis(LocalDate.of(2026, 12, 14), hour = 0)
        val weekMillis = 7L * 24 * 60 * 60 * 1000
        val sets = listOf(
            timedSet(weekStart - 1, bench, 100.0, 5),          // before: out
            timedSet(weekStart, bench, 100.0, 5),              // start: in
            timedSet(weekStart + 1_000L, bench, 100.0, 5),     // in
            timedSet(weekStart + 2_000L, bench, 60.0, 10, setType = "warmup"), // out
            timedSet(weekStart + weekMillis - 1, row, 80.0, 8), // end-1: in
            timedSet(weekStart + weekMillis, row, 80.0, 8)      // end: out
        )
        val result = ProgressMath.weeklyMuscleSets(sets, weekStart)
        assertEquals(
            listOf(
                ProgressMath.MuscleWeek("Chest", 2, 10, 20),
                ProgressMath.MuscleWeek("Back", 1, 10, 20)
            ),
            result
        )
        val custom = ProgressMath.weeklyMuscleSets(sets, weekStart, targetMin = 6, targetMax = 12)
        assertEquals(6, custom[0].targetMin)
        assertEquals(12, custom[0].targetMax)
    }

    @Test
    fun weeklyMuscleSetsSortsByCountThenName() {
        val a = exercise("a", primaryMuscle = "Zulu")
        val b = exercise("b", primaryMuscle = "Alpha")
        val c = exercise("c", primaryMuscle = "Mid")
        val weekStart = 10_000_000L
        val sets = listOf(
            timedSet(weekStart, a, 10.0, 5),
            timedSet(weekStart, b, 10.0, 5),
            timedSet(weekStart, c, 10.0, 5),
            timedSet(weekStart, c, 10.0, 5)
        )
        assertEquals(
            listOf("Mid", "Alpha", "Zulu"),
            ProgressMath.weeklyMuscleSets(sets, weekStart).map { it.muscle }
        )
    }

    // ---- streakInfo ----

    @Test
    fun streakCountsConsecutiveDaysEndingToday() {
        val today = LocalDate.of(2026, 12, 22)
        val workouts = listOf(
            dayMillis(today),
            dayMillis(today, hour = 18), // same day twice: one active day
            dayMillis(today.minusDays(1)),
            dayMillis(today.minusDays(2)),
            dayMillis(today.minusDays(4)) // gap at -3
        )
        val info = ProgressMath.streakInfo(workouts, dayMillis(today, hour = 20), zone)
        assertEquals(3, info.currentStreakDays)
        assertEquals(3, info.longestStreakDays)
        assertEquals(5, info.workoutsLast7Days)
        assertEquals(5, info.workoutsLast28Days)
        assertEquals(4, info.activeDaysLast28)
    }

    @Test
    fun streakSurvivesMissingTodayButNotGap() {
        val today = LocalDate.of(2026, 12, 22)
        val endingYesterday = listOf(
            dayMillis(today.minusDays(1)),
            dayMillis(today.minusDays(2))
        )
        assertEquals(
            2,
            ProgressMath.streakInfo(endingYesterday, dayMillis(today), zone)
                .currentStreakDays
        )

        val gapped = listOf(dayMillis(today.minusDays(2)), dayMillis(today.minusDays(3)))
        val info = ProgressMath.streakInfo(gapped, dayMillis(today), zone)
        assertEquals(0, info.currentStreakDays)
        assertEquals(2, info.longestStreakDays)
    }

    @Test
    fun streakLongestAndWindows() {
        val today = LocalDate.of(2026, 12, 22)
        val workouts = buildList {
            // 5-day run ending 30 days ago (outside 28-day window).
            for (offset in 30..34) add(dayMillis(today.minusDays(offset.toLong())))
            // Recent: today, -6 (inside 7), -7 (outside 7), -27 (inside 28),
            // -28 (outside 28).
            add(dayMillis(today))
            add(dayMillis(today.minusDays(6)))
            add(dayMillis(today.minusDays(7)))
            add(dayMillis(today.minusDays(27)))
            add(dayMillis(today.minusDays(28)))
        }
        val info = ProgressMath.streakInfo(workouts, dayMillis(today, hour = 23), zone)
        assertEquals(1, info.currentStreakDays)
        assertEquals(5, info.longestStreakDays)
        assertEquals(2, info.workoutsLast7Days)
        assertEquals(4, info.workoutsLast28Days)
        assertEquals(4, info.activeDaysLast28)
    }

    @Test
    fun streakEmptyAndFutureWorkouts() {
        val today = LocalDate.of(2026, 12, 22)
        val empty = ProgressMath.streakInfo(emptyList(), dayMillis(today), zone)
        assertEquals(ProgressMath.StreakInfo(0, 0, 0, 0, 0), empty)

        val futureOnly = ProgressMath.streakInfo(
            listOf(dayMillis(today.plusDays(1))), dayMillis(today), zone
        )
        assertEquals(ProgressMath.StreakInfo(0, 0, 0, 0, 0), futureOnly)
    }

    // ---- prList ----

    @Test
    fun prListGroupsByExerciseAndOmitsUnrecordable() {
        val bench = exercise("bench", name = "Bench Press")
        val squat = exercise("squat", name = "Back Squat", primaryMuscle = "Quads")
        val pullUp = exercise("pull-up", name = "Pull-Up", primaryMuscle = "Back")
        val sets = listOf(
            timedSet(1_000L, bench, 100.0, 5),
            timedSet(2_000L, bench, 110.0, 2),
            timedSet(1_000L, bench, 150.0, 1, setType = "warmup"),
            timedSet(1_000L, squat, 140.0, 3),
            timedSet(1_000L, pullUp, null, 12)
        )
        val prs = ProgressMath.prList(sets)
        assertEquals(listOf("squat", "bench"), prs.map { it.exerciseId })
        val benchPrs = prs.first { it.exerciseId == "bench" }
        assertEquals("Bench Press", benchPrs.exerciseName)
        assertEquals(110.0, benchPrs.records.heaviestKg!!, 1e-9)
        // max(100x5 -> 116.67, 110x2 -> 117.33)
        assertEquals(110.0 * (1.0 + 2.0 / 30.0), benchPrs.records.bestE1rmKg!!, 1e-9)
    }

    // ---- bodyweight / form score series ----

    @Test
    fun bodyweightSeriesFiltersSortsAndSkipsDeleted() {
        fun metric(id: String, type: String, value: Double, at: Long, deleted: Boolean = false) =
            BodyMetricEntity(
                id = id, type = type, value = value, unit = "kg", recordedAt = at,
                createdAt = at, updatedAt = at, deletedAt = if (deleted) at else null
            )
        val series = ProgressMath.bodyweightSeries(
            listOf(
                metric("m2", "weight", 81.5, 2_000L),
                metric("m1", "weight", 82.0, 1_000L),
                metric("m3", "waist", 84.0, 3_000L),
                metric("m4", "weight", 99.0, 4_000L, deleted = true)
            )
        )
        assertEquals(
            listOf(
                ProgressMath.SeriesPoint(1_000L, 82.0),
                ProgressMath.SeriesPoint(2_000L, 81.5)
            ),
            series
        )
    }

    @Test
    fun formScoreSeriesFiltersByExerciseAndScore() {
        fun analysis(
            id: String,
            exerciseId: String?,
            score: Int?,
            at: Long,
            deleted: Boolean = false
        ) = FormAnalysisEntity(
            id = id, exerciseId = exerciseId, exerciseKey = "squat", source = "live",
            score = score, createdAt = at, updatedAt = at,
            deletedAt = if (deleted) at else null
        )
        val analyses = listOf(
            analysis("a2", "squat", 88, 2_000L),
            analysis("a1", "squat", 80, 1_000L),
            analysis("a3", "bench", 92, 3_000L),
            analysis("a4", "squat", null, 4_000L),
            analysis("a5", "squat", 99, 5_000L, deleted = true),
            analysis("a6", null, 70, 6_000L)
        )
        assertEquals(
            listOf(
                ProgressMath.SeriesPoint(1_000L, 80.0),
                ProgressMath.SeriesPoint(2_000L, 88.0)
            ),
            ProgressMath.formScoreSeries(analyses, exerciseId = "squat")
        )
        assertEquals(4, ProgressMath.formScoreSeries(analyses).size)
    }

    // ---- suggestedRoutineId ----

    private fun routine(id: String, name: String, orderIndex: Int, deleted: Boolean = false) =
        RoutineEntity(
            id = id, name = name, orderIndex = orderIndex,
            createdAt = 1_000L, updatedAt = 1_000L,
            deletedAt = if (deleted) 2_000L else null
        )

    private fun workout(id: String, routineId: String?, startedAt: Long, finished: Boolean = true) =
        WorkoutEntity(
            id = id, startedAt = startedAt,
            endedAt = if (finished) startedAt + 3_600_000L else null,
            routineId = routineId, createdAt = startedAt, updatedAt = startedAt
        )

    @Test
    fun suggestedRoutineRotatesToLeastRecentlyUsed() {
        val routines = listOf(
            routine("push", "Push", 0),
            routine("pull", "Pull", 1),
            routine("legs", "Legs", 2)
        )
        val workouts = listOf(
            workout("w1", "push", 3_000L),
            workout("w2", "pull", 2_000L),
            workout("w3", "legs", 1_000L)
        )
        assertEquals("legs", ProgressMath.suggestedRoutineId(routines, workouts))

        // An unfinished workout does not count as use.
        val withActive = workouts + workout("w4", "legs", 4_000L, finished = false)
        assertEquals("legs", ProgressMath.suggestedRoutineId(routines, withActive))
    }

    @Test
    fun suggestedRoutinePrefersNeverUsedThenOrderIndex() {
        val routines = listOf(
            routine("push", "Push", 0),
            routine("pull", "Pull", 1),
            routine("legs", "Legs", 2)
        )
        // Only push used: pull and legs never used, orderIndex breaks tie.
        assertEquals(
            "pull",
            ProgressMath.suggestedRoutineId(routines, listOf(workout("w1", "push", 1_000L)))
        )
        // None used: first by orderIndex.
        assertEquals("push", ProgressMath.suggestedRoutineId(routines, emptyList()))
        // Deleted routines are not suggested; none left -> null.
        assertNull(
            ProgressMath.suggestedRoutineId(
                listOf(routine("gone", "Gone", 0, deleted = true)), emptyList()
            )
        )
        assertNull(ProgressMath.suggestedRoutineId(emptyList(), emptyList()))
    }
}
