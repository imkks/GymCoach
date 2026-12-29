package com.evertrail.gymcoach.reference

import com.evertrail.gymcoach.trainer.PersonalReview

/**
 * What the camera can honestly do for one catalog exercise, derived from
 * actual evidence — a hand-tuned trainer preset, or the audit gate of the
 * best bundled standard linked to the exercise — never from the stale
 * Batch-1 `formTier` column alone (that column predates the standards
 * library and labelled 36 exercises "rep count coming" long after
 * pick-and-compare shipped).
 *
 * Plain-words labels only; the A/B/C gate letter is supporting detail,
 * not the label.
 */
enum class ExerciseCapability(
    val label: String,
    val description: String,
    val title: String,
    val body: String
) {
    FULL_FORM_AI(
        label = "Form AI",
        description = "Live coaching with exercise-specific checks",
        title = "Live coaching",
        body = "The live camera uses exercise-specific rules. For uploaded videos, full checks require an A reference for your camera view."
    ),
    FULL_FORM_CHECK(
        label = "Full form check",
        description = "Full comparison against a trusted reference standard",
        title = "Full form check — trusted reference",
        body = "Film a set from the angle shown in the standards library and " +
            "GymCoach counts your reps and compares them against a trusted " +
            "reference: score, joint-by-joint differences, and one fix-first cue."
    ),
    GUIDED_COMPARISON(
        label = "Guided check",
        description = "Rep counting plus range and tempo comparison against a reference",
        title = "Guided check — rep count + comparison",
        body = "Film a set from the angle shown in the standards library and " +
            "GymCoach counts your reps and compares range of motion and tempo " +
            "against a reference. Differences are shown as \"different from " +
            "reference\", not claimed as faults — the reference data isn't " +
            "strong enough for that yet."
    ),
    BASIC_ROM(
        label = "Basic check",
        description = "Rep counting plus basic range-of-motion feedback, lower confidence",
        title = "Basic check — rep count + range",
        body = "Film a set from the angle shown in the standards library and " +
            "GymCoach counts your reps and gives basic range-of-motion " +
            "feedback. This reference is lower confidence, so there is no " +
            "form score and no tempo claim."
    ),
    PERSONAL_REVIEW(
        label = "Rep comparison",
        description = "Compare movement and timing within one set",
        title = "Compare your reps",
        body = "In Analyze a video, choose Compare my reps. You can review movement and timing and save the measurements. This exercise has no graded reference."
    ),
    LOG_ONLY(
        label = "Log only",
        description = "Log only, no camera analysis",
        title = "Log only — no camera analysis",
        body = "GymCoach doesn't analyze this exercise on camera yet. Log your " +
            "weight and reps, and use the cues below to keep your form honest."
    )
}

object ExerciseCapabilities {

