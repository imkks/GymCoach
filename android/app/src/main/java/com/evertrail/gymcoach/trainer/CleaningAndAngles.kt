package com.evertrail.gymcoach.trainer

import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.profile.BodySegment
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt

object CleaningAndAngles {

    /**
     * Exact Savitzky-Golay smoothing (polynomial order 2, odd window w).
     * For w=9, weights are [-21, 14, 39, 54, 59, 54, 39, 14, -21] / 231.
     */
    fun savgolSmooth(y: DoubleArray, window: Int = 9): DoubleArray {
        val n = y.size
        val w = if (window % 2 == 1) window else window + 1
        if (n < w || w < 5) return y.copyOf()
        val half = w / 2
        val weights = savgolPoly2Weights(half)
        val out = DoubleArray(n)
        for (i in 0 until n) {
            var sum = 0.0
            for (k in -half..half) {
                val idx = (i + k).coerceIn(0, n - 1)
                sum += weights[k + half] * y[idx]
            }
            out[i] = sum
        }
        return out
    }

    /** Exact Savitzky-Golay 1st derivative (poly order 2) with spacing dt = 1/fps. */
    fun savgolDeriv1(y: DoubleArray, window: Int, dt: Double): DoubleArray {
        val n = y.size
        val w = maxOf(5, if (window % 2 == 1) window else window + 1)
        if (n <= w) {
            val out = DoubleArray(n)
            for (i in 0 until n) {
                out[i] = when (i) {
                    0 -> if (n > 1) (y[1] - y[0]) / dt else 0.0
                    n - 1 -> (y[n - 1] - y[n - 2]) / dt
                    else -> (y[i + 1] - y[i - 1]) / (2.0 * dt)
                }
            }
            return out
        }
        val half = w / 2
        var denom = 0.0
        for (j in -half..half) denom += (j * j).toDouble()
        val out = DoubleArray(n)
        for (i in 0 until n) {
            var sum = 0.0
            for (k in -half..half) {
                val idx = (i + k).coerceIn(0, n - 1)
                sum += k * y[idx]
            }
            out[i] = (sum / denom) / dt
        }
        return out
    }

    private fun savgolPoly2Weights(m: Int): DoubleArray {
        val w = 2 * m + 1
        val num = DoubleArray(w)
        var sum = 0.0
        val c1 = (3 * m * m + 3 * m - 1).toDouble()
        for (k in -m..m) {
            val v = c1 - 5.0 * k * k
            num[k + m] = v
            sum += v
        }
        for (i in num.indices) num[i] /= sum
        return num
    }

    /** Choose an odd SavGol window (~0.25s) clamped to [5, 9] based on clip FPS. */
    fun adaptiveSmoothWindow(fps: Double): Int {
        val target = (0.25 * fps).roundToInt()
        val odd = if (target % 2 == 1) target else target + 1
        return odd.coerceIn(5, 9)
    }

    /**
     * Longest occlusion (seconds) clean() will bridge by interpolation.
     * Beyond this the joint stays NaN: a multi-second gap is missing
     * motion, not data, and downstream scoring must see it as
     * not-measured instead of grading fabricated positions. Edge gaps
     * (before first / after last sighting) are never held/extrapolated.
     */
    const val MAX_INTERP_GAP_S = 0.5

