package com.evertrail.gymcoach.domain

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure training calculators: one-rep max, plate loading, warm-up ramps.
 *
 * Body & nutrition (BMI/BMR/TDEE/calorie/protein) and volume landmarks
 * were cut from V1 with their UI — neither tracking nor coaching, and
 * the highest claim liability. Do not re-add without a product decision.
 *
 * Conventions:
 * - Weights are kg everywhere unless a function name says otherwise;
 *   display units and formatting are a UI concern.
 * - Results are raw [Double]s (the UI formats them), except warmup weights,
 *   which are rounded to loadable 2.5 kg steps.
 * - Invalid inputs (non-positive / non-finite measurements) yield null,
 *   an empty list, or a zeroed result as documented per function — never
 *   an exception.
 * - Every estimate here is an approximation for guidance, not a
 *   measurement or a prescription.
 */
object Calculators {

    /** How much to trust an estimate; higher reps mean a shakier 1RM guess. */
    enum class Confidence { HIGH, MEDIUM, LOW }

    private const val EPS = 1e-9

    // ---- One-rep max ----

    data class OneRepMaxEstimate(
        val epleyKg: Double,
        val brzyckiKg: Double,
        val averageKg: Double,
        val confidence: Confidence
    )

    /**
     * Estimated one-rep max from a set of [weightKg] x [reps], via both the
     * Epley (`w * (1 + reps / 30)`) and Brzycki (`w * 36 / (37 - reps)`)
     * formulas plus their average.
     *
     * A single rep is the weight itself under both formulas. Returns null
     * for invalid input: non-positive / non-finite weight, or reps outside
     * 1..30 (estimates beyond 30 reps are meaningless, and Brzycki breaks
     * down entirely as reps approach 37). Confidence is HIGH up to 5 reps,
     * MEDIUM up to 10, and LOW above that.
     */
    fun estimateOneRepMax(weightKg: Double, reps: Int): OneRepMaxEstimate? {
        if (!weightKg.isFinite() || weightKg <= 0.0) return null
        if (reps < 1 || reps > 30) return null
        if (reps == 1) {
            return OneRepMaxEstimate(weightKg, weightKg, weightKg, Confidence.HIGH)
        }
        val epley = weightKg * (1.0 + reps / 30.0)
        // reps <= 30 above already keeps this safe; guard anyway so the
        // Brzycki denominator can never reach zero if the cap changes.
        val brzycki = if (reps >= 37) epley else weightKg * 36.0 / (37 - reps)
        val confidence = when {
            reps <= 5 -> Confidence.HIGH
            reps <= 10 -> Confidence.MEDIUM
            else -> Confidence.LOW
        }
        return OneRepMaxEstimate(
            epleyKg = epley,
            brzyckiKg = brzycki,
            averageKg = (epley + brzycki) / 2.0,
            confidence = confidence
        )
    }

    data class PercentRow(val percent: Int, val weightKg: Double)

    /**
     * Training weights at 100%, 95%, ..., 50% of [oneRepMaxKg] (11 rows,
     * descending). Empty if [oneRepMaxKg] is not positive and finite.
     */
    fun percentTable(oneRepMaxKg: Double): List<PercentRow> {
        if (!oneRepMaxKg.isFinite() || oneRepMaxKg <= 0.0) return emptyList()
        return (100 downTo 50 step 5).map { percent ->
            PercentRow(percent, oneRepMaxKg * percent / 100.0)
        }
    }

    data class RepMaxRow(val reps: Int, val weightKg: Double)

    /**
     * Approximate max weight for 1..12 reps given [oneRepMaxKg].
     *
     * This uses the inverse of the Epley formula only
     * (`w = 1RM / (1 + reps / 30)`) rather than inverting the
     * Epley/Brzycki average — the average has no tidy closed-form inverse,
     * and the difference is well within estimation error. The 1-rep row is
     * [oneRepMaxKg] exactly. Empty if [oneRepMaxKg] is not positive and
     * finite.
     */
    fun repMaxTable(oneRepMaxKg: Double): List<RepMaxRow> {
        if (!oneRepMaxKg.isFinite() || oneRepMaxKg <= 0.0) return emptyList()
        return (1..12).map { reps ->
            val weight = if (reps == 1) oneRepMaxKg
            else oneRepMaxKg / (1.0 + reps / 30.0)
            RepMaxRow(reps, weight)
        }
    }

