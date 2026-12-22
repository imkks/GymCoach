package com.evertrail.gymcoach.domain

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/** What the engine recommends doing next session for one exercise. */
enum class AdaptationAction {
    ADD_LOAD,
    ADD_REP,
    HOLD,
    REDUCE_LOAD,
    DELOAD,
    VARIATION
}

/**
 * One performed set. [weightKg] null or 0 means bodyweight (no external
 * load). [rpe] is rating of perceived exertion on the usual 1..10 scale.
 * [setType] follows the logging vocabulary: "warmup" sets are ignored by
 * the engine; "working" / "drop" / "failure" sets count.
 */
data class SetPerformance(
    val weightKg: Double?,
    val reps: Int?,
    val rpe: Double? = null,
    val setType: String = "working"
)

/** All sets of one exercise in one session, at [dateMillis]. */
data class SessionPerformance(
    val dateMillis: Long,
    val sets: List<SetPerformance>
)

/**
 * Latest form-check signal for the exercise: [latestScore] 0..100 (null =
 * never checked), plus a [recurringFault] label and how many recent checks
 * showed it ([faultOccurrences]).
 */
data class FormSignal(
    val latestScore: Int? = null,
    val recurringFault: String? = null,
    val faultOccurrences: Int = 0
)

/**
 * Prescription for the next session. [targetWeightKg] is null for
 * bodyweight work or when there is no history to base a load on.
 * [weightDeltaKg] is target minus the last session's top-set weight
 * (0.0 when holding, adding reps, or bodyweight). [rationale] is a short
 * user-facing explanation including the numbers behind the decision.
 */
data class NextTarget(
    val exerciseId: String,
    val exerciseName: String,
    val targetWeightKg: Double?,
    val targetRepsMin: Int,
    val targetRepsMax: Int,
    val targetSets: Int,
    val action: AdaptationAction,
    val rationale: String,
    val weightDeltaKg: Double
)

/**
 * Deterministic next-session adaptation engine (Batch 7). Pure Kotlin:
 * no Android, Room, clock, or randomness — the same inputs always produce
 * the same [NextTarget], so every rule is unit-testable.
 *
 * ## Rule precedence in [nextTarget]
 *
 * Evaluated top-down; the first rule that fires wins:
 *
 * 0. **No usable history** (no non-warmup sets with reps) → [AdaptationAction.HOLD]
 *    at a null weight: start conservative and establish a baseline.
 * 1. **Deload active** → [AdaptationAction.DELOAD]: −10% load (rounded to
 *    the increment grid, capped at a 2.5 kg grid), sets cut to ~60%.
 *    Beats everything else, including form and readiness.
 * 2. **Stall** ([isStalled]: 3 most recent sessions with no e1RM/volume
 *    progress vs the prior best) → [AdaptationAction.DELOAD] at −10%, or
 *    [AdaptationAction.VARIATION] when a recurring form fault accompanies
 *    the stall (same movement pattern is both stuck and breaking down —
 *    swap to a close variation, starting ~10% lighter). Exception: if the
 *    last session hit the top of the rep range on every set, the earned
 *    load increase (rule 6) breaks the stall instead of deloading.
 * 3. **Form gate** — latest form score < 70, or a recurring fault seen
 *    ≥ 2 times → [AdaptationAction.HOLD]: never add load onto breaking
 *    form. Beats double progression.
 * 4. **Readiness** (0..100, when provided): < 40 →
 *    [AdaptationAction.REDUCE_LOAD] by ~7.5% and drop a set (bodyweight:
 *    hold reps, drop a set); 40..59 → [AdaptationAction.HOLD].
 * 5. **RPE** of the last session's top sets: average ≥ 9.5 →
 *    [AdaptationAction.HOLD], or [AdaptationAction.REDUCE_LOAD] by one
 *    increment when reps also fell below the range minimum. Average
 *    ≤ 7 with every set at/above the range minimum →
 *    [AdaptationAction.ADD_LOAD] by one increment immediately (progress
 *    faster, but still a single increment — no double jumps).
 * 6. **Double progression**: every working set at/above the range maximum
 *    → [AdaptationAction.ADD_LOAD] by one increment and reset reps to the
 *    bottom of the range ("hit top of range twice" when the previous
 *    session also topped out). All sets inside the range →
 *    [AdaptationAction.ADD_REP]: same load, aim one rep above the weakest
 *    set, capped at the range maximum. Any set below the minimum →
 *    [AdaptationAction.HOLD] and repeat, or
 *    [AdaptationAction.REDUCE_LOAD] when far below (weakest set ≥ 3 reps
 *    under the minimum, or average ≥ 2 under) or grinding (RPE ≥ 9).
 *
 * Bodyweight work (top-set weight null/0) follows the same precedence but
 * progresses reps only: topping the range extends the rep target above
 * the maximum instead of adding load, and load reductions become set/rep
 * reductions. Weights are rounded to the nearest 0.5 kg; percentage
 * reductions round to the increment grid (increment capped at 2.5 kg) and
 * always move at least one grid step.
 */
