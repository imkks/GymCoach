package com.evertrail.gymcoach.domain

import com.evertrail.gymcoach.data.ExerciseEntity
import com.evertrail.gymcoach.data.SetEntryEntity
import kotlin.math.abs

/**
 * Pure logging math for Batch 2: estimated 1RM, volume, personal records,
 * per-muscle set counts, plate loading, and duration formatting.
 *
 * Conventions:
 * - Weights are kg everywhere (display units are a UI concern).
 * - A set only counts toward volume / PRs / muscle counts when it is
 *   completed ([SetEntryEntity.completedAt] != null) and not soft-deleted.
 *   Callers may pass completed-only lists; the guards here make passing a
 *   full set list safe too.
 * - PR eligibility is working / drop / failure sets only — warmups never
 *   set records. Volume is a plain sum over completed sets (warmups
 *   included); filter before calling if warmup volume should be excluded.
 *
 * Functions live on [LoggingMath]; top-level delegating functions with the
 * same names are provided so callers can use either style.
 */
object LoggingMath {

    /** Set types that can set personal records. */
    val PR_SET_TYPES: Set<String> = setOf("working", "drop", "failure")

    private const val EPS = 1e-9

    data class PersonalRecords(
        /** Heaviest weight lifted for at least one rep, or null if none. */
        val heaviestKg: Double?,
        /** Best Epley estimated 1RM, or null if none. */
        val bestE1rmKg: Double?,
        /**
         * (weightKg, reps) of the set with the most reps; ties break toward
         * the heavier weight. Null if no eligible set.
         */
        val mostRepsAtWeight: Pair<Double, Int>?,
        /** Largest single-set volume (weight x reps) in kg, or null. */
        val bestVolumeSetKg: Double?,
        /**
         * Most reps in one set, counting bodyweight sets (no logged
         * weight) too — the only record a pull-up / push-up style exercise
         * can set. Null if no eligible set has reps.
         */
        val bestReps: Int? = null,
        /** Weight of the [bestReps] set; null when it was bodyweight. */
        val bestRepsWeightKg: Double? = null
    )

    data class PrAchievement(
        /** "heaviest" | "e1rm" | "volume" | "reps" */
        val kind: String,
        /** Human-readable label, e.g. "Barbell Bench Press heaviest weight". */
        val label: String,
        /** The new record value: kg for heaviest/e1rm/volume, reps for "reps". */
        val value: Double
    )

    /**
     * Reps beyond this add nothing to an Epley estimate. Epley is fitted
     * on low-rep sets and extrapolates absurdly at high reps (60 kg x 30
     * would "estimate" a 120 kg max), so the estimate saturates at
     * [E1RM_MAX_REPS] reps instead of letting an endurance set outrank a
     * genuine heavy single. The set still counts for volume / reps PRs.
     */
    const val E1RM_MAX_REPS: Int = 12

    /**
     * Epley estimated one-rep max: weight x (1 + reps / 30), with reps
     * capped at [E1RM_MAX_REPS] (see there). A single rep is the weight
     * itself. Returns null for missing or non-positive weight/reps.
     */
    fun e1rmEpley(weightKg: Double?, reps: Int?): Double? {
        if (weightKg == null || reps == null) return null
        if (weightKg <= 0.0 || reps <= 0 || !weightKg.isFinite()) return null
        if (reps == 1) return weightKg
        val effectiveReps = minOf(reps, E1RM_MAX_REPS)
        return weightKg * (1.0 + effectiveReps / 30.0)
    }

    /**
     * Volume of one set in kg (weight x reps). Zero unless the set is
     * completed, not soft-deleted, and has positive weight and reps.
     */
    fun setVolumeKg(set: SetEntryEntity): Double {
        if (!isCounted(set)) return 0.0
        val weight = set.weightKg ?: return 0.0
        val reps = set.reps ?: return 0.0
        if (weight <= 0.0 || reps <= 0 || !weight.isFinite()) return 0.0
        return weight * reps
    }

    /** Total volume of [sets] in kg; see [setVolumeKg] for what counts. */
    fun workoutVolumeKg(sets: List<SetEntryEntity>): Double =
        sets.sumOf { setVolumeKg(it) }

