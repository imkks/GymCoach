package com.evertrail.gymcoach.trainer

import kotlin.math.abs

object Motion {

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
    private fun refineEdges(h: DoubleArray, a: Int, m: Int, b: Int, frac: Double = 0.08): Pair<Int, Int> {
        val n = h.size
        if (n < 2) return a to b
        val v = DoubleArray(n) { i ->
            val raw = when (i) {
                0 -> h[1] - h[0]
                n - 1 -> h[n - 1] - h[n - 2]
                else -> 0.5 * (h[i + 1] - h[i - 1])
            }
            abs(raw)
        }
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
        if (hRaw.isEmpty()) return emptyList()
        val med = CleaningAndAngles.nanMedian(hRaw).takeIf { it.isFinite() } ?: 0.0
        val h = DoubleArray(hRaw.size) { if (hRaw[it].isFinite()) hRaw[it] else med }
        val resolvedStart = if (start == "auto") {
            val n = minOf(h.size, maxOf(3, (0.5 * fps).toInt()))
            val headMed = CleaningAndAngles.nanMedian(h.copyOfRange(0, n))
            val hMin = h.minOrNull() ?: 0.0
            val hMax = h.maxOrNull() ?: 0.0
            if (headMed - hMin > 0.5 * (hMax - hMin)) "top" else "bottom"
        } else {
            start
        }
        val ev = extrema(h, fps, minRangeCm, minGapS)
        val want = if (resolvedStart == "bottom") Triple('v', 'p', 'v') else Triple('p', 'v', 'p')
        val reps = ArrayList<Rep>()
        for (k in 0 until ev.size - 2) {
            if (Triple(ev[k].second, ev[k + 1].second, ev[k + 2].second) == want) {
                val a = ev[k].first; val m = ev[k + 1].first; val b = ev[k + 2].first
                val (hLo, hHi) = holdWindow(h, m, a, b, resolvedStart == "bottom", holdFrac)
                val (ra, rb) = refineEdges(h, a, m, b)
                reps.add(Rep(ra, m, rb, resolvedStart, hLo, hHi, a, b))
            }
        }
        return reps
    }
}