object AdaptationEngine {

    private const val EPS = 1e-9

    /** Set types that count as real work; warmups never drive adaptation. */
    private val COUNTED_SET_TYPES = setOf("working", "drop", "failure")

    /**
     * Prescribe the next session for one exercise. [history] may be in any
     * order; it is sorted by date internally. [incrementKg] is the smallest
     * sensible load jump for the exercise (e.g. 2.5 barbell, 1.25 dumbbell,
     * 5 deadlift). [readinessScore] is 0..100 or null when unknown (unknown
     * readiness never blocks progression). See the object KDoc for the
     * rule precedence.
     */
    fun nextTarget(
        exerciseId: String,
        exerciseName: String,
        incrementKg: Double,
        targetSets: Int,
        repsMin: Int,
        repsMax: Int,
        history: List<SessionPerformance>,
        form: FormSignal = FormSignal(),
        readinessScore: Int? = null,
        deloadActive: Boolean = false
    ): NextTarget {
        val rangeMin = max(1, repsMin)
        val maxReps = max(rangeMin, repsMax)
        val sets = max(1, targetSets)
        val increment = if (incrementKg.isFinite() && incrementKg > 0.0) incrementKg else 2.5
        val readiness = readinessScore?.coerceIn(0, 100)

        val sessions = usableSessions(history)
        if (sessions.isEmpty()) {
            return NextTarget(
                exerciseId = exerciseId,
                exerciseName = exerciseName,
                targetWeightKg = null,
                targetRepsMin = rangeMin,
                targetRepsMax = maxReps,
                targetSets = sets,
                action = AdaptationAction.HOLD,
                rationale = "No logged sessions yet — start conservative at a weight " +
                    "you can lift for $rangeMin–$maxReps clean reps and build from there.",
                weightDeltaKg = 0.0
            )
        }

        val last = sessions.first()
        val lastSets = countedSets(last)
        val referenceKg = topWeightKg(lastSets) // null => bodyweight
        val bodyweight = referenceKg == null
        val weakestReps = lastSets.minOf { it.reps!! }
        val allAtOrAboveMax = lastSets.all { it.reps!! >= maxReps }
        val allAtOrAboveMin = lastSets.all { it.reps!! >= rangeMin }
        val avgTopRpe = averageTopSetRpe(lastSets, referenceKg)
        val fault = form.recurringFault?.trim()?.takeIf { it.isNotEmpty() }
        val formGateFault = fault != null && form.faultOccurrences >= 2
        val formScore = form.latestScore?.coerceIn(0, 100)

        fun result(
            action: AdaptationAction,
            targetWeightKg: Double?,
            targetRepsMin: Int = rangeMin,
            targetRepsMax: Int = maxReps,
            targetSetCount: Int = sets,
            rationale: String
        ): NextTarget = NextTarget(
            exerciseId = exerciseId,
            exerciseName = exerciseName,
            targetWeightKg = targetWeightKg,
            targetRepsMin = targetRepsMin,
            targetRepsMax = targetRepsMax,
            targetSets = targetSetCount,
            action = action,
            rationale = rationale,
            weightDeltaKg = if (targetWeightKg != null && referenceKg != null) {
                round2(targetWeightKg - referenceKg)
            } else {
                0.0
            }
        )

        fun reducedByPercent(percent: Double): Double? {
            val ref = referenceKg ?: return null
            val grid = min(increment, 2.5).coerceAtLeast(0.5)
            var target = roundToGrid(ref * (1.0 - percent), grid)
            if (target >= ref - EPS) target = roundToGrid(ref - grid, grid)
            if (target <= 0.0) target = max(0.5, roundToGrid(ref / 2.0, 0.5))
            return target
        }

        fun reducedByIncrement(): Double? {
            val ref = referenceKg ?: return null
            val byPercent = reducedByPercent(0.05) ?: return null
            val byIncrement = roundToGrid(ref - increment, loadGrid(increment))
            val target = min(byPercent, byIncrement)
            return if (target > 0.0) target else max(0.5, roundToGrid(ref / 2.0, 0.5))
        }

        val deloadSets = max(1, ceil(sets * 0.6).toInt())

        // 1. Deload beats everything.
        if (deloadActive) {
            return if (bodyweight) {
                result(
                    action = AdaptationAction.DELOAD,
                    targetWeightKg = null,
                    targetSetCount = deloadSets,
                    rationale = "Deload week — cut to $deloadSets easy sets of " +
                        "$rangeMin reps and leave plenty in the tank."
                )
            } else {
                val target = reducedByPercent(0.10)!!
                result(
                    action = AdaptationAction.DELOAD,
                    targetWeightKg = target,
                    targetSetCount = deloadSets,
                    rationale = "Deload week — drop 10% to ${formatKg(target)} kg " +
                        "(${formatDelta(target - referenceKg!!)}) for $deloadSets easy sets " +
                        "and come back fresh."
                )
            }
        }

        // 2. Stall: deload, or swap variation when form is also breaking down.
        //    Topping the rep range earns the load increase instead (rule 6).
        if (!allAtOrAboveMax && isStalled(history, rangeMin)) {
            if (formGateFault) {
                return if (bodyweight) {
                    result(
                        action = AdaptationAction.VARIATION,
                        targetWeightKg = null,
                        rationale = "Stalled for 3 sessions and \"$fault\" keeps recurring — " +
                            "swap to a close variation for a few weeks and rebuild the pattern."
                    )
                } else {
                    val target = reducedByPercent(0.10)!!
                    result(
                        action = AdaptationAction.VARIATION,
                        targetWeightKg = target,
                        rationale = "Stalled for 3 sessions and \"$fault\" keeps recurring — " +
                            "swap to a close variation, starting around ${formatKg(target)} kg " +
                            "(${formatDelta(target - referenceKg!!)}), and rebuild the pattern."
                    )
                }
            }
            return if (bodyweight) {
                result(
                    action = AdaptationAction.DELOAD,
                    targetWeightKg = null,
                    targetSetCount = deloadSets,
                    rationale = "No progress in 3 sessions — deload to $deloadSets easy sets " +
                        "of $rangeMin reps, then build back up."
                )
            } else {
                val target = reducedByPercent(0.10)!!
                result(
                    action = AdaptationAction.DELOAD,
                    targetWeightKg = target,
                    targetSetCount = deloadSets,
                    rationale = "No progress in 3 sessions at ${formatKg(referenceKg!!)} kg — " +
                        "deload 10% to ${formatKg(target)} kg " +
                        "(${formatDelta(target - referenceKg!!)}) for $deloadSets sets, " +
                        "then build back up."
                )
            }
        }

        // 3. Form gate: never add load onto breaking form.
        if ((formScore != null && formScore < 70) || formGateFault) {
            val reason = when {
                formGateFault && formScore != null && formScore < 70 ->
                    "form scored $formScore/100 and \"$fault\" keeps recurring"
                formGateFault ->
                    "\"$fault\" has shown up in ${form.faultOccurrences} recent form checks"
                else -> "form scored $formScore/100"
            }
            return result(
                action = AdaptationAction.HOLD,
                targetWeightKg = referenceKg,
                rationale = if (bodyweight) {
                    "Hold here — $reason. Nail clean reps before chasing more."
                } else {
                    "Hold at ${formatKg(referenceKg!!)} kg — $reason. " +
                        "Fix the pattern before adding load."
                }
            )
        }

        // 4. Readiness.
        if (readiness != null && readiness < 40) {
            return if (bodyweight) {
                val fewerSets = max(1, sets - 1)
                result(
                    action = AdaptationAction.HOLD,
                    targetWeightKg = null,
                    targetSetCount = fewerSets,
                    rationale = "Readiness is low ($readiness/100) — keep it to " +
                        "$fewerSets easy sets of $rangeMin reps today."
                )
            } else {
                val target = reducedByPercent(0.075)!!
                val fewerSets = max(1, sets - 1)
                result(
                    action = AdaptationAction.REDUCE_LOAD,
                    targetWeightKg = target,
                    targetSetCount = fewerSets,
                    rationale = "Readiness is low ($readiness/100) — back off to " +
                        "${formatKg(target)} kg (${formatDelta(target - referenceKg!!)}) " +
                        "for $fewerSets sets and recover."
                )
            }
        }
        if (readiness != null && readiness < 60) {
            return result(
                action = AdaptationAction.HOLD,
                targetWeightKg = referenceKg,
                rationale = if (bodyweight) {
                    "Readiness is middling ($readiness/100) — repeat last session " +
                        "and bank clean reps."
                } else {
                    "Readiness is middling ($readiness/100) — hold at " +
                        "${formatKg(referenceKg!!)} kg and repeat last session."
                }
            )
        }

        // 5. RPE autoregulation.
        if (avgTopRpe != null && avgTopRpe >= 9.5) {
            return if (!bodyweight && !allAtOrAboveMin) {
                val target = reducedByIncrement()!!
                result(
                    action = AdaptationAction.REDUCE_LOAD,
                    targetWeightKg = target,
                    rationale = "Top sets averaged RPE ${formatRpe(avgTopRpe)} and reps fell " +
                        "below $rangeMin — drop to ${formatKg(target)} kg " +
                        "(${formatDelta(target - referenceKg!!)}) and rebuild."
                )
            } else {
                result(
                    action = AdaptationAction.HOLD,
                    targetWeightKg = referenceKg,
                    rationale = if (bodyweight) {
                        "Top sets averaged RPE ${formatRpe(avgTopRpe)} — that was near-maximal. " +
                            "Repeat and own these reps before adding more."
                    } else {
                        "Top sets averaged RPE ${formatRpe(avgTopRpe)} — near-maximal. " +
                            "Hold at ${formatKg(referenceKg!!)} kg until it moves easier."
                    }
                )
            }
        }
        if (avgTopRpe != null && avgTopRpe <= 7.0 && allAtOrAboveMin && !bodyweight) {
            val target = roundToGrid(referenceKg!! + increment, loadGrid(increment))
            return result(
                action = AdaptationAction.ADD_LOAD,
                targetWeightKg = target,
                rationale = "That moved easy — top sets averaged RPE ${formatRpe(avgTopRpe)} " +
                    "with every set at $rangeMin+ reps. Add ${formatDelta(target - referenceKg!!)} " +
                    "to ${formatKg(target)} kg and aim for $rangeMin reps."
            )
        }

        // 6. Double progression.
        if (allAtOrAboveMax) {
            if (bodyweight) {
                return result(
                    action = AdaptationAction.ADD_REP,
                    targetWeightKg = null,
                    targetRepsMin = maxReps + 1,
                    targetRepsMax = maxReps + 2,
                    rationale = "Every set hit $maxReps reps — bodyweight, so chase reps: " +
                        "aim for ${maxReps + 1}–${maxReps + 2} per set."
                )
            }
            val previousAlsoTopped = sessions.getOrNull(1)
                ?.let { countedSets(it) }
                ?.let { prev -> prev.isNotEmpty() && prev.all { s -> s.reps!! >= maxReps } }
                ?: false
            val target = roundToGrid(referenceKg!! + increment, loadGrid(increment))
            val lead = if (previousAlsoTopped) {
                "Hit top of range twice — every set reached $maxReps reps again"
            } else {
                "Every set hit the top of the range ($maxReps reps)"
            }
            return result(
                action = AdaptationAction.ADD_LOAD,
                targetWeightKg = target,
                rationale = "$lead. Add ${formatDelta(target - referenceKg!!)} " +
                    "to ${formatKg(target)} kg and reset to $rangeMin reps."
            )
        }

        if (allAtOrAboveMin) {
            val repGoal = min(weakestReps + 1, maxReps)
            val easyNote = if (avgTopRpe != null && avgTopRpe <= 7.0) {
                " It moved easy (RPE ${formatRpe(avgTopRpe)}), so push the extra rep."
            } else {
                ""
            }
            return result(
                action = AdaptationAction.ADD_REP,
                targetWeightKg = referenceKg,
                targetRepsMin = repGoal,
                targetRepsMax = maxReps,
                rationale = if (bodyweight) {
                    "Weakest set was $weakestReps reps — aim for at least $repGoal " +
                        "on every set.$easyNote"
                } else {
                    "Inside the range at ${formatKg(referenceKg!!)} kg (weakest set " +
                        "$weakestReps reps) — same weight, aim for at least $repGoal " +
                        "reps on every set.$easyNote"
                }
            )
        }

        // Below the range minimum.
        val avgReps = lastSets.map { it.reps!! }.average()
        val farBelow = weakestReps <= rangeMin - 3 || avgReps < rangeMin - 2
        val grinding = avgTopRpe != null && avgTopRpe >= 9.0
        return when {
            bodyweight -> result(
                action = AdaptationAction.HOLD,
                targetWeightKg = null,
                rationale = "Weakest set was $weakestReps reps, below the $rangeMin-rep floor — " +
                    "repeat and build every set up to $rangeMin clean reps."
            )
            farBelow || grinding -> {
                val target = reducedByIncrement()!!
                val why = if (grinding && !farBelow) {
                    "reps fell below $rangeMin at RPE ${formatRpe(avgTopRpe!!)}"
                } else {
                    "weakest set was $weakestReps reps, well below the $rangeMin-rep floor"
                }
                result(
                    action = AdaptationAction.REDUCE_LOAD,
                    targetWeightKg = target,
                    rationale = "Too heavy right now — $why. Drop to " +
                        "${formatKg(target)} kg (${formatDelta(target - referenceKg!!)}) " +
                        "and rebuild through the range."
                )
            }
            else -> result(
                action = AdaptationAction.HOLD,
                targetWeightKg = referenceKg,
                rationale = "Weakest set was $weakestReps reps, just below the $rangeMin-rep " +
                    "floor — hold at ${formatKg(referenceKg!!)} kg and get every set " +
                    "to $rangeMin before progressing."
            )
        }
    }

