package com.evertrail.gymcoach.trainer

import com.evertrail.gymcoach.profile.BodyProfile
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt

data class Series(
    val h: DoubleArray,
    val speed: DoubleArray,
    val elbow: DoubleArray,
    val knee: DoubleArray,
    val kneeAny: DoubleArray,
    val hipAngle: DoubleArray,
    val bodyLine: DoubleArray,
    val bodyLineSigned: DoubleArray,
    val lean: DoubleArray,
    val leanChange: DoubleArray,
    val shoHipDy: DoubleArray,
    val shoDy0: Double,
    val hipXCm: DoubleArray,
    val hipDx: DoubleArray,
    val elbowRelX: DoubleArray,
    val elbowRelY: DoubleArray,
    val hipBelowKnee: DoubleArray,
    val shoH: DoubleArray,
    val hipH: DoubleArray,
    val wriH: DoubleArray,
    val noseH: DoubleArray,
    val ankH: DoubleArray,
    val wriAnkDx: DoubleArray,
    val wristSymmetryCm: DoubleArray,
    val valgus: DoubleArray,
    val hipTilt: DoubleArray,
    val shoTilt: DoubleArray
)

/**
 * Auto-ID could not name the lift in the clip. Typed (not a raw
 * IllegalArgumentException string) so the UI can offer a friendly
 * pick-the-exercise fallback and re-run on the same video instead of
 * surfacing an exception name to the user.
 */
class ExerciseNotIdentifiedException(
    val identWhy: String,
    val presetKeys: List<String>
) : IllegalArgumentException(
    "Could not auto-detect the exercise ($identWhy). Pick the exercise to analyze this video."
)

object WorkoutAnalyzer {
    private const val PASS = 0.7
    private const val JOINT_VISIBLE_MIN_FRAC = 0.5

    // Optional joint -> metrics that depend on that joint being visible
    private val JOINT_METRICS = mapOf(
        "knee" to setOf("knee_min_deg", "knee_max_deg", "knee_min_any_deg", "hip_angle_max_deg", "hip_angle_min_deg", "hip_below_knee_cm", "knee_valgus_cm"),
        "ank" to setOf("body_line_min_deg", "body_line_signed_deg", "heel_rise_cm", "knee_min_deg", "knee_max_deg", "knee_min_any_deg", "knee_valgus_cm", "bar_ankle_dx_cm"),
        "nose" to setOf("nose_above_wrist_cm")
    )

