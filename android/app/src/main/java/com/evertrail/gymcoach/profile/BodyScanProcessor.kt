package com.evertrail.gymcoach.profile

import com.evertrail.gymcoach.trainer.CleaningAndAngles
import com.evertrail.gymcoach.trainer.KP
import com.evertrail.gymcoach.trainer.PoseTrack
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Estimates body proportions from a scan.
 *
 * Proportions come from the scan measurements themselves. Absolute cm values
 * are those proportions scaled by the user-entered height: a single camera
 * cannot measure absolute height without a reference, so entered height is
 * the scale anchor (chain nose->ankle is taken as [CHAIN_FRAC] of height).
 *
 * Honesty rules:
 * - A segment is only "measured" if at least [MIN_SEGMENT_FRAMES] gated frames
 *   support it and its size is anatomically plausible vs height. Otherwise it
 *   falls back to a population average and is recorded as assumed in
 *   [BodyProfile.measuredSegments] — never silently presented as measured.
 * - Implausible core segments (torso/thigh/shin) reject the scan with a retry
 *   message instead of being clamped into range. There are no segment clamps.
 * - Frames are gated by view (front/side via shoulder-width/torso ratio) and
 *   upright trunk, so foreshortened turn/diagonal frames do not pollute the
 *   estimates. Falling back to looser gates costs quality score and is warned.
 * - One robust estimator everywhere: 75th percentile of gated frame values
 *   (foreshortening only shortens a segment, so a high percentile is closer
 *   to true length than the median; same estimator for split torso link).
 * - Neck is the vertical nose->shoulder-line distance, matching the chain
 *   definition (nose->ankle vertical chain = [CHAIN_FRAC] of height). The old
 *   nose->shoulder diagonal overestimated it, more for broad shoulders.
 */
object BodyScanProcessor {

    /** Nose->ankle chain as a fraction of height: neck .112 + torso .288 + thigh .245 + shin .246. */
    private const val CHAIN_FRAC = 0.891
    private const val MIN_SEGMENT_FRAMES = 5
    private const val MIN_HEIGHT_CM = 120.0
    private const val MAX_HEIGHT_CM = 230.0

    /** Population-average segment fractions of height, used only for assumed segments. */
    private val POP_FRAC = mapOf(
        BodySegment.NECK to 0.112,
        BodySegment.TORSO to 0.288,
        BodySegment.UPPER_ARM to 0.186,
        BodySegment.FOREARM to 0.146,
        BodySegment.THIGH to 0.245,
        BodySegment.SHIN to 0.246,
        BodySegment.SHOULDER_WIDTH to 0.225
    )

    /** Plausible segment fraction-of-height ranges; outside = bad scan, not clamped. */
    private val PLAUSIBLE_FRAC = mapOf(
        BodySegment.NECK to (0.055..0.170),
        BodySegment.TORSO to (0.200..0.385),
        BodySegment.UPPER_ARM to (0.125..0.255),
        BodySegment.FOREARM to (0.095..0.205),
        BodySegment.THIGH to (0.165..0.335),
        BodySegment.SHIN to (0.165..0.335),
        BodySegment.SHOULDER_WIDTH to (0.145..0.330)
    )

    private val CORE = setOf(BodySegment.TORSO, BodySegment.THIGH, BodySegment.SHIN)

    // ------------------------------------------------------------------ series

    private fun segLen(tr: PoseTrack, t: Int, a: Int, b: Int, minConf: Double): Double? {
        if (tr.conf[t][a] < minConf || tr.conf[t][b] < minConf) return null
        val dx = tr.x[t][b] - tr.x[t][a]
        val dy = tr.y[t][b] - tr.y[t][a]
        if (!dx.isFinite() || !dy.isFinite()) return null
        val d = hypot(dx, dy)
        return if (d.isFinite() && d > 1.0) d else null
    }

    private fun bilateralSegSeries(
        tr: PoseTrack,
        leftA: Int, leftB: Int,
        rightA: Int, rightB: Int,
        minConf: Double
    ): DoubleArray = DoubleArray(tr.size) { t ->
        val l = segLen(tr, t, leftA, leftB, minConf)
        val r = segLen(tr, t, rightA, rightB, minConf)
        when {
            l != null && r != null -> 0.5 * (l + r)
            l != null -> l
            r != null -> r
            else -> Double.NaN
        }
    }

