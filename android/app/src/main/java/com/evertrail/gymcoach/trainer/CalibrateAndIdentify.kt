package com.evertrail.gymcoach.trainer

import com.evertrail.gymcoach.profile.BodyProfile
import com.evertrail.gymcoach.profile.BodySegment
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.hypot

object CalibrateAndIdentify {
    // 4-segment chain: neck(vertical) 0.112 + torso 0.288 + thigh 0.245 + shank 0.246 = 0.891 H
    private const val CHAIN_FRAC = 0.891
    private const val ANKLE_HEIGHT_FRAC = 0.04
    private const val TORSO_FRAC = 0.288
    private const val UPPER_ARM_FRAC = 0.186
    private const val DEFAULT_FRONT_RATIO = 0.78

    private fun sideChainPx(tr: PoseTrack, t: Int, side: String, minConf: Double): Double? {
        val ids = intArrayOf(
            KP.NOSE,
            KP.sideJoint(side, "sho"),
            KP.sideJoint(side, "hip"),
            KP.sideJoint(side, "knee"),
            KP.sideJoint(side, "ank")
        )
        for (j in ids) {
            if (tr.conf[t][j] < minConf || !tr.x[t][j].isFinite() || !tr.y[t][j].isFinite()) return null
        }
        // Neck is the vertical nose->shoulder-line distance, matching
        // BodyScanProcessor / BodyProfile.fullChainCm (the nose->shoulder
        // diagonal overestimates and grows with shoulder width).
        val neck = tr.y[t][ids[1]] - tr.y[t][KP.NOSE]
        if (!neck.isFinite() || neck <= 1.0) return null
        var len = neck
        for (i in 1 until 4) {
            val a = ids[i]; val b = ids[i + 1]
            len += hypot(tr.x[t][b] - tr.x[t][a], tr.y[t][b] - tr.y[t][a])
        }
        return if (len.isFinite() && len > 10.0) len else null
    }

    private fun segLenPx(tr: PoseTrack, t: Int, a: Int, b: Int, minConf: Double): Double? {
        if (tr.conf[t][a] < minConf || tr.conf[t][b] < minConf) return null
        val d = hypot(tr.x[t][b] - tr.x[t][a], tr.y[t][b] - tr.y[t][a])
        return if (d.isFinite() && d > 5.0) d else null
    }

    private fun visibleAnkleFloorY(tr: PoseTrack, minConf: Double, heightPx: Double): Double {
        val ankYs = ArrayList<Double>()
        for (t in 0 until tr.size) {
            val lOk = tr.conf[t][KP.L_ANK] >= minConf && tr.y[t][KP.L_ANK].isFinite()
            val rOk = tr.conf[t][KP.R_ANK] >= minConf && tr.y[t][KP.R_ANK].isFinite()
            when {
                lOk && rOk -> ankYs.add(0.5 * (tr.y[t][KP.L_ANK] + tr.y[t][KP.R_ANK]))
                lOk -> ankYs.add(tr.y[t][KP.L_ANK])
                rOk -> ankYs.add(tr.y[t][KP.R_ANK])
            }
        }
        return if (ankYs.size >= 5) {
            CleaningAndAngles.nanPercentile(ankYs.toDoubleArray(), 75.0) + ANKLE_HEIGHT_FRAC * heightPx
        } else {
            tr.meta.height.toDouble()
        }
    }