    fun analyze(
        raw: PoseTrack,
        heightCm: Double,
        exerciseOverride: String? = null,
        minConf: Double = 0.3,
        overridesJson: String? = null,
        profile: BodyProfile? = null,
        trainingStyle: TrainingStyle = TrainingStyle.BALANCED
    ): WorkoutResult {
        var tr = CleaningAndAngles.clean(raw, minConf = minConf)
        val side = CleaningAndAngles.pickSide(tr)
        val basePresets = Exercises.withOverrides(overridesJson)
        val (profiledPresets, allAdjNotes) = Exercises.adjustForProfile(basePresets, profile)
        val presets = Exercises.applyTrainingStyle(profiledPresets, trainingStyle)
        val (identName, identWhy) = CalibrateAndIdentify.identifyExercise(tr)
        val name = exerciseOverride?.takeIf { it.isNotBlank() && it != "auto" } ?: identName
        val preset = presets[name] ?: run {
            val override = exerciseOverride?.takeIf { it.isNotBlank() && it != "auto" }
            if (override == null) {
                throw ExerciseNotIdentifiedException(identWhy, presets.keys.sorted())
            }
            throw IllegalArgumentException(
                "Unknown exercise '$override'. Select one of: ${presets.keys.sorted()}"
            )
        }

        val calib = CalibrateAndIdentify.calibrate(tr, heightCm, minConf, profile)
        var outliersFixed = 0
        if (profile != null) {
            val (sanitized, count) = CleaningAndAngles.sanitizeWithProfile(tr, profile, calib.cmPerPx, minConf = minConf)
            tr = sanitized
            outliersFixed = count
        }

        val fps = tr.meta.fps
        val visFracs = jointVisibility(tr, side, preset.view, minConf)
        // Required joints gate scoring outright: without them the preset's
        // checks cannot be judged, so reps may still be counted but no
        // confident score/cue is produced (never renormalize over whatever
        // happened to be visible, e.g. tempo-only on a cropped squat).
        val hiddenRequired = preset.requiredJoints.filter { (visFracs[it] ?: 0.0) < JOINT_VISIBLE_MIN_FRAC }
        val hiddenOptional = preset.optionalJoints.filter { (visFracs[it] ?: 0.0) < JOINT_VISIBLE_MIN_FRAC }.toSet()
        val maskedMetrics = HashMap<String, String>()
        for (j in hiddenOptional) {
            val pct = ((visFracs[j] ?: 0.0) * 100).roundToInt()
            val reason = "$j not visible (only $pct% of frames)"
            JOINT_METRICS[j]?.forEach { m -> maskedMetrics.putIfAbsent(m, reason) }
        }

        val (view, _) = CleaningAndAngles.viewCheck(tr)
        val yawErr = CalibrateAndIdentify.estimateCameraYawDeg(tr, preset.view, profile)
        val use3dAngles = tr.has3d && yawErr.isFinite() && yawErr > 20.0

        val s = buildSeries(tr, calib, side, preset.joint, use3d = use3dAngles)
        val effectiveMinRangeCm = if (
            profile == null && (overridesJson.isNullOrBlank() || !overridesJson.contains("min_range_cm"))
        ) {
            preset.minRangeCm * (calib.heightCm / 175.0).coerceIn(0.80, 1.20)
        } else {
            preset.minRangeCm
        }
        val reps = Motion.findReps(s.h, fps, preset.start, effectiveMinRangeCm, preset.minGapS)
        val rawScored = reps.map { rep ->
            val m = repMetrics(s, rep, fps).toMutableMap()
            maskedMetrics.keys.forEach { mk -> m[mk] = Double.NaN }
            scoreRep(rep, m, preset.items)
        }
        val scored = if (hiddenRequired.isEmpty()) rawScored else rawScored.map { r ->
            r.copy(
                items = r.items.map { it.copy(value = null, score = null, passed = null, fix = null) },
                score = null, topFix = null, topItem = null
            )
        }

        val notMeasured = ArrayList<NotMeasuredItem>()
        for (spec in preset.items) {
            val reason = if (hiddenRequired.isNotEmpty()) {
                "Required joint(s) not visible enough to score: " +
                    hiddenRequired.joinToString(", ") { j -> "$j (${((visFracs[j] ?: 0.0) * 100).roundToInt()}% of frames)" }
            } else {
                maskedMetrics[spec.metric]
            }
            val allNull = scored.isNotEmpty() && scored.all { r ->
                r.items.firstOrNull { it.id == spec.id }?.value == null
            }
            if (reason != null) {
                notMeasured.add(NotMeasuredItem(spec.id, spec.label, reason))
            } else if (allNull) {
                notMeasured.add(NotMeasuredItem(spec.id, spec.label, "Could not be measured from clip"))
            }
        }

        val warnings = qualityWarnings(tr, minConf, side, view, preset, scored.size, calib, visFracs, yawErr)
        val relevantNotes = allAdjNotes.filter { note ->
            note.lowercase(Locale.US).startsWith(name.lowercase(Locale.US))
        }
        return WorkoutResult(
            exercise = name,
            label = preset.label,
            view = view,
            side = side,
            calibration = calib,
            reps = scored,
            summary = summarizeSet(scored),
            warnings = warnings,
            fps = fps,
            track = tr,
            notMeasured = notMeasured,
            angleMode = if (use3dAngles) "3D (yaw-compensated)" else "2D",
            cameraYawErrorDeg = if (yawErr.isFinite()) yawErr else null,
            profileUsed = profile != null,
            sanitizedOutliers = outliersFixed,
            anatomyAdjustments = relevantNotes
        )
    }

