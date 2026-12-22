package com.evertrail.gymcoach.domain

import kotlin.math.roundToInt

/** Batch 7 readiness: deterministic daily check-in scoring. Pure Kotlin. */
enum class ReadinessBand { LOW, MODERATE, GOOD, PEAK }

object Readiness {
    /**
     * Weighted 0..100 score from 1..5 inputs (clamped): sleep 40%,
     * energy 35%, soreness inverted 25% (5 = very sore scores lowest).
     */
    fun score(sleep: Int, soreness: Int, energy: Int): Int {
        fun norm(v: Int) = (v.coerceIn(1, 5) - 1) / 4.0
        val weighted = 0.40 * norm(sleep) + 0.35 * norm(energy) +
            0.25 * (1.0 - norm(soreness))
        return (weighted * 100).roundToInt().coerceIn(0, 100)
    }

    fun band(score: Int): ReadinessBand = when {
        score < 40 -> ReadinessBand.LOW
        score < 60 -> ReadinessBand.MODERATE
        score < 80 -> ReadinessBand.GOOD
        else -> ReadinessBand.PEAK
    }

    /** Load multiplier suggested for today's top sets. */
    fun intensityModifier(score: Int): Double = when (band(score)) {
        ReadinessBand.LOW -> 0.90
        ReadinessBand.MODERATE -> 0.95
        ReadinessBand.GOOD -> 1.0
        ReadinessBand.PEAK -> 1.025
    }

    /** Working-set volume multiplier suggested for today. */
    fun volumeModifier(score: Int): Double = when (band(score)) {
        ReadinessBand.LOW -> 0.70
        ReadinessBand.MODERATE -> 0.85
        ReadinessBand.GOOD -> 1.0
        ReadinessBand.PEAK -> 1.10
    }

    fun suggestion(score: Int): String = when (band(score)) {
        ReadinessBand.LOW ->
            "Low readiness — keep loads ~10% lighter, trim volume, prioritise technique or take a deload day."
        ReadinessBand.MODERATE ->
            "Moderate readiness — hold loads, trim a set if warm-ups feel heavy."
        ReadinessBand.GOOD ->
            "Good readiness — train as planned and chase progression."
        ReadinessBand.PEAK ->
            "Peak readiness — a good day to push top sets or add a set."
    }
}
