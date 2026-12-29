package com.evertrail.gymcoach.trainer

import kotlin.math.abs
import kotlin.math.ceil

object Motion {

    /** Require actual observations throughout the rep, including near
     * its start, turn and return. Short interpolations can smooth motion
     * but cannot independently establish the endpoints being graded. */
    internal inline fun hasCoverage(rep: Rep, fps: Double, observed: (Int) -> Boolean): Boolean {
        val frames = rep.t0..rep.t1
        if (frames.count(observed) < 0.70 * (rep.t1 - rep.t0 + 1)) return false
        val radius = (0.10 * fps).toInt()
        return intArrayOf(rep.t0, rep.tMid, rep.t1).all { t ->
            (maxOf(rep.t0, t - radius)..minOf(rep.t1, t + radius)).any(observed)
        }
    }

    fun pointHeightCm(tr: PoseTrack, calib: Calibration, jointName: String, side: String): DoubleArray {
        val j = if (jointName == "nose") KP.NOSE else KP.sideJoint(side, jointName)
        return DoubleArray(tr.size) { t -> (calib.floorY - tr.y[t][j]) * calib.cmPerPx }
    }

    fun speedMs(hCm: DoubleArray, fps: Double): DoubleArray {
        val w = maxOf(5, (0.25 * fps).toInt() or 1)
        val hM = DoubleArray(hCm.size) { hCm[it] / 100.0 }
        return CleaningAndAngles.savgolDeriv1(hM, w, 1.0 / fps)
    }

    /**
     * Port of scipy.signal.find_peaks(x, prominence=minProm, distance=minDist).
     */
    fun findPeaks(x: DoubleArray, minProm: Double, minDist: Int): IntArray {
        val n = x.size
        if (n < 3) return IntArray(0)
        val cand = ArrayList<Int>()
        var i = 1
        while (i < n - 1) {
            if (x[i - 1] < x[i]) {
                var ahead = i + 1
                while (ahead < n && x[ahead] == x[i]) ahead++
                if (ahead < n && x[ahead] < x[i]) {
                    cand.add((i + ahead - 1) / 2)
                }
                i = ahead
            } else {
                i++
            }
        }
        val promCand = cand.filter { p ->
            val v = x[p]
            var leftMin = v
            var l = p - 1
            while (l >= 0 && x[l] <= v) {
                if (x[l] < leftMin) leftMin = x[l]
                l--
            }
            var rightMin = v
            var r = p + 1
            while (r < n && x[r] <= v) {
                if (x[r] < rightMin) rightMin = x[r]
                r++
            }
            (v - maxOf(leftMin, rightMin)) >= minProm
        }
        val byHeight = promCand.sortedByDescending { x[it] }
        val keep = BooleanArray(n)
        for (p in byHeight) {
            val lo = maxOf(0, p - minDist + 1)
            val hi = minOf(n - 1, p + minDist - 1)
            var conflict = false
            for (k in lo..hi) if (keep[k]) { conflict = true; break }
            if (!conflict) keep[p] = true
        }
        return (0 until n).filter { keep[it] }.toIntArray()
    }

    private fun extrema(h: DoubleArray, fps: Double, minRange: Double, minGapS: Double): List<Pair<Int, Char>> {
        val dist = maxOf(1, (minGapS * fps / 2.0).toInt())
        val pk = findPeaks(h, minRange, dist)
        val neg = DoubleArray(h.size) { -h[it] }
        val vl = findPeaks(neg, minRange, dist)
        val ev = (pk.map { it to 'p' } + vl.map { it to 'v' }).sortedBy { it.first }
        val out = ArrayList<Pair<Int, Char>>()
        for ((idx, kind) in ev) {
            if (out.isNotEmpty() && out.last().second == kind) {
                val j = out.last().first
                if ((kind == 'p' && h[idx] > h[j]) || (kind == 'v' && h[idx] < h[j])) {
                    out[out.lastIndex] = idx to kind
                }
            } else {
                out.add(idx to kind)
            }
        }
        if (out.isEmpty()) return out
        val (fIdx, fKind) = out.first()
        if (fKind == 'p') {
            var j = 0
            for (k in 1..fIdx) if (h[k] < h[j]) j = k
            if (h[fIdx] - h[j] >= minRange) out.add(0, j to 'v')
        } else {
            var j = 0
            for (k in 1..fIdx) if (h[k] > h[j]) j = k
            if (h[j] - h[fIdx] >= minRange) out.add(0, j to 'p')
        }
        val (lIdx, lKind) = out.last()
        if (lKind == 'p') {
            var j = lIdx
            for (k in lIdx + 1 until h.size) if (h[k] < h[j]) j = k
            if (h[lIdx] - h[j] >= minRange) out.add(j to 'v')
        } else {
            var j = lIdx
            for (k in lIdx + 1 until h.size) if (h[k] > h[j]) j = k
            if (h[j] - h[lIdx] >= minRange) out.add(j to 'p')
        }
        return out
    }

