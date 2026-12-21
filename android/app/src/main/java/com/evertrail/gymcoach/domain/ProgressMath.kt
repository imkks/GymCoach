package com.evertrail.gymcoach.domain

import com.evertrail.gymcoach.data.BodyMetricEntity
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.data.WorkoutEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Pure progress/analytics math for Batch 5 (Progress + Today): per-exercise
 * time series, weekly muscle volume, workout streaks, PR lists, bodyweight
 * and form-score series, and next-routine suggestion.
 *
 * Conventions (shared with [LoggingMath]):
 * - Only completed, non-soft-deleted, non-warmup sets count toward series,
 *   muscle counts, and PRs. Callers may pass full set lists; the guards
 *   here filter. Sets of a soft-deleted exercise are also ignored.
 * - Weights are kg everywhere.
 * - Series points are sorted ascending by timestamp; sessions with no
 *   contributing set for the requested metric produce no point.
 */
object ProgressMath {

    /** A set joined with its exercise and the start time of its workout. */
    data class TimedSet(
        val workoutStartedAt: Long,
        val exercise: ExerciseEntity,
        val set: SetEntryEntity
    )

    data class SeriesPoint(val timestamp: Long, val value: Double)

    enum class ExerciseMetric { E1RM, TOP_SET, VOLUME }

    /**
     * Per-session series for one exercise, aggregated by
     * [TimedSet.workoutStartedAt]: E1RM = best Epley estimate, TOP_SET =
     * heaviest weight, VOLUME = sum of weight x reps. Sessions whose sets
     * cannot contribute to the metric (e.g. bodyweight-only sets for
     * VOLUME) are omitted.
     */
    fun exerciseSeries(
        sets: List<TimedSet>,
        exerciseId: String,
        metric: ExerciseMetric
    ): List<SeriesPoint> {
        val bySession = sets
            .filter { it.exercise.id == exerciseId && isCounted(it) }
            .groupBy { it.workoutStartedAt }
        return bySession.entries
            .mapNotNull { (startedAt, sessionSets) ->
                val value: Double? = when (metric) {
                    ExerciseMetric.E1RM -> sessionSets
                        .mapNotNull { LoggingMath.e1rmEpley(it.set.weightKg, it.set.reps) }
                        .maxOrNull()
                    ExerciseMetric.TOP_SET -> sessionSets
                        .mapNotNull { it.set.weightKg }
                        .filter { it > 0.0 && it.isFinite() }
                        .maxOrNull()
                    ExerciseMetric.VOLUME -> sessionSets
                        .map { LoggingMath.setVolumeKg(it.set) }
                        .filter { it > 0.0 }
                        .takeIf { it.isNotEmpty() }
                        ?.sum()
                }
                value?.let { SeriesPoint(startedAt, it) }
            }
            .sortedBy { it.timestamp }
    }

    data class MuscleWeek(
        val muscle: String,
        val sets: Int,
        val targetMin: Int,
        val targetMax: Int
    )

