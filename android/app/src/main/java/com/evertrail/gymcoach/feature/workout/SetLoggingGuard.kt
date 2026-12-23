package com.evertrail.gymcoach.feature.workout

import com.evertrail.gymcoach.data.UnitSystem
import com.evertrail.gymcoach.domain.Calculators
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Pure set-logging guards and conversions (tracker-logging pass). Kept
 * free of Android/Room so every rule is JVM-testable. Storage is always
 * kg; [UnitSystem] only changes what the lifter sees and types.
 */
object SetLoggingGuard {

    /** Above this a typed weight is almost certainly an extra zero. */
    const val MAX_PLAUSIBLE_WEIGHT_KG = 600.0

    /** Above this a typed rep count is almost certainly a typo. */
    const val MAX_PLAUSIBLE_REPS = 100

    enum class Suspicion {
        /** Weight beyond any plausible gym load (extra-zero typo). */
        ABSURD_WEIGHT,

        /** Rep count beyond any plausible set. */
        ABSURD_REPS,

        /** Far heavier than this exercise's previous top set. */
        HEAVY_JUMP,

        /** Far more reps than this exercise's previous best set. */
        REP_JUMP
    }

    // ---- Sanitizing (applied on every persisted edit) ----

    /** Non-positive / non-finite weights mean "not entered" (bodyweight). */
    fun sanitizeWeightKg(weightKg: Double?): Double? =
        weightKg?.takeIf { it.isFinite() && it > 0.0 }

    /** Zero/negative reps mean "not entered". */
    fun sanitizeReps(reps: Int?): Int? = reps?.takeIf { it > 0 }

    /**
     * RPE lives on a 1..10 scale in half steps; anything typed outside
     * that (e.g. "88" for 8.5) is clamped/rounded instead of stored raw.
     */
    fun sanitizeRpe(rpe: Double?): Double? {
        val value = rpe?.takeIf { it.isFinite() && it > 0.0 } ?: return null
        return ((value * 2.0).roundToInt() / 2.0).coerceIn(1.0, 10.0)
    }

    // ---- Typo confirmation (checked when a set is marked done) ----

    /**
     * Why [weightKg] x [reps] looks like a typo, or null when it looks
     * loggable. Absolute absurdity always flags; jumps only flag against
     * a real previous performance, so a first-ever session (or a genuine
     * PR by a normal margin) never prompts.
     */
    fun suspicion(
        weightKg: Double?,
        reps: Int?,
        previousTopWeightKg: Double?,
        previousTopReps: Int?
    ): Suspicion? {
        val weight = sanitizeWeightKg(weightKg)
        val repCount = sanitizeReps(reps)
        if (weight != null && weight > MAX_PLAUSIBLE_WEIGHT_KG) {
            return Suspicion.ABSURD_WEIGHT
        }
        if (repCount != null && repCount > MAX_PLAUSIBLE_REPS) {
            return Suspicion.ABSURD_REPS
        }
        if (weight != null && previousTopWeightKg != null &&
            previousTopWeightKg > 0.0 &&
            weight > previousTopWeightKg * 2.5 &&
            weight - previousTopWeightKg >= 20.0
        ) {
            return Suspicion.HEAVY_JUMP
        }
        if (repCount != null && previousTopReps != null &&
            previousTopReps >= 5 &&
            repCount > previousTopReps * 3 &&
            repCount >= 30
        ) {
            return Suspicion.REP_JUMP
        }
        return null
    }

    // ---- Set sequencing ----

    /**
     * Type for a newly added set following [lastSetType]. Warmups stay
     * warmups (the ramp continues), but a set after a drop/failure set
     * is a normal working set again — copying "failure" forward would
     * silently mislabel every later set.
     */
    fun nextSetTypeAfter(lastSetType: String?): String =
        if (lastSetType == "warmup") "warmup" else "working"

    /**
     * Ghost fill: blank weight/reps adopt the previous performance's
     * values when the set is marked done (the ghost numbers the lifter
     * already saw as placeholders). Entered values always win.
     */
    fun fillBlanksFromGhost(
        weightKg: Double?,
        reps: Int?,
        ghostWeightKg: Double?,
        ghostReps: Int?
    ): Pair<Double?, Int?> =
        (sanitizeWeightKg(weightKg) ?: sanitizeWeightKg(ghostWeightKg)) to
            (sanitizeReps(reps) ?: sanitizeReps(ghostReps))

    /**
     * Rest starts after a set only when the lifter actually rests: in a
     * superset that is after the last exercise of the group, not between
     * partners. [groupMemberIdsInOrder] is empty/null for solo work.
     */
    fun shouldStartRest(
        workoutExerciseId: String,
        groupMemberIdsInOrder: List<String>?
    ): Boolean =
        groupMemberIdsInOrder.isNullOrEmpty() ||
            groupMemberIdsInOrder.last() == workoutExerciseId

    // ---- Rest timer math ----

    /** Whole seconds left until [endsAtMs], rounding up; 0 when over. */
    fun remainingRestSec(endsAtMs: Long, nowMs: Long): Int =
        ceil((endsAtMs - nowMs) / 1000.0).toInt().coerceAtLeast(0)

    // ---- Units (storage kg, display per settings) ----

    fun unitLabel(units: UnitSystem): String =
        if (units == UnitSystem.LB) "lb" else "kg"

    /** Stored kg -> the number shown/typed in [units]. */
    fun toDisplayWeight(weightKg: Double, units: UnitSystem): Double =
        if (units == UnitSystem.LB) Calculators.kgToLb(weightKg) else weightKg

    /** A typed display-unit number -> stored kg. */
    fun fromDisplayWeight(displayWeight: Double, units: UnitSystem): Double =
        if (units == UnitSystem.LB) Calculators.lbToKg(displayWeight) else displayWeight

    /**
     * Editable/display text for a stored weight: kg keeps up to 2
     * decimals ("62.5"), lb rounds to 1 decimal so a typed 225 lb
     * round-trips as "225" instead of drifting.
     */
    fun formatDisplayWeight(weightKg: Double, units: UnitSystem): String {
        val display = toDisplayWeight(weightKg, units)
        val decimals = if (units == UnitSystem.LB) 1 else 2
        return String.format(Locale.US, "%.${decimals}f", display)
            .trimEnd('0').trimEnd('.')
    }
}