    /**
     * Personal records over [sets]. Only completed, non-deleted
     * working/drop/failure sets with positive weight and reps are eligible;
     * every field is null when there is no eligible set.
     */
    fun computePrs(sets: List<SetEntryEntity>): PersonalRecords {
        val eligible = sets.filter { isPrEligible(it) }
        // Best-reps also counts bodyweight sets (weight null / 0), which
        // can never set the weighted records above.
        val bestRepsSet = sets
            .filter { isRepsPrEligible(it) }
            .maxWithOrNull(
                compareBy<SetEntryEntity> { it.reps!! }
                    .thenBy { it.weightKg ?: 0.0 }
            )
        if (eligible.isEmpty()) {
            return PersonalRecords(
                heaviestKg = null,
                bestE1rmKg = null,
                mostRepsAtWeight = null,
                bestVolumeSetKg = null,
                bestReps = bestRepsSet?.reps,
                bestRepsWeightKg = bestRepsSet?.weightKg?.takeIf { it > 0.0 }
            )
        }
        val heaviest = eligible.maxOf { it.weightKg!! }
        val bestE1rm = eligible.mapNotNull { e1rmEpley(it.weightKg, it.reps) }.maxOrNull()
        val mostReps = eligible
            .maxWithOrNull(compareBy<SetEntryEntity> { it.reps!! }.thenBy { it.weightKg!! })
            ?.let { it.weightKg!! to it.reps!! }
        val bestVolume = eligible.maxOf { it.weightKg!! * it.reps!! }
        return PersonalRecords(
            heaviestKg = heaviest,
            bestE1rmKg = bestE1rm,
            mostRepsAtWeight = mostReps,
            bestVolumeSetKg = bestVolume,
            bestReps = bestRepsSet?.reps,
            bestRepsWeightKg = bestRepsSet?.weightKg?.takeIf { it > 0.0 }
        )
    }

    /**
     * Records set by [workoutSets] relative to the prior history in
     * [before] (both for one exercise, named [exerciseName] for labels).
     *
     * Emits at most one achievement per kind: heaviest weight, best e1RM,
     * best single-set volume, and most reps at a weight previously lifted
     * (the heaviest such weight if several qualify). A record must be
     * strictly greater than the previous best. When [before] has no
     * eligible sets this returns empty — the first session establishes the
     * baseline rather than celebrating every set as a PR.
     */
    fun newPrs(
        before: List<SetEntryEntity>,
        workoutSets: List<SetEntryEntity>,
        exerciseName: String
    ): List<PrAchievement> {
        val prior = computePrs(before)
        if (prior.heaviestKg == null) return emptyList()
        val current = computePrs(workoutSets)
        val achievements = mutableListOf<PrAchievement>()

        val heaviest = current.heaviestKg
        if (heaviest != null && heaviest > prior.heaviestKg + EPS) {
            achievements += PrAchievement(
                kind = "heaviest",
                label = "$exerciseName heaviest weight",
                value = heaviest
            )
        }
        val e1rm = current.bestE1rmKg
        if (e1rm != null && prior.bestE1rmKg != null && e1rm > prior.bestE1rmKg + EPS) {
            achievements += PrAchievement(
                kind = "e1rm",
                label = "$exerciseName best estimated 1RM",
                value = e1rm
            )
        }
        val volume = current.bestVolumeSetKg
        if (volume != null && prior.bestVolumeSetKg != null &&
            volume > prior.bestVolumeSetKg + EPS
        ) {
            achievements += PrAchievement(
                kind = "volume",
                label = "$exerciseName best set volume",
                value = volume
            )
        }

        // Most-reps-at-a-weight: reps beaten at a weight lifted before.
        val priorRepsByWeight: Map<Double, Int> = before
            .filter { isPrEligible(it) }
            .groupBy { it.weightKg!! }
            .mapValues { (_, sets) -> sets.maxOf { it.reps!! } }
        val repsPr = workoutSets
            .filter { isPrEligible(it) }
            .filter { set ->
                val priorReps = priorRepsByWeight.entries
                    .firstOrNull { abs(it.key - set.weightKg!!) < EPS }?.value
                priorReps != null && set.reps!! > priorReps
            }
            .maxWithOrNull(compareBy<SetEntryEntity> { it.weightKg!! }.thenBy { it.reps!! })
        if (repsPr != null) {
            achievements += PrAchievement(
                kind = "reps",
                label = "$exerciseName most reps at ${formatKg(repsPr.weightKg!!)} kg",
                value = repsPr.reps!!.toDouble()
            )
        }
        return achievements
    }

    /**
     * Completed non-warmup set counts grouped by the exercise's primary
     * muscle. Muscles with no counted sets are omitted. The returned map is
     * ordered by count descending, then muscle name, for stable UI display.
     */
    fun setsPerMuscle(
        entries: List<Pair<ExerciseEntity, List<SetEntryEntity>>>
    ): Map<String, Int> {
        val counts = mutableMapOf<String, Int>()
        for ((exercise, sets) in entries) {
            val counted = sets.count { isCounted(it) && !isWarmup(it) }
            val muscle = normalizeMuscleName(exercise.primaryMuscle)
            if (counted > 0 && muscle.isNotEmpty()) {
                counts[muscle] = (counts[muscle] ?: 0) + counted
            }
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
                .thenBy { it.key })
            .associate { it.key to it.value }
    }