    /** Vertical nose -> shoulder-line distance (not the nose->shoulder diagonal). */
    private fun neckSeries(tr: PoseTrack, minConf: Double): DoubleArray =
        DoubleArray(tr.size) { t ->
            if (tr.conf[t][KP.NOSE] < minConf || !tr.y[t][KP.NOSE].isFinite()) return@DoubleArray Double.NaN
            val shoYs = listOf(KP.L_SHO, KP.R_SHO)
                .filter { tr.conf[t][it] >= minConf && tr.y[t][it].isFinite() }
                .map { tr.y[t][it] }
            if (shoYs.isEmpty()) return@DoubleArray Double.NaN
            val d = shoYs.average() - tr.y[t][KP.NOSE]
            if (d.isFinite() && d > 1.0) d else Double.NaN
        }

    private fun shoulderWidthSeries(tr: PoseTrack, minConf: Double): DoubleArray =
        DoubleArray(tr.size) { t -> segLen(tr, t, KP.L_SHO, KP.R_SHO, minConf) ?: Double.NaN }

    private fun torsoSeries(tr: PoseTrack, minConf: Double): DoubleArray =
        bilateralSegSeries(tr, KP.L_SHO, KP.L_HIP, KP.R_SHO, KP.R_HIP, minConf)

    /** Chain = neck(vertical) + torso + thigh + shin, same definitions as the segments. */
    private fun chainSeries(tr: PoseTrack, minConf: Double): DoubleArray {
        val neck = neckSeries(tr, minConf)
        val torso = torsoSeries(tr, minConf)
        val thigh = bilateralSegSeries(tr, KP.L_HIP, KP.L_KNEE, KP.R_HIP, KP.R_KNEE, minConf)
        val shin = bilateralSegSeries(tr, KP.L_KNEE, KP.L_ANK, KP.R_KNEE, KP.R_ANK, minConf)
        return DoubleArray(tr.size) { t ->
            val parts = doubleArrayOf(neck[t], torso[t], thigh[t], shin[t])
            if (parts.all { it.isFinite() }) parts.sum() else Double.NaN
        }
    }

    // ------------------------------------------------------------------ gating

    /**
     * Per-frame view/upright classification.
     * View from shoulder-width/torso ratio (typical front ~0.78): front >= 0.60,
     * side <= 0.45, between = diagonal (turning), unknown if not measurable.
     * Upright = trunk lean < 15 degrees.
     */
    private class FrameGates(tr: PoseTrack, minConf: Double) {
        val front: BooleanArray
        val side: BooleanArray
        val upright: BooleanArray
        val all: BooleanArray = BooleanArray(tr.size) { true }

        init {
            val shoW = shoulderWidthSeries(tr, minConf)
            val torso = torsoSeries(tr, minConf)
            front = BooleanArray(tr.size)
            side = BooleanArray(tr.size)
            upright = BooleanArray(tr.size)
            for (t in 0 until tr.size) {
                if (shoW[t].isFinite() && torso[t].isFinite() && torso[t] > 1.0) {
                    val ratio = shoW[t] / torso[t]
                    front[t] = ratio >= 0.60
                    side[t] = ratio <= 0.45
                }
                val sx = mid(tr, t, KP.L_SHO, KP.R_SHO, xAxis = true)
                val sy = mid(tr, t, KP.L_SHO, KP.R_SHO, xAxis = false)
                val hx = mid(tr, t, KP.L_HIP, KP.R_HIP, xAxis = true)
                val hy = mid(tr, t, KP.L_HIP, KP.R_HIP, xAxis = false)
                if (sx.isFinite() && sy.isFinite() && hx.isFinite() && hy.isFinite()) {
                    val leanDeg = Math.toDegrees(atan2(abs(sx - hx), -(sy - hy)))
                    upright[t] = leanDeg.isFinite() && leanDeg < 15.0
                }
            }
        }