    /** Clean track: drop low-conf keypoints, interpolate only short gaps, SavGol smooth (2D + optional 3D). */
    fun clean(tr: PoseTrack, minConf: Double = 0.3, smoothWindow: Int = -1): PoseTrack {
        val win = if (smoothWindow <= 0) adaptiveSmoothWindow(tr.meta.fps) else smoothWindow
        val tCount = tr.size
        val cx = Array(tCount) { t -> tr.x[t].copyOf() }
        val cy = Array(tCount) { t -> tr.y[t].copyOf() }
        val confidence = Array(tCount) { t -> tr.conf[t].copyOf() }
        val has3d = tr.has3d
        val cwx = if (has3d) Array(tCount) { t -> tr.wx!![t].copyOf() } else null
        val cwy = if (has3d) Array(tCount) { t -> tr.wy!![t].copyOf() } else null
        val cwz = if (has3d) Array(tCount) { t -> tr.wz!![t].copyOf() } else null

        for (t in 0 until tCount) {
            for (j in 0 until 17) {
                if (!tr.observed(t, j, minConf) || isolatedJump(tr, t, j, minConf)) {
                    // Preserve the distinction between an observation and
                    // a short interpolation, even for high-confidence crops.
                    confidence[t][j] = 0.0
                    cx[t][j] = Double.NaN
                    cy[t][j] = Double.NaN
                    if (has3d) {
                        cwx!![t][j] = Double.NaN
                        cwy!![t][j] = Double.NaN
                        cwz!![t][j] = Double.NaN
                    }
                }
            }
        }
        val maxGap = maxOf(1, (MAX_INTERP_GAP_S * tr.meta.fps).roundToInt())
        for (j in 0 until 17) {
            val ix = interpShortGapsAndSmooth(DoubleArray(tCount) { cx[it][j] }, maxGap, win)
            val iy = interpShortGapsAndSmooth(DoubleArray(tCount) { cy[it][j] }, maxGap, win)
            for (t in 0 until tCount) {
                cx[t][j] = ix[t]
                cy[t][j] = iy[t]
            }
            if (has3d) {
                val iwx = interpShortGapsAndSmooth(DoubleArray(tCount) { cwx!![it][j] }, maxGap, win)
                val iwy = interpShortGapsAndSmooth(DoubleArray(tCount) { cwy!![it][j] }, maxGap, win)
                val iwz = interpShortGapsAndSmooth(DoubleArray(tCount) { cwz!![it][j] }, maxGap, win)
                for (t in 0 until tCount) {
                    cwx!![t][j] = iwx[t]
                    cwy!![t][j] = iwy[t]
                    cwz!![t][j] = iwz[t]
                }
            }
        }
        return PoseTrack(tr.meta, cx, cy, confidence, tr.valid, cwx, cwy, cwz, tr.backOutlinePct)
    }

    /** Mask large single-frame jumps before smoothing spreads them
     * into adjacent frames. Require a near-immediate return and enough
     * samples per second to distinguish a glitch from a real turn. */
    internal fun isolatedJump(tr: PoseTrack, t: Int, j: Int, minConf: Double): Boolean {
        if (tr.meta.fps < 12 || t == 0 || t == tr.size - 1 ||
            !tr.observed(t - 1, j, minConf) || !tr.observed(t + 1, j, minConf)
        ) return false
        fun distance(a: Int, b: Int) =
            hypot(tr.x[a][j] - tr.x[b][j], tr.y[a][j] - tr.y[b][j])
        val threshold = minOf(tr.meta.width, tr.meta.height) * 0.04
        val step = distance(t, t - 1)
        if (step < threshold) return false
        val jump = minOf(step, distance(t, t + 1))
        return jump >= threshold && jump > 3 * distance(t - 1, t + 1)
    }

    internal fun cleanSignal(values: DoubleArray, fps: Double): DoubleArray =
        interpShortGapsAndSmooth(
            values, maxOf(1, (MAX_INTERP_GAP_S * fps).roundToInt()), adaptiveSmoothWindow(fps)
        )

    /**
     * Fill only short NaN runs (<= maxGap frames) via linear interpolation and optionally smooth.
     * Long occlusion gaps remain NaN so the engine never invents missing motion.
     */
    private fun interpShortGapsAndSmooth(arr: DoubleArray, maxGap: Int, smoothWindow: Int): DoubleArray {
        val n = arr.size
        val out = arr.copyOf()
        var i = 0
        while (i < n) {
            if (out[i].isFinite()) {
                i++
                continue
            }
            val start = i
            while (i < n && !out[i].isFinite()) i++
            val end = i - 1
            val gapLen = end - start + 1
            if (gapLen <= maxGap && start > 0 && end + 1 < n) {
                val v0 = out[start - 1]
                val v1 = out[end + 1]
                val span = (end + 1) - (start - 1)
                for (k in start..end) {
                    val frac = (k - (start - 1)).toDouble() / span.toDouble()
                    out[k] = v0 + frac * (v1 - v0)
                }
            }
        }
        // Smooth contiguous finite runs longer than smoothWindow
        var runStart = 0
        while (runStart < n) {
            if (!out[runStart].isFinite()) {
                runStart++
                continue
            }
            var runEnd = runStart
            while (runEnd < n && out[runEnd].isFinite()) runEnd++
            if (runEnd - runStart > smoothWindow) {
                val sm = savgolSmooth(out.copyOfRange(runStart, runEnd), smoothWindow)
                for (k in sm.indices) out[runStart + k] = sm[k]
            }
            runStart = runEnd
        }
        return out
    }

