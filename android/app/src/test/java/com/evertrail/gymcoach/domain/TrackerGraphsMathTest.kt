package com.evertrail.gymcoach.domain

import com.evertrail.gymcoach.data.BodyMetricEntity
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tracker-graph aggregation honesty: e1RM caps, warmup exclusion,
 * bodyweight reps records, DST-safe week bucketing, muscle-name
 * normalisation, and unit-safe bodyweight series.
 */
class TrackerGraphsMathTest {

    private var nextId = 0

    private fun exercise(
        id: String,
        name: String = id,
        primaryMuscle: String = "Chest"
    ): ExerciseEntity = ExerciseEntity(
        id = id,
        slug = id,
        name = name,
        primaryMuscle = primaryMuscle,
        createdAt = 1_000L,
        updatedAt = 1_000L
    )

    private fun set(
        weightKg: Double?,
        reps: Int?,
        setType: String = "working",
        completed: Boolean = true
    ): SetEntryEntity = SetEntryEntity(
        id = "set-${nextId++}",
        workoutExerciseId = "we-1",
        orderIndex = nextId,
        setType = setType,
        weightKg = weightKg,
        reps = reps,
        completedAt = if (completed) 5_000L else null,
        createdAt = 1_000L,
        updatedAt = 1_000L
    )

    private fun timed(
        startedAt: Long,
        exercise: ExerciseEntity,
        weightKg: Double?,
        reps: Int?,
        setType: String = "working",
        workoutId: String = ""
    ): ProgressMath.TimedSet = ProgressMath.TimedSet(
        workoutStartedAt = startedAt,
        exercise = exercise,
        set = set(weightKg, reps, setType),
        workoutId = workoutId
    )

    // ---- e1RM cap ----

    @Test
    fun e1rmCapsRepsSoEnduranceSetsDoNotOutrankHeavySingles() {
        // Uncapped Epley: 60 x 30 -> 120, beating a real 110 single.
        assertEquals(60.0 * 1.4, LoggingMath.e1rmEpley(60.0, 30)!!, 1e-9)
        assertEquals(
            LoggingMath.e1rmEpley(60.0, LoggingMath.E1RM_MAX_REPS),
            LoggingMath.e1rmEpley(60.0, 50)
        )
        val prs = LoggingMath.computePrs(
            listOf(set(110.0, 1), set(60.0, 30, setType = "failure"))
        )
        assertEquals(110.0, prs.bestE1rmKg!!, 1e-9)
        // The endurance set still owns the reps / volume records.
        assertEquals(60.0 to 30, prs.mostRepsAtWeight)
        assertEquals(1800.0, prs.bestVolumeSetKg!!, 1e-9)
    }

    // ---- bodyweight reps records ----

    @Test
    fun bestRepsCountsBodyweightSetsAndPrBoardIncludesThem() {
        val pullUp = exercise("pull-up", name = "Pull-Up", primaryMuscle = "Back")
        val bench = exercise("bench", name = "Bench Press")
        val sets = listOf(
            timed(1_000L, pullUp, null, 12),
            timed(2_000L, pullUp, null, 15),
            timed(2_000L, pullUp, null, 20, setType = "warmup"),
            timed(1_000L, bench, 100.0, 5)
        )
        // prList keeps its weighted-only contract; prBoard adds pull-ups.
        assertEquals(
            listOf("bench"),
            ProgressMath.prList(sets).map { it.exerciseId }
        )
        val board = ProgressMath.prBoard(sets)
        assertEquals(listOf("bench", "pull-up"), board.map { it.exerciseId })
        val pullUpPrs = board.first { it.exerciseId == "pull-up" }.records
        assertNull(pullUpPrs.heaviestKg)
        assertEquals(15, pullUpPrs.bestReps)
        assertNull(pullUpPrs.bestRepsWeightKg)
    }

    @Test
    fun bestRepsSeriesChartsBodyweightSessionsWithoutWarmups() {
        val pullUp = exercise("pull-up", primaryMuscle = "Back")
        val sets = listOf(
            timed(1_000L, pullUp, null, 10),
            timed(1_000L, pullUp, null, 8),
            timed(1_000L, pullUp, null, 25, setType = "warmup"),
            timed(2_000L, pullUp, 10.0, 6)
        )
        val series = ProgressMath.bestRepsSeries(sets, "pull-up")
        assertEquals(listOf(10.0, 6.0), series.map { it.value })
    }

    @Test
    fun bestRepsByWeightUsesExactLoggedWeightsHeaviestFirst() {
        val bench = exercise("bench")
        val sets = listOf(
            timed(1_000L, bench, 100.0, 5),
            timed(2_000L, bench, 100.0, 8),
            timed(2_000L, bench, 120.0, 2),
            timed(2_000L, bench, 140.0, 1, setType = "warmup"),
            timed(2_000L, bench, null, 20)
        )
        assertEquals(
            listOf(
                ProgressMath.RepsAtWeight(120.0, 2),
                ProgressMath.RepsAtWeight(100.0, 8)
            ),
            ProgressMath.bestRepsByWeight(sets, "bench")
        )
    }