    private fun holdWindow(h: DoubleArray, m: Int, a: Int, b: Int, top: Boolean, frac: Double): Pair<Int, Int> {
        val rng = abs(h[m] - 0.5 * (h[a] + h[b]))
        val tol = frac * maxOf(rng, 1e-6)
        fun ok(v: Double) = if (top) v >= h[m] - tol else v <= h[m] + tol
        var lo = m; while (lo > a && ok(h[lo - 1])) lo--
        var hi = m; while (hi < b && ok(h[hi + 1])) hi++
        return lo to hi
    }

    /**
     * Speed-based edge refinement matching tennis-engine 3/engine/trainer/motion.py:
     * walk outward from peak speed in the inner half of each phase until |dh/dt| < frac * vPeak.
     */
    private fun refineEdges(v: DoubleArray, a: Int, m: Int, b: Int, frac: Double = 0.08): Pair<Int, Int> {
        val a2 = (a + (0.4 * (m - a)).toInt()).coerceIn(a, m)
        var ka = a2
        for (i in a2..m) if (v[i] > v[ka]) ka = i
        var ia = ka
        while (ia > a && v[ia] >= frac * v[ka]) ia--

        val b2 = (m + (0.6 * (b - m)).toInt()).coerceIn(m, b)
        var kb = m
        for (i in m..b2) if (v[i] > v[kb]) kb = i
        var ib = kb
        while (ib < b && v[ib] >= frac * v[kb]) ib++

        return ia to ib
    }

    /**
     * Detect reps from tracked point height. start: "bottom" (v-p-v), "top" (p-v-p),
     * or "auto" (choose from whether the clip begins near the top or bottom).
     */
    fun findReps(
        hRaw: DoubleArray,
        fps: Double,
        start: String,
        minRangeCm: Double,
        minGapS: Double,
        holdFrac: Double = 0.07
    ): List<Rep> {
        if (!fps.isFinite() || fps <= 0) return emptyList()
        // Short gaps have already been interpolated by the cleaner. Each
        // remaining break starts a new run, with its own edges and speeds.
        // Retain the same rep direction across the set after auto detection.
        var resolvedStart = start
        val minPhase = ceil(0.12 * fps).toInt()
        val reps = ArrayList<Rep>()
        var end = 0
        while (end < hRaw.size) {
            while (end < hRaw.size && !hRaw[end].isFinite()) end++
            val offset = end
            while (end < hRaw.size && hRaw[end].isFinite()) end++
            if (end - offset < 2 * minPhase + 1) continue
            val h = if (offset == 0 && end == hRaw.size) hRaw else hRaw.copyOfRange(offset, end)
            val ev = extrema(h, fps, minRangeCm, minGapS)
            if (ev.size < 3) continue
            if (resolvedStart == "auto") {
                val n = minOf(h.size, maxOf(3, (0.5 * fps).toInt()))
                val headMed = CleaningAndAngles.nanMedian(h.copyOfRange(0, n))
                resolvedStart = if (headMed > 0.5 * (h.min() + h.max())) "top" else "bottom"
            }
            val v = DoubleArray(h.size) { i ->
                val left = maxOf(0, i - 1)
                val right = minOf(i + 1, h.lastIndex)
                abs(h[right] - h[left]) / (right - left)
            }
            val first = if (resolvedStart == "bottom") 'v' else 'p'
            for (k in 0 until ev.size - 2) {
                if (ev[k].second != first) continue // extrema alternate
                val a = ev[k].first; val m = ev[k + 1].first; val b = ev[k + 2].first
                // Both directions must cover the threshold. A single
                // tracking jump and its immediate reversal are not a rep.
                if (minOf(abs(h[m] - h[a]), abs(h[m] - h[b])) < minRangeCm) continue
                val (ra, rb) = refineEdges(v, a, m, b)
                if (m - ra < minPhase || rb - m < minPhase) continue
                val (hLo, hHi) = holdWindow(h, m, a, b, resolvedStart == "bottom", holdFrac)
                reps.add(Rep(
                    offset + ra, offset + m, offset + rb, resolvedStart,
                    offset + hLo, offset + hHi, offset + a, offset + b
                ))
            }
        }
        return reps
    }
}