    private fun jointVisibility(tr: PoseTrack, side: String, view: String, minConf: Double): Map<String, Double> {
        val names = listOf("nose", "sho", "elb", "wri", "hip", "knee", "ank")
        if (tr.size == 0) return names.associateWith { 0.0 }
        val out = HashMap<String, Double>()
        for (name in names) {
            var ok = 0
            for (t in 0 until tr.size) {
                val visible = if (name == "nose") {
                    tr.conf[t][KP.NOSE] >= minConf && tr.x[t][KP.NOSE].isFinite() && tr.y[t][KP.NOSE].isFinite()
                } else if (view == "front") {
                    val l = KP.sideJoint("l", name)
                    val r = KP.sideJoint("r", name)
                    minOf(tr.conf[t][l], tr.conf[t][r]) >= minConf &&
                        tr.x[t][l].isFinite() && tr.x[t][r].isFinite()
                } else {
                    val j = KP.sideJoint(side, name)
                    tr.conf[t][j] >= minConf && tr.x[t][j].isFinite() && tr.y[t][j].isFinite()
                }
                if (visible) ok++
            }
            out[name] = ok.toDouble() / tr.size
        }
        return out
    }

    private fun buildSeries(tr: PoseTrack, calib: Calibration, side: String, jointName: String, baseS: Double = 0.5, use3d: Boolean = false): Series {
        val c = calib.cmPerPx
        val fps = tr.meta.fps
        val shoY = CleaningAndAngles.jointY(tr, side, "sho")
        val elbX = CleaningAndAngles.jointX(tr, side, "elb"); val elbY = CleaningAndAngles.jointY(tr, side, "elb")
        val wriX = CleaningAndAngles.jointX(tr, side, "wri")
        val hipX = CleaningAndAngles.jointX(tr, side, "hip"); val hipY = CleaningAndAngles.jointY(tr, side, "hip")
        val kneeY = CleaningAndAngles.jointY(tr, side, "knee")
        val ankX = CleaningAndAngles.jointX(tr, side, "ank")

        val n = minOf(tr.size, maxOf(3, (baseS * fps).toInt()))
        val h = Motion.pointHeightCm(tr, calib, jointName, side)
        val lean = CleaningAndAngles.trunkLean(tr)
        val lean0 = CleaningAndAngles.nanMedian(lean.copyOfRange(0, n))
        val shoHipDy = DoubleArray(tr.size) { (hipY[it] - shoY[it]) * c }
        val shoDy0 = CleaningAndAngles.nanMedian(shoHipDy.copyOfRange(0, n))
        val hipXCm = DoubleArray(tr.size) { hipX[it] * c }
        val hipX0 = CleaningAndAngles.nanMedian(hipXCm.copyOfRange(0, n))

        val kneeL = CleaningAndAngles.jointAngleIdx(tr, KP.L_HIP, KP.L_KNEE, KP.L_ANK, use3d)
        val kneeR = CleaningAndAngles.jointAngleIdx(tr, KP.R_HIP, KP.R_KNEE, KP.R_ANK, use3d)
        val kneeAny = DoubleArray(tr.size) { t ->
            val a = kneeL[t]; val b = kneeR[t]
            when {
                a.isFinite() && b.isFinite() -> minOf(a, b)
                a.isFinite() -> a
                b.isFinite() -> b
                else -> Double.NaN
            }
        }
        val valgL = CleaningAndAngles.valgusCm(tr, "l", c)
        val valgR = CleaningAndAngles.valgusCm(tr, "r", c)
        val valgus = DoubleArray(tr.size) { t ->
            val a = valgL[t]; val b = valgR[t]
            when {
                a.isFinite() && b.isFinite() -> maxOf(a, b)
                a.isFinite() -> a
                b.isFinite() -> b
                else -> Double.NaN
            }
        }

        return Series(
            h = h,
            speed = Motion.speedMs(h, fps),
            elbow = CleaningAndAngles.jointAngle(tr, side, "sho", "elb", "wri", use3d),
            knee = CleaningAndAngles.jointAngle(tr, side, "hip", "knee", "ank", use3d),
            kneeAny = kneeAny,
            hipAngle = CleaningAndAngles.jointAngle(tr, side, "sho", "hip", "knee", use3d),
            bodyLine = CleaningAndAngles.jointAngle(tr, side, "sho", "hip", "ank", use3d),
            bodyLineSigned = CleaningAndAngles.signedBodyLineDevDeg(tr, side, use3d),
            lean = lean,
            leanChange = DoubleArray(tr.size) { lean[it] - lean0 },
            shoHipDy = shoHipDy,
            shoDy0 = shoDy0,
            hipXCm = hipXCm,
            hipDx = DoubleArray(tr.size) { hipXCm[it] - hipX0 },
            elbowRelX = DoubleArray(tr.size) { (elbX[it] - hipX[it]) * c },
            elbowRelY = DoubleArray(tr.size) { (elbY[it] - hipY[it]) * c },
            hipBelowKnee = DoubleArray(tr.size) { (hipY[it] - kneeY[it]) * c },
            shoH = Motion.pointHeightCm(tr, calib, "sho", side),
            hipH = Motion.pointHeightCm(tr, calib, "hip", side),
            wriH = Motion.pointHeightCm(tr, calib, "wri", side),
            noseH = Motion.pointHeightCm(tr, calib, "nose", side),
            ankH = Motion.pointHeightCm(tr, calib, "ank", side),
            wriAnkDx = DoubleArray(tr.size) { (wriX[it] - ankX[it]) * c },
            wristSymmetryCm = DoubleArray(tr.size) { t ->
                val ly = tr.y[t][KP.L_WRI]; val ry = tr.y[t][KP.R_WRI]
                if (ly.isFinite() && ry.isFinite()) abs(ly - ry) * c else Double.NaN
            },
            valgus = valgus,
            hipTilt = CleaningAndAngles.tiltDeg(tr, KP.L_HIP, KP.R_HIP),
            shoTilt = CleaningAndAngles.tiltDeg(tr, KP.L_SHO, KP.R_SHO)
        )
    }