    /**
     * Bone-length sanity filter against the user's saved BodyProfile:
     * frames where a bone stretches > (1+maxStretchError) or collapses < minCollapseFrac
     * relative to expected cm length are masked as pose glitches and short gaps are filled.
     */
    fun sanitizeWithProfile(
        tr: PoseTrack,
        profile: BodyProfile,
        cmPerPx: Double,
        maxStretchError: Double = 0.35,
        minCollapseFrac: Double = 0.30,
        minConf: Double = 0.3,
        smoothWindow: Int = -1
    ): Pair<PoseTrack, Int> {
        if (!cmPerPx.isFinite() || cmPerPx <= 0.0 || tr.size == 0) return tr to 0
        val win = if (smoothWindow <= 0) adaptiveSmoothWindow(tr.meta.fps) else smoothWindow
        val tCount = tr.size
        val cx = Array(tCount) { t -> tr.x[t].copyOf() }
        val cy = Array(tCount) { t -> tr.y[t].copyOf() }
        val cc = Array(tCount) { t -> tr.conf[t].copyOf() }
        val has3d = tr.has3d
        val cwx = if (has3d) Array(tCount) { t -> tr.wx!![t].copyOf() } else null
        val cwy = if (has3d) Array(tCount) { t -> tr.wy!![t].copyOf() } else null
        val cwz = if (has3d) Array(tCount) { t -> tr.wz!![t].copyOf() } else null

        // Only measured segments may veto frames; an assumed (population
        // average) length must not mask a real user's longer/shorter bone.
        val checks = listOfNotNull(
            if (profile.isMeasured(BodySegment.UPPER_ARM)) Triple("sho", "elb", profile.upperArmCm) else null,
            if (profile.isMeasured(BodySegment.FOREARM)) Triple("elb", "wri", profile.forearmCm) else null,
            if (profile.isMeasured(BodySegment.THIGH)) Triple("hip", "knee", profile.thighCm) else null,
            if (profile.isMeasured(BodySegment.SHIN)) Triple("knee", "ank", profile.shinCm) else null
        )
        var outliers = 0
        for (t in 0 until tCount) {
            for (s in arrayOf("l", "r")) {
                for ((parentName, childName, expectedCm) in checks) {
                    if (!expectedCm.isFinite() || expectedCm <= 1.0) continue
                    val p = KP.sideJoint(s, parentName)
                    val c = KP.sideJoint(s, childName)
                    if (cc[t][p] < minConf || cc[t][c] < minConf) continue
                    val px = cx[t][p]; val py = cy[t][p]
                    val dx = cx[t][c] - px; val dy = cy[t][c] - py
                    if (!dx.isFinite() || !dy.isFinite()) continue
                    val obsCm = hypot(dx, dy) * cmPerPx
                    if (obsCm > (1.0 + maxStretchError) * expectedCm || obsCm < minCollapseFrac * expectedCm) {
                        cx[t][c] = Double.NaN
                        cy[t][c] = Double.NaN
                        cc[t][c] = 0.0
                        if (has3d) {
                            cwx!![t][c] = Double.NaN
                            cwy!![t][c] = Double.NaN
                            cwz!![t][c] = Double.NaN
                        }
                        outliers++
                    }
                }
            }
        }

        if (outliers > 0) {
            val maxGap = maxOf(3, (0.35 * tr.meta.fps).toInt())
            for (j in 0 until 17) {
                val ix = interpShortGapsAndSmooth(DoubleArray(tCount) { cx[it][j] }, maxGap, win)
                val iy = interpShortGapsAndSmooth(DoubleArray(tCount) { cy[it][j] }, maxGap, win)
                for (t in 0 until tCount) {
                    cx[t][j] = ix[t]
                    cy[t][j] = iy[t]
                }
                if (has3d) {
                    val iwx = interpShortGapsAndSmooth(DoubleArray(tCount) { cwx!![it][j] }, maxGap, win)
                    val iwy = interpShortGapsAndSmooth(DoubleArray(tCount) { cwy!![it][j] }, maxGap, win)
                    val iwz = interpShortGapsAndSmooth(DoubleArray(tCount) { cwz!![it][j] }, maxGap, win)
                    for (t in 0 until tCount) {
                        cwx!![t][j] = iwx[t]
                        cwy!![t][j] = iwy[t]
                        cwz!![t][j] = iwz[t]
                    }
                }
            }
        }
        return PoseTrack(tr.meta, cx, cy, cc, tr.valid, cwx, cwy, cwz, tr.backOutlinePct) to outliers
    }

