package com.evertrail.gymcoach.reference

import com.evertrail.gymcoach.trainer.CleaningAndAngles
import com.evertrail.gymcoach.trainer.KP
import com.evertrail.gymcoach.trainer.Motion
import com.evertrail.gymcoach.trainer.PoseTrack
import kotlin.math.abs

/**
 * Result of generic rep counting against a reference standard.
 *
 * [countedReps] only includes reps that cleared every honesty gate:
 * excursion at least [StandardRepCounter.MIN_EXCURSION_FRACTION] of the
 * reference range of motion, enough confident keypoint frames, no long
 * occlusion gap inside the rep, and a matching camera view. Reps that
 * moved but fell short are [partialReps]; reps that could not be judged
 * (low confidence / wrong view) are [uncertainReps]. Nothing is guessed:
 * when counting is not possible at all, [notCountableReason] says why.
 */
data class RepCountResult(
    val countedReps: Int,
    val partialReps: Int,
    val uncertainReps: Int,
    /** Angle feature the count was derived from, e.g. "knee_deg". */
    val featureName: String?,
    /** Reference range of motion of that feature, degrees. */
    val referenceRomDeg: Double?,
    val notCountableReason: String? = null
) {
    val candidateReps: Int get() = countedReps + partialReps + uncertainReps
}

/**
 * Generic rep counting for exercises that have a reference standard but
 * no hand-tuned trainer preset.
 *
 * Signal choice: the standard's `primary_joint` is a height-tracking
 * joint for DTW segmentation, not an angle — its joint angle often barely
 * moves (e.g. wrist on a squat). So the counting signal is the reference
 * curve feature with the strongest weighted range of motion (trunk lean
 * excluded: it is a posture signal, not a rep cycle). Reference
 * start / turning-point / lockout levels from the canonical curve define
 * the direction and the hysteresis scale; segmentation itself reuses
 * [Motion.findReps] (the same extrema/prominence logic presets use),
 * fed the angle signal oriented so the turning point is the peak.
 */
object StandardRepCounter {

    /** Below this reference ROM the angle signal cannot separate reps from noise. */
    const val MIN_REFERENCE_ROM_DEG = 20.0

    /** A rep must cover at least this fraction of reference ROM to count. */
    const val MIN_EXCURSION_FRACTION = 0.60

    /** Segmentation prominence, as a fraction of reference ROM. */
    private const val PROMINENCE_FRACTION = 0.35

    /** Frames below this keypoint confidence are treated as missing. */
    private const val MIN_CONF = 0.30

    /** Occlusion gaps up to this long are interpolated; longer splits the set. */
    private const val MAX_GAP_S = 0.5

    /** Minimum fraction of confident frames inside a rep window. */
    private const val MIN_CONF_COVERAGE = 0.70

    private val FEATURE_JOINTS: Map<String, List<String>> = mapOf(
        "elbow_deg" to listOf("sho", "elb", "wri"),
        "shoulder_deg" to listOf("hip", "sho", "elb"),
        "hip_deg" to listOf("sho", "hip", "knee"),
        "knee_deg" to listOf("hip", "knee", "ank")
    )

    /** The feature chosen for counting plus its reference levels. */
    data class CountingSignal(
        val featureIndex: Int,
        val featureName: String,
        val startDeg: Double,
        val turningDeg: Double,
        val lockoutDeg: Double,
        val romDeg: Double
    )