    /**
     * True when the 3 most recent usable sessions show no progress over the
     * best session before them: neither top-set estimated 1RM (Epley;
     * best-set reps for bodyweight) nor session volume (kg×reps; total reps
     * for bodyweight) beat the prior best by more than a small tolerance
     * (0.5% e1RM / 2% volume — inside that is noise, not progress).
     *
     * Data sufficiency: needs at least 4 usable sessions (3 recent + a prior
     * best to compare against), every recent session must contain a counted
     * set of at least [repsMin] reps (sessions that never reached the range
     * floor are a too-heavy problem, not a stall), and weighted/bodyweight
     * sessions must not be mixed. Otherwise returns false.
     */
    fun isStalled(history: List<SessionPerformance>, repsMin: Int): Boolean {
        val sessions = usableSessions(history)
        if (sessions.size < 4) return false
        val recent = sessions.take(3)
        val prior = sessions.drop(3)
        val floor = max(1, repsMin)

        if (recent.any { session -> countedSets(session).none { it.reps!! >= floor } }) {
            return false
        }

        val weightedFlags = sessions.map { topWeightKg(countedSets(it)) != null }
        if (weightedFlags.any { it } && weightedFlags.any { !it }) return false
        val weighted = weightedFlags.first()

        fun bestSetMetric(session: SessionPerformance): Double {
            val sets = countedSets(session)
            return if (weighted) {
                sets.mapNotNull { e1rm(it.weightKg, it.reps) }.maxOrNull() ?: 0.0
            } else {
                sets.maxOf { it.reps!! }.toDouble()
            }
        }

        fun volumeMetric(session: SessionPerformance): Double {
            val sets = countedSets(session)
            return if (weighted) {
                sets.sumOf { (it.weightKg?.takeIf { w -> w > 0.0 } ?: 0.0) * it.reps!! }
            } else {
                sets.sumOf { it.reps!! }.toDouble()
            }
        }

        val priorBestE1rm = prior.maxOf { bestSetMetric(it) }
        val priorBestVolume = prior.maxOf { volumeMetric(it) }
        if (priorBestE1rm <= 0.0 || priorBestVolume <= 0.0) return false

        val recentBestE1rm = recent.maxOf { bestSetMetric(it) }
        val recentBestVolume = recent.maxOf { volumeMetric(it) }
        return recentBestE1rm <= priorBestE1rm * 1.005 &&
            recentBestVolume <= priorBestVolume * 1.02
    }