    /**
     * Plates to load on ONE side of the bar to reach [targetKg], greedy
     * largest-first from [platesKg]. Empty when the target is at or below
     * the bar weight (or not finite). If the exact target cannot be made
     * with the available plates, returns the greedy partial load (the
     * heaviest load not exceeding the target).
     */
    fun plateCalculator(
        targetKg: Double,
        barKg: Double = 20.0,
        platesKg: List<Double> = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
    ): List<Double> {
        if (!targetKg.isFinite() || !barKg.isFinite() || targetKg <= barKg) {
            return emptyList()
        }
        var remainingPerSide = (targetKg - barKg) / 2.0
        val result = mutableListOf<Double>()
        for (plate in platesKg.filter { it > 0.0 && it.isFinite() }.sortedDescending()) {
            while (remainingPerSide + EPS >= plate) {
                result += plate
                remainingPerSide -= plate
            }
        }
        return result
    }

    /**
     * "M:SS" under an hour, "H:MM:SS" at or over an hour.
     * Negative durations clamp to "0:00".
     */
    fun formatDuration(sec: Long): String {
        val total = sec.coerceAtLeast(0L)
        val hours = total / 3600
        val minutes = (total % 3600) / 60
        val seconds = total % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%d:%02d".format(minutes, seconds)
        }
    }

    private fun isCounted(set: SetEntryEntity): Boolean =
        set.completedAt != null && set.deletedAt == null

    /** True for warmup sets, tolerating case/whitespace from imports. */
    fun isWarmup(set: SetEntryEntity): Boolean =
        set.setType.trim().lowercase() == "warmup"

    /**
     * Canonical muscle display name: trimmed, inner whitespace collapsed,
     * each word capitalised — so a custom exercise typed " chest " merges
     * with the catalog's "Chest" instead of charting as a second muscle.
     * Blank stays blank (callers skip it rather than charting "").
     */
    fun normalizeMuscleName(raw: String): String =
        raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            .joinToString(" ") { word ->
                word.lowercase().replaceFirstChar { it.uppercase() }
            }

    private fun isPrEligible(set: SetEntryEntity): Boolean =
        isCounted(set) &&
            set.setType.trim().lowercase() in PR_SET_TYPES &&
            (set.weightKg ?: 0.0) > 0.0 &&
            set.weightKg?.isFinite() == true &&
            (set.reps ?: 0) > 0

    /** Reps-record eligibility: PR set types with reps, weight optional. */
    private fun isRepsPrEligible(set: SetEntryEntity): Boolean =
        isCounted(set) &&
            set.setType.trim().lowercase() in PR_SET_TYPES &&
            (set.reps ?: 0) > 0 &&
            (set.weightKg == null ||
                (set.weightKg >= 0.0 && set.weightKg.isFinite()))

    /** "100" for 100.0, "102.5" for 102.5 — for labels. */
    private fun formatKg(kg: Double): String =
        if (kg == kg.toLong().toDouble()) kg.toLong().toString()
        else kg.toString().trimEnd('0').trimEnd('.')
}

// Top-level aliases so callers can use either LoggingMath.foo(...) or an
// imported foo(...). The data classes are aliased the same way.

typealias PersonalRecords = LoggingMath.PersonalRecords
typealias PrAchievement = LoggingMath.PrAchievement

fun e1rmEpley(weightKg: Double?, reps: Int?): Double? =
    LoggingMath.e1rmEpley(weightKg, reps)

fun setVolumeKg(set: SetEntryEntity): Double = LoggingMath.setVolumeKg(set)

fun workoutVolumeKg(sets: List<SetEntryEntity>): Double =
    LoggingMath.workoutVolumeKg(sets)

fun computePrs(sets: List<SetEntryEntity>): PersonalRecords =
    LoggingMath.computePrs(sets)

fun newPrs(
    before: List<SetEntryEntity>,
    workoutSets: List<SetEntryEntity>,
    exerciseName: String
): List<PrAchievement> = LoggingMath.newPrs(before, workoutSets, exerciseName)

fun setsPerMuscle(
    entries: List<Pair<ExerciseEntity, List<SetEntryEntity>>>
): Map<String, Int> = LoggingMath.setsPerMuscle(entries)

fun plateCalculator(
    targetKg: Double,
    barKg: Double = 20.0,
    platesKg: List<Double> = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
): List<Double> = LoggingMath.plateCalculator(targetKg, barKg, platesKg)

fun formatDuration(sec: Long): String = LoggingMath.formatDuration(sec)