    // ---- session aggregation ----

    @Test
    fun topSetRequiresACompletedRep() {
        val bench = exercise("bench")
        val sets = listOf(
            // Failed attempt logged with weight but no reps.
            timed(1_000L, bench, 140.0, 0),
            timed(1_000L, bench, 100.0, 5),
            timed(2_000L, bench, 150.0, null)
        )
        val topSet = ProgressMath.exerciseSeries(
            sets, "bench", ProgressMath.ExerciseMetric.TOP_SET
        )
        assertEquals(listOf(100.0), topSet.map { it.value })
    }

    @Test
    fun sessionsGroupByWorkoutIdNotJustStartTimestamp() {
        val bench = exercise("bench")
        val sameStart = 1_000_000L
        val sets = listOf(
            // Two distinct workouts sharing a start timestamp.
            timed(sameStart, bench, 100.0, 5, workoutId = "w1"),
            timed(sameStart, bench, 110.0, 3, workoutId = "w2"),
            // Same workout, exercise revisited: one session, volume sums.
            timed(2_000_000L, bench, 90.0, 10, workoutId = "w3"),
            timed(2_000_000L, bench, 90.0, 10, workoutId = "w3")
        )
        val volume = ProgressMath.exerciseSeries(
            sets, "bench", ProgressMath.ExerciseMetric.VOLUME
        )
        assertEquals(listOf(500.0, 330.0, 1800.0), volume.map { it.value })
    }

    // ---- weekly muscle sets ----

    @Test
    fun weeklyMuscleSetsEndsAtLocalMidnightAcrossDst() {
        val zone = ZoneId.of("America/New_York")
        // Week of Mon 2026-03-02; DST springs forward Sun 2026-03-08, so
        // the week is 167 hours, ending Mon 2026-03-09 00:00 EDT.
        val monday = LocalDate.of(2026, 3, 2)
        val weekStart = monday.atStartOfDay(zone).toInstant().toEpochMilli()
        val nextMonday0030 = LocalDate.of(2026, 3, 9).atTime(0, 30)
            .atZone(zone).toInstant().toEpochMilli()
        val sundayNoon = LocalDate.of(2026, 3, 8).atTime(12, 0)
            .atZone(zone).toInstant().toEpochMilli()
        val bench = exercise("bench")
        val sets = listOf(
            timed(sundayNoon, bench, 100.0, 5),
            // 30 min into next week; a fixed 7x24h window would include it.
            timed(nextMonday0030, bench, 100.0, 5)
        )
        val result = ProgressMath.weeklyMuscleSets(
            sets, weekStart, zoneId = zone
        )
        assertEquals(listOf(ProgressMath.MuscleWeek("Chest", 1, 10, 20)), result)
    }

    @Test
    fun weeklyMuscleSetsNormalisesNamesAndSkipsBlankMuscles() {
        val zone = ZoneId.of("UTC")
        val weekStart = LocalDate.of(2026, 12, 14)
            .atStartOfDay(zone).toInstant().toEpochMilli()
        val catalog = exercise("bench", primaryMuscle = "Chest")
        val custom = exercise("custom-press", primaryMuscle = " chest ")
        val blank = exercise("mystery", primaryMuscle = "  ")
        val sets = listOf(
            timed(weekStart + 1_000L, catalog, 100.0, 5),
            timed(weekStart + 2_000L, custom, 60.0, 10),
            timed(weekStart + 3_000L, blank, 60.0, 10)
        )
        assertEquals(
            listOf(ProgressMath.MuscleWeek("Chest", 2, 10, 20)),
            ProgressMath.weeklyMuscleSets(sets, weekStart, zoneId = zone)
        )
    }

    @Test
    fun weeklyMuscleSetsIncludingRecentShowsZeroForNeglectedMuscle() {
        val zone = ZoneId.of("UTC")
        val monday = LocalDate.of(2026, 12, 14)
        val weekStart = monday.atStartOfDay(zone).toInstant().toEpochMilli()
        val bench = exercise("bench", primaryMuscle = "Chest")
        val squat = exercise("squat", primaryMuscle = "Quads")
        val curl = exercise("curl", primaryMuscle = "Biceps")
        fun at(date: LocalDate): Long =
            date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val sets = listOf(
            timed(at(monday), bench, 100.0, 5),
            // Quads trained last week, not this week -> explicit 0.
            timed(at(monday.minusDays(3)), squat, 140.0, 5),
            // Biceps last trained 6 weeks ago -> stays absent.
            timed(at(monday.minusDays(42)), curl, 20.0, 10)
        )
        val result = ProgressMath.weeklyMuscleSetsIncludingRecent(
            sets, weekStart, zoneId = zone
        )
        assertEquals(
            listOf(
                ProgressMath.MuscleWeek("Chest", 1, 10, 20),
                ProgressMath.MuscleWeek("Quads", 0, 10, 20)
            ),
            result
        )
    }

    // ---- weekly training buckets ----