    fun angle(
        ax: DoubleArray, ay: DoubleArray,
        bx: DoubleArray, by: DoubleArray,
        cx: DoubleArray, cy: DoubleArray
    ): DoubleArray {
        return DoubleArray(ax.size) { t ->
            val bax = ax[t] - bx[t]; val bay = ay[t] - by[t]
            val bcx = cx[t] - bx[t]; val bcy = cy[t] - by[t]
            val na = hypot(bax, bay)
            val nc = hypot(bcx, bcy)
            if (!na.isFinite() || !nc.isFinite() || na < 1e-9 || nc < 1e-9) Double.NaN
            else {
                val cos = ((bax * bcx + bay * bcy) / (na * nc + 1e-9)).coerceIn(-1.0, 1.0)
                Math.toDegrees(acos(cos))
            }
        }
    }

    fun angle3d(
        ax: DoubleArray, ay: DoubleArray, az: DoubleArray,
        bx: DoubleArray, by: DoubleArray, bz: DoubleArray,
        cx: DoubleArray, cy: DoubleArray, cz: DoubleArray
    ): DoubleArray {
        return DoubleArray(ax.size) { t ->
            val bax = ax[t] - bx[t]; val bay = ay[t] - by[t]; val baz = az[t] - bz[t]
            val bcx = cx[t] - bx[t]; val bcy = cy[t] - by[t]; val bcz = cz[t] - bz[t]
            val na = sqrt(bax * bax + bay * bay + baz * baz)
            val nc = sqrt(bcx * bcx + bcy * bcy + bcz * bcz)
            if (!na.isFinite() || !nc.isFinite() || na < 1e-9 || nc < 1e-9) Double.NaN
            else {
                val cos = ((bax * bcx + bay * bcy + baz * bcz) / (na * nc + 1e-9)).coerceIn(-1.0, 1.0)
                Math.toDegrees(acos(cos))
            }
        }
    }

    /** Compute angle at b between b->a and b->c, using 3D world landmarks only when requested. */
    fun jointAngleIdx(tr: PoseTrack, a: Int, b: Int, c: Int, use3d: Boolean = false): DoubleArray {
        return if (use3d && tr.has3d) {
            val wx = tr.wx!!; val wy = tr.wy!!; val wz = tr.wz!!
            angle3d(
                DoubleArray(tr.size) { wx[it][a] }, DoubleArray(tr.size) { wy[it][a] }, DoubleArray(tr.size) { wz[it][a] },
                DoubleArray(tr.size) { wx[it][b] }, DoubleArray(tr.size) { wy[it][b] }, DoubleArray(tr.size) { wz[it][b] },
                DoubleArray(tr.size) { wx[it][c] }, DoubleArray(tr.size) { wy[it][c] }, DoubleArray(tr.size) { wz[it][c] }
            )
        } else {
            angle(
                DoubleArray(tr.size) { tr.x[it][a] }, DoubleArray(tr.size) { tr.y[it][a] },
                DoubleArray(tr.size) { tr.x[it][b] }, DoubleArray(tr.size) { tr.y[it][b] },
                DoubleArray(tr.size) { tr.x[it][c] }, DoubleArray(tr.size) { tr.y[it][c] }
            )
        }
    }

    fun jointAngle(tr: PoseTrack, side: String, a: String, b: String, c: String, use3d: Boolean = false): DoubleArray =
        jointAngleIdx(tr, KP.sideJoint(side, a), KP.sideJoint(side, b), KP.sideJoint(side, c), use3d)