    /**
     * Weekly set-volume adjustment (delta sets per muscle per week) from
     * volume landmarks and recovery. Landmarks (minimum effective /
     * maximum recoverable weekly sets) by [experience]: beginner 6/14,
     * intermediate 10/20, advanced 12/24; unknown strings count as
     * intermediate.
     *
     * - Below the minimum: add sets when recovered — +2 at readiness ≥ 60
     *   when well below (≥ 3 under; beginners +1), +1 when just below;
     *   no addition when readiness is low or unknown.
     * - Inside the landmarks: hold (0), except +1 at readiness ≥ 80 while
     *   in the lower half of the range (room to grow), and small trims
     *   (−1 at readiness < 60 in the upper half, −1/−2 below 40).
     * - Above the maximum: trim when readiness is low (−2 under 60,
     *   −3 under 40, −2 when unknown), hold when clearly recovered (≥ 60).
     * - Readiness < 40 trims at any volume at/above the minimum (−1..−3
     *   scaling with how far above the minimum the volume sits).
     */
    fun volumeAdjustment(
        weeklySetsPerMuscle: Int,
        readinessScore: Int?,
        experience: String
    ): Int {
        val weekly = max(0, weeklySetsPerMuscle)
        val readiness = readinessScore?.coerceIn(0, 100)
        val level = experience.trim().lowercase()
        val beginner = level.contains("beginner") || level.contains("novice")
        val (mev, mrv) = when {
            beginner -> 6 to 14
            level.contains("advanced") || level.contains("elite") -> 12 to 24
            else -> 10 to 20
        }
        val mid = (mev + mrv) / 2

        return when {
            readiness != null && readiness < 40 -> when {
                weekly > mrv -> -3
                weekly > mid -> -2
                weekly >= mev -> -1
                else -> 0 // already minimal; recovery, not volume, is the issue
            }
            readiness != null && readiness < 60 -> when {
                weekly > mrv -> -2
                weekly > mid -> -1
                else -> 0
            }
            readiness == null -> if (weekly > mrv) -2 else 0
            // Readiness >= 60: recovered enough to grow.
            weekly < mev -> if (weekly <= mev - 3 && !beginner) 2 else 1
            weekly <= mid -> if ((readiness ?: 0) >= 80) 1 else 0
            weekly > mrv -> 0 // high volume but recovering; don't trim
            else -> 0
        }
    }