    /**
     * Best audit gate per catalog slug across all per-view records of the
     * linked standard. Precomputed from assets/standards_slim.json +
     * [BundledStandards.CATALOG_SLUGS] so labels render instantly without
     * parsing the 2.2 MB asset on every screen; a unit test
     * (ExerciseCapabilityTest) re-derives this map from the shipped asset
     * and fails if it drifts. Regenerate whenever the standards bundle or
     * the catalog mapping changes.
     *
     * 58 of 60 catalog exercises have a linked standard. The remaining
     * two have within-set review only.
     */
    val BEST_GATE_BY_CATALOG_SLUG: Map<String, StandardGate> = mapOf(
        "barbell-back-squat" to StandardGate.B_LIMITED,
        "barbell-bench-press" to StandardGate.B_LIMITED,
        "barbell-bent-over-row" to StandardGate.B_LIMITED,
        "barbell-curl" to StandardGate.B_LIMITED,
        "bulgarian-split-squat" to StandardGate.B_LIMITED,
        "cable-crunch" to StandardGate.C_LIMITED,
        "cable-curl" to StandardGate.B_LIMITED,
        "cable-fly" to StandardGate.C_LIMITED,
        "cable-kickback" to StandardGate.C_LIMITED,
        "cable-lateral-raise" to StandardGate.C_LIMITED,
        "chest-supported-row" to StandardGate.B_LIMITED,
        "conventional-deadlift" to StandardGate.B_LIMITED,
        "crunch" to StandardGate.C_LIMITED,
        "dumbbell-bench-press" to StandardGate.C_LIMITED,
        "dumbbell-curl" to StandardGate.B_LIMITED,
        "dumbbell-shoulder-press" to StandardGate.C_LIMITED,
        "dumbbell-shrug" to StandardGate.C_LIMITED,
        "face-pull" to StandardGate.C_LIMITED,
        "farmers-carry" to StandardGate.C_LIMITED,
        "front-squat" to StandardGate.B_LIMITED,
        "glute-bridge" to StandardGate.C_LIMITED,
        "goblet-squat" to StandardGate.C_LIMITED,
        "good-morning" to StandardGate.C_LIMITED,
        "hack-squat" to StandardGate.B_LIMITED,
        "hammer-curl" to StandardGate.B_LIMITED,
        "hanging-leg-raise" to StandardGate.C_LIMITED,
        "hip-abductor-machine" to StandardGate.C_LIMITED,
        "hip-adductor-machine" to StandardGate.C_LIMITED,
        "hip-thrust" to StandardGate.B_LIMITED,
        "hyperextension" to StandardGate.C_LIMITED,
        "incline-barbell-bench-press" to StandardGate.B_LIMITED,
        "incline-dumbbell-curl" to StandardGate.C_LIMITED,
        "incline-dumbbell-press" to StandardGate.C_LIMITED,
        "lat-pulldown" to StandardGate.B_LIMITED,
        "lateral-raise" to StandardGate.B_LIMITED,
        "leg-extension" to StandardGate.A_CUE_READY,
        "leg-press" to StandardGate.B_LIMITED,
        "lying-leg-curl" to StandardGate.B_LIMITED,
        "overhead-cable-extension" to StandardGate.B_LIMITED,
        "overhead-press" to StandardGate.B_LIMITED,
        "parallel-bar-dips" to StandardGate.A_CUE_READY,
        "pec-deck" to StandardGate.C_LIMITED,
        "plank" to StandardGate.C_LIMITED,
        "preacher-curl" to StandardGate.C_LIMITED,
        "pull-up" to StandardGate.B_LIMITED,
        "push-up" to StandardGate.A_CUE_READY,
        "rear-delt-fly" to StandardGate.C_LIMITED,
        "romanian-deadlift" to StandardGate.A_CUE_READY,
        "seated-cable-row" to StandardGate.B_LIMITED,
        "seated-calf-raise" to StandardGate.C_LIMITED,
        "single-arm-dumbbell-row" to StandardGate.B_LIMITED,
        "skull-crusher" to StandardGate.B_LIMITED,
        "smith-machine-squat" to StandardGate.B_LIMITED,
        "standing-calf-raise" to StandardGate.C_LIMITED,
        "straight-arm-pulldown" to StandardGate.B_LIMITED,
        "trap-bar-deadlift" to StandardGate.C_LIMITED,
        "triceps-pushdown" to StandardGate.C_LIMITED,
        "walking-lunge" to StandardGate.B_LIMITED
    )

    /** Re-derive the best gate per catalog slug from loaded standards. */
    fun bestGateByCatalogSlug(standards: List<BundledStandard>): Map<String, StandardGate> {
        val best = HashMap<String, StandardGate>()
        for (standard in standards) {
            val slug = standard.catalogSlug ?: continue
            val current = best[slug]
            if (current == null || standard.gate.ordinal < current.ordinal) {
                best[slug] = standard.gate
            }
        }
        return best
    }

    /**
     * Capability from evidence: a trainer preset wins (live + video full
     * scoring), otherwise the linked standard's audit gate, otherwise
     * log-only. A custom exercise has neither and stays log-only.
     */
    fun derive(formPresetKey: String?, bestGate: StandardGate?): ExerciseCapability = when {
        !formPresetKey.isNullOrBlank() -> ExerciseCapability.FULL_FORM_AI
        bestGate == StandardGate.A_CUE_READY -> ExerciseCapability.FULL_FORM_CHECK
        bestGate == StandardGate.B_LIMITED -> ExerciseCapability.GUIDED_COMPARISON
        bestGate == StandardGate.C_LIMITED -> ExerciseCapability.BASIC_ROM
        else -> ExerciseCapability.LOG_ONLY
    }

    fun forCatalogExercise(slug: String, formPresetKey: String?): ExerciseCapability {
        val capability = derive(formPresetKey, BEST_GATE_BY_CATALOG_SLUG[slug])
        return if (capability == ExerciseCapability.LOG_ONLY && PersonalReview.movement(slug) != null)
            ExerciseCapability.PERSONAL_REVIEW else capability
    }

    /** Standard base id linked to a catalog slug, if any (for deep links). */
    fun standardBaseIdForSlug(slug: String): String? =
        BundledStandards.CATALOG_SLUGS.entries.firstOrNull { it.value == slug }?.key
}