        private fun mid(tr: PoseTrack, t: Int, a: Int, b: Int, xAxis: Boolean): Double {
            val va = if (xAxis) tr.x[t][a] else tr.y[t][a]
            val vb = if (xAxis) tr.x[t][b] else tr.y[t][b]
            return when {
                va.isFinite() && vb.isFinite() -> 0.5 * (va + vb)
                va.isFinite() -> va
                vb.isFinite() -> vb
                else -> Double.NaN
            }
        }

        private fun and(a: BooleanArray, b: BooleanArray) =
            BooleanArray(a.size) { a[it] && b[it] }

        private fun or(a: BooleanArray, b: BooleanArray) =
            BooleanArray(a.size) { a[it] || b[it] }

        /** Gate tiers for chain/core segments, strictest first. */
        fun coreTiers(): List<BooleanArray> = listOf(
            and(upright, or(front, side)),
            upright,
            all
        )

        /** Gate tiers for shoulder width / arm segments (front view), strictest first. */
        fun frontTiers(): List<BooleanArray> = listOf(
            and(upright, front),
            front,
            and(upright, or(front, side)),
            all
        )
    }

    private data class Estimate(
        val px: Double,
        val frames: Int,
        val cv: Double,
        /** 0 = strictest gate tier; >0 = fell back to looser frames. */
        val gateTier: Int
    )

    /** 75th-percentile estimate from the strictest gate tier with enough frames. */
    private fun estimate(series: DoubleArray, tiers: List<BooleanArray>): Estimate? {
        for ((tier, mask) in tiers.withIndex()) {
            val vals = ArrayList<Double>()
            for (t in series.indices) {
                if (mask[t] && series[t].isFinite()) vals.add(series[t])
            }
            if (vals.size >= MIN_SEGMENT_FRAMES) {
                val arr = vals.toDoubleArray()
                val median = CleaningAndAngles.nanMedian(arr)
                val iqr = CleaningAndAngles.nanPercentile(arr, 75.0) -
                    CleaningAndAngles.nanPercentile(arr, 25.0)
                val cv = if (median.isFinite() && median > 1.0 && iqr.isFinite()) iqr / median else Double.NaN
                return Estimate(
                    px = CleaningAndAngles.nanPercentile(arr, 75.0),
                    frames = vals.size,
                    cv = cv,
                    gateTier = tier
                )
            }
        }
        return null
    }

    // ------------------------------------------------------------------ shared

    private fun validateHeight(heightCm: Double) {
        if (!heightCm.isFinite() || heightCm < MIN_HEIGHT_CM || heightCm > MAX_HEIGHT_CM) {
            throw IllegalArgumentException(
                "Height ${heightCm.toInt()} cm doesn't look right. Enter your height in centimetres " +
                    "(for example 178) and scan again — cm values are scaled by the height you enter."
            )
        }
    }

    private fun implausibleCore(segment: String): Nothing = throw IllegalArgumentException(
        "Scan rejected: measured ${BodySegment.label(segment).lowercase()} proportions look wrong. " +
            "Stand straight, head to feet in frame, arms relaxed, and scan again. " +
            "Also check the height you entered is in centimetres."
    )

    private fun qualityScore(
        measured: Set<String>,
        estimates: Map<String, Estimate>,
        validFrames: Int,
        confFallback: Boolean
    ): Double {
        var score = 100.0
        score -= (BodySegment.ALL.size - measured.size) * 8.0
        val maxTier = estimates.values.maxOfOrNull { it.gateTier } ?: 0
        score -= minOf(18.0, maxTier * 6.0)
        if (confFallback) score -= 10.0
        val cvs = estimates.values.map { it.cv }.filter { it.isFinite() }
        if (cvs.isNotEmpty()) score -= minOf(20.0, cvs.average() * 100.0)
        if (validFrames < 15) score -= (15 - validFrames).toDouble()
        // Quality is a 0-100 indicator by definition; this clamp is not a measurement clamp.
        return score.coerceIn(0.0, 100.0)
    }