    @Test
    fun weeklyTrainingZeroFillsAndBucketsByLocalMonday() {
        val zone = ZoneId.of("UTC")
        // Wednesday 2026-12-23; current week starts Mon 2026-12-21.
        val now = LocalDate.of(2026, 12, 23).atTime(18, 0)
            .atZone(zone).toInstant().toEpochMilli()
        fun at(date: LocalDate, hour: Int = 12): Long =
            date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        val bench = exercise("bench")
        val sets = listOf(
            // Sunday belongs to the previous week.
            timed(at(LocalDate.of(2026, 12, 20)), bench, 100.0, 5),
            timed(at(LocalDate.of(2026, 12, 21)), bench, 100.0, 5),
            timed(at(LocalDate.of(2026, 12, 21)), bench, 60.0, 10, "warmup"),
            // Future-dated set is not charted.
            timed(at(LocalDate.of(2026, 12, 25)), bench, 200.0, 5)
        )
        val buckets = ProgressMath.weeklyTraining(
            sets = sets,
            finishedWorkoutStartedAt = listOf(
                at(LocalDate.of(2026, 12, 20)),
                at(LocalDate.of(2026, 12, 22)),
                at(LocalDate.of(2026, 12, 30)) // future: ignored
            ),
            nowMillis = now,
            weeks = 4,
            zoneId = zone
        )
        assertEquals(4, buckets.size)
        // Two empty weeks first: real zeros, oldest first.
        assertEquals(0, buckets[0].workouts)
        assertEquals(0, buckets[0].hardSets)
        assertEquals(0.0, buckets[0].tonnageKg, 1e-9)
        assertEquals(0, buckets[1].hardSets)
        // Previous week: Sunday workout + set.
        assertEquals(1, buckets[2].workouts)
        assertEquals(1, buckets[2].hardSets)
        assertEquals(500.0, buckets[2].tonnageKg, 1e-9)
        assertTrue(!buckets[2].isCurrentWeek)
        // Current partial week: warmup excluded from sets and tonnage.
        assertEquals(1, buckets[3].workouts)
        assertEquals(1, buckets[3].hardSets)
        assertEquals(500.0, buckets[3].tonnageKg, 1e-9)
        assertTrue(buckets[3].isCurrentWeek)
        assertEquals(
            at(LocalDate.of(2026, 12, 21), hour = 0),
            buckets[3].weekStartMillis
        )
    }

    @Test
    fun weekStartMillisForIsMondayMidnightLocal() {
        val zone = ZoneId.of("America/New_York")
        // Sunday 2026-03-08 23:00 EDT (DST day) -> Monday 2026-03-02.
        val sundayNight = LocalDate.of(2026, 3, 8).atTime(23, 0)
            .atZone(zone).toInstant().toEpochMilli()
        assertEquals(
            LocalDate.of(2026, 3, 2).atStartOfDay(zone)
                .toInstant().toEpochMilli(),
            ProgressMath.weekStartMillisFor(sundayNight, zone)
        )
    }

    // ---- bodyweight / form series hygiene ----

    @Test
    fun bodyweightSeriesConvertsLbAndDropsUnusableRows() {
        fun metric(id: String, value: Double, unit: String, at: Long) =
            BodyMetricEntity(
                id = id, type = "weight", value = value, unit = unit,
                recordedAt = at, createdAt = at, updatedAt = at
            )
        val series = ProgressMath.bodyweightSeries(
            listOf(
                metric("kg", 80.0, "kg", 1_000L),
                metric("lb", 176.3698, "lb", 2_000L), // ~= 80 kg
                metric("stone", 12.0, "st", 3_000L), // unknown unit: dropped
                metric("zero", 0.0, "kg", 4_000L),
                metric("dupe", 80.0, "kg", 1_000L) // exact duplicate point
            )
        )
        assertEquals(2, series.size)
        assertEquals(80.0, series[0].value, 1e-9)
        assertEquals(80.0, series[1].value, 0.01)
    }

    @Test
    fun formScoreSeriesDropsOutOfRangeScores() {
        fun analysis(id: String, score: Int, at: Long) = FormAnalysisEntity(
            id = id, exerciseId = "squat", exerciseKey = "squat",
            source = "live", score = score, createdAt = at, updatedAt = at
        )
        val series = ProgressMath.formScoreSeries(
            listOf(
                analysis("ok", 88, 1_000L),
                analysis("over", 140, 2_000L),
                analysis("under", -5, 3_000L)
            )
        )
        assertEquals(listOf(88.0), series.map { it.value })
    }

    // ---- setsPerMuscle hygiene ----

    @Test
    fun setsPerMuscleNormalisesAndSkipsBlank() {
        val counts = LoggingMath.setsPerMuscle(
            listOf(
                exercise("bench", primaryMuscle = "Chest") to
                    listOf(set(100.0, 5)),
                exercise("custom", primaryMuscle = "chest") to
                    listOf(set(60.0, 10), set(40.0, 10, setType = "warmup")),
                exercise("mystery", primaryMuscle = "") to
                    listOf(set(60.0, 10))
            )
        )
        assertEquals(mapOf("Chest" to 2), counts)
    }
}
