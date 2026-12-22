package com.evertrail.gymcoach.feature.onboarding

import com.evertrail.gymcoach.data.EquipmentAccess
import com.evertrail.gymcoach.data.ExperienceLevel
import com.evertrail.gymcoach.data.RoutineTemplates
import com.evertrail.gymcoach.data.TrainingGoal
import com.evertrail.gymcoach.data.UnitSystem
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure onboarding state machine + validation (Batch 6). No Android or
 * Compose types here so step/skip/validation rules are unit-testable on
 * the JVM; [OnboardingViewModel] owns persistence and the screen owns
 * rendering.
 *
 * Flow (6 steps): goal (welcome header folded in) → experience →
 * equipment → body (units toggle + optional weight/height) → first
 * routine → camera priming → done. One question per screen; the two
 * folds are non-questions (welcome intro, units as a modifier of the
 * body fields), so no screen asks two things. Every step can be
 * skipped entirely ("Skip" exits onboarding) and the optional steps
 * (body, routine, camera) can also be passed with their primary
 * action left unselected.
 */
enum class OnboardingStep {
    GOAL,
    EXPERIENCE,
    EQUIPMENT,
    BODY,
    ROUTINE,
    CAMERA;

    val isLast: Boolean get() = this == CAMERA

    /** 1-based position for the "STEP 03 / 06" telemetry readout. */
    val number: Int get() = ordinal + 1

    fun next(): OnboardingStep? = entries.getOrNull(ordinal + 1)

    fun previous(): OnboardingStep? = entries.getOrNull(ordinal - 1)

    companion object {
        val total: Int get() = entries.size
        val first: OnboardingStep get() = GOAL
    }
}

/**
 * In-progress answers. Text fields stay raw so the UI can show exactly
 * what was typed; parsing/validation happens in [OnboardingLogic].
 * [routineId] null means "decide later" (also the untouched default).
 */
data class OnboardingDraft(
    val goal: TrainingGoal? = null,
    val experience: ExperienceLevel? = null,
    val equipment: EquipmentAccess? = null,
    val units: UnitSystem = UnitSystem.KG,
    /** Raw bodyweight text in [units] (kg or lb). Blank = not provided. */
    val bodyweightText: String = "",
    /** Raw height text: cm when [units] is KG, inches when LB. Blank = skip. */
    val heightText: String = "",
    val routineId: String? = null
)

/** Validated answers handed to persistence / the coordinator on finish. */
data class OnboardingResult(
    val goal: TrainingGoal?,
    val experience: ExperienceLevel?,
    val equipment: EquipmentAccess?,
    val units: UnitSystem,
    /** Canonical kg, null when not provided. */
    val bodyweightKg: Double?,
    /** Canonical cm, null when not provided. */
    val heightCm: Int?,
    val routineId: String?,
    val routineName: String?
)

object OnboardingLogic {

    const val LB_PER_KG = 2.2046226218
    const val CM_PER_INCH = 2.54

    // Plausible human ranges; outside them we treat input as a typo and
    // block Continue (with an inline hint) rather than storing nonsense.
    const val MIN_BODYWEIGHT_KG = 25.0
    const val MAX_BODYWEIGHT_KG = 400.0
    const val MIN_HEIGHT_CM = 100
    const val MAX_HEIGHT_CM = 250

    /**
     * Whether Continue is enabled on [step]. Choice steps require a pick;
     * optional steps always allow continuing — invalid non-blank body
     * input is the only blocker there (units always has a value, so the
     * folded-in toggle never blocks the body step by itself).
     */
    fun canContinue(step: OnboardingStep, draft: OnboardingDraft): Boolean =
        when (step) {
            OnboardingStep.GOAL -> draft.goal != null
            OnboardingStep.EXPERIENCE -> draft.experience != null
            OnboardingStep.EQUIPMENT -> draft.equipment != null
            OnboardingStep.BODY -> bodyweightError(draft) == null &&
                heightError(draft) == null
            OnboardingStep.ROUTINE -> true
            OnboardingStep.CAMERA -> true
        }

    /**
     * Switches [draft] to [units], converting any entered bodyweight /
     * height text so the numbers keep meaning the same body. Without
     * this, folding the units toggle into the body step would silently
     * reinterpret typed values (80 kg becoming 80 lb). Blank or
     * unparseable text is carried over verbatim — validation then
     * re-judges it in the new units. Same-unit is a no-op.
     */
    fun withUnits(draft: OnboardingDraft, units: UnitSystem): OnboardingDraft {
        if (draft.units == units) return draft
        val toImperial = units == UnitSystem.LB
        return draft.copy(
            units = units,
            bodyweightText = convertText(draft.bodyweightText, decimals = 1) { raw ->
                if (toImperial) raw * LB_PER_KG else raw / LB_PER_KG
            },
            // Height is whole cm metric-side, one decimal in inches.
            heightText = convertText(
                draft.heightText,
                decimals = if (toImperial) 1 else 0
            ) { raw ->
                if (toImperial) raw / CM_PER_INCH else raw * CM_PER_INCH
            }
        )
    }

