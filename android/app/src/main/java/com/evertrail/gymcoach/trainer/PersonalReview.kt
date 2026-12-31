package com.evertrail.gymcoach.trainer

import com.evertrail.gymcoach.profile.BodyProfile
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

internal enum class Movement(val liftByBending: Boolean = false) {
    SQUAT, HINGE, BENCH, PRESS, MACHINE_PRESS, PUSH_UP, ROW(true), CURL(true), PULL(true);

    val joints get() = when (this) {
        SQUAT -> listOf("hip", "knee", "ank")
        HINGE -> listOf("sho", "hip", "knee")
        else -> listOf("sho", "elb", "wri")
    }
}

/** Within-set comparisons. No reference standard, pass/fail decision or form score. */
internal object PersonalReview {
    fun movement(slug: String?): Movement? = when (slug) {
        "barbell-back-squat", "front-squat", "goblet-squat" -> Movement.SQUAT
        "conventional-deadlift", "romanian-deadlift", "trap-bar-deadlift" -> Movement.HINGE
        "barbell-bench-press", "incline-barbell-bench-press",
        "dumbbell-bench-press", "incline-dumbbell-press" -> Movement.BENCH
        "overhead-press", "dumbbell-shoulder-press" -> Movement.PRESS
        "machine-chest-press" -> Movement.MACHINE_PRESS
        "push-up" -> Movement.PUSH_UP
        "barbell-bent-over-row", "t-bar-row" -> Movement.ROW
        "barbell-curl", "dumbbell-curl", "hammer-curl", "cable-curl" -> Movement.CURL
        "pull-up", "lat-pulldown" -> Movement.PULL
        else -> null
    }

    fun setupTip(slug: String) = when (movement(slug)) {
        Movement.SQUAT, Movement.HINGE, Movement.ROW ->
            "Film from the side for torso motion and back outline. Use MediaPipe on CPU and keep your face and back visible."
        Movement.BENCH, Movement.PRESS ->
            "Film from the side for wrist travel or from the front for left–right differences. Keep wrists, elbows and hips visible."
        Movement.PUSH_UP -> "Film from the side with shoulders, hips and ankles in view."
        Movement.CURL -> "Film from the side for upper arm motion. Each rep follows one arm, including alternating curls."
        else -> "Keep shoulders, elbows and wrists visible for the whole set."
    }

