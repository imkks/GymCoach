package com.evertrail.gymcoach.domain

import com.evertrail.gymcoach.data.FormAnalysisEntity
import kotlin.math.roundToInt

/**
 * Pure form-analysis history math for Batch 4 (form ↔ log link).
 *
 * Conventions:
 * - Soft-deleted analyses ([FormAnalysisEntity.deletedAt] != null) are always
 *   ignored, so callers may pass an unfiltered list safely. (The DAO queries
 *   already exclude them.)
 * - Input may be in any order; everything is sorted by
 *   [FormAnalysisEntity.createdAt] ascending, with id as a deterministic
 *   tie-breaker for analyses created in the same millisecond.
 * - "Scored" means [FormAnalysisEntity.score] != null. Unscored analyses
 *   count toward [FormHistorySummary.count] and recurring-fault detection
 *   (a fault can be known even when no score was produced) but never toward
 *   latest / best / average / trend.
 */
data class FormHistorySummary(
    /** Number of (non-deleted) analyses, scored or not. */
    val count: Int,
    /** Score of the most recent scored analysis, or null if none scored. */
    val latestScore: Int?,
    /** Highest score ever recorded, or null if none scored. */
    val bestScore: Int?,
    /** Mean of all scores, rounded to the nearest int, or null if none scored. */
    val averageScore: Int?,
    /**
     * Recent-vs-early score movement; see [FormHistory.summarize] for the
     * exact definition. Null with fewer than 2 scored analyses.
     */
    val trendDelta: Int?,
    /** Most common non-blank top fault, or null if no analysis recorded one. */
    val recurringFault: String?,
    /** How many analyses recorded [recurringFault]; 0 when it is null. */
    val recurringFaultCount: Int
)

object FormHistory {

    private fun liveSorted(analyses: List<FormAnalysisEntity>): List<FormAnalysisEntity> =
        analyses
            .filter { it.deletedAt == null }
            .sortedWith(compareBy({ it.createdAt }, { it.id }))

    /**
     * Summarizes [analyses] (any order, may include soft-deleted rows).
     *
     * Trend definition (scored analyses only, oldest → newest):
     * - fewer than 2 scored: null (nothing to compare);
     * - exactly 2–3 scored: latest score − earliest score (averaging windows
     *   of 3 would overlap almost completely and just dilute the signal);
     * - 4 or more scored: average of the last 3 scores − average of the
     *   first 3 scores, rounded to the nearest int. For 4–5 scored analyses
     *   the two windows overlap in the middle; that is intentional — it
     *   keeps the window size constant as history grows.
     *
     * Recurring fault: the most common non-blank [FormAnalysisEntity.topFault]
     * (compared after trimming). Ties go to the fault whose most recent
     * occurrence is latest — the one still happening matters more than one
     * fixed long ago. A remaining tie (same count, same latest timestamp)
     * breaks lexicographically so the result is deterministic.
     */
    fun summarize(analyses: List<FormAnalysisEntity>): FormHistorySummary {
        val live = liveSorted(analyses)
        val scored = live.filter { it.score != null }
        val scores = scored.map { it.score!! }

        val trendDelta: Int? = when {
            scores.size < 2 -> null
            scores.size <= 3 -> scores.last() - scores.first()
            else -> (scores.takeLast(3).average() - scores.take(3).average()).roundToInt()
        }

        // fault -> (occurrences, most recent createdAt)
        val faultStats = mutableMapOf<String, Pair<Int, Long>>()
        for (analysis in live) {
            val fault = analysis.topFault?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val (count, _) = faultStats[fault] ?: (0 to analysis.createdAt)
            // live is oldest → newest, so each sighting is the most recent so far.
            faultStats[fault] = (count + 1) to analysis.createdAt
        }
        val recurring = faultStats.entries.sortedWith(
            compareByDescending<Map.Entry<String, Pair<Int, Long>>> { it.value.first }
                .thenByDescending { it.value.second }
                .thenBy { it.key }
        ).firstOrNull()

        return FormHistorySummary(
            count = live.size,
            latestScore = scores.lastOrNull(),
            bestScore = scores.maxOrNull(),
            averageScore = if (scores.isEmpty()) null else scores.average().roundToInt(),
            trendDelta = trendDelta,
            recurringFault = recurring?.key,
            recurringFaultCount = recurring?.value?.first ?: 0
        )
    }

    /**
     * setEntryId → score of the most recent scored analysis linked to that
     * set. Analyses without a set link or without a score are skipped, as
     * are soft-deleted ones. Used to badge logged sets with their form score.
     */
    fun latestScoreBySet(analyses: List<FormAnalysisEntity>): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        // Oldest → newest, so later (more recent) analyses overwrite earlier ones.
        for (analysis in liveSorted(analyses)) {
            val setEntryId = analysis.setEntryId ?: continue
            val score = analysis.score ?: continue
            result[setEntryId] = score
        }
        return result
    }
}

/**
 * Honest 0..1 confidence for a form analysis, derived only from how much of
 * the movement was actually measured — never from the score itself (a low
 * score measured well is high-confidence; a high score measured poorly is not).
 *
 * Formula:
 * ```
 * coverage   = measuredCheckCount / totalCheckCount   (0.5 if no checklist data)
 * repFactor  = min(1.0, 0.7 + 0.1 * repCount)         (1 rep → 0.8, 2 → 0.9, 3+ → 1.0)
 * confidence = clamp(coverage * repFactor
 *                    - 0.05 * notMeasuredCount
 *                    - 0.03 * warningCount, 0.0, 1.0)
 * ```
 * - Coverage is the share of per-rep checklist items the trainer could
 *   actually score (item score != null). With no checklist items at all,
 *   coverage is unknown rather than zero, so a neutral 0.5 is used.
 * - [notMeasuredCount] counts exercise-level checks the trainer could not
 *   measure at all (e.g. joint out of frame); each costs 0.05 on top of
 *   coverage because those checks never entered the checklist.
 * - Each trainer warning (camera angle, calibration, …) costs 0.03.
 * - Fewer reps means less evidence, hence [repFactor]; three or more reps
 *   is treated as a full sample.
 *
 * Returns null when [repCount] is 0: with no reps detected there is no
 * analysis to be confident about, and null ("not computed") is more honest
 * than 0.0 ("measured and worthless").
 */
object FormConfidence {

    fun derive(
        repCount: Int,
        measuredCheckCount: Int,
        totalCheckCount: Int,
        notMeasuredCount: Int,
        warningCount: Int
    ): Double? {
        if (repCount <= 0) return null
        val coverage = if (totalCheckCount > 0) {
            measuredCheckCount.coerceIn(0, totalCheckCount).toDouble() / totalCheckCount
        } else {
            0.5
        }
        val repFactor = minOf(1.0, 0.7 + 0.1 * repCount)
        val raw = coverage * repFactor -
            0.05 * notMeasuredCount.coerceAtLeast(0) -
            0.03 * warningCount.coerceAtLeast(0)
        return raw.coerceIn(0.0, 1.0)
    }
}