    private fun nmax(a: DoubleArray, lo: Int, hi: Int): Double {
        var best = Double.NEGATIVE_INFINITY
        for (i in lo..hi) if (a[i].isFinite() && a[i] > best) best = a[i]
        return if (best.isFinite()) best else Double.NaN
    }

    private fun nmin(a: DoubleArray, lo: Int, hi: Int): Double {
        var best = Double.POSITIVE_INFINITY
        for (i in lo..hi) if (a[i].isFinite() && a[i] < best) best = a[i]
        return if (best.isFinite()) best else Double.NaN
    }

    private fun nmaxAbs(a: DoubleArray, lo: Int, hi: Int): Double {
        var best = Double.NEGATIVE_INFINITY
        for (i in lo..hi) if (a[i].isFinite() && abs(a[i]) > best) best = abs(a[i])
        return if (best.isFinite()) best else Double.NaN
    }

    /** First frame in [lo, hi] where x has covered 50% of its change over that span. */
    private fun t50(x: DoubleArray, lo: Int, hi: Int): Int? {
        val x0 = x[lo]; val x1 = x[hi]
        if (!x0.isFinite() || !x1.isFinite()) return null
        val total = x1 - x0
        if (abs(total) < 1e-6) return null
        for (i in lo..hi) {
            if (x[i].isFinite() && (x[i] - x0) / total >= 0.5) return i
        }
        return null
    }

    private fun baselineAt(arr: DoubleArray, center: Int, lo: Int, hi: Int): Double {
        val a = maxOf(lo, center - 1).coerceIn(0, arr.lastIndex)
        val b = minOf(hi, center + 1).coerceIn(a, arr.lastIndex)
        return CleaningAndAngles.nanMedian(arr.copyOfRange(a, b + 1))
    }

