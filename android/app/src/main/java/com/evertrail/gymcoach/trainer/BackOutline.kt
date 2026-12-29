package com.evertrail.gymcoach.trainer

import java.nio.FloatBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Changes in the visible rear silhouette. Shoulders and hips define a rotating
 * coordinate system, never a proxy for the shape of the spine between them.
 */
internal object BackOutline {
    private const val METRIC = "back_outline_change_pct"
    // A display threshold for a repeatable outline difference, not a clinical limit.
    private const val DISPLAY_CHANGE = 4.0

    fun supports(key: String): Boolean = key == "squat" || key == "deadlift" || key == "row" ||
        when (PersonalReview.movement(key)) {
            Movement.SQUAT, Movement.HINGE, Movement.ROW -> true
            else -> false
        }

    fun shouldCollect(key: String, view: String?, scope: String?): Boolean =
        (supports(key) || key == "auto") &&
            CameraViews.normalize(view).let { it == null || it == CameraViews.SIDE } &&
            AnalysisTypes.normalize(scope).let { it == null || it == AnalysisTypes.FULL || it == AnalysisTypes.REVIEW }

    /** Samples the padded, single-channel probability mask while its MPImage is open. */
    fun measure(
        mask: FloatBuffer, width: Int, height: Int,
        paddedW: Int, paddedH: Int, padX: Int, padY: Int,
        x: DoubleArray, y: DoubleArray, confidence: DoubleArray
    ): Double {
        if (width <= 0 || height <= 0 || mask.limit() < width * height) return Double.NaN
        val right = paddedW - 2 * padX
        val bottom = paddedH - 2 * padY
        fun visible(j: Int) = confidence[j] >= 0.5 && x[j] >= 0 && x[j] < right && y[j] >= 0 && y[j] < bottom
        if (!visible(KP.NOSE) || !visible(KP.L_SHO) || !visible(KP.R_SHO) ||
            !visible(KP.L_HIP) || !visible(KP.R_HIP)) return Double.NaN
        val sx = (x[KP.L_SHO] + x[KP.R_SHO]) / 2
        val sy = (y[KP.L_SHO] + y[KP.R_SHO]) / 2
        val dx = (x[KP.L_HIP] + x[KP.R_HIP]) / 2 - sx
        val dy = (y[KP.L_HIP] + y[KP.R_HIP]) / 2 - sy
        val length = hypot(dx, dy)
        val scaleX = width.toDouble() / paddedW
        val scaleY = height.toDouble() / paddedH
        if (length * minOf(1.0, scaleX, scaleY) < 55) return Double.NaN
        fun span(j: Int) = hypot(x[j] - x[j + 1], y[j] - y[j + 1])
        if (maxOf(span(KP.L_SHO), span(KP.L_HIP)) > length * 0.4) return Double.NaN

        // Resolve facing from the nose and a visible ear. Reject ambiguous profiles.
        val ear = when {
            visible(KP.L_EAR) && (!visible(KP.R_EAR) || confidence[KP.L_EAR] >= confidence[KP.R_EAR]) -> KP.L_EAR
            visible(KP.R_EAR) -> KP.R_EAR
            else -> return Double.NaN
        }
        val facing = ((x[KP.NOSE] - x[ear]) * dy - (y[KP.NOSE] - y[ear]) * dx) / length
        if (abs(facing) < 0.05 * length) return Double.NaN
        val nx = if (facing > 0) -dy else dy
        val ny = if (facing > 0) dx else -dx
        val edge = DoubleArray(15)
        for (i in edge.indices) {
            val along = 0.15 + i * 0.05
            val cx = sx + along * dx
            val cy = sy + along * dy
            var crossing = -1
            // Distances below are in percentage points of torso length.
            for (d in 0..55) {
                val px = cx + nx * d / 100
                val py = cy + ny * d / 100
                if (px < 0 || py < 0 || px >= right || py >= bottom) return Double.NaN
                val offset = ((py + padY) * scaleY).toInt() * width + ((px + padX) * scaleX).toInt()
                val p = mask[offset]
                if (p !in 0f..1f || (d == 0 && p < 0.75f)) return Double.NaN
                if (crossing < 0 && p < 0.5f) crossing = d
                if (crossing >= 0 && d >= crossing + 4) {
                    if (p > 0.25f) return Double.NaN
                    break
                }
            }
            if (crossing !in 6..51 || (i > 0 && abs(crossing - edge[i - 1]) > 7)) return Double.NaN
            edge[i] = crossing.toDouble()
        }
        // Middle of the outline relative to the chord joining its two ends.
        fun band(i: Int) = CleaningAndAngles.nanMedian(edge.copyOfRange(i - 1, i + 2))
        return band(7) - (band(1) + band(13)) / 2
    }

    private data class Sample(val index: Int, val change: Double, val curve: Double, val lean: Double)