    private fun buildWarnings(
        measured: Set<String>,
        fracOfHeight: Map<String, Double>,
        estimates: Map<String, Estimate>,
        confFallback: Boolean
    ): List<String> {
        val warnings = ArrayList<String>()
        val assumed = BodySegment.ALL.filter { it !in measured }
        if (assumed.isNotEmpty()) {
            warnings.add(
                "Estimated from average (not measured in scan): " +
                    assumed.joinToString(", ") { BodySegment.label(it) } + "."
            )
        }
        if (estimates.values.any { it.gateTier > 0 }) {
            warnings.add("Some measurements used angled frames; face front, then turn fully sideways for a cleaner scan.")
        }
        if (confFallback) {
            warnings.add("Low pose confidence; improve lighting and keep your whole body in frame.")
        }
        // Cross-check: ratios are scan-derived, so strong deviation from typical
        // proportions means either an unusual build, a bad scan, or a wrong
        // height entry (which scales every cm value). Warn, don't silently fix.
        val deviating = measured.count { seg ->
            val frac = fracOfHeight[seg] ?: return@count false
            val pop = POP_FRAC[seg] ?: return@count false
            abs(frac - pop) / pop > 0.30
        }
        if (deviating >= 2) {
            warnings.add(
                "Measured proportions differ a lot from typical values. Check the height you entered " +
                    "is correct in centimetres, and rescan standing straight if this looks wrong."
            )
        }
        return warnings
    }

    private fun profileFrom(
        heightCm: Double,
        method: String,
        cm: Map<String, Double>,
        measured: Set<String>,
        estimates: Map<String, Estimate>,
        validFrames: Int,
        confFallback: Boolean
    ): BodyProfile {
        val frac = cm.mapValues { it.value / heightCm }
        return BodyProfile(
            heightCm = heightCm,
            neckCm = cm.getValue(BodySegment.NECK),
            torsoCm = cm.getValue(BodySegment.TORSO),
            upperArmCm = cm.getValue(BodySegment.UPPER_ARM),
            forearmCm = cm.getValue(BodySegment.FOREARM),
            thighCm = cm.getValue(BodySegment.THIGH),
            shinCm = cm.getValue(BodySegment.SHIN),
            shoulderWidthCm = cm.getValue(BodySegment.SHOULDER_WIDTH),
            scanMethod = method,
            measuredSegments = measured,
            segmentCv = estimates.filterKeys { it in measured }
                .mapValues { it.value.cv }.filterValues { it.isFinite() },
            validFrameCount = validFrames,
            qualityScore = qualityScore(measured, estimates, validFrames, confFallback),
            warnings = buildWarnings(measured, frac, estimates, confFallback)
        )
    }

    // ------------------------------------------------------------------ full

    /**
     * Full-body scan: stand facing front, then turn sideways, head to feet in frame.
     * Segment proportions are estimated from gated scan frames; cm values are
     * scaled by the entered [heightCm].
     */
    fun scanFromFullClip(raw: PoseTrack, heightCm: Double, minConf: Double = 0.50): BodyProfile {
        validateHeight(heightCm)
        val tr = CleaningAndAngles.clean(raw, minConf = minConf)

        fun attempt(conf: Double): Pair<Estimate?, FrameGates> {
            val gates = FrameGates(tr, conf)
            return estimate(chainSeries(tr, conf), gates.coreTiers()) to gates
        }

        var activeConf = minConf
        var confFallback = false
        var (chainEst, gates) = attempt(activeConf)
        if (chainEst == null && minConf > 0.30) {
            activeConf = 0.30
            confFallback = true
            val retry = attempt(activeConf)
            chainEst = retry.first
            gates = retry.second
        }
        if (chainEst == null) {
            throw IllegalArgumentException(
                "Need at least $MIN_SEGMENT_FRAMES frames with head-to-feet visible for a full body scan. " +
                    "Use Small-Room Split mode or step back."
            )
        }
        val cmPerPx = (CHAIN_FRAC * heightCm) / chainEst.px

        val series = mapOf(
            BodySegment.NECK to neckSeries(tr, activeConf),
            BodySegment.TORSO to torsoSeries(tr, activeConf),
            BodySegment.UPPER_ARM to bilateralSegSeries(tr, KP.L_SHO, KP.L_ELB, KP.R_SHO, KP.R_ELB, activeConf),
            BodySegment.FOREARM to bilateralSegSeries(tr, KP.L_ELB, KP.L_WRI, KP.R_ELB, KP.R_WRI, activeConf),
            BodySegment.THIGH to bilateralSegSeries(tr, KP.L_HIP, KP.L_KNEE, KP.R_HIP, KP.R_KNEE, activeConf),
            BodySegment.SHIN to bilateralSegSeries(tr, KP.L_KNEE, KP.L_ANK, KP.R_KNEE, KP.R_ANK, activeConf),
            BodySegment.SHOULDER_WIDTH to shoulderWidthSeries(tr, activeConf)
        )
        val frontSegs = setOf(BodySegment.UPPER_ARM, BodySegment.FOREARM, BodySegment.SHOULDER_WIDTH)

        val estimates = HashMap<String, Estimate>()
        val measured = HashSet<String>()
        val cm = HashMap<String, Double>()
        for (seg in BodySegment.ALL) {
            val tiers = if (seg in frontSegs) gates.frontTiers() else gates.coreTiers()
            val est = estimate(series.getValue(seg), tiers)
            val measuredCm = est?.let { it.px * cmPerPx }
            val plausible = measuredCm != null &&
                (measuredCm / heightCm) in PLAUSIBLE_FRAC.getValue(seg)
            when {
                plausible -> {
                    estimates[seg] = est!!
                    measured.add(seg)
                    cm[seg] = measuredCm!!
                }
                seg in CORE -> implausibleCore(seg)
                else -> cm[seg] = POP_FRAC.getValue(seg) * heightCm // assumed, flagged via measured set
            }
        }

        return profileFrom(
            heightCm = heightCm,
            method = "full",
            cm = cm,
            measured = measured,
            estimates = estimates,
            validFrames = chainEst.frames,
            confFallback = confFallback
        )
    }