    // ---- internals ----

    /** Sessions with at least one counted set, newest first. */
    private fun usableSessions(history: List<SessionPerformance>): List<SessionPerformance> =
        history
            .filter { countedSets(it).isNotEmpty() }
            .sortedByDescending { it.dateMillis }

    /** Non-warmup sets with a positive rep count. */
    private fun countedSets(session: SessionPerformance): List<SetPerformance> =
        session.sets.filter {
            it.setType.trim().lowercase() in COUNTED_SET_TYPES &&
                (it.reps ?: 0) > 0
        }

    /** Heaviest counted-set weight, or null for bodyweight work. */
    private fun topWeightKg(sets: List<SetPerformance>): Double? =
        sets.mapNotNull { it.weightKg?.takeIf { w -> w.isFinite() && w > 0.0 } }
            .maxOrNull()

    /**
     * Mean RPE over the top sets (counted sets at the top weight; all
     * counted sets for bodyweight) that logged an RPE. Null when none did.
     */
    private fun averageTopSetRpe(sets: List<SetPerformance>, topKg: Double?): Double? {
        val topSets = if (topKg == null) {
            sets
        } else {
            sets.filter { abs((it.weightKg ?: 0.0) - topKg) < 0.01 }
        }
        val rpes = topSets.mapNotNull { it.rpe?.takeIf { r -> r.isFinite() && r > 0.0 } }
        return if (rpes.isEmpty()) null else rpes.average()
    }