    /** Converts parseable text via [convert]; blank/garbage passes through. */
    private fun convertText(
        text: String,
        decimals: Int,
        convert: (Double) -> Double
    ): String {
        val raw = parseDecimal(text) ?: return text
        val converted = convert(raw)
        if (!converted.isFinite()) return text
        // Few decimals keep the canonical kg/cm within rounding of the
        // original; drop a trailing ".0" so whole values stay whole.
        val formatted = String.format(Locale.ROOT, "%.${decimals}f", converted)
        return formatted.removeSuffix(".0")
    }

    /** Next step, or null when [step] is last (Continue = finish). */
    fun advance(step: OnboardingStep, draft: OnboardingDraft): OnboardingStep? =
        if (canContinue(step, draft)) step.next() else step

    /** True when pressing Continue on [step] should finish onboarding. */
    fun isFinishStep(step: OnboardingStep, draft: OnboardingDraft): Boolean =
        step.isLast && canContinue(step, draft)

    /** Parses bodyweight text to canonical kg; null when blank/invalid. */
    fun parseBodyweightKg(draft: OnboardingDraft): Double? {
        val raw = parseDecimal(draft.bodyweightText) ?: return null
        val kg = if (draft.units == UnitSystem.LB) raw / LB_PER_KG else raw
        return kg.takeIf { it in MIN_BODYWEIGHT_KG..MAX_BODYWEIGHT_KG }
    }

    /** Parses height text to canonical cm; null when blank/invalid. */
    fun parseHeightCm(draft: OnboardingDraft): Int? {
        val raw = parseDecimal(draft.heightText) ?: return null
        val cm = if (draft.units == UnitSystem.LB) raw * CM_PER_INCH else raw
        return cm.roundToInt().takeIf { it in MIN_HEIGHT_CM..MAX_HEIGHT_CM }
    }

    /** Inline error for the bodyweight field; null when blank or valid. */
    fun bodyweightError(draft: OnboardingDraft): String? {
        if (draft.bodyweightText.isBlank()) return null
        if (parseBodyweightKg(draft) != null) return null
        return if (draft.units == UnitSystem.LB) {
            "Enter a weight between 55 and 880 lb, or leave it blank."
        } else {
            "Enter a weight between 25 and 400 kg, or leave it blank."
        }
    }

    /** Inline error for the height field; null when blank or valid. */
    fun heightError(draft: OnboardingDraft): String? {
        if (draft.heightText.isBlank()) return null
        if (parseHeightCm(draft) != null) return null
        return if (draft.units == UnitSystem.LB) {
            "Enter a height between 40 and 98 in, or leave it blank."
        } else {
            "Enter a height between 100 and 250 cm, or leave it blank."
        }
    }

    /**
     * Starter routine suggested for the routine step, from goal +
     * experience + equipment. Deterministic and deliberately simple:
     * beginners and bodyweight/dumbbell users get Full Body (fewest
     * sessions, no barbell assumption), everyone else gets the split
     * matching their goal. Returns a [RoutineTemplates] id.
     */
    fun recommendedRoutineId(draft: OnboardingDraft): String = when {
        draft.experience == ExperienceLevel.BEGINNER -> "template-full-body"
        draft.equipment != null && draft.equipment != EquipmentAccess.FULL_GYM ->
            "template-full-body"
        draft.goal == TrainingGoal.STRENGTH -> "template-upper"
        draft.goal == TrainingGoal.MUSCLE -> "template-push"
        else -> "template-full-body"
    }

    /** Builds the persistable result; invalid optional input drops to null. */
    fun toResult(draft: OnboardingDraft): OnboardingResult {
        val template = RoutineTemplates.all.firstOrNull { it.id == draft.routineId }
        return OnboardingResult(
            goal = draft.goal,
            experience = draft.experience,
            equipment = draft.equipment,
            units = draft.units,
            bodyweightKg = parseBodyweightKg(draft),
            heightCm = parseHeightCm(draft),
            routineId = template?.id,
            routineName = template?.name
        )
    }

    /** Accepts "72", "72.5" and comma-decimal "72,5"; rejects the rest. */
    private fun parseDecimal(text: String): Double? {
        val normalized = text.trim().replace(',', '.')
        if (normalized.isEmpty()) return null
        return normalized.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    }
}