    /**
     * Pick the counting feature from the reference curve: strongest
     * ROM × (0.35 + weight) among joint-angle features. Null when no
     * feature moves enough to count honestly (holds, calf raises,
     * shrugs — their angle ROM is a few degrees).
     */
    fun countingSignal(template: ReferenceTemplate): CountingSignal? {
        var best: CountingSignal? = null
        var bestScore = 0.0
        for (f in template.featureNames.indices) {
            val name = template.featureNames[f]
            if (name !in FEATURE_JOINTS) continue
            val column = template.canonicalCurve.map { it.getOrElse(f) { Double.NaN } }
            val finite = column.filter { it.isFinite() }
            if (finite.size < 5) continue
            val rom = (finite.maxOrNull() ?: 0.0) - (finite.minOrNull() ?: 0.0)
            val weight = template.featureWeights.getOrElse(f) { 0.0 }
            val score = rom * (0.35 + weight)
            if (score <= bestScore) continue
            val head = column.take(maxOf(2, column.size / 10)).filter { it.isFinite() }
            val tail = column.takeLast(maxOf(2, column.size / 10)).filter { it.isFinite() }
            val turnIdx = template.turningPointIdx.coerceIn(0, column.lastIndex)
            val turnWindow = column.subList(
                maxOf(0, turnIdx - 2), minOf(column.size, turnIdx + 3)
            ).filter { it.isFinite() }
            if (head.isEmpty() || tail.isEmpty() || turnWindow.isEmpty()) continue
            bestScore = score
            best = CountingSignal(
                featureIndex = f,
                featureName = name,
                startDeg = CleaningAndAngles.nanMedian(head.toDoubleArray()),
                turningDeg = CleaningAndAngles.nanMedian(turnWindow.toDoubleArray()),
                lockoutDeg = CleaningAndAngles.nanMedian(tail.toDoubleArray()),
                romDeg = rom
            )
        }
        val signal = best ?: return null
        return if (signal.romDeg >= MIN_REFERENCE_ROM_DEG) signal else null
    }

    /**
     * Count reps in an angle series (degrees) against [template].
     * [confidence] is per-frame keypoint confidence for the counting
     * feature's joints; pass null only for synthetic series.
     * [viewMatches] false (camera angle clearly off the reference view)
     * makes every candidate uncertain instead of counted.
     */
    fun count(
        template: ReferenceTemplate,
        angleDeg: DoubleArray,
        confidence: DoubleArray?,
        fps: Double,
        viewMatches: Boolean = true
    ): RepCountResult {
        val signal = countingSignal(template)
            ?: return RepCountResult(
                countedReps = 0, partialReps = 0, uncertainReps = 0,
                featureName = null, referenceRomDeg = null,
                notCountableReason = "Reference range of motion is too small " +
                    "to count reps from joint angles reliably."
            )
        if (angleDeg.size < 10 || fps <= 0.0) {
            return RepCountResult(
                0, 0, 0, signal.featureName, signal.romDeg,
                notCountableReason = "Clip too short to count reps."
            )
        }
        // Orient so the turning point is a peak and the start is a valley,
        // whatever direction the joint angle moves for this exercise.
        val direction = if (signal.turningDeg >= signal.startDeg) 1.0 else -1.0
        val oriented = DoubleArray(angleDeg.size) { i ->
            val v = angleDeg[i]
            val confOk = confidence == null ||
                (i < confidence.size && confidence[i] >= MIN_CONF)
            if (v.isFinite() && confOk) direction * v else Double.NaN
        }

        val minGapS = template.minGapS.coerceIn(0.4, 2.0)
        val minRange = PROMINENCE_FRACTION * signal.romDeg
        var counted = 0
        var partial = 0
        var uncertain = 0

        for (segment in splitOnLongGaps(oriented, fps)) {
            val filled = fillGaps(segment.values)
            val smoothed = CleaningAndAngles.savgolSmooth(
                filled, CleaningAndAngles.adaptiveSmoothWindow(fps)
            )
            val reps = Motion.findReps(smoothed, fps, "bottom", minRange, minGapS)
            for (rep in reps) {
                val lo = rep.t0.coerceIn(0, smoothed.lastIndex)
                val hi = rep.t1.coerceIn(lo, smoothed.lastIndex)
                var peak = Double.NEGATIVE_INFINITY
                var valley = Double.POSITIVE_INFINITY
                for (i in lo..hi) {
                    if (smoothed[i] > peak) peak = smoothed[i]
                    if (smoothed[i] < valley) valley = smoothed[i]
                }
                val excursion = peak - valley
                val coverage = confidenceCoverage(confidence, segment.offset + lo, segment.offset + hi)
                when {
                    !viewMatches -> uncertain++
                    coverage < MIN_CONF_COVERAGE -> uncertain++
                    excursion < MIN_EXCURSION_FRACTION * signal.romDeg -> partial++
                    else -> counted++
                }
            }
        }
        return RepCountResult(
            countedReps = counted,
            partialReps = partial,
            uncertainReps = uncertain,
            featureName = signal.featureName,
            referenceRomDeg = signal.romDeg
        )
    }

