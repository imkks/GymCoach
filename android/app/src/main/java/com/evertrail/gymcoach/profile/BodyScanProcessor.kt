package com.evertrail.gymcoach.profile

import com.evertrail.gymcoach.trainer.CleaningAndAngles
import com.evertrail.gymcoach.trainer.KP
import com.evertrail.gymcoach.trainer.PoseTrack
import kotlin.math.hypot

object BodyScanProcessor {

    private fun segLen(tr: PoseTrack, t: Int, a: Int, b: Int, minConf: Double): Double? {
        if (tr.conf[t][a] < minConf || tr.conf[t][b] < minConf) return null
        val dx = tr.x[t][b] - tr.x[t][a]
        val dy = tr.y[t][b] - tr.y[t][a]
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

    private fun shoulderWidthSeries(tr: PoseTrack, minConf: Double): DoubleArray =
        DoubleArray(tr.size) { t -> segLen(tr, t, KP.L_SHO, KP.R_SHO, minConf) ?: Double.NaN }

    private fun chainSeries(tr: PoseTrack, minConf: Double): DoubleArray =
        DoubleArray(tr.size) { t ->
            fun sideChain(s: String): Double? {
                val ids = intArrayOf(
                    KP.NOSE,
                    KP.sideJoint(s, "sho"),
                    KP.sideJoint(s, "hip"),
                    KP.sideJoint(s, "knee"),
                    KP.sideJoint(s, "ank")
                )
                var sum = 0.0
                for (i in 0 until 4) {
                    val seg = segLen(tr, t, ids[i], ids[i + 1], minConf) ?: return null
                    sum += seg
                }
                return sum
            }
            val l = sideChain("l")
            val r = sideChain("r")
            when {
                l != null && r != null -> 0.5 * (l + r)
                l != null -> l
                r != null -> r
                else -> Double.NaN
            }
        }

    /**
     * Full-body 5s scan: stand facing front (2s) then turn sideways (2s), head to feet in frame.
     */
    fun scanFromFullClip(raw: PoseTrack, heightCm: Double, minConf: Double = 0.50): BodyProfile {
        val tr = CleaningAndAngles.clean(raw, minConf = minConf)
        var activeConf = minConf
        var chains = chainSeries(tr, activeConf)
        var validChains = chains.filter { it.isFinite() }
        if (validChains.size < 5 && minConf > 0.30) {
            activeConf = 0.30
            chains = chainSeries(tr, activeConf)
            validChains = chains.filter { it.isFinite() }
        }
        if (validChains.size < 5) {
            throw IllegalArgumentException(
                "Need at least 5 frames with head-to-feet visible for a full body scan (found ${validChains.size}). " +
                    "Use Small-Room Split mode or step back."
            )
        }
        val p90Chain = CleaningAndAngles.nanPercentile(chains, 90.0)
        val topChains = validChains.filter { it >= 0.97 * p90Chain }.toDoubleArray()
        val chainPx = CleaningAndAngles.nanMedian(topChains)
        val cmPerPx = (0.891 * heightCm) / chainPx

        val neckPx = CleaningAndAngles.nanPercentile(
            bilateralSegSeries(tr, KP.NOSE, KP.L_SHO, KP.NOSE, KP.R_SHO, activeConf), 75.0
        )
        val torsoPx = CleaningAndAngles.nanPercentile(
            bilateralSegSeries(tr, KP.L_SHO, KP.L_HIP, KP.R_SHO, KP.R_HIP, activeConf), 75.0
        )
        val upperArmPx = CleaningAndAngles.nanPercentile(
            bilateralSegSeries(tr, KP.L_SHO, KP.L_ELB, KP.R_SHO, KP.R_ELB, activeConf), 75.0
        )
        val forearmPx = CleaningAndAngles.nanPercentile(
            bilateralSegSeries(tr, KP.L_ELB, KP.L_WRI, KP.R_ELB, KP.R_WRI, activeConf), 75.0
        )
        val thighPx = CleaningAndAngles.nanPercentile(
            bilateralSegSeries(tr, KP.L_HIP, KP.L_KNEE, KP.R_HIP, KP.R_KNEE, activeConf), 75.0
        )
        val shinPx = CleaningAndAngles.nanPercentile(
            bilateralSegSeries(tr, KP.L_KNEE, KP.L_ANK, KP.R_KNEE, KP.R_ANK, activeConf), 75.0
        )
        val shoWidthPx = CleaningAndAngles.nanPercentile(shoulderWidthSeries(tr, activeConf), 90.0)

        fun cm(px: Double, lo: Double, hi: Double, fallback: Double): Double =
            (if (px.isFinite()) px * cmPerPx else fallback).coerceIn(lo, hi)

        return BodyProfile(
            heightCm = heightCm,
            neckCm = cm(neckPx, 10.0, 30.0, 0.112 * heightCm),
            torsoCm = cm(torsoPx, 32.0, 72.0, 0.288 * heightCm),
            upperArmCm = cm(upperArmPx, 18.0, 45.0, 0.186 * heightCm),
            forearmCm = cm(forearmPx, 16.0, 40.0, 0.146 * heightCm),
            thighCm = cm(thighPx, 28.0, 62.0, 0.245 * heightCm),
            shinCm = cm(shinPx, 28.0, 62.0, 0.246 * heightCm),
            shoulderWidthCm = cm(shoWidthPx, 26.0, 58.0, 0.225 * heightCm),
            scanMethod = "full"
        )
    }

    /**
     * Small-room split scan: Upper clip (head -> hips) + Lower clip (shoulders -> ankles),
     * linked via the shared torso length so both clips can be filmed at different distances.
     */
    fun scanFromSplitClips(
        upperRaw: PoseTrack,
        lowerRaw: PoseTrack,
        heightCm: Double,
        minConf: Double = 0.50
    ): BodyProfile {
        val uTr = CleaningAndAngles.clean(upperRaw, minConf = minConf)
        val lTr = CleaningAndAngles.clean(lowerRaw, minConf = minConf)
        var upperConf = minConf
        var torsoUpperPx = CleaningAndAngles.nanMedian(
            bilateralSegSeries(uTr, KP.L_SHO, KP.L_HIP, KP.R_SHO, KP.R_HIP, upperConf)
        )
        if ((!torsoUpperPx.isFinite() || torsoUpperPx <= 10.0) && minConf > 0.30) {
            upperConf = 0.30
            torsoUpperPx = CleaningAndAngles.nanMedian(
                bilateralSegSeries(uTr, KP.L_SHO, KP.L_HIP, KP.R_SHO, KP.R_HIP, upperConf)
            )
        }
        if (!torsoUpperPx.isFinite() || torsoUpperPx <= 10.0) {
            throw IllegalArgumentException("Could not measure torso in the upper-body clip. Keep shoulders and hips visible.")
        }

        var lowerConf = minConf
        var torsoLowerPx = CleaningAndAngles.nanMedian(
            bilateralSegSeries(lTr, KP.L_SHO, KP.L_HIP, KP.R_SHO, KP.R_HIP, lowerConf)
        )
        if ((!torsoLowerPx.isFinite() || torsoLowerPx <= 10.0) && minConf > 0.30) {
            lowerConf = 0.30
            torsoLowerPx = CleaningAndAngles.nanMedian(
                bilateralSegSeries(lTr, KP.L_SHO, KP.L_HIP, KP.R_SHO, KP.R_HIP, lowerConf)
            )
        }
        if (!torsoLowerPx.isFinite() || torsoLowerPx <= 10.0) {
            throw IllegalArgumentException("Could not measure torso in the lower-body clip. Keep shoulders and hips visible.")
        }

        val neckPx = CleaningAndAngles.nanPercentile(
            bilateralSegSeries(uTr, KP.NOSE, KP.L_SHO, KP.NOSE, KP.R_SHO, upperConf), 75.0
        )
        val upperArmPx = CleaningAndAngles.nanPercentile(
            bilateralSegSeries(uTr, KP.L_SHO, KP.L_ELB, KP.R_SHO, KP.R_ELB, upperConf), 75.0
        )
        val forearmPx = CleaningAndAngles.nanPercentile(
            bilateralSegSeries(uTr, KP.L_ELB, KP.L_WRI, KP.R_ELB, KP.R_WRI, upperConf), 75.0
        )
        val shoWidthPx = CleaningAndAngles.nanPercentile(shoulderWidthSeries(uTr, upperConf), 90.0)

        val thighPx = CleaningAndAngles.nanPercentile(
            bilateralSegSeries(lTr, KP.L_HIP, KP.L_KNEE, KP.R_HIP, KP.R_KNEE, lowerConf), 75.0
        )
        val shinPx = CleaningAndAngles.nanPercentile(
            bilateralSegSeries(lTr, KP.L_KNEE, KP.L_ANK, KP.R_KNEE, KP.R_ANK, lowerConf), 75.0
        )

        val neckR = if (neckPx.isFinite()) neckPx / torsoUpperPx else 0.112 / 0.288
        val upperArmR = if (upperArmPx.isFinite()) upperArmPx / torsoUpperPx else 0.186 / 0.288
        val forearmR = if (forearmPx.isFinite()) forearmPx / torsoUpperPx else 0.146 / 0.288
        val shoWidthR = if (shoWidthPx.isFinite()) shoWidthPx / torsoUpperPx else 0.78
        val thighR = if (thighPx.isFinite()) thighPx / torsoLowerPx else 0.245 / 0.288
        val shinR = if (shinPx.isFinite()) shinPx / torsoLowerPx else 0.246 / 0.288

        val chainInTorsos = neckR + 1.0 + thighR + shinR
        val torsoCmRaw = (0.891 * heightCm) / chainInTorsos

        return BodyProfile(
            heightCm = heightCm,
            neckCm = (neckR * torsoCmRaw).coerceIn(10.0, 30.0),
            torsoCm = torsoCmRaw.coerceIn(32.0, 72.0),
            upperArmCm = (upperArmR * torsoCmRaw).coerceIn(18.0, 45.0),
            forearmCm = (forearmR * torsoCmRaw).coerceIn(16.0, 40.0),
            thighCm = (thighR * torsoCmRaw).coerceIn(28.0, 62.0),
            shinCm = (shinR * torsoCmRaw).coerceIn(28.0, 62.0),
            shoulderWidthCm = (shoWidthR * torsoCmRaw).coerceIn(26.0, 58.0),
            scanMethod = "split"
        )
    }
}