    fun analyze(
        cleaned: PoseTrack, slug: String, heightCm: Double, minConf: Double,
        profile: BodyProfile?, selectedView: String?
    ): WorkoutResult {
        val move = requireNotNull(movement(slug)) { "Rep comparison is unavailable for this exercise." }
        val calibration = CalibrateAndIdentify.calibrate(cleaned, heightCm, minConf, profile)
        val (tr, outliers) = if (profile == null) cleaned to 0 else
            CleaningAndAngles.sanitizeWithProfile(cleaned, profile, calibration.cmPerPx, minConf = minConf)
        val declared = CameraViews.normalize(selectedView)
        val view = CleaningAndAngles.viewCheck(tr).first
        val matched = declared == null || declared == view
        val joints = move.joints
        val side = CleaningAndAngles.pickSide(tr, joints.last(), joints, minConf)
        val ids = joints.map { KP.sideJoint(side, it) }
        val angle = CleaningAndAngles.jointAngleIdx(tr, ids[0], ids[1], ids[2])
        val fps = tr.meta.fps
        val warnings = mutableListOf<String>()
        val sideOn = matched && view == CameraViews.SIDE
        val frontOn = matched && view == CameraViews.FRONT
        val legLift = move == Movement.SQUAT || move == Movement.HINGE
        if (!matched || (!sideOn && !frontOn) || (legLift && !sideOn)) {
            warnings.add("Camera angle limits the comparison. ${setupTip(slug)}")
        }
        fun visible(t: Int) = ids.all { tr.observed(t, it, minConf) }
        // Count full angle cycles on one side only. An interpolated turn cannot prove a rep.
        val cycles = Motion.findReps(angle, fps, "auto", minRangeCm = 30.0, minGapS = 0.8)
        val counts = cycles.filter { Motion.hasCoverage(it, fps, ::visible) }
        if (counts.size < cycles.size) warnings.add("Skipped ${cycles.size - counts.size} cycles with gaps in tracking.")
        if (counts.isEmpty()) warnings.add("Keep the moving joints in frame for a full bend and return. ${setupTip(slug)}")
        val series = ReviewSeries(tr, move, side, angle, sideOn, frontOn, maxOf(0.45, minConf))
        val reps = counts.map { series.measure(it, ids) }
        val measured = reps.filter { it.trackingNote == null }
        val observations = mutableListOf<CoachingObservation>()
        if (measured.isNotEmpty()) {
            val sideLabel = if (side == "l") "left" else "right"
            val motion = median(measured, "range_deg")?.let { "Median ${series.joint} travel was ${it.roundToInt()}°. " }.orEmpty()
            val timing = "Typical lift ${seconds(median(measured, "lift_s")!!)}, return ${seconds(median(measured, "return_s")!!)}."
            val extra = if (move == Movement.BENCH) {
                val bent = median(measured, "bent_deg")
                val open = median(measured, "open_deg")
                val angles = if (bent != null && open != null)
                    " Typical elbow angle went from ${bent.roundToInt()}° at the bottom to ${open.roundToInt()}° at extension." else ""
                "$angles Wrist and hip motion can't establish bar path or bench contact."
            } else ""
            observations.add(CoachingObservation("movement", "Rep measurements · $sideLabel side",
                "$motion$timing$extra"))
            observations.addAll(comparisons(reps))
            if (move == Movement.BENCH && frontOn && measured.none { "elbow_gap_deg" in it.metrics }) {
                warnings.add("Couldn't compare the two arms. Keep both elbows, shoulders and wrists in view.")
            }
            if (measured.size < 3) warnings.add("Film at least three clearly tracked reps to compare later reps with the first two.")
        }
        val result = WorkoutResult(
            exercise = slug, label = slug.replace('-', ' ').uppercase(Locale.US), view = view, side = side,
            calibration = calibration, reps = reps, summary = SetSummary(null, null, reps.size, null, null, null),
            warnings = warnings.distinct(), fps = fps, track = tr, profileUsed = profile != null,
            sanitizedOutliers = outliers, analysisType = AnalysisTypes.REVIEW, selectedView = declared,
            observations = observations
        )
        return BackOutline.attach(result)
    }

    private fun seconds(value: Double) = String.format(Locale.US, "%.1f s", value)
    private fun median(reps: List<ScoredRep>, key: String): Double? =
        CleaningAndAngles.nanMedian(reps.mapNotNull { it.metrics[key] }.toDoubleArray()).takeIf { it.isFinite() }

    // Noise margins for surfacing changes within a set, never exercise standards.
    private data class Comparison(val metric: String, val title: String, val margin: Double, val cue: String)
    private val checks = listOf(
        Comparison("range_deg", "Joint travel", 12.0, "Compare the bend and finish with your first two reps."),
        Comparison("open_deg", "Extension", 12.0, "Compare how far you straighten at the open position."),
        Comparison("torso_lean_deg", "Torso lean", 10.0, "Compare your torso angle at the same point in each rep."),
        Comparison("torso_shift_deg", "Torso movement", 10.0, "Watch for a change in how much you rock during the lift."),
        Comparison("arm_travel_deg", "Upper arm travel", 12.0, "Watch how far your elbows move relative to your torso."),
        Comparison("body_line_deg", "Body alignment", 10.0, "Compare the line through your shoulders, hips and ankles."),
        Comparison("wrist_tilt_deg", "Forearm tilt", 10.0, "Review your wrist position over the elbow at the bottom."),
        Comparison("wrist_travel_pct", "Horizontal wrist travel", 10.0, "Compare your wrist path relative to the shoulder."),
        Comparison("hip_rise_pct", "Hip movement", 6.0, "Replay your setup and check for a change in hip height."),
        Comparison("elbow_gap_deg", "Left–right elbow gap", 12.0, "Check whether both arms move together."),
        Comparison("return_s", "Return time", 0.35, "Try matching the return rhythm of your first two reps."),
        Comparison("lift_s", "Lifting time", 0.35, "Compare lifting speed across the set.")
    )