    /**
     * Count reps directly from a pose track: extracts the angle features
     * the same way template comparison does and gates on the counting
     * feature's joint confidence.
     */
    fun countFromTrack(
        track: PoseTrack,
        template: ReferenceTemplate,
        side: String,
        use3d: Boolean = false,
        viewMatches: Boolean = true
    ): RepCountResult {
        val signal = countingSignal(template)
            ?: return count(template, DoubleArray(0), null, track.meta.fps, viewMatches)
        val features = TemplateExtractor.extractFeatures(track, side, use3d = use3d)
        val angle = DoubleArray(track.size) { t ->
            features[t].getOrElse(signal.featureIndex) { Double.NaN }
        }
        val joints = FEATURE_JOINTS[signal.featureName].orEmpty()
            .map { KP.sideJoint(side, it) }
        val confidence = DoubleArray(track.size) { t ->
            joints.minOfOrNull { j -> track.conf[t][j] } ?: 0.0
        }
        return count(template, angle, confidence, track.meta.fps, viewMatches)
    }

    private class Segment(val offset: Int, val values: DoubleArray)

    /** Split at NaN runs longer than [MAX_GAP_S]; short gaps stay for filling. */
    private fun splitOnLongGaps(values: DoubleArray, fps: Double): List<Segment> {
        val maxGap = maxOf(1, (MAX_GAP_S * fps).toInt())
        val segments = ArrayList<Segment>()
        var start = 0
        var i = 0
        while (i < values.size) {
            if (values[i].isFinite()) {
                i++
                continue
            }
            var j = i
            while (j < values.size && !values[j].isFinite()) j++
            if (j - i > maxGap) {
                if (i > start) segments.add(Segment(start, values.copyOfRange(start, i)))
                start = j
            }
            i = j
        }
        if (values.size > start) {
            segments.add(Segment(start, values.copyOfRange(start, values.size)))
        }
        return segments.filter { seg -> seg.values.count { it.isFinite() } >= 10 }
    }

    /** Linear-fill NaNs (short gaps only reach here); edges hold nearest. */
    private fun fillGaps(values: DoubleArray): DoubleArray {
        val out = values.copyOf()
        val finiteIdx = values.indices.filter { values[it].isFinite() }
        if (finiteIdx.isEmpty()) return out
        for (i in 0 until finiteIdx.first()) out[i] = values[finiteIdx.first()]
        for (i in finiteIdx.last() + 1 until values.size) out[i] = values[finiteIdx.last()]
        var ptr = 0
        for (i in finiteIdx.first()..finiteIdx.last()) {
            if (values[i].isFinite()) continue
            while (ptr + 1 < finiteIdx.size && finiteIdx[ptr + 1] < i) ptr++
            val i0 = finiteIdx[ptr]
            val i1 = finiteIdx[ptr + 1]
            val frac = (i - i0).toDouble() / (i1 - i0).toDouble()
            out[i] = values[i0] + frac * (values[i1] - values[i0])
        }
        return out
    }

    private fun confidenceCoverage(confidence: DoubleArray?, from: Int, to: Int): Double {
        if (confidence == null) return 1.0
        if (to < from) return 0.0
        var ok = 0
        var total = 0
        for (i in from..to) {
            if (i !in confidence.indices) continue
            total++
            if (confidence[i] >= MIN_CONF) ok++
        }
        return if (total == 0) 0.0 else ok.toDouble() / total.toDouble()
    }

    /** Human-readable one-liner; never claims more than was measured. */
    fun describe(result: RepCountResult): String {
        result.notCountableReason?.let { return "Reps not counted — $it" }
        val parts = ArrayList<String>()
        parts.add(
            if (result.countedReps == 1) "1 rep counted"
            else "${result.countedReps} reps counted"
        )
        if (result.partialReps > 0) {
            parts.add("${result.partialReps} partial (short range, not counted)")
        }
        if (result.uncertainReps > 0) {
            parts.add("${result.uncertainReps} uncertain (not counted)")
        }
        return parts.joinToString(" · ")
    }

    /** Excursion fraction helper kept for tests/diagnostics. */
    fun excursionFraction(result: RepCountResult, excursionDeg: Double): Double {
        val rom = result.referenceRomDeg ?: return 0.0
        return if (rom > 0.0) abs(excursionDeg) / rom else 0.0
    }
}