    /**
     * Signed push-up body-line deviation from 180 deg straight line:
     * positive = hips sagging toward floor (below shoulder-ankle line in image y),
     * negative = hips piking upward (above shoulder-ankle line).
     */
    fun signedBodyLineDevDeg(tr: PoseTrack, side: String, use3d: Boolean = false): DoubleArray {
        val bodyAngle = jointAngle(tr, side, "sho", "hip", "ank", use3d)
        val sIdx = KP.sideJoint(side, "sho")
        val hIdx = KP.sideJoint(side, "hip")
        val aIdx = KP.sideJoint(side, "ank")
        return DoubleArray(tr.size) { t ->
            val ang = bodyAngle[t]
            val sx = tr.x[t][sIdx]; val sy = tr.y[t][sIdx]
            val hx = tr.x[t][hIdx]; val hy = tr.y[t][hIdx]
            val ax = tr.x[t][aIdx]; val ay = tr.y[t][aIdx]
            val dx = ax - sx; val dy = ay - sy
            val len2 = dx * dx + dy * dy
            if (!ang.isFinite() || !sx.isFinite() || !sy.isFinite() ||
                !hx.isFinite() || !hy.isFinite() || !ax.isFinite() || !ay.isFinite() ||
                len2 < 1e-6
            ) {
                Double.NaN
            } else {
                val u = (((hx - sx) * dx + (hy - sy) * dy) / len2).coerceIn(0.0, 1.0)
                val lineY = sy + u * dy
                val dev = 180.0 - ang
                if (hy >= lineY) dev else -dev
            }
        }
    }

    /** Deviation from horizontal of the line between two points, 0..90 degrees. */
    fun tiltDeg(tr: PoseTrack, leftIdx: Int, rightIdx: Int): DoubleArray {
        return DoubleArray(tr.size) { t ->
            val dx = tr.x[t][rightIdx] - tr.x[t][leftIdx]
            val dy = tr.y[t][rightIdx] - tr.y[t][leftIdx]
            if (!dx.isFinite() || !dy.isFinite()) Double.NaN
            else {
                val a = Math.toDegrees(atan2(dy, dx))
                val mod = (((a + 90.0) % 180.0) + 180.0) % 180.0
                abs(mod - 90.0)
            }
        }
    }

    /** Front view: positive = knee moved toward body midline vs straight hip-to-ankle line (in cm). */
    fun valgusCm(tr: PoseTrack, side: String, cmPerPx: Double): DoubleArray {
        val hIdx = KP.sideJoint(side, "hip")
        val kIdx = KP.sideJoint(side, "knee")
        val aIdx = KP.sideJoint(side, "ank")
        return DoubleArray(tr.size) { t ->
            val hx = tr.x[t][hIdx]; val hy = tr.y[t][hIdx]
            val kx = tr.x[t][kIdx]; val ky = tr.y[t][kIdx]
            val ax = tr.x[t][aIdx]; val ay = tr.y[t][aIdx]
            val midX = 0.5 * (tr.x[t][KP.L_HIP] + tr.x[t][KP.R_HIP])
            if (!hx.isFinite() || !hy.isFinite() || !kx.isFinite() || !ky.isFinite() ||
                !ax.isFinite() || !ay.isFinite() || !midX.isFinite()
            ) {
                Double.NaN
            } else {
                val frac = (ky - hy) / (ay - hy + 1e-9)
                val lineX = hx + frac * (ax - hx)
                val inward = sign(midX - ax)
                (kx - lineX) * inward * cmPerPx
            }
        }
    }

    fun trunkLean(tr: PoseTrack): DoubleArray {
        return DoubleArray(tr.size) { t ->
            val sx = 0.5 * (tr.x[t][KP.L_SHO] + tr.x[t][KP.R_SHO])
            val sy = 0.5 * (tr.y[t][KP.L_SHO] + tr.y[t][KP.R_SHO])
            val hx = 0.5 * (tr.x[t][KP.L_HIP] + tr.x[t][KP.R_HIP])
            val hy = 0.5 * (tr.y[t][KP.L_HIP] + tr.y[t][KP.R_HIP])
            val dx = sx - hx
            val dy = sy - hy
            if (!dx.isFinite() || !dy.isFinite()) Double.NaN
            else Math.toDegrees(atan2(abs(dx), -dy))
        }
    }