    private fun comparisons(reps: List<ScoredRep>): List<CoachingObservation> {
        val tracked = reps.withIndex().filter { it.value.trackingNote == null }
        if (tracked.size < 3) return emptyList()
        val first = tracked[0]
        val second = tracked[1]
        val changes = checks.mapNotNull { rule ->
            val a = first.value.metrics[rule.metric] ?: return@mapNotNull null
            val b = second.value.metrics[rule.metric] ?: return@mapNotNull null
            val base = (a + b) / 2
            val timing = rule.metric.endsWith("_s")
            val margin = if (timing) maxOf(rule.margin, base * 0.3) else rule.margin
            if (abs(a - b) >= margin) return@mapNotNull null
            val later = tracked.drop(2).mapNotNull { rep ->
                rep.value.metrics[rule.metric]?.let { rep.index to it }
            }.maxByOrNull { abs(it.second - base) } ?: return@mapNotNull null
            val strength = abs(later.second - base) / margin
            if (strength < 1.0) return@mapNotNull null
            fun format(v: Double) = when {
                timing -> seconds(v)
                rule.metric.endsWith("_pct") -> "${v.roundToInt()}% of torso length"
                else -> "${v.roundToInt()}°"
            }
            val text = "Rep ${later.first + 1} measured ${format(later.second)}. Reps ${first.index + 1} and " +
                "${second.index + 1} averaged ${format(base)}. ${rule.cue}"
            strength to CoachingObservation(rule.metric, rule.title, text, later.first + 1)
        }
        return changes.sortedByDescending { it.first }.take(2).map { it.second }
    }
}

