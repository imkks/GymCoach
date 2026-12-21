package com.evertrail.gymcoach.trainer

import com.evertrail.gymcoach.profile.BodyProfile
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object Exercises {

    val CURL = listOf(
        CheckSpec("extension", "Full extension at bottom", "elbow_max_deg", "ge", "start", 1.0, good = 160.0, bad = 135.0,
            fix = "Straighten your arm fully at the bottom: {v0} deg, aim for {good0}+"),
        CheckSpec("full_curl", "Full curl at top", "elbow_min_deg", "le", "mid", 1.0, good = 50.0, bad = 80.0,
            fix = "Curl higher: elbow at {v0} deg, aim for {good0} or less"),
        CheckSpec("elbow_pinned", "Elbow pinned", "elbow_travel_cm", "le", "end", 1.5, good = 5.0, bad = 15.0,
            fix = "Pin your elbow to your side: it drifted {v0} cm, keep it under {good0}"),
        CheckSpec("no_swing", "No torso swing", "lean_change_max_deg", "le", "end", 1.5, good = 4.0, bad = 12.0,
            fix = "Stop swinging: torso moved {v0} deg, keep it under {good0}"),
        CheckSpec("shoulder_down", "Shoulder stays down", "shoulder_rise_cm", "le", "mid", 1.0, good = 1.5, bad = 5.0,
            fix = "Keep your shoulder down: it rose {v1} cm, keep it under {good1}"),
        CheckSpec("lift_time", "Lift time", "lift_s", "range", "mid", 0.5, range = doubleArrayOf(0.3, 0.8, 2.5, 4.0),
            fixLo = "Lift under control: {v1} s up, aim for {lo1} to {hi1}",
            fixHi = "Lift a bit faster: {v1} s up, aim for {lo1} to {hi1}"),
        CheckSpec("squeeze", "Squeeze at top", "top_hold_s", "ge", "mid", 0.5, good = 0.6, bad = 0.2,
            fix = "Squeeze at the top: hold {v1} s, aim for {good1}"),
        CheckSpec("lower_time", "Lowering time", "lower_s", "ge", "end", 0.75, good = 1.6, bad = 0.7,
            fix = "Lower slower: {v1} s down, aim for {good1} s")
    )

    val SQUAT = listOf(
        CheckSpec("depth", "Depth", "hip_below_knee_cm", "ge", "mid", 2.0, good = 0.0, bad = -10.0,
            fix = "Go deeper: hips {v0} cm vs knees, aim for 0 or below"),
        CheckSpec("torso", "Torso angle", "lean_max_deg", "le", "mid", 1.5, good = 45.0, bad = 70.0,
            fix = "Keep your chest up: torso leaned {v0} deg, keep it under {good0}"),
        CheckSpec("knee_bend", "Knee bend", "knee_min_deg", "le", "mid", 1.0, good = 100.0, bad = 140.0,
            fix = "Bend your knees more: {v0} deg at the bottom, aim for {good0}"),
        CheckSpec("lockout", "Full lockout", "knee_max_deg", "ge", "end", 1.0, good = 165.0, bad = 145.0,
            fix = "Stand all the way up at the top: knees at {v0} deg, aim for {good0}+"),
        CheckSpec("heels_planted", "Heels planted", "heel_rise_cm", "le", "mid", 1.0, good = 2.5, bad = 7.0,
            fix = "Keep your heels planted: they rose {v1} cm, keep under {good1}"),
        CheckSpec("descent", "Controlled descent", "lower_s", "ge", "mid", 1.0, good = 1.5, bad = 0.6,
            fix = "Lower slower: {v1} s down, aim for {good1} s"),
        CheckSpec("ascent", "Ascent time", "lift_s", "range", "end", 0.5, range = doubleArrayOf(0.3, 0.6, 2.5, 4.0),
            fixLo = "Stand up under control: {v1} s, aim for {lo1} to {hi1}",
            fixHi = "Drive up faster: {v1} s, aim for {lo1} to {hi1}")
    )

    val SQUAT_FRONT = listOf(
        CheckSpec("knees_track", "Knees track over feet", "knee_valgus_cm", "le", "mid", 2.0, good = 1.5, bad = 5.0,
            fix = "Push your knees out: they caved in {v1} cm, keep it under {good1}"),
        CheckSpec("level_hips", "Hips level", "hip_tilt_max_deg", "le", "mid", 1.0, good = 4.0, bad = 10.0,
            fix = "Keep your hips level: they tilted {v0} deg, keep it under {good0}"),
        CheckSpec("level_shoulders", "Shoulders level", "sho_tilt_max_deg", "le", "mid", 1.0, good = 4.0, bad = 10.0,
            fix = "Keep your shoulders level: they tilted {v0} deg, keep it under {good0}"),
        CheckSpec("depth", "Depth", "hip_below_knee_cm", "ge", "mid", 1.5, good = -3.0, bad = -15.0,
            fix = "Go deeper: hips {v0} cm vs knees, aim for {good0} or below"),
        CheckSpec("descent", "Controlled descent", "lower_s", "ge", "mid", 1.0, good = 1.5, bad = 0.6,
            fix = "Lower slower: {v1} s down, aim for {good1} s")
    )

    val PUSHUP = listOf(
        CheckSpec("depth", "Chest depth", "elbow_min_deg", "le", "mid", 2.0, good = 90.0, bad = 120.0,
            fix = "Go lower: elbows at {v0} deg, aim for {good0} or less"),
        CheckSpec("lockout", "Full lockout", "elbow_max_deg", "ge", "start", 1.0, good = 165.0, bad = 145.0,
            fix = "Fully straighten your arms at the top: {v0} deg, aim for {good0}+"),
        CheckSpec("body_line", "Straight body line", "body_line_signed_deg", "range", "end", 2.0,
            range = doubleArrayOf(-25.0, -12.0, 12.0, 25.0),
            fixLo = "Lower your hips (piking {v0} deg): keep your body in one straight line",
            fixHi = "Brace your core (hips sagging {v0} deg): keep your body in one straight line"),
        CheckSpec("descent", "Controlled descent", "lower_s", "ge", "mid", 1.0, good = 1.0, bad = 0.4,
            fix = "Lower slower: {v1} s down, aim for {good1} s"),
        CheckSpec("press_time", "Press time", "lift_s", "range", "end", 0.5, range = doubleArrayOf(0.2, 0.5, 2.0, 3.5),
            fixLo = "Press up under control: {v1} s, aim for {lo1} to {hi1}",
            fixHi = "Press up faster: {v1} s, aim for {lo1} to {hi1}")
    )

    val PRESS = listOf(
        CheckSpec("lockout", "Full lockout", "elbow_max_deg", "ge", "mid", 2.0, good = 165.0, bad = 145.0,
            fix = "Press all the way up: elbows at {v0} deg, aim for {good0}+"),
        CheckSpec("start_rack", "Starting position", "elbow_min_deg", "le", "start", 1.0, good = 80.0, bad = 110.0,
            fix = "Start with weight at shoulder height: elbows at {v0} deg, aim for {good0} or less"),
        CheckSpec("no_lean_back", "No leaning back", "lean_change_max_deg", "le", "end", 1.5, good = 5.0, bad = 15.0,
            fix = "Stay tall: you leaned {v0} deg, keep it under {good0}"),
        CheckSpec("no_leg_drive", "Legs stay still", "knee_min_deg", "ge", "end", 1.0, good = 165.0, bad = 145.0,
            fix = "Keep your legs still: knees bent to {v0} deg, aim for {good0}+"),
        CheckSpec("press_time", "Press time", "lift_s", "range", "mid", 0.5, range = doubleArrayOf(0.3, 0.7, 2.5, 4.0),
            fixLo = "Press under control: {v1} s, aim for {lo1} to {hi1}",
            fixHi = "Press a bit faster: {v1} s, aim for {lo1} to {hi1}"),
        CheckSpec("lower_time", "Lowering time", "lower_s", "ge", "end", 1.0, good = 1.5, bad = 0.7,
            fix = "Lower slower: {v1} s down, aim for {good1} s")
    )

    val DEADLIFT = listOf(
        CheckSpec("lockout", "Full lockout", "hip_angle_max_deg", "ge", "mid", 1.5, good = 170.0, bad = 150.0,
            fix = "Stand all the way up: hips open to {v0} deg, aim for {good0}+"),
        CheckSpec("hinge_depth", "Hinge depth", "hip_angle_min_deg", "le", "start", 1.0, good = 105.0, bad = 140.0,
            fix = "Hinge deeper at the hips: min hip angle {v0} deg, aim for {good0} or less"),
        CheckSpec("hips_shoot", "Hips and chest rise together", "hip_rise_lead_s", "le", "mid", 2.0, good = 0.15, bad = 0.5,
            fix = "Your hips shot up {v2} s before your shoulders: push the floor away, keep it under {good2} s"),
        CheckSpec("straight_arms", "Arms stay straight", "elbow_min_deg", "ge", "end", 1.0, good = 165.0, bad = 140.0,
            fix = "Keep your arms straight: elbows bent to {v0} deg, aim for {good0}+"),
        CheckSpec("bar_close", "Bar close to the legs", "bar_ankle_dx_cm", "le", "end", 1.5, good = 12.0, bad = 25.0,
            fix = "Keep the bar closer to your legs: it drifted {v0} cm from your feet, keep it under {good0}"),
        CheckSpec("lift_time", "Lift time", "lift_s", "range", "mid", 0.5, range = doubleArrayOf(0.4, 0.8, 3.0, 5.0),
            fixLo = "Lift under control: {v1} s up, aim for {lo1} to {hi1}",
            fixHi = "Lift a bit faster: {v1} s up, aim for {lo1} to {hi1}"),
        CheckSpec("lower_time", "Controlled lowering", "lower_s", "ge", "end", 1.0, good = 1.5, bad = 0.7,
            fix = "Lower under control: {v1} s down, aim for {good1} s")
    )

    val ROW = listOf(
        CheckSpec("hinge", "Hinge angle held", "lean_med_deg", "range", "start", 1.0, range = doubleArrayOf(20.0, 35.0, 75.0, 85.0),
            fixLo = "Hinge forward more: torso at {v0} deg, aim for {lo0} to {hi0}",
            fixHi = "Stand a bit taller: torso at {v0} deg, aim for {lo0} to {hi0}"),
        CheckSpec("no_swing", "No torso swing", "lean_change_max_deg", "le", "end", 1.5, good = 6.0, bad = 15.0,
            fix = "Stop heaving: torso moved {v0} deg, keep it under {good0}"),
        CheckSpec("full_stretch", "Full stretch at the bottom", "elbow_max_deg", "ge", "start", 1.0, good = 160.0, bad = 135.0,
            fix = "Let your arms fully straighten at the bottom: {v0} deg, aim for {good0}+"),
        CheckSpec("pull_high", "Elbow pulled back", "elbow_min_deg", "le", "mid", 1.5, good = 90.0, bad = 125.0,
            fix = "Pull your elbow further back: {v0} deg, aim for {good0} or less"),
        CheckSpec("squeeze", "Squeeze at the top", "top_hold_s", "ge", "mid", 0.5, good = 0.4, bad = 0.1,
            fix = "Squeeze at the top: hold {v1} s, aim for {good1}"),
        CheckSpec("lower_time", "Controlled lowering", "lower_s", "ge", "end", 1.0, good = 1.5, bad = 0.7,
            fix = "Lower slower: {v1} s down, aim for {good1} s")
    )

    val PULLUP = listOf(
        CheckSpec("dead_hang", "Full hang at the bottom", "elbow_max_deg", "ge", "start", 1.0, good = 165.0, bad = 140.0,
            fix = "Hang with straight arms at the bottom: {v0} deg, aim for {good0}+"),
        CheckSpec("chin_over", "Chin over the bar", "nose_above_wrist_cm", "ge", "mid", 2.0, good = 0.0, bad = -15.0,
            fix = "Pull higher: your nose got to {v0} cm vs your hands, aim for 0 or above"),
        CheckSpec("no_kip", "No kipping", "hip_move_cm", "le", "end", 1.5, good = 10.0, bad = 25.0,
            fix = "Stop swinging: hips moved {v0} cm, keep it under {good0}"),
        CheckSpec("no_swing", "Body stays vertical", "lean_change_max_deg", "le", "end", 1.0, good = 8.0, bad = 20.0,
            fix = "Keep your body still: it swung {v0} deg, keep it under {good0}"),
        CheckSpec("lift_time", "Pull time", "lift_s", "range", "mid", 0.5, range = doubleArrayOf(0.3, 0.7, 3.0, 5.0),
            fixLo = "Pull under control: {v1} s, aim for {lo1} to {hi1}",
            fixHi = "Pull a bit faster: {v1} s, aim for {lo1} to {hi1}"),
        CheckSpec("lower_time", "Controlled lowering", "lower_s", "ge", "end", 0.75, good = 1.5, bad = 0.7,
            fix = "Lower slower: {v1} s down, aim for {good1} s")
    )

    val LUNGE = listOf(
        CheckSpec("depth", "Depth", "knee_min_any_deg", "le", "mid", 2.0, good = 100.0, bad = 130.0,
            fix = "Go lower: front knee at {v0} deg, aim for {good0} or less"),
        CheckSpec("upright", "Upright torso", "lean_max_deg", "le", "mid", 1.5, good = 20.0, bad = 40.0,
            fix = "Stay tall: torso leaned {v0} deg, keep it under {good0}"),
        CheckSpec("steady", "Steady, no lurching", "hip_move_cm", "le", "end", 1.0, good = 10.0, bad = 25.0,
            fix = "Stay steady: hips drifted {v0} cm sideways, keep it under {good0}"),
        CheckSpec("descent", "Controlled descent", "lower_s", "ge", "mid", 1.0, good = 1.2, bad = 0.5,
            fix = "Lower slower: {v1} s down, aim for {good1} s"),
        CheckSpec("ascent", "Ascent time", "lift_s", "range", "end", 0.5, range = doubleArrayOf(0.3, 0.6, 2.5, 4.0),
            fixLo = "Stand up under control: {v1} s, aim for {lo1} to {hi1}",
            fixHi = "Drive up faster: {v1} s, aim for {lo1} to {hi1}")
    )

    val LATERAL_RAISE = listOf(
        CheckSpec("height", "Raise to shoulder height", "wrist_above_shoulder_cm", "range", "mid", 1.5,
            range = doubleArrayOf(-15.0, -5.0, 8.0, 20.0),
            fixLo = "Raise higher: hands reached {v0} cm vs your shoulders, aim for {lo0} to {hi0}",
            fixHi = "Do not go above shoulder height: {v0} cm, aim for {lo0} to {hi0}"),
        CheckSpec("soft_elbows", "Arms nearly straight", "elbow_min_deg", "ge", "end", 1.0, good = 150.0, bad = 115.0,
            fix = "Keep your arms longer: elbows bent to {v0} deg, aim for {good0}+"),
        CheckSpec("no_shrug", "Shoulders stay down", "shoulder_rise_cm", "le", "mid", 1.0, good = 2.0, bad = 6.0,
            fix = "Keep your shoulders down: they rose {v1} cm, keep it under {good1}"),
        CheckSpec("no_swing", "No body swing", "lean_change_max_deg", "le", "end", 1.5, good = 4.0, bad = 12.0,
            fix = "Stop swinging: body moved {v0} deg, keep it under {good0}"),
        CheckSpec("lift_time", "Raise time", "lift_s", "range", "mid", 0.5, range = doubleArrayOf(0.3, 0.8, 2.5, 4.0),
            fixLo = "Raise under control: {v1} s, aim for {lo1} to {hi1}",
            fixHi = "Raise a bit faster: {v1} s, aim for {lo1} to {hi1}"),
        CheckSpec("symmetry", "Left/right symmetry", "wrist_symmetry_cm", "le", "mid", 1.0, good = 5.0, bad = 14.0,
            fix = "Keep both arms level: left/right differed by {v0} cm, keep under {good0}"),
        CheckSpec("lower_time", "Controlled lowering", "lower_s", "ge", "end", 0.75, good = 1.6, bad = 0.7,
            fix = "Lower slower: {v1} s down, aim for {good1} s")
    )

    val BENCH = listOf(
        CheckSpec("depth", "Bottom chest touch", "elbow_min_deg", "le", "mid", 2.0, good = 90.0, bad = 120.0,
            fix = "Lower closer to your chest: elbows at {v0} deg, aim for {good0} or less"),
        CheckSpec("lockout", "Full lockout", "elbow_max_deg", "ge", "start", 1.5, good = 165.0, bad = 145.0,
            fix = "Lock out smoothly at the top: elbows at {v0} deg, aim for {good0}+"),
        CheckSpec("descent", "Controlled descent", "lower_s", "ge", "mid", 1.0, good = 1.4, bad = 0.6,
            fix = "Lower slower: {v1} s down, aim for {good1} s"),
        CheckSpec("press_time", "Press time", "lift_s", "range", "end", 0.5, range = doubleArrayOf(0.25, 0.5, 2.5, 4.0),
            fixLo = "Press under control: {v1} s, aim for {lo1} to {hi1}",
            fixHi = "Drive up a bit faster: {v1} s, aim for {lo1} to {hi1}")
    )

    val RDL = listOf(
        CheckSpec("hinge_depth", "Hinge depth", "hip_angle_min_deg", "le", "mid", 2.0, good = 100.0, bad = 135.0,
            fix = "Push your hips further back: hip angle {v0} deg, aim for {good0} or less"),
        CheckSpec("lockout", "Full hip extension", "hip_angle_max_deg", "ge", "end", 1.5, good = 168.0, bad = 148.0,
            fix = "Stand tall to lockout: hips at {v0} deg, aim for {good0}+"),
        CheckSpec("bar_close", "Bar close to legs", "bar_ankle_dx_cm", "le", "mid", 1.5, good = 12.0, bad = 24.0,
            fix = "Keep the bar close to your legs: drifted {v0} cm, keep under {good0}"),
        CheckSpec("soft_knees", "Soft knee bend", "knee_min_deg", "range", "mid", 1.0, range = doubleArrayOf(125.0, 145.0, 175.0, 180.0),
            fixLo = "Keep knees less bent (more hinge): {v0} deg, aim for {lo0} to {hi0}",
            fixHi = "Keep a slight soft bend in knees: {v0} deg"),
        CheckSpec("lower_time", "Controlled lowering", "lower_s", "ge", "mid", 1.0, good = 2.0, bad = 0.8,
            fix = "Lower slower: {v1} s down, aim for {good1} s")
    )

    val HIP_THRUST = listOf(
        CheckSpec("extension", "Full hip lockout", "hip_angle_max_deg", "ge", "mid", 2.0, good = 172.0, bad = 148.0,
            fix = "Drive hips higher: {v0} deg at top, aim for {good0}+"),
        CheckSpec("squeeze", "Pause at top", "top_hold_s", "ge", "mid", 1.0, good = 0.6, bad = 0.15,
            fix = "Pause and squeeze glutes at top: {v1} s, aim for {good1} s"),
        CheckSpec("lower_time", "Controlled lowering", "lower_s", "ge", "end", 1.0, good = 1.4, bad = 0.6,
            fix = "Lower slower: {v1} s down, aim for {good1} s"),
        CheckSpec("lift_time", "Drive time", "lift_s", "range", "mid", 0.5, range = doubleArrayOf(0.25, 0.5, 2.2, 3.5),
            fixLo = "Drive up under control: {v1} s",
            fixHi = "Drive up faster: {v1} s")
    )

    val LAT_PULLDOWN = listOf(
        CheckSpec("stretch", "Full stretch at top", "elbow_max_deg", "ge", "start", 1.5, good = 160.0, bad = 135.0,
            fix = "Let arms lengthen at top: {v0} deg, aim for {good0}+"),
        CheckSpec("pull_depth", "Full pull depth", "elbow_min_deg", "le", "mid", 2.0, good = 85.0, bad = 120.0,
            fix = "Pull elbows lower: {v0} deg, aim for {good0} or less"),
        CheckSpec("no_swing", "Minimal torso lean", "lean_change_max_deg", "le", "end", 1.5, good = 10.0, bad = 22.0,
            fix = "Stop swinging back: torso moved {v0} deg, keep under {good0}"),
        CheckSpec("return_time", "Controlled return", "lower_s", "ge", "end", 1.0, good = 1.6, bad = 0.7,
            fix = "Control the bar up: {v1} s, aim for {good1} s")
    )

    val TRICEP_PUSHDOWN = listOf(
        CheckSpec("lockout", "Full lockout", "elbow_max_deg", "ge", "mid", 2.0, good = 165.0, bad = 140.0,
            fix = "Lock out arms completely: {v0} deg, aim for {good0}+"),
        CheckSpec("elbow_pinned", "Elbow pinned", "elbow_travel_cm", "le", "end", 1.5, good = 5.0, bad = 14.0,
            fix = "Pin elbows to your sides: drifted {v0} cm, keep under {good0}"),
        CheckSpec("no_swing", "No torso heave", "lean_change_max_deg", "le", "end", 1.0, good = 4.0, bad = 12.0,
            fix = "Keep torso still: moved {v0} deg, keep under {good0}"),
        CheckSpec("return_time", "Controlled return", "lower_s", "ge", "end", 1.0, good = 1.4, bad = 0.6,
            fix = "Control the return: {v1} s, aim for {good1} s")
    )

    val CALF_RAISE = listOf(
        CheckSpec("squeeze", "Pause at peak", "top_hold_s", "ge", "mid", 1.5, good = 0.8, bad = 0.2,
            fix = "Hold the peak squeeze longer: {v1} s, aim for {good1} s"),
        CheckSpec("lower_time", "Controlled stretch", "lower_s", "ge", "end", 1.5, good = 1.8, bad = 0.7,
            fix = "Lower slower into the stretch: {v1} s, aim for {good1} s"),
        CheckSpec("steady", "Stay upright", "lean_change_max_deg", "le", "end", 1.0, good = 5.0, bad = 14.0,
            fix = "Stay tall without rocking: torso moved {v0} deg"),
        CheckSpec("lift_time", "Lift time", "lift_s", "range", "mid", 0.5, range = doubleArrayOf(0.3, 0.6, 2.2, 3.5),
            fixLo = "Rise under control: {v1} s",
            fixHi = "Drive up faster: {v1} s")
    )

    private val UPPER_REQ = listOf("sho", "elb", "wri", "hip")
    private val UPPER_OPT = listOf("knee", "ank", "nose")
    private val LOWER_REQ = listOf("sho", "hip", "knee", "ank")
    private val LOWER_OPT = listOf("nose", "elb", "wri")

    val PRESETS: Map<String, ExercisePreset> = linkedMapOf(
        "curl" to ExercisePreset("curl", "BICEP CURL", "wri", "bottom", 15.0, 1.5, "side", CURL, UPPER_REQ, UPPER_OPT),
        "squat" to ExercisePreset("squat", "SQUAT", "sho", "top", 20.0, 1.5, "side", SQUAT, LOWER_REQ, LOWER_OPT),
        "squat_front" to ExercisePreset("squat_front", "SQUAT (FRONT VIEW)", "sho", "top", 20.0, 1.5, "front", SQUAT_FRONT, LOWER_REQ, LOWER_OPT),
        "pushup" to ExercisePreset("pushup", "PUSH-UP", "sho", "top", 8.0, 1.0, "side", PUSHUP, UPPER_REQ, UPPER_OPT),
        "press" to ExercisePreset("press", "OVERHEAD PRESS", "wri", "bottom", 25.0, 1.5, "side", PRESS, UPPER_REQ, UPPER_OPT),
        "deadlift" to ExercisePreset("deadlift", "DEADLIFT / RDL", "wri", "auto", 30.0, 2.0, "side", DEADLIFT,
            listOf("sho", "elb", "wri", "hip", "knee", "ank"), listOf("nose")),
        "row" to ExercisePreset("row", "BENT-OVER ROW", "wri", "auto", 10.0, 1.5, "side", ROW, UPPER_REQ, UPPER_OPT),
        "pullup" to ExercisePreset("pullup", "PULL-UP", "sho", "bottom", 15.0, 1.5, "side", PULLUP,
            listOf("nose", "sho", "elb", "wri", "hip"), listOf("knee", "ank")),
        "lunge" to ExercisePreset("lunge", "LUNGE (STATIONARY)", "hip", "top", 10.0, 1.5, "side", LUNGE, LOWER_REQ, LOWER_OPT),
        "lateral_raise" to ExercisePreset("lateral_raise", "LATERAL RAISE", "wri", "bottom", 25.0, 1.5, "front", LATERAL_RAISE, UPPER_REQ, UPPER_OPT),
        "bench" to ExercisePreset("bench", "BENCH PRESS", "wri", "top", 20.0, 1.5, "side", BENCH, UPPER_REQ, UPPER_OPT),
        "rdl" to ExercisePreset("rdl", "ROMANIAN DEADLIFT", "wri", "top", 20.0, 1.5, "side", RDL,
            listOf("sho", "elb", "wri", "hip", "knee", "ank"), listOf("nose")),
        "hip_thrust" to ExercisePreset("hip_thrust", "HIP THRUST", "hip", "bottom", 10.0, 1.2, "side", HIP_THRUST, LOWER_REQ, LOWER_OPT),
        "lat_pulldown" to ExercisePreset("lat_pulldown", "LAT PULLDOWN", "wri", "top", 20.0, 1.5, "side", LAT_PULLDOWN, UPPER_REQ, UPPER_OPT),
        "tricep_pushdown" to ExercisePreset("tricep_pushdown", "TRICEPS PUSHDOWN", "wri", "top", 15.0, 1.2, "side", TRICEP_PUSHDOWN, UPPER_REQ, UPPER_OPT),
        "calf_raise" to ExercisePreset("calf_raise", "CALF RAISE", "hip", "bottom", 4.0, 1.0, "side", CALF_RAISE, LOWER_REQ, LOWER_OPT)
    )

    /**
     * Apply JSON parameter overrides on top of PRESETS without editing code.
     * Example: {"curl": {"min_range_cm": 12, "items": {"no_swing": {"good": 3, "bad": 10}}}}
     */
    fun withOverrides(overridesJson: String?): Map<String, ExercisePreset> {
        if (overridesJson.isNullOrBlank()) return PRESETS
        val root = JSONObject(overridesJson)
        val out = LinkedHashMap<String, ExercisePreset>(PRESETS)
        val keys = root.keys()
        while (keys.hasNext()) {
            val ex = keys.next()
            val base = out[ex] ?: throw IllegalArgumentException("Unknown exercise in overrides: $ex")
            val patch = root.getJSONObject(ex)
            var items = base.items
            if (patch.has("items")) {
                val itemsPatch = patch.getJSONObject("items")
                val byId = items.associateBy { it.id }.toMutableMap()
                val ikeys = itemsPatch.keys()
                while (ikeys.hasNext()) {
                    val iid = ikeys.next()
                    val old = byId[iid]
                        ?: throw IllegalArgumentException("Unknown item '$iid' for '$ex' (have ${byId.keys.sorted()})")
                    val f = itemsPatch.getJSONObject(iid)
                    val newRange = if (f.has("range")) {
                        val arr = f.getJSONArray("range")
                        DoubleArray(arr.length()) { arr.getDouble(it) }
                    } else old.range
                    byId[iid] = old.copy(
                        good = if (f.has("good")) f.getDouble("good") else old.good,
                        bad = if (f.has("bad")) f.getDouble("bad") else old.bad,
                        range = newRange,
                        weight = if (f.has("weight")) f.getDouble("weight") else old.weight,
                        fix = if (f.has("fix")) f.getString("fix") else old.fix,
                        fixLo = if (f.has("fix_lo")) f.getString("fix_lo") else old.fixLo,
                        fixHi = if (f.has("fix_hi")) f.getString("fix_hi") else old.fixHi
                    )
                }
                items = items.map { byId[it.id]!! }
            }
            out[ex] = base.copy(
                joint = if (patch.has("joint")) patch.getString("joint") else base.joint,
                start = if (patch.has("start")) patch.getString("start") else base.start,
                minRangeCm = if (patch.has("min_range_cm")) patch.getDouble("min_range_cm") else base.minRangeCm,
                minGapS = if (patch.has("min_gap_s")) patch.getDouble("min_gap_s") else base.minGapS,
                view = if (patch.has("view")) patch.getString("view") else base.view,
                items = items
            )
        }
        return out
    }

    /**
     * Adjust tempo targets and weights to match the user's training style.
     */
    fun applyTrainingStyle(
        presets: Map<String, ExercisePreset>,
        style: TrainingStyle
    ): Map<String, ExercisePreset> {
        if (style == TrainingStyle.BALANCED) return presets
        val tempoMetrics = setOf("lift_s", "lower_s", "top_hold_s")
        val out = LinkedHashMap<String, ExercisePreset>(presets.size)
        presets.forEach { (key, preset) ->
            val updatedItems = preset.items.map { item ->
                if (item.metric !in tempoMetrics) {
                    item
                } else {
                    when (style) {
                        TrainingStyle.CONTROLLED -> {
                            val newWeight = item.weight * 1.25
                            if (item.metric == "lower_s" && item.kind == "ge") {
                                item.copy(good = item.good + 0.4, bad = item.bad + 0.2, weight = newWeight)
                            } else {
                                item.copy(weight = newWeight)
                            }
                        }
                        TrainingStyle.EXPLOSIVE -> {
                            val newWeight = item.weight * 0.4
                            when {
                                item.metric == "lower_s" && item.kind == "ge" ->
                                    item.copy(good = item.good * 0.65, bad = item.bad * 0.60, weight = newWeight)
                                item.metric == "lift_s" && item.kind == "range" && item.range != null && item.range.size == 4 -> {
                                    val r = item.range.copyOf()
                                    r[0] = minOf(r[0], 0.15)
                                    r[1] = minOf(r[1], 0.35)
                                    item.copy(range = r, weight = newWeight)
                                }
                                else -> item.copy(weight = newWeight)
                            }
                        }
                        TrainingStyle.BALANCED -> item
                    }
                }
            }
            out[key] = preset.copy(items = updatedItems)
        }
        return out
    }

    /**
     * Adjust squat/lunge torso-lean thresholds, deadlift bar drift, and upper-body minRangeCm
     * based on the user's saved BodyProfile segment proportions.
     */
    fun adjustForProfile(
        presets: Map<String, ExercisePreset>,
        profile: BodyProfile?
    ): Pair<Map<String, ExercisePreset>, List<String>> {
        if (profile == null) return presets to emptyList()
        val ratio = profile.thighToTorso
        val delta = (ratio - 0.85).coerceIn(-0.15, 0.25)

        val out = LinkedHashMap<String, ExercisePreset>(presets)
        val notes = ArrayList<String>()

        fun shiftItem(exKey: String, itemId: String, shiftDeg: Double, label: String, unit: String = "°") {
            val preset = out[exKey] ?: return
            val updatedItems = preset.items.map { it ->
                if (it.id == itemId) it.copy(good = it.good + shiftDeg, bad = it.bad + shiftDeg) else it
            }
            out[exKey] = preset.copy(items = updatedItems)
            val signStr = if (shiftDeg >= 0) "+" else ""
            notes.add(
                String.format(
                    Locale.US,
                    "%s adjusted %s%d%s for femur/torso ratio %.2f",
                    label, signStr, shiftDeg.roundToInt(), unit, ratio
                )
            )
        }

        if (abs(delta) >= 0.03) {
            val squatShift = (delta * 40.0).coerceIn(-5.0, 12.0)
            shiftItem("squat", "torso", squatShift, "Squat torso lean threshold")
            val lungeShift = (delta * 20.0).coerceIn(-3.0, 6.0)
            shiftItem("lunge", "upright", lungeShift, "Lunge torso lean threshold")
            if (delta > 0.0) {
                val dlShift = (delta * 16.0).coerceIn(0.0, 4.0)
                if (dlShift >= 0.5) {
                    shiftItem("deadlift", "bar_close", dlShift, "Deadlift bar-close tolerance", unit = " cm")
                }
            }
        }

        val armLen = profile.upperArmCm + profile.forearmCm
        if (armLen.isFinite() && armLen > 20.0) {
            val armScale = (armLen / 59.0).coerceIn(0.80, 1.25)
            if (abs(armScale - 1.0) >= 0.05) {
                for (exKey in listOf("curl", "press", "lateral_raise")) {
                    val p = out[exKey] ?: continue
                    out[exKey] = p.copy(minRangeCm = p.minRangeCm * armScale)
                }
                notes.add(
                    String.format(
                        Locale.US,
                        "Upper-body rep range scaled %.0f%% for arm length %.0f cm",
                        armScale * 100.0, armLen
                    )
                )
            }
        }

        return out to notes
    }
}