    /** Epley estimated 1RM; null for bodyweight/missing data. */
    private fun e1rm(weightKg: Double?, reps: Int?): Double? {
        if (weightKg == null || reps == null) return null
        if (weightKg <= 0.0 || reps <= 0 || !weightKg.isFinite()) return null
        if (reps == 1) return weightKg
        return weightKg * (1.0 + reps / 30.0)
    }

    private fun roundToGrid(value: Double, grid: Double): Double =
        round(value / grid) * grid

    /**
     * Rounding grid for load changes: nearest 0.5 kg normally, but the
     * increment grid itself when the increment is not a multiple of 0.5
     * (e.g. 1.25 kg dumbbell jumps must not round away).
     */
    private fun loadGrid(increment: Double): Double =
        if (abs(increment % 0.5) < EPS || abs(increment % 0.5 - 0.5) < EPS) 0.5 else increment

    private fun round2(value: Double): Double = round(value * 100.0) / 100.0

    /** "100" for 100.0, "102.5" for 102.5. */
    private fun formatKg(kg: Double): String {
        val rounded = round2(kg)
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            rounded.toString().trimEnd('0').trimEnd('.')
        }
    }

    /** "+2.5kg" / "-5kg" for rationale strings. */
    private fun formatDelta(deltaKg: Double): String {
        val rounded = round2(deltaKg)
        val sign = if (rounded > 0.0) "+" else ""
        return "$sign${formatKg(rounded)}kg"
    }

    /** RPE with one decimal, e.g. "9.5". */
    private fun formatRpe(rpe: Double): String =
        (round(rpe * 10.0) / 10.0).toString()
}
