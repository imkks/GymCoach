package com.evertrail.gymcoach.domain

import com.evertrail.gymcoach.data.BodyMetricEntity
import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.FormAnalysisEntity
import com.evertrail.gymcoach.data.RoutineEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import com.evertrail.gymcoach.data.WorkoutEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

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

    /**
     * A set joined with its exercise and the start time of its workout.
     * [workoutId] identifies the session for per-session aggregation (two
     * workouts can share a start timestamp); blank falls back to grouping
     * by [workoutStartedAt].
     */
    data class TimedSet(
        val workoutStartedAt: Long,
        val exercise: ExerciseEntity,
        val set: SetEntryEntity,
        val workoutId: String = ""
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
            .groupBy { sessionKey(it) }
        return bySession.values
            .mapNotNull { sessionSets ->
                val startedAt = sessionSets.first().workoutStartedAt
                val value: Double? = when (metric) {
                    ExerciseMetric.E1RM -> sessionSets
                        .mapNotNull { LoggingMath.e1rmEpley(it.set.weightKg, it.set.reps) }
                        .maxOrNull()
                    // Heaviest weight actually lifted: a set logged with
                    // weight but zero / missing reps (failed attempt,
                    // unfinished entry) is not a top set.
                    ExerciseMetric.TOP_SET -> sessionSets
                        .filter { (it.set.reps ?: 0) > 0 }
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

    /**
     * Per-session best reps for one exercise, bodyweight sets included —
     * the trend that exists for pull-ups / push-ups, where the weighted
     * metrics have nothing to chart. Warmups excluded, as everywhere.
     */
    fun bestRepsSeries(
        sets: List<TimedSet>,
        exerciseId: String
    ): List<SeriesPoint> =
        sets.filter { it.exercise.id == exerciseId && isCounted(it) }
            .groupBy { sessionKey(it) }
            .values
            .mapNotNull { sessionSets ->
                sessionSets.mapNotNull { it.set.reps }
                    .filter { it > 0 }
                    .maxOrNull()
                    ?.let {
                        SeriesPoint(
                            sessionSets.first().workoutStartedAt,
                            it.toDouble()
                        )
                    }
            }
            .sortedBy { it.timestamp }

    data class RepsAtWeight(val weightKg: Double, val bestReps: Int)

    /**
     * Best reps ever logged at each weight for one exercise, heaviest
     * first, capped at [limit] weights. Only counted sets with a real
     * weight and reps; weights are the exact logged values (no rounding
     * into buckets the user never lifted).
     */
    fun bestRepsByWeight(
        sets: List<TimedSet>,
        exerciseId: String,
        limit: Int = 5
    ): List<RepsAtWeight> =
        sets.filter { it.exercise.id == exerciseId && isCounted(it) }
            .mapNotNull { timed ->
                val weight = timed.set.weightKg
                val reps = timed.set.reps
                if (weight != null && weight > 0.0 && weight.isFinite() &&
                    reps != null && reps > 0
                ) {
                    weight to reps
                } else {
                    null
                }
            }
            .groupBy({ it.first }, { it.second })
            .map { (weight, reps) -> RepsAtWeight(weight, reps.max()) }
            .sortedByDescending { it.weightKg }
            .take(limit.coerceAtLeast(0))

    data class MuscleWeek(
        val muscle: String,
        val sets: Int,
        val targetMin: Int,
        val targetMax: Int
    )

    /**
     * Counted sets per primary muscle in the week starting at
     * [weekStartMillis] (inclusive) through the same local time 7
     * calendar days later (exclusive), keyed by workout start time.
     * Calendar days, not a fixed 7x24h, so a week containing a DST
     * transition still ends at local midnight on the next Monday.
     * Primary muscle only: counting secondary muscles too would credit
     * one set to several muscles and inflate every bar. Muscle names are
     * normalised (see [LoggingMath.normalizeMuscleName]) so custom
     * exercises merge with catalog spellings. Only muscles with at least
     * one counted set are included, sorted by set count descending then
     * muscle name.
     */
    fun weeklyMuscleSets(
        sets: List<TimedSet>,
        weekStartMillis: Long,
        targetMin: Int = 10,
        targetMax: Int = 20,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<MuscleWeek> {
        val weekEndMillis = Instant.ofEpochMilli(weekStartMillis)
            .atZone(zoneId)
            .plusDays(7)
            .toInstant()
            .toEpochMilli()
        val counts = mutableMapOf<String, Int>()
        for (timed in sets) {
            if (!isCounted(timed)) continue
            if (timed.workoutStartedAt < weekStartMillis ||
                timed.workoutStartedAt >= weekEndMillis
            ) continue
            val muscle = LoggingMath.normalizeMuscleName(
                timed.exercise.primaryMuscle
            )
            if (muscle.isEmpty()) continue
            counts[muscle] = (counts[muscle] ?: 0) + 1
        }
        return counts.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy { it.key }
            )
            .map { MuscleWeek(it.key, it.value, targetMin, targetMax) }
    }

    /**
     * [weeklyMuscleSets] plus explicit 0-set rows for muscles trained in
     * the [lookbackWeeks] before this week but not yet this week — a
     * neglected muscle should read as 0, not silently disappear. Muscles
     * never trained recently stay absent (no wall of zeros for the whole
     * catalog).
     */
    fun weeklyMuscleSetsIncludingRecent(
        sets: List<TimedSet>,
        weekStartMillis: Long,
        targetMin: Int = 10,
        targetMax: Int = 20,
        zoneId: ZoneId = ZoneId.systemDefault(),
        lookbackWeeks: Int = 4
    ): List<MuscleWeek> {
        val current = weeklyMuscleSets(
            sets, weekStartMillis, targetMin, targetMax, zoneId
        )
        val currentMuscles = current.map { it.muscle }.toSet()
        val lookbackStart = Instant.ofEpochMilli(weekStartMillis)
            .atZone(zoneId)
            .minusDays(7L * lookbackWeeks.coerceAtLeast(0))
            .toInstant()
            .toEpochMilli()
        val recentMuscles = sets
            .filter {
                isCounted(it) &&
                    it.workoutStartedAt >= lookbackStart &&
                    it.workoutStartedAt < weekStartMillis
            }
            .map { LoggingMath.normalizeMuscleName(it.exercise.primaryMuscle) }
            .filter { it.isNotEmpty() && it !in currentMuscles }
            .toSet()
        return (current + recentMuscles.map {
            MuscleWeek(it, 0, targetMin, targetMax)
        }).sortedWith(
            compareByDescending<MuscleWeek> { it.sets }.thenBy { it.muscle }
        )
    }

    /** Epoch millis of Monday 00:00 local for the week containing [nowMillis]. */
    fun weekStartMillisFor(
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long =
        Instant.ofEpochMilli(nowMillis)
            .atZone(zoneId)
            .toLocalDate()
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()

    /** One Monday-start calendar week of training totals. */
    data class WeekBucket(
        /** Monday 00:00 local, epoch millis. */
        val weekStartMillis: Long,
        /** Finished workouts started in this week. */
        val workouts: Int,
        /** Counted (completed, non-warmup) sets in this week. */
        val hardSets: Int,
        /** Sum of weight x reps over counted sets, kg. */
        val tonnageKg: Double,
        /** True for the in-progress current week (a partial total). */
        val isCurrentWeek: Boolean
    )

    /**
     * The last [weeks] Monday-start weeks ending with the current week,
     * oldest first, zero-filled: a week with no training is a real 0 bar,
     * not a missing point the eye interpolates over. Bucketing is by
     * local calendar date in [zoneId] (DST-safe). Workouts / sets dated
     * after [nowMillis] are ignored rather than charted in the future.
     * [finishedWorkoutStartedAt] should hold each finished workout once.
     */
    fun weeklyTraining(
        sets: List<TimedSet>,
        finishedWorkoutStartedAt: List<Long>,
        nowMillis: Long,
        weeks: Int = 8,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<WeekBucket> {
        val weekCount = weeks.coerceAtLeast(1)
        val currentMonday = Instant.ofEpochMilli(nowMillis)
            .atZone(zoneId)
            .toLocalDate()
            .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val firstMonday = currentMonday.minusWeeks((weekCount - 1).toLong())

        fun bucketIndex(epochMillis: Long): Int? {
            if (epochMillis > nowMillis) return null
            val monday = Instant.ofEpochMilli(epochMillis)
                .atZone(zoneId)
                .toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val index = java.time.temporal.ChronoUnit.WEEKS
                .between(firstMonday, monday)
                .toInt()
            return index.takeIf { it in 0 until weekCount }
        }

        val workouts = IntArray(weekCount)
        val hardSets = IntArray(weekCount)
        val tonnage = DoubleArray(weekCount)
        for (startedAt in finishedWorkoutStartedAt) {
            bucketIndex(startedAt)?.let { workouts[it]++ }
        }
        for (timed in sets) {
            if (!isCounted(timed)) continue
            val index = bucketIndex(timed.workoutStartedAt) ?: continue
            hardSets[index]++
            tonnage[index] += LoggingMath.setVolumeKg(timed.set)
        }
        return (0 until weekCount).map { index ->
            WeekBucket(
                weekStartMillis = firstMonday.plusWeeks(index.toLong())
                    .atStartOfDay(zoneId)
                    .toInstant()
                    .toEpochMilli(),
                workouts = workouts[index],
                hardSets = hardSets[index],
                tonnageKg = tonnage[index],
                isCurrentWeek = index == weekCount - 1
            )
        }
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

    /**
     * The full PR board: [prList] plus exercises whose only record is a
     * reps record (bodyweight movements), which [prList] omits because
     * they have no heaviest weight. Sorted by exercise name, then id.
     */
    fun prBoard(sets: List<TimedSet>): List<ExercisePrs> {
        val weighted = prList(sets)
        val weightedIds = weighted.map { it.exerciseId }.toSet()
        val repsOnly = sets.filter { isCounted(it) }
            .groupBy { it.exercise.id }
            .filterKeys { it !in weightedIds }
            .map { (exerciseId, exerciseSets) ->
                ExercisePrs(
                    exerciseId = exerciseId,
                    exerciseName = exerciseSets.first().exercise.name,
                    records = LoggingMath.computePrs(
                        exerciseSets.map { it.set }
                    )
                )
            }
            .filter { it.records.bestReps != null }
        return (weighted + repsOnly).sortedWith(
            compareBy<ExercisePrs> { it.exerciseName }.thenBy { it.exerciseId }
        )
    }

    /**
     * Bodyweight (type "weight") points in kg, ascending by recorded
     * time. Rows logged/imported in lb are converted; rows with an
     * unrecognised unit, or a non-positive / non-finite value, are
     * dropped rather than charted as if they were kg. Exact duplicate
     * points (same instant, same value) collapse to one.
     */
    fun bodyweightSeries(metrics: List<BodyMetricEntity>): List<SeriesPoint> =
        metrics
            .filter { it.type == "weight" && it.deletedAt == null }
            .mapNotNull { metric ->
                val kg = when (metric.unit.trim().lowercase()) {
                    "kg", "" -> metric.value
                    "lb", "lbs", "pound", "pounds" ->
                        metric.value * LB_TO_KG
                    else -> return@mapNotNull null
                }
                if (kg > 0.0 && kg.isFinite()) {
                    SeriesPoint(metric.recordedAt, kg)
                } else {
                    null
                }
            }
            .sortedBy { it.timestamp }
            .distinct()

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
                it.score != null && it.score in 0..100 &&
                    it.deletedAt == null &&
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

    private const val LB_TO_KG: Double = 0.45359237

    private fun sessionKey(timed: TimedSet): String =
        timed.workoutId.ifBlank { "t:${timed.workoutStartedAt}" }

    private fun isCounted(timed: TimedSet): Boolean =
        timed.exercise.deletedAt == null &&
            timed.set.completedAt != null &&
            timed.set.deletedAt == null &&
            !LoggingMath.isWarmup(timed.set)
}