    // ------------------------------------------------------------------ split

    /**
     * Small-room split scan: Upper clip (head -> hips) + Lower clip (shoulders -> ankles),
     * linked via the shared torso length so both clips can be filmed at different distances.
     * Same estimator (75th percentile, gated frames) for the torso link and every segment.
     */
    fun scanFromSplitClips(
        upperRaw: PoseTrack,
        lowerRaw: PoseTrack,
        heightCm: Double,
        minConf: Double = 0.50
    ): BodyProfile {
        validateHeight(heightCm)
        val uTr = CleaningAndAngles.clean(upperRaw, minConf = minConf)
        val lTr = CleaningAndAngles.clean(lowerRaw, minConf = minConf)

        fun torsoEstimate(tr: PoseTrack): Triple<Estimate, FrameGates, Boolean>? {
            var gates = FrameGates(tr, minConf)
            estimate(torsoSeries(tr, minConf), gates.coreTiers())?.let { return Triple(it, gates, false) }
            if (minConf > 0.30) {
                gates = FrameGates(tr, 0.30)
                estimate(torsoSeries(tr, 0.30), gates.coreTiers())?.let { return Triple(it, gates, true) }
            }
            return null
        }

        val (torsoUpper, uGates, uFallback) = torsoEstimate(uTr)
            ?: throw IllegalArgumentException(
                "Could not measure torso in the upper-body clip. Keep shoulders and hips visible and stand straight."
            )
        val (torsoLower, lGates, lFallback) = torsoEstimate(lTr)
            ?: throw IllegalArgumentException(
                "Could not measure torso in the lower-body clip. Keep shoulders and hips visible and stand straight."
            )
        val upperConf = if (uFallback) 0.30 else minConf
        val lowerConf = if (lFallback) 0.30 else minConf
        val confFallback = uFallback || lFallback

        // Segment estimates in pixels, each from its own clip.
        val upperSeries = mapOf(
            BodySegment.NECK to neckSeries(uTr, upperConf),
            BodySegment.UPPER_ARM to bilateralSegSeries(uTr, KP.L_SHO, KP.L_ELB, KP.R_SHO, KP.R_ELB, upperConf),
            BodySegment.FOREARM to bilateralSegSeries(uTr, KP.L_ELB, KP.L_WRI, KP.R_ELB, KP.R_WRI, upperConf),
            BodySegment.SHOULDER_WIDTH to shoulderWidthSeries(uTr, upperConf)
        )
        val lowerSeries = mapOf(
            BodySegment.THIGH to bilateralSegSeries(lTr, KP.L_HIP, KP.L_KNEE, KP.R_HIP, KP.R_KNEE, lowerConf),
            BodySegment.SHIN to bilateralSegSeries(lTr, KP.L_KNEE, KP.L_ANK, KP.R_KNEE, KP.R_ANK, lowerConf)
        )
        val frontSegs = setOf(BodySegment.UPPER_ARM, BodySegment.FOREARM, BodySegment.SHOULDER_WIDTH)

        val estimates = HashMap<String, Estimate>()
        estimates[BodySegment.TORSO] = torsoUpper
        // Ratios to torso (dimensionless, scan-derived). Null = not measured.
        val ratio = HashMap<String, Double?>()
        ratio[BodySegment.TORSO] = 1.0
        for ((seg, s) in upperSeries) {
            val est = estimate(s, if (seg in frontSegs) uGates.frontTiers() else uGates.coreTiers())
            if (est != null) estimates[seg] = est
            ratio[seg] = est?.let { it.px / torsoUpper.px }
        }
        for ((seg, s) in lowerSeries) {
            val est = estimate(s, lGates.coreTiers())
            if (est != null) estimates[seg] = est
            ratio[seg] = est?.let { it.px / torsoLower.px }
        }
        // Core leg segments must be measured; no average substitution.
        for (seg in listOf(BodySegment.THIGH, BodySegment.SHIN)) {
            if (ratio[seg] == null) implausibleCore(seg)
        }

        fun popRatio(seg: String): Double =
            POP_FRAC.getValue(seg) / POP_FRAC.getValue(BodySegment.TORSO)

        val measured = HashSet<String>()
        measured.add(BodySegment.TORSO)
        measured.add(BodySegment.THIGH)
        measured.add(BodySegment.SHIN)

        // Neck feeds the chain scale; if it is missing/implausible it becomes
        // assumed and the scale is recomputed with the population ratio.
        var neckRatio = ratio[BodySegment.NECK]
        var torsoCm = 0.0
        repeat(2) {
            val chainInTorsos = (neckRatio ?: popRatio(BodySegment.NECK)) + 1.0 +
                ratio.getValue(BodySegment.THIGH)!! + ratio.getValue(BodySegment.SHIN)!!
            torsoCm = (CHAIN_FRAC * heightCm) / chainInTorsos
            if (neckRatio != null &&
                (neckRatio!! * torsoCm / heightCm) !in PLAUSIBLE_FRAC.getValue(BodySegment.NECK)
            ) {
                neckRatio = null
            } else {
                return@repeat
            }
        }
        if (neckRatio != null) measured.add(BodySegment.NECK)
        ratio[BodySegment.NECK] = neckRatio

        if ((torsoCm / heightCm) !in PLAUSIBLE_FRAC.getValue(BodySegment.TORSO)) {
            implausibleCore(BodySegment.TORSO)
        }

        val cm = HashMap<String, Double>()
        cm[BodySegment.TORSO] = torsoCm
        for (seg in listOf(BodySegment.THIGH, BodySegment.SHIN)) {
            val v = ratio.getValue(seg)!! * torsoCm
            if ((v / heightCm) !in PLAUSIBLE_FRAC.getValue(seg)) implausibleCore(seg)
            cm[seg] = v
        }
        for (seg in listOf(
            BodySegment.NECK, BodySegment.UPPER_ARM,
            BodySegment.FOREARM, BodySegment.SHOULDER_WIDTH
        )) {
            val r = ratio[seg]
            val v = r?.let { it * torsoCm }
            if (v != null && (v / heightCm) in PLAUSIBLE_FRAC.getValue(seg)) {
                cm[seg] = v
                measured.add(seg)
            } else {
                cm[seg] = POP_FRAC.getValue(seg) * heightCm // assumed, flagged
                estimates.remove(seg)
            }
        }

        return profileFrom(
            heightCm = heightCm,
            method = "split",
            cm = cm,
            measured = measured,
            estimates = estimates,
            validFrames = minOf(torsoUpper.frames, torsoLower.frames),
            confFallback = confFallback
        )
    }
}