    /**
     * Hierarchical calibration:
     * - If a saved BodyProfile is provided, scales from the longest visible segment combination
     *   (full chain -> torso+upper_arm -> torso -> upper_arm) so waist-up clips calibrate accurately.
     * - Otherwise falls back to generic anthropometric proportions.
     */
    fun calibrate(
        tr: PoseTrack,
        heightCm: Double,
        minConf: Double = 0.3,
        profile: BodyProfile? = null
    ): Calibration {
        val lean = CleaningAndAngles.trunkLean(tr)
        val medLean = CleaningAndAngles.nanMedian(lean)
        val defaultUpright = medLean.isFinite() && medLean < 25.0

        // 1. Check full 4-segment chain (works for both profile & generic height)
        val okFrames = ArrayList<Int>()
        val chainList = ArrayList<Double>()
        val ankYList = ArrayList<Double>()
        for (t in 0 until tr.size) {
            val lLen = sideChainPx(tr, t, "l", minConf)
            val rLen = sideChainPx(tr, t, "r", minConf)
            val chain = when {
                lLen != null && rLen != null -> 0.5 * (lLen + rLen)
                lLen != null -> lLen
                rLen != null -> rLen
                else -> null
            }
            if (chain != null) {
                val ay = when {
                    lLen != null && rLen != null -> 0.5 * (tr.y[t][KP.L_ANK] + tr.y[t][KP.R_ANK])
                    lLen != null -> tr.y[t][KP.L_ANK]
                    else -> tr.y[t][KP.R_ANK]
                }
                okFrames.add(t)
                chainList.add(chain)
                ankYList.add(ay)
            }
        }
        if (okFrames.size >= 5) {
            val chains = chainList.toDoubleArray()
            val p90 = CleaningAndAngles.nanPercentile(chains, 90.0)
            val useChains = ArrayList<Double>()
            val useLeans = ArrayList<Double>()
            for (i in okFrames.indices) {
                if (chainList[i] >= 0.97 * p90) {
                    useChains.add(chainList[i])
                    useLeans.add(lean[okFrames[i]])
                }
            }
            val chainPx = CleaningAndAngles.nanMedian(useChains.toDoubleArray())
            // Trust the profile chain only if every chain segment was actually
            // measured in the scan; assumed (population-average) segments fall
            // back to the generic height chain instead of posing as personal.
            val chainMeasured = profile != null && listOf(
                BodySegment.NECK, BodySegment.TORSO, BodySegment.THIGH, BodySegment.SHIN
            ).all { profile.isMeasured(it) }
            val cmPerPx = if (chainMeasured) profile!!.fullChainCm / chainPx else (CHAIN_FRAC * heightCm) / chainPx
            val heightPx = if (chainMeasured) profile!!.heightCm / cmPerPx else chainPx / CHAIN_FRAC
            val floorY = CleaningAndAngles.nanPercentile(ankYList.toDoubleArray(), 75.0) + ANKLE_HEIGHT_FRAC * heightPx
            val uprightMed = CleaningAndAngles.nanMedian(useLeans.toDoubleArray())
            return Calibration(
                cmPerPx = cmPerPx,
                floorY = floorY,
                heightPx = heightPx,
                heightCm = if (chainMeasured) profile!!.heightCm else heightCm,
                nFrames = useChains.size,
                method = if (chainMeasured) "profile_full_chain" else "height",
                upright = uprightMed.isFinite() && uprightMed < 25.0
            )
        }

        // 2. Profile-based visible-segment hierarchy (waist-up / cropped clips)
        if (profile != null) {
            val torsoPlusArm = ArrayList<Double>()
            val torsoOnly = ArrayList<Double>()
            val armOnly = ArrayList<Double>()
            for (t in 0 until tr.size) {
                val lT = segLenPx(tr, t, KP.L_SHO, KP.L_HIP, minConf)
                val rT = segLenPx(tr, t, KP.R_SHO, KP.R_HIP, minConf)
                val lA = segLenPx(tr, t, KP.L_SHO, KP.L_ELB, minConf)
                val rA = segLenPx(tr, t, KP.R_SHO, KP.R_ELB, minConf)

                val lTA = if (lT != null && lA != null) lT + lA else null
                val rTA = if (rT != null && rA != null) rT + rA else null
                when {
                    lTA != null && rTA != null -> torsoPlusArm.add(0.5 * (lTA + rTA))
                    lTA != null -> torsoPlusArm.add(lTA)
                    rTA != null -> torsoPlusArm.add(rTA)
                }
                when {
                    lT != null && rT != null -> torsoOnly.add(0.5 * (lT + rT))
                    lT != null -> torsoOnly.add(lT)
                    rT != null -> torsoOnly.add(rT)
                }
                when {
                    lA != null && rA != null -> armOnly.add(0.5 * (lA + rA))
                    lA != null -> armOnly.add(lA)
                    rA != null -> armOnly.add(rA)
                }
            }
            if (torsoPlusArm.size >= 5 && profile.isMeasured(BodySegment.TORSO) && profile.isMeasured(BodySegment.UPPER_ARM)) {
                val px = CleaningAndAngles.nanMedian(torsoPlusArm.toDoubleArray())
                val cmPerPx = (profile.torsoCm + profile.upperArmCm) / px
                val hPx = profile.heightCm / cmPerPx
                return Calibration(cmPerPx, visibleAnkleFloorY(tr, minConf, hPx), hPx, profile.heightCm, torsoPlusArm.size, "profile_upper_body", defaultUpright)
            }
            if (torsoOnly.size >= 5 && profile.isMeasured(BodySegment.TORSO)) {
                val px = CleaningAndAngles.nanMedian(torsoOnly.toDoubleArray())
                val cmPerPx = profile.torsoCm / px
                val hPx = profile.heightCm / cmPerPx
                return Calibration(cmPerPx, visibleAnkleFloorY(tr, minConf, hPx), hPx, profile.heightCm, torsoOnly.size, "profile_torso", defaultUpright)
            }
            if (armOnly.size >= 5 && profile.isMeasured(BodySegment.UPPER_ARM)) {
                val px = CleaningAndAngles.nanMedian(armOnly.toDoubleArray())
                val cmPerPx = profile.upperArmCm / px
                val hPx = profile.heightCm / cmPerPx
                return Calibration(cmPerPx, visibleAnkleFloorY(tr, minConf, hPx), hPx, profile.heightCm, armOnly.size, "profile_upper_arm", defaultUpright)
            }
        }

        // 3. Generic fallback 1: torso length (shoulder -> hip ≈ 0.288 H)
        val torsoPx = CleaningAndAngles.torsoLengthPx(tr)
        if (torsoPx.isFinite() && torsoPx > 10.0) {
            val heightPx = torsoPx / TORSO_FRAC
            return Calibration(
                cmPerPx = heightCm / heightPx,
                floorY = visibleAnkleFloorY(tr, minConf, heightPx),
                heightPx = heightPx,
                heightCm = heightCm,
                nFrames = tr.size,
                method = "torso_fallback",
                upright = defaultUpright
            )
        }

        // 4. Generic fallback 2: upper arm length (shoulder -> elbow ≈ 0.186 H)
        val armLens = ArrayList<Double>()
        for (t in 0 until tr.size) {
            segLenPx(tr, t, KP.L_SHO, KP.L_ELB, minConf)?.let { armLens.add(it) }
            segLenPx(tr, t, KP.R_SHO, KP.R_ELB, minConf)?.let { armLens.add(it) }
        }
        val armPx = CleaningAndAngles.nanMedian(armLens.toDoubleArray())
        val heightPx = if (armPx.isFinite() && armPx > 5.0) armPx / UPPER_ARM_FRAC else tr.meta.height.toDouble()
        return Calibration(
            cmPerPx = heightCm / heightPx,
            floorY = visibleAnkleFloorY(tr, minConf, heightPx),
            heightPx = heightPx,
            heightCm = heightCm,
            nFrames = armLens.size,
            method = "upper_arm_fallback",
            upright = true
        )
    }