    private fun repMetrics(s: Series, rep: Rep, fps: Double): Map<String, Double> {
        val repLen = (rep.t1 - rep.t0).coerceAtLeast(1)
        val pad = minOf((0.35 * fps).toInt(), (0.25 * repLen).toInt())
        val lo = maxOf(rep.e0, rep.t0 - pad).coerceIn(0, s.h.lastIndex)
        val hi = minOf(rep.e1, rep.t1 + pad).coerceIn(lo, s.h.lastIndex)

        var iv = lo
        var minH = Double.POSITIVE_INFINITY
        for (i in lo..hi) if (s.h[i].isFinite() && s.h[i] < minH) { minH = s.h[i]; iv = i }

        val (lift0, lift1) = if (rep.start == "bottom") rep.t0 to rep.tMid else rep.tMid to rep.t1
        val (lower0, lower1) = if (rep.start == "bottom") rep.tMid to rep.t1 else rep.t0 to rep.tMid
        val liftS = (lift1 - lift0) / fps
        val lowerS = (lower1 - lower0) / fps
        val holdS = (rep.holdHi - rep.holdLo + 1) / fps

        // Per-rep baselines anchored at the start of the rep itself (avoids walk-in / pickup false positives)
        val r0 = rep.t0.coerceIn(0, s.h.lastIndex)
        val r1 = rep.t1.coerceIn(r0, s.h.lastIndex)
        val repBaseEnd = minOf(r1, r0 + 2)
        val repLean0 = baselineAt(s.lean, r0, r0, repBaseEnd)
        val repShoDy0 = baselineAt(s.shoHipDy, r0, r0, repBaseEnd)
        val repHipX0 = baselineAt(s.hipXCm, r0, r0, repBaseEnd)
        val repElbX0 = baselineAt(s.elbowRelX, r0, r0, repBaseEnd)
        val repElbY0 = baselineAt(s.elbowRelY, r0, r0, repBaseEnd)
        val repAnkH0 = baselineAt(s.ankH, r0, r0, repBaseEnd)

        var maxLeanChange = Double.NEGATIVE_INFINITY
        var maxHipMove = Double.NEGATIVE_INFINITY
        var maxElbTravel = Double.NEGATIVE_INFINITY
        var maxShoRise = Double.NEGATIVE_INFINITY
        var maxHeelRise = Double.NEGATIVE_INFINITY
        var maxWriAboveSho = Double.NEGATIVE_INFINITY
        var maxNoseAboveWri = Double.NEGATIVE_INFINITY
        var worstSignedBodyLine = Double.NaN
        var worstSignedBodyLineAbs = -1.0

        // Drift metrics are measured strictly inside [r0..r1] so pre-rep pickup / post-rep rack are ignored
        for (i in r0..r1) {
            if (s.lean[i].isFinite() && repLean0.isFinite()) {
                val lc = abs(s.lean[i] - repLean0)
                if (lc > maxLeanChange) maxLeanChange = lc
            }
            if (s.hipXCm[i].isFinite() && repHipX0.isFinite()) {
                val hm = abs(s.hipXCm[i] - repHipX0)
                if (hm > maxHipMove) maxHipMove = hm
            }
            if (s.elbowRelX[i].isFinite() && s.elbowRelY[i].isFinite() &&
                repElbX0.isFinite() && repElbY0.isFinite()
            ) {
                val d = hypot(s.elbowRelX[i] - repElbX0, s.elbowRelY[i] - repElbY0)
                if (d.isFinite() && d > maxElbTravel) maxElbTravel = d
            }
            if (s.shoHipDy[i].isFinite() && repShoDy0.isFinite()) {
                val v = s.shoHipDy[i] - repShoDy0
                if (v > maxShoRise) maxShoRise = v
            }
            if (s.ankH[i].isFinite() && repAnkH0.isFinite()) {
                val hr = s.ankH[i] - repAnkH0
                if (hr > maxHeelRise) maxHeelRise = hr
            }
        }

        for (i in lo..hi) {
            val ws = s.wriH[i] - s.shoH[i]
            if (ws.isFinite() && ws > maxWriAboveSho) maxWriAboveSho = ws
            val nw = s.noseH[i] - s.wriH[i]
            if (nw.isFinite() && nw > maxNoseAboveWri) maxNoseAboveWri = nw
            val bl = s.bodyLineSigned[i]
            if (bl.isFinite() && abs(bl) > worstSignedBodyLineAbs) {
                worstSignedBodyLineAbs = abs(bl)
                worstSignedBodyLine = bl
            }
        }

        // Hips shooting up before shoulders (deadlift)
        var hipRiseLead = Double.NaN
        if (lift1 - lift0 >= 3 && (nmax(s.hipH, lift0, lift1) - nmin(s.hipH, lift0, lift1)) > 5.0) {
            val th = t50(s.hipH, lift0, lift1)
            val ts = t50(s.shoH, lift0, lift1)
            if (th != null && ts != null) {
                hipRiseLead = (ts - th) / fps
            }
        }

        val gainM = (s.h[lift1] - s.h[lift0]) / 100.0
        val hMax = nmax(s.h, lo, hi); val hMin = nmin(s.h, lo, hi)
        val romCm = if (hMax.isFinite() && hMin.isFinite()) hMax - hMin else Double.NaN
        val maxValgus = nmax(s.valgus, lo, hi)
        val leanSlice = s.lean.copyOfRange(lo, hi + 1)

        return mapOf(
            "elbow_max_deg" to nmax(s.elbow, lo, hi),
            "elbow_min_deg" to nmin(s.elbow, lo, hi),
            "knee_min_deg" to nmin(s.knee, lo, hi),
            "knee_max_deg" to nmax(s.knee, lo, hi),
            "knee_min_any_deg" to nmin(s.kneeAny, lo, hi),
            "hip_angle_max_deg" to nmax(s.hipAngle, lo, hi),
            "hip_angle_min_deg" to nmin(s.hipAngle, lo, hi),
            "body_line_min_deg" to nmin(s.bodyLine, lo, hi),
            "body_line_signed_deg" to worstSignedBodyLine,
            "lean_max_deg" to nmax(s.lean, lo, hi),
            "lean_med_deg" to CleaningAndAngles.nanMedian(leanSlice),
            "lean_change_max_deg" to if (maxLeanChange.isFinite()) maxLeanChange else Double.NaN,
            "shoulder_rise_cm" to if (maxShoRise.isFinite()) maxOf(0.0, maxShoRise) else Double.NaN,
            "heel_rise_cm" to if (maxHeelRise.isFinite()) maxOf(0.0, maxHeelRise) else Double.NaN,
            "elbow_travel_cm" to if (maxElbTravel.isFinite()) maxElbTravel else Double.NaN,
            "hip_move_cm" to if (maxHipMove.isFinite()) maxHipMove else Double.NaN,
            "hip_below_knee_cm" to s.hipBelowKnee[iv],
            "bar_ankle_dx_cm" to nmaxAbs(s.wriAnkDx, lo, hi),
            "hip_rise_lead_s" to hipRiseLead,
            "wrist_above_shoulder_cm" to if (maxWriAboveSho.isFinite()) maxWriAboveSho else Double.NaN,
            "wrist_symmetry_cm" to nmax(s.wristSymmetryCm, lo, hi),
            "nose_above_wrist_cm" to if (maxNoseAboveWri.isFinite()) maxNoseAboveWri else Double.NaN,
            "knee_valgus_cm" to if (maxValgus.isFinite()) maxOf(0.0, maxValgus) else Double.NaN,
            "hip_tilt_max_deg" to nmax(s.hipTilt, lo, hi),
            "sho_tilt_max_deg" to nmax(s.shoTilt, lo, hi),
            "rom_cm" to romCm,
            "lift_s" to liftS,
            "lower_s" to lowerS,
            "top_hold_s" to if (rep.start == "bottom") holdS else Double.NaN,
            "bottom_hold_s" to if (rep.start == "top") holdS else Double.NaN,
            "peak_speed_ms" to nmax(s.speed, lift0, lift1),
            "avg_speed_ms" to if (liftS > 0) gainM / liftS else Double.NaN
        )
    }