    /**
     * Counted sets per primary muscle in the week starting at
     * [weekStartMillis] (inclusive) through +7 days (exclusive), keyed by
     * workout start time. Only muscles with at least one counted set are
     * included, sorted by set count descending then muscle name.
     */
    fun weeklyMuscleSets(
        sets: List<TimedSet>,
        weekStartMillis: Long,
        targetMin: Int = 10,
        targetMax: Int = 20
    ): List<MuscleWeek> {
        val weekEndMillis = weekStartMillis + WEEK_MILLIS
        val counts = mutableMapOf<String, Int>()
        for (timed in sets) {
            if (!isCounted(timed)) continue
            if (timed.workoutStartedAt < weekStartMillis ||
                timed.workoutStartedAt >= weekEndMillis
            ) continue
            val muscle = timed.exercise.primaryMuscle
            if (muscle.isBlank()) continue
            counts[muscle] = (counts[muscle] ?: 0) + 1
        }
        return counts.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy { it.key }
            )
            .map { MuscleWeek(it.key, it.value, targetMin, targetMax) }
    }

    data class StreakInfo(
        val currentStreakDays: Int,
        val longestStreakDays: Int,
        val workoutsLast7Days: Int,
        val workoutsLast28Days: Int,
        val activeDaysLast28: Int
    )

    /**
     * Streaks over distinct local calendar days (in [zoneId]) on which a
     * finished workout started. The current streak counts consecutive days
     * ending today, or ending yesterday if today has no workout yet;
     * otherwise it is 0. "Last 7/28 days" windows are calendar windows
     * ending today (today plus the previous 6/27 days). Workouts starting
     * after today are ignored.
     */
    fun streakInfo(
        finishedWorkoutStartedAt: List<Long>,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): StreakInfo {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val workoutDays: List<LocalDate> = finishedWorkoutStartedAt
            .map { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
            .filter { !it.isAfter(today) }
        val activeDays: Set<LocalDate> = workoutDays.toSet()

        val streakEnd = when {
            today in activeDays -> today
            today.minusDays(1) in activeDays -> today.minusDays(1)
            else -> null
        }
        var currentStreak = 0
        if (streakEnd != null) {
            var day: LocalDate = streakEnd
            while (day in activeDays) {
                currentStreak++
                day = day.minusDays(1)
            }
        }

        var longestStreak = 0
        var run = 0
        var previous: LocalDate? = null
        for (day in activeDays.sorted()) {
            run = if (previous != null && day == previous.plusDays(1)) run + 1 else 1
            if (run > longestStreak) longestStreak = run
            previous = day
        }

        val last7Start = today.minusDays(6)
        val last28Start = today.minusDays(27)
        return StreakInfo(
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            workoutsLast7Days = workoutDays.count { !it.isBefore(last7Start) },
            workoutsLast28Days = workoutDays.count { !it.isBefore(last28Start) },
            activeDaysLast28 = activeDays.count { !it.isBefore(last28Start) }
        )
    }

    data class ExercisePrs(
        val exerciseId: String,
        val exerciseName: String,
        val records: LoggingMath.PersonalRecords
    )

    /**
     * Personal records per exercise (see [LoggingMath.computePrs] for
     * eligibility), omitting exercises with no recordable set. Sorted by
     * exercise name, then id, for stable display.
     */
    fun prList(sets: List<TimedSet>): List<ExercisePrs> =
        sets.filter { isCounted(it) }
            .groupBy { it.exercise.id }
            .map { (exerciseId, exerciseSets) ->
                ExercisePrs(
                    exerciseId = exerciseId,
                    exerciseName = exerciseSets.first().exercise.name,
                    records = LoggingMath.computePrs(exerciseSets.map { it.set })
                )
            }
            .filter { it.records.heaviestKg != null }
            .sortedWith(compareBy<ExercisePrs> { it.exerciseName }.thenBy { it.exerciseId })

    /** Bodyweight (type "weight") points ascending by recorded time. */
    fun bodyweightSeries(metrics: List<BodyMetricEntity>): List<SeriesPoint> =
        metrics
            .filter { it.type == "weight" && it.deletedAt == null }
            .sortedBy { it.recordedAt }
            .map { SeriesPoint(it.recordedAt, it.value) }

    /**
     * Form-score points ascending by analysis time. Analyses without a
     * score are omitted; when [exerciseId] is given, only analyses logged
     * against that exercise are included.
     */
    fun formScoreSeries(
        analyses: List<FormAnalysisEntity>,
        exerciseId: String? = null
    ): List<SeriesPoint> =
        analyses
            .filter {
                it.score != null && it.deletedAt == null &&
                    (exerciseId == null || it.exerciseId == exerciseId)
            }
            .sortedBy { it.createdAt }
            .map { SeriesPoint(it.createdAt, it.score!!.toDouble()) }

    /**
     * The non-deleted routine least recently used by a finished workout
     * (never-used routines first), ties broken by orderIndex then name.
     * Null when there are no routines to suggest.
     */
    fun suggestedRoutineId(
        routines: List<RoutineEntity>,
        finishedWorkouts: List<WorkoutEntity>
    ): String? {
        val lastUsedAt: Map<String, Long> = finishedWorkouts
            .filter { it.endedAt != null && it.deletedAt == null && it.routineId != null }
            .groupBy { it.routineId!! }
            .mapValues { (_, workouts) -> workouts.maxOf { it.startedAt } }
        return routines
            .filter { it.deletedAt == null }
            .minWithOrNull(
                compareBy<RoutineEntity> { lastUsedAt[it.id] ?: Long.MIN_VALUE }
                    .thenBy { it.orderIndex }
                    .thenBy { it.name }
                    .thenBy { it.id }
            )
            ?.id
    }

    private const val WEEK_MILLIS: Long = 7L * 24L * 60L * 60L * 1000L

    private fun isCounted(timed: TimedSet): Boolean =
        timed.exercise.deletedAt == null &&
            timed.set.completedAt != null &&
            timed.set.deletedAt == null &&
            timed.set.setType != "warmup"
}