    /** Pick one side for the entire set so switching arms cannot create a rep. */
    fun pickSide(
        tr: PoseTrack,
        joint: String? = null,
        required: List<String> = listOf("sho", "elb", "wri", "hip", "knee", "ank"),
        minConf: Double = 0.3
    ): String {
        data class Evidence(val quality: Double, val travel: Double)

        fun evidence(side: String): Evidence {
            val primary = KP.sideJoint(side, joint ?: "wri")
            val ids = required.map { KP.sideJoint(side, it) }
            val heights = DoubleArray(tr.size)
            var n = 0
            var quality = 0.0
            for (t in 0 until tr.size) {
                if (tr.observed(t, primary, minConf)) {
                    heights[n++] = tr.y[t][primary]
                    quality += tr.conf[t][primary]
                } else if (joint != null) continue
                for (id in ids) {
                    if (tr.observed(t, id, minConf)) quality += tr.conf[t][id]
                }
            }
            // Prefer a clearly moving arm over a stationary one when
            // both are well tracked. Trim isolated wrist position spikes.
            val travel = if ((joint == null || joint == "wri") && n >= 5 && n >= tr.size * 0.5) {
                heights.sort(0, n)
                heights[n - 1 - n / 20] - heights[n / 20]
            } else 0.0
            return Evidence(quality, travel)
        }
        val l = evidence("l")
        val r = evidence("r")
        return when {
            r.quality >= 0.7 * l.quality && r.travel > 2 * l.travel -> "r"
            l.quality >= 0.7 * r.quality && l.travel > 2 * r.travel -> "l"
            l.quality >= r.quality -> "l"
            else -> "r"
        }
    }

    fun torsoLengthPx(tr: PoseTrack): Double {
        val lens = DoubleArray(tr.size) { t ->
            val sx = 0.5 * (tr.x[t][KP.L_SHO] + tr.x[t][KP.R_SHO])
            val sy = 0.5 * (tr.y[t][KP.L_SHO] + tr.y[t][KP.R_SHO])
            val hx = 0.5 * (tr.x[t][KP.L_HIP] + tr.x[t][KP.R_HIP])
            val hy = 0.5 * (tr.y[t][KP.L_HIP] + tr.y[t][KP.R_HIP])
            hypot(sx - hx, sy - hy)
        }
        return nanMedian(lens)
    }

    fun viewCheck(tr: PoseTrack, sideMax: Double = 0.45, frontMin: Double = 0.7): Pair<String, Double> {
        val l = torsoLengthPx(tr).takeIf { it.isFinite() && it > 1e-3 } ?: 100.0
        val shoW = DoubleArray(tr.size) { t ->
            hypot(tr.x[t][KP.L_SHO] - tr.x[t][KP.R_SHO], tr.y[t][KP.L_SHO] - tr.y[t][KP.R_SHO])
        }
        val ratio = nanMedian(shoW) / l
        val view = when {
            ratio < sideMax -> "side"
            ratio > frontMin -> "front"
            else -> "diagonal"
        }
        return view to ratio
    }

    fun bodyInFrame(tr: PoseTrack, margin: Double = 0.03, minFrac: Double = 0.95): Boolean {
        val m = tr.meta
        val joints = intArrayOf(KP.NOSE, KP.L_ANK, KP.R_ANK)
        var ok = 0
        for (t in 0 until tr.size) {
            var allIn = true
            for (j in joints) {
                val px = tr.x[t][j]; val py = tr.y[t][j]
                if (!px.isFinite() || !py.isFinite() ||
                    px <= margin * m.width || px >= (1.0 - margin) * m.width ||
                    py <= margin * m.height || py >= (1.0 - margin) * m.height
                ) {
                    allIn = false; break
                }
            }
            if (allIn) ok++
        }
        return if (tr.size == 0) false else (ok.toDouble() / tr.size) >= minFrac
    }

    fun nanMedian(arr: DoubleArray): Double {
        val vals = arr.filter { it.isFinite() }.sorted()
        if (vals.isEmpty()) return Double.NaN
        val mid = vals.size / 2
        return if (vals.size % 2 == 1) vals[mid] else 0.5 * (vals[mid - 1] + vals[mid])
    }

    fun nanPercentile(arr: DoubleArray, p: Double): Double {
        val vals = arr.filter { it.isFinite() }.sorted()
        if (vals.isEmpty()) return Double.NaN
        val pos = (p / 100.0) * (vals.size - 1)
        val lo = pos.toInt().coerceIn(0, vals.size - 1)
        val hi = (lo + 1).coerceIn(0, vals.size - 1)
        return vals[lo] + (pos - lo) * (vals[hi] - vals[lo])
    }

    fun jointX(tr: PoseTrack, side: String, name: String): DoubleArray {
        val j = KP.sideJoint(side, name)
        return DoubleArray(tr.size) { tr.x[it][j] }
    }

    fun jointY(tr: PoseTrack, side: String, name: String): DoubleArray {
        val j = KP.sideJoint(side, name)
        return DoubleArray(tr.size) { tr.y[it][j] }
    }
}