    fun itemScore(v: Double?, spec: CheckSpec): Double? {
        if (v == null || !v.isFinite()) return null
        return when (spec.kind) {
            "ge" -> ((v - spec.bad) / (spec.good - spec.bad)).coerceIn(0.0, 1.0)
            "le" -> ((spec.bad - v) / (spec.bad - spec.good)).coerceIn(0.0, 1.0)
            "range" -> {
                val r = spec.range!!
                when {
                    v < r[1] -> ((v - r[0]) / (r[1] - r[0])).coerceIn(0.0, 1.0)
                    v > r[2] -> ((r[3] - v) / (r[3] - r[2])).coerceIn(0.0, 1.0)
                    else -> 1.0
                }
            }
            else -> null
        }
    }

    private fun fixText(spec: CheckSpec, v: Double): String {
        val tmpl = if (spec.kind == "range") {
            if (v < spec.range!![1]) spec.fixLo else spec.fixHi
        } else spec.fix
        val d = abs(180.0 - v)
        val lo = spec.range?.get(1) ?: 0.0
        val hi = spec.range?.get(2) ?: 0.0
        return tmpl
            .replace("{v0}", String.format(Locale.US, "%.0f", v))
            .replace("{v1}", String.format(Locale.US, "%.1f", v))
            .replace("{v2}", String.format(Locale.US, "%.2f", v))
            .replace("{d0}", String.format(Locale.US, "%.0f", d))
            .replace("{good0}", String.format(Locale.US, "%.0f", spec.good))
            .replace("{good1}", String.format(Locale.US, "%.1f", spec.good))
            .replace("{good2}", String.format(Locale.US, "%.2f", spec.good))
            .replace("{lo0}", String.format(Locale.US, "%.0f", lo))
            .replace("{hi0}", String.format(Locale.US, "%.0f", hi))
            .replace("{lo1}", String.format(Locale.US, "%.1f", lo))
            .replace("{hi1}", String.format(Locale.US, "%.1f", hi))
    }