    /**
     * Estimate how many degrees off the expected camera view ("side" or "front") the clip is,
     * comparing observed shoulder_width / torso_length against the user's stored BodyProfile ratio
     * (or generic 0.78).
     */
    fun estimateCameraYawDeg(tr: PoseTrack, expectedView: String, profile: BodyProfile? = null): Double {
        if (expectedView != "side" && expectedView != "front") return Double.NaN
        val torso = CleaningAndAngles.torsoLengthPx(tr)
        if (!torso.isFinite() || torso <= 1e-3) return Double.NaN
        val shoW = CleaningAndAngles.nanMedian(
            DoubleArray(tr.size) { t ->
                hypot(tr.x[t][KP.L_SHO] - tr.x[t][KP.R_SHO], tr.y[t][KP.L_SHO] - tr.y[t][KP.R_SHO])
            }
        )
        if (!shoW.isFinite()) return Double.NaN
        val refFrontRatio = profile
            ?.takeIf { it.isMeasured(BodySegment.SHOULDER_WIDTH) && it.isMeasured(BodySegment.TORSO) }
            ?.shoulderWidthToTorso?.takeIf { it.isFinite() && it > 0.2 } ?: DEFAULT_FRONT_RATIO
        val angleFromSide = Math.toDegrees(asin(((shoW / torso) / refFrontRatio).coerceIn(0.0, 1.0)))
        return if (expectedView == "side") angleFromSide else (90.0 - angleFromSide)
    }