/** Phase measurements in image space. Secondary joints must independently pass coverage. */
private class ReviewSeries(
    val tr: PoseTrack, val move: Movement, side: String, val angles: DoubleArray,
    val sideOn: Boolean, val frontOn: Boolean, val confidence: Double
) {
    val joint = when (move) {
        Movement.SQUAT -> "knee"
        Movement.HINGE -> "hip"
        else -> "elbow"
    }
    private val shoulder = KP.sideJoint(side, "sho")
    private val elbow = KP.sideJoint(side, "elb")
    private val wrist = KP.sideJoint(side, "wri")
    private val hip = KP.sideJoint(side, "hip")
    private val ankle = KP.sideJoint(side, "ank")
    private val opposite = if (side == "l") "r" else "l"
    private val otherElbow = if (frontOn && joint == "elbow" && move != Movement.CURL)
        CleaningAndAngles.jointAngle(tr, opposite, "sho", "elb", "wri") else null
    private val arm = if (move == Movement.CURL) CleaningAndAngles.jointAngle(tr, side, "hip", "sho", "elb") else null
    private val line = if (move == Movement.PUSH_UP) CleaningAndAngles.signedBodyLineDevDeg(tr, side) else null

    fun measure(rep: Rep, primary: List<Int>): ScoredRep {
        val fps = tr.meta.fps
        fun tracked(joints: List<Int>) = Motion.hasCoverage(rep, fps) { t ->
            joints.all { tr.observed(t, it, confidence) }
        }
        if (!tracked(primary)) return ScoredRep(rep, emptyMap(), emptyList(), null, null, null,
            "Rep counted. Tracking was too weak for a comparison.")
        val items = mutableListOf<ScoredItem>()
        fun add(id: String, label: String, value: Double) {
            if (value.isFinite()) items.add(ScoredItem(id, label, "rep", value, null, null, 0.0, null))
        }
        val startsOpen = rep.start == "top"
        val liftFirst = move.liftByBending == startsOpen
        val first = (rep.tMid - rep.t0) / fps
        val second = (rep.t1 - rep.tMid) / fps
        add("lift_s", "Lift (s)", if (liftFirst) first else second)
        add("return_s", "Return (s)", if (liftFirst) second else first)
        val bent = if (startsOpen) rep.tMid else if (move.liftByBending) rep.t1 else rep.t0
        val open = if (!startsOpen) rep.tMid else if (move.liftByBending) rep.t0 else rep.t1
        // At a phase, only include real observations close to that phase.
        fun phase(center: Int, joints: List<Int>, value: (Int) -> Double): Double {
            val radius = maxOf(1, (0.10 * fps).roundToInt())
            val frames = maxOf(rep.t0, center - radius)..minOf(rep.t1, center + radius)
            val values = frames.filter { t -> joints.all { tr.observed(t, it, confidence) } }
                .map(value).filter { it.isFinite() }
            return if (values.size < 2) Double.NaN else CleaningAndAngles.nanMedian(values.toDoubleArray())
        }
        if (sideOn || (frontOn && joint == "elbow")) {
            val high = phase(open, primary) { angles[it] }
            val low = phase(bent, primary) { angles[it] }
            val name = joint.replaceFirstChar { it.uppercaseChar() }
            add("range_deg", "$name travel (°)", high - low)
            add("open_deg", "$name at extension (°)", high)
            add("bent_deg", "$name at bend (°)", low)
        }
        if (otherElbow != null) {
            val both = primary + move.joints.map { KP.sideJoint(opposite, it) }
            if (tracked(both)) {
                val gaps = (rep.t0..rep.t1).filter { t -> both.all { tr.observed(t, it, confidence) } }
                    .map { abs(angles[it] - otherElbow[it]) }
                add("elbow_gap_deg", "Typical elbow gap (°)", CleaningAndAngles.nanMedian(gaps.toDoubleArray()))
            }
        }
        val torso = listOf(shoulder, hip)
        fun dx(t: Int, j: Int) = tr.x[t][j] - tr.x[t][shoulder]
        fun dy(t: Int, j: Int) = tr.y[t][j] - tr.y[t][shoulder]
        if (sideOn && (move == Movement.BENCH || move == Movement.PRESS)) {
            add("wrist_tilt_deg", "Forearm tilt at bottom (°)", phase(bent, primary) { t ->
                Math.toDegrees(atan2(abs(dx(t, wrist) - dx(t, elbow)), abs(dy(t, wrist) - dy(t, elbow))))
            })
            val all = primary + hip
            if (tracked(all)) {
                val scale = phase(open, all) { hypot(dx(it, hip), dy(it, hip)) }
                if (scale >= 40.0) {
                    val shift = phase(open, all) { dx(it, wrist) } - phase(bent, all) { dx(it, wrist) }
                    add("wrist_travel_pct", "Wrist shift (% torso)", 100 * abs(shift) / scale)
                    if (move == Movement.BENCH) {
                        val rise = phase(rep.t0, all) { dy(it, hip) } - phase(rep.tMid, all) { dy(it, hip) }
                        add("hip_rise_pct", "Hip rise at turn (% torso)", 100 * rise / scale)
                    }
                }
            }
        }
        if (sideOn && move != Movement.BENCH && tracked(torso)) {
            fun lean(t: Int) = Math.toDegrees(atan2(abs(dx(t, hip)), dy(t, hip)))
            val bentLean = phase(bent, torso, ::lean)
            if (move != Movement.PUSH_UP) {
                add("torso_lean_deg", "Torso lean at bend (°)", bentLean)
                add("torso_shift_deg", "Torso angle change (°)", abs(bentLean - phase(open, torso, ::lean)))
            }
            if (arm != null) {
                val ids = torso + elbow
                if (tracked(ids)) add("arm_travel_deg", "Upper arm travel (°)",
                    abs(phase(bent, ids) { arm[it] } - phase(open, ids) { arm[it] }))
            }
            if (line != null && tracked(torso + ankle)) add("body_line_deg", "Body line deviation (°)",
                phase(bent, torso + ankle) { abs(line[it]) })
        }
        return ScoredRep(rep, items.associate { it.id to it.value!! }, items, null, null, null)
    }
}