    fun scoreRep(rep: Rep, metrics: Map<String, Double>, items: List<CheckSpec>): ScoredRep {
        val rows = ArrayList<ScoredItem>()
        var num = 0.0; var den = 0.0
        for (spec in items) {
            val v = metrics[spec.metric]
            val sc = itemScore(v, spec)
            if (sc == null) {
                rows.add(ScoredItem(spec.id, spec.label, spec.at, null, null, null, spec.weight, null))
                continue
            }
            val passed = sc >= PASS
            rows.add(ScoredItem(spec.id, spec.label, spec.at, v, sc, passed, spec.weight, if (passed) null else fixText(spec, v!!)))
            num += spec.weight * sc
            den += spec.weight
        }
        // Coverage floor: if less than half the check weight was actually
        // measured, a renormalized score would be a confident number built
        // on a minority of the checks — report not-measured instead.
        val totalWeight = items.sumOf { it.weight }
        val score = if (den > 0 && totalWeight > 0 && den >= 0.5 * totalWeight) {
            (100.0 * num / den).roundToInt()
        } else null
        val top = rows.filter { it.passed == false }.maxByOrNull { it.weight * (1.0 - (it.score ?: 0.0)) }
        return ScoredRep(rep, metrics, rows, score, top?.fix, top?.id)
    }