    private fun rng(arr: DoubleArray): Double {
        val p95 = CleaningAndAngles.nanPercentile(arr, 95.0)
        val p5 = CleaningAndAngles.nanPercentile(arr, 5.0)
        return if (p95.isFinite() && p5.isFinite()) p95 - p5 else 0.0
    }

    /** Rule-based exercise auto-ID for all 10 exercises matching tennis-engine 3/engine/trainer/identify.py. */
    fun identifyExercise(tr: PoseTrack): Pair<String, String> {
        val side = CleaningAndAngles.pickSide(tr)
        val l = CleaningAndAngles.torsoLengthPx(tr).takeIf { it.isFinite() && it > 1e-3 } ?: 100.0
        val shoY = CleaningAndAngles.jointY(tr, side, "sho")
        val wriY = CleaningAndAngles.jointY(tr, side, "wri")
        val hipY = CleaningAndAngles.jointY(tr, side, "hip")

        val elbow = CleaningAndAngles.jointAngle(tr, side, "sho", "elb", "wri")
        val knee = CleaningAndAngles.jointAngle(tr, side, "hip", "knee", "ank")
        val hipAng = CleaningAndAngles.jointAngle(tr, side, "sho", "hip", "knee")

        val elbowRng = rng(elbow)
        val elbowMed = CleaningAndAngles.nanMedian(elbow).takeIf { it.isFinite() } ?: 0.0
        val kneeRng = rng(knee)
        val hipAngRng = rng(hipAng)
        val hipTravel = rng(hipY) / l
        val shoTravel = rng(shoY) / l
        val wristTravel = rng(wriY) / l
        val leanMed = CleaningAndAngles.nanMedian(CleaningAndAngles.trunkLean(tr)).takeIf { it.isFinite() } ?: 0.0

        var aboveCount = 0
        for (t in 0 until tr.size) {
            if (wriY[t].isFinite() && tr.y[t][KP.NOSE].isFinite() && wriY[t] < tr.y[t][KP.NOSE]) aboveCount++
        }
        val wristAboveHead = if (tr.size > 0) aboveCount.toDouble() / tr.size else 0.0
        val ankleSepArr = DoubleArray(tr.size) { t -> abs(tr.x[t][KP.L_ANK] - tr.x[t][KP.R_ANK]) }
        val ankleSep = (CleaningAndAngles.nanMedian(ankleSepArr).takeIf { it.isFinite() } ?: 0.0) / l
        val (view, _) = CleaningAndAngles.viewCheck(tr)

        return when {
            leanMed > 50 && elbowRng > 40 && wristTravel < 0.3 ->
                "pushup" to "body is near horizontal, hands stay put and elbows bend"
            wristAboveHead > 0.5 && shoTravel > 0.25 && kneeRng < 50 ->
                "pullup" to "hands stay above the head while the body moves up and down"
            view == "front" && hipTravel > 0.35 && elbowRng < 40 && wristAboveHead < 0.2 ->
                "squat_front" to "front view and hips drop"
            kneeRng > 50 && hipTravel > 0.35 && kneeRng >= 0.9 * hipAngRng && ankleSep <= 0.75 ->
                "squat" to "knees bend at least as much as hips and hips drop"
            kneeRng > 40 && hipTravel > 0.25 && ankleSep > 0.75 ->
                "lunge" to "knees bend, hips drop and feet are far apart"
            hipAngRng > 45 && elbowMed > 150 && wristTravel > 0.5 ->
                "deadlift" to "hips hinge a lot with straight arms and hands travel far"
            leanMed > 32 && elbowRng > 45 && kneeRng < 40 ->
                "row" to "torso stays bent forward while elbows bend and straighten"
            elbowRng > 50 && kneeRng < 40 && wristAboveHead > 0.15 ->
                "press" to "elbows bend, hands go above the head, legs stay straight"
            elbowRng > 50 && kneeRng < 40 ->
                "curl" to "elbows bend a lot, legs and hips stay still"
            elbowRng < 35 && elbowMed > 150 && kneeRng < 40 && hipAngRng < 30 && wristTravel > 0.5 ->
                "lateral_raise" to "arms stay nearly straight while hands travel up and down"
            else ->
                "unknown" to "no clear pattern"
        }
    }
}