    // ---- Plate loading & warmups ----

    data class PlateLoading(
        /** Plates for ONE side of the bar, heaviest first. */
        val perSideKg: List<Double>,
        /** Total load actually achieved: bar + 2 x per-side plates. */
        val achievedKg: Double,
        /** target - achieved; 0 when exact, negative when target < bar. */
        val remainderKg: Double
    )

    /**
     * Greedy plate loading for [targetKg] on a [barKg] bar, assuming
     * unlimited pairs of each size in [availablePlatesKg].
     *
     * When [targetKg] is at or below the bar, no plates are loaded:
     * [PlateLoading.achievedKg] is the bar and the remainder is
     * `target - bar` (<= 0). When the target cannot be made exactly, the
     * heaviest load not exceeding it is returned and the shortfall is the
     * (positive) remainder. Non-positive / non-finite plate sizes are
     * ignored; duplicate sizes are treated as one size.
     */
    fun plateLoading(
        targetKg: Double,
        barKg: Double = 20.0,
        availablePlatesKg: List<Double> = listOf(25.0, 20.0, 15.0, 10.0, 5.0, 2.5, 1.25)
    ): PlateLoading {
        if (!targetKg.isFinite() || !barKg.isFinite() || targetKg <= barKg) {
            return PlateLoading(emptyList(), barKg, targetKg - barKg)
        }
        var remainingPerSide = (targetKg - barKg) / 2.0
        val perSide = mutableListOf<Double>()
        val plates = availablePlatesKg
            .filter { it.isFinite() && it > 0.0 }
            .distinct()
            .sortedDescending()
        for (plate in plates) {
            while (remainingPerSide + EPS >= plate) {
                perSide += plate
                remainingPerSide -= plate
            }
        }
        val achieved = barKg + 2.0 * perSide.sum()
        val remainder = targetKg - achieved
        return PlateLoading(
            perSideKg = perSide,
            achievedKg = achieved,
            remainderKg = if (abs(remainder) < EPS) 0.0 else remainder
        )
    }

    data class WarmupSet(
        /** Nominal percent of the working weight (actual for the bar set). */
        val percent: Int,
        val weightKg: Double,
        val reps: Int
    )

    /**
     * A simple warmup ramp toward [workingWeightKg]: the empty bar x8
     * (when the working weight exceeds the bar), then 40% x5, 60% x3,
     * 80% x2, and 90% x1.
     *
     * Percent-set weights are rounded to the nearest 2.5 kg. Sets are
     * skipped when they would be at/above the working weight, below the
     * bar (unloadable), or a duplicate of an earlier set, so the result
     * is strictly increasing and every set is lighter than the working
     * weight. Empty for invalid input (non-positive / non-finite working
     * weight, or a negative / non-finite bar).
     */
    fun warmupSets(workingWeightKg: Double, barKg: Double = 20.0): List<WarmupSet> {
        if (!workingWeightKg.isFinite() || workingWeightKg <= 0.0) return emptyList()
        if (!barKg.isFinite() || barKg < 0.0) return emptyList()

        val sets = mutableListOf<WarmupSet>()
        fun add(percent: Int, weightKg: Double, reps: Int) {
            if (weightKg <= 0.0) return
            if (weightKg >= workingWeightKg - EPS) return
            if (weightKg < barKg - EPS) return
            if (sets.any { abs(it.weightKg - weightKg) < EPS }) return
            sets += WarmupSet(percent, weightKg, reps)
        }

        if (workingWeightKg > barKg) {
            val barPercent = (barKg / workingWeightKg * 100.0).roundToInt()
            add(barPercent, barKg, reps = 8)
        }
        for ((percent, reps) in listOf(40 to 5, 60 to 3, 80 to 2, 90 to 1)) {
            val rounded = (workingWeightKg * percent / 100.0 / 2.5).roundToInt() * 2.5
            add(percent, rounded, reps)
        }
        return sets
    }

    // ---- Unit conversion ----

    /** Kilograms to pounds (1 lb = 0.45359237 kg exactly). */
    fun kgToLb(kg: Double): Double = kg / 0.45359237

    /** Pounds to kilograms (1 lb = 0.45359237 kg exactly). */
    fun lbToKg(lb: Double): Double = lb * 0.45359237
}