    internal fun summarizeSet(scored: List<ScoredRep>): SetSummary {
        if (scored.isEmpty()) return SetSummary(null, null, 0, null, null, null)
        val scores = scored.mapNotNull { it.score }
        val counts = HashMap<String, Int>()
        val labels = HashMap<String, String>()
        val fixes = HashMap<String, String>()
        for (r in scored) {
            for (it in r.items) {
                if (it.passed == false) {
                    counts[it.id] = (counts[it.id] ?: 0) + 1
                    labels[it.id] = it.label
                    fixes.putIfAbsent(it.id, it.fix ?: "")
                }
            }
        }
        val topEntry = counts.maxByOrNull { it.value }
        val repeated = if (topEntry != null && topEntry.value >= maxOf(2, ceil(0.5 * scored.size).toInt())) {
            RepeatedMistake(topEntry.key, labels[topEntry.key]!!, topEntry.value, scored.size, fixes[topEntry.key]!!)
        } else null
        // Indices into the actual rep list (1-based), skipping null-score
        // reps — not positions within the compacted non-null score list.
        val best = scored.indices.filter { scored[it].score != null }
            .maxByOrNull { scored[it].score!! }?.plus(1)
        val worst = scored.indices.filter { scored[it].score != null }
            .minByOrNull { scored[it].score!! }?.plus(1)
        val avg = if (scores.isNotEmpty()) scores.average().roundToInt() else null
        val fixFirst = repeated?.exampleFix ?: scored.firstNotNullOfOrNull { it.topFix }
        val peakSpeeds = scored.mapNotNull { r ->
            r.metrics["peak_speed_ms"]?.takeIf { it.isFinite() && it > 0.0 }
        }
        val velocityLossPct = if (peakSpeeds.size >= 2) {
            val first = peakSpeeds.first()
            val last = peakSpeeds.last()
            (((first - last) / first) * 100.0).coerceIn(-100.0, 100.0)
        } else null
        val scoreTrendDelta = if (scores.size >= 2) scores.last() - scores.first() else null
        return SetSummary(avg, repeated, scored.size, best, worst, fixFirst, velocityLossPct, scoreTrendDelta)
    }

    private fun qualityWarnings(
        tr: PoseTrack, minConf: Double, side: String, view: String,
        preset: ExercisePreset, nReps: Int, calib: Calibration,
        visFracs: Map<String, Double>, yawErrDeg: Double
    ): List<String> {
        val warnings = ArrayList<String>()
        val missingReq = preset.requiredJoints.filter { (visFracs[it] ?: 0.0) < JOINT_VISIBLE_MIN_FRAC }
        if (missingReq.isNotEmpty()) {
            warnings.add("Required joint(s) missing for ${preset.label.lowercase()}: ${missingReq.joinToString(", ")}. Step back or re-angle the camera.")
        }

        val reqIds = preset.requiredJoints.map { KP.sideJoint(side, it) }
        if (reqIds.isNotEmpty() && tr.size > 0) {
            var goodCount = 0
            for (t in 0 until tr.size) {
                if (tr.valid[t] && reqIds.all { tr.conf[t][it] >= minConf }) goodCount++
            }
            val frac = goodCount.toDouble() / tr.size
            if (frac < 0.9) {
                warnings.add("Tracking was unreliable on ${((1.0 - frac) * 100).roundToInt()}% of frames.")
            }
        }

        if (calib.method == "torso_fallback") {
            warnings.add("Legs/ankles cropped out; calibrated from torso length (cm/speed approximate).")
        } else if (calib.method == "upper_arm_fallback") {
            warnings.add("Calibrated from upper-arm length fallback (cm/speed approximate).")
        }
        if (yawErrDeg.isFinite()) {
            if (yawErrDeg > 25.0) {
                warnings.add("Camera is ~${yawErrDeg.roundToInt()}° off ${preset.view} view (limit ~25°). Re-film squarer for accurate checks.")
            }
        } else if (view != preset.view) {
            warnings.add("Camera looks $view, but ${preset.label.lowercase()} is best filmed from the ${preset.view}.")
        }
        if (nReps < 2) {
            warnings.add("Fewer than 2 reps detected. Check exercise selection and full set visibility.")
        }
        return warnings
    }
}