    /** Compare the same phase at similar torso angles, including when both ends drift together. */
    private fun drift(samples: List<Sample>, row: Boolean): CoachingObservation? {
        if (samples.size < 3) return null
        val a = samples[0]
        val b = samples[1]
        if (abs(a.curve - b.curve) >= DISPLAY_CHANGE || abs(a.lean - b.lean) > 8) return null
        val base = (a.curve + b.curve) / 2
        val later = samples.drop(2)
            .filter { abs(it.lean - a.lean) <= 8 && abs(it.lean - b.lean) <= 8 }
            .maxByOrNull { abs(it.curve - base) } ?: return null
        val delta = later.curve - base
        if (abs(delta) < DISPLAY_CHANGE) return null
        val direction = if (delta > 0) "farther outward" else "farther inward"
        val phase = if (row) "turn" else "bottom"
        return CoachingObservation("back_comparison", "Back outline across reps",
            "At the $phase of rep ${later.index + 1}, the middle of your back outline was " +
                "about ${abs(delta).roundToInt()}% of torso length $direction than the average of " +
                "reps ${a.index + 1} and ${b.index + 1}. Compare those frames at the same torso angle.",
            later.index + 1)
    }

    fun attach(result: WorkoutResult): WorkoutResult {
        if (!supports(result.exercise) ||
            !shouldCollect(result.exercise, null, result.analysisType) || result.reps.isEmpty()) return result
        val samples = result.track.backOutlinePct
        val sideOn = result.view == CameraViews.SIDE &&
            (result.selectedView == null || result.selectedView == CameraViews.SIDE)
        val row = result.exercise == "row" || PersonalReview.movement(result.exercise) == Movement.ROW
        val changes = mutableListOf<Sample>()
        val lean = CleaningAndAngles.trunkLean(result.track)
        val reps = result.reps.mapIndexed { i, scored ->
            if (!sideOn || samples == null || scored.trackingNote != null) return@mapIndexed scored
            val rep = scored.rep
            fun usable(t: Int) = samples.getOrNull(t)?.isFinite() == true &&
                (KP.L_SHO..KP.R_SHO).all { result.track.observed(t, it, 0.5) } &&
                (KP.L_HIP..KP.R_HIP).all { result.track.observed(t, it, 0.5) }
            if (!Motion.hasCoverage(rep, result.fps, ::usable)) return@mapIndexed scored
            fun phase(t: Int): Double {
                val span = minOf(maxOf(2, (0.13 * result.fps).roundToInt()),
                    (rep.tMid - rep.t0) / 2, (rep.t1 - rep.tMid) / 2)
                val frames = maxOf(rep.t0, t - span)..minOf(rep.t1, t + span)
                val values = frames.filter(::usable).map { samples[it] }
                if (values.size < 3 || values.size < 0.7 * frames.count()) return Double.NaN
                val middle = CleaningAndAngles.nanMedian(values.toDoubleArray())
                if (values.count { abs(it - middle) <= 2.5 } < 0.75 * values.size) return Double.NaN
                return middle
            }
            val start = phase(rep.t0)
            val turn = phase(rep.tMid)
            val atTurn = row || rep.start == "top"
            val change = if (atTurn) turn - start else start - turn
            if (!change.isFinite()) return@mapIndexed scored
            changes.add(Sample(i, change, if (atTurn) turn else start, lean[if (atTurn) rep.tMid else rep.t0]))
            scored.copy(metrics = scored.metrics + (METRIC to change))
        }
        val largest = changes.maxByOrNull { abs(it.change) }
        val observation = if (largest == null) {
            CoachingObservation("back_unavailable", "Back outline unavailable",
                "Use MediaPipe on CPU and film directly from the side. Keep your face, shoulders, hips and back edge visible throughout each rep. Torso lean alone can't show spinal rounding.")
        } else {
            val (index, change) = largest
            val rep = reps[index].rep
            val time = (if (row || rep.start == "top") rep.tMid else rep.t0) / result.fps
            val phase = if (row) "at the turn compared with the start" else "at the bottom compared with the top"
            val direction = if (change > 0) "outward" else "inward"
            val detail = if (abs(change) >= DISPLAY_CHANGE) {
                "On rep ${index + 1} (${String.format(Locale.US, "%.1f", time)}s), the middle of your back outline " +
                    "shifted $direction by about ${abs(change).roundToInt()}% of torso length $phase. Review that position."
            } else {
                "The visible back curve changed by less than 4% of torso length $phase."
            }
            CoachingObservation("back_outline", "Back outline · ${changes.size} of ${reps.size} reps",
                "$detail Clothing and arm position can change the outline. This can't confirm or rule out spinal rounding.",
                if (abs(change) >= DISPLAY_CHANGE) index + 1 else null)
        }
        return result.copy(reps = reps, observations = result.observations + listOfNotNull(observation, drift(changes, row)))
    }
}
