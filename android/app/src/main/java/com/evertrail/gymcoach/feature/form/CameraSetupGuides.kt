package com.evertrail.gymcoach.feature.form

/**
 * Camera setup guidance for one Tier A form-scoring preset (Batch 4).
 *
 * [angle] must match the view the trainer preset was built for
 * (`trainer.Exercises.PRESETS`): squat_front and lateral_raise are front
 * view, every other preset is side view. Scoring from the wrong angle
 * produces garbage joint angles, so the angle is stated first and plainly.
 *
 * All fields are display-ready strings; distances/heights are guidance
 * ranges, not measurements the app verifies.
 */
data class CameraSetupGuide(
    /** Trainer preset key, e.g. "squat". */
    val presetKey: String,
    /** Where to stand relative to the camera, e.g. "Side view (90°)". */
    val angle: String,
    /** How far the phone should be from the lifter. */
    val distance: String,
    /** How high the phone lens should sit, and what to prop it on. */
    val height: String,
    /** Framing checks to run through before starting the set. */
    val framingChecklist: List<String>,
    /** Setup errors that most often ruin scoring for this exercise. */
    val commonSetupMistakes: List<String>
)

/**
 * Static camera setup guides for the 10 Tier A presets. Pure data, no
 * Android dependencies, so it is unit-testable and safe to read from any
 * screen.
 */
object CameraSetupGuides {

    private val guides: List<CameraSetupGuide> = listOf(
        CameraSetupGuide(
            presetKey = "squat",
            angle = "Side view (90°)",
            distance = "3–4 m away",
            height = "Hip height, about 1 m — prop the phone on a bench or box",
            framingChecklist = listOf(
                "Stand side-on to the camera, facing left or right across the frame",
                "Whole body in frame at the top and in the hole — head, feet and bar",
                "Both feet fully visible, not cropped by the bottom edge",
                "Phone level, not tilted up from the floor",
                "Leave a step of empty space in front of and behind you"
            ),
            commonSetupMistakes = listOf(
                "Standing at a diagonal instead of a true side view",
                "Too close — feet or the bar leave the frame at depth",
                "Phone on the floor tilted up, which distorts hip and knee angles",
                "Squatting inside a rack where the uprights hide your hips"
            )
        ),
        CameraSetupGuide(
            presetKey = "squat_front",
            angle = "Front view, facing the camera",
            distance = "2.5–3.5 m away",
            height = "Chest height, about 1.2 m — prop the phone on a bench or box",
            framingChecklist = listOf(
                "Face the camera square-on, centred in the frame",
                "Head, both feet and both knees visible for the whole rep",
                "Enough width in frame that your knees can travel out without cropping",
                "Phone level with your chest, not looking down at you",
                "Even light on your front — avoid a bright window behind you"
            ),
            commonSetupMistakes = listOf(
                "Angling your stance slightly sideways, which fakes knee cave on one side",
                "Too close — knees or feet crop out at the bottom of the squat",
                "Camera too high, hiding how your knees track over your feet",
                "Standing in front of a mirror so the reflection confuses tracking"
            )
        ),
        CameraSetupGuide(
            presetKey = "lunge",
            angle = "Side view (90°)",
            distance = "3–4 m away — lunges need the most floor space",
            height = "Hip height, about 1 m — prop the phone on a bench or box",
            framingChecklist = listOf(
                "Stand side-on, lunging across the frame rather than toward the camera",
                "Both feet in frame in your longest split stance, front heel to back toe",
                "Head stays in frame when you stand tall between reps",
                "Phone level, centred on the middle of your stance",
                "Clear the floor so nothing crosses between you and the camera"
            ),
            commonSetupMistakes = listOf(
                "Too close — the back foot or front knee leaves the frame",
                "Lunging diagonally, which shortens the stride the camera sees",
                "Walking lunges that carry you out of the frame mid-set",
                "Phone too low, so the front thigh hides the back leg"
            )
        ),
        CameraSetupGuide(
            presetKey = "deadlift",
            angle = "Side view (90°)",
            distance = "3–4 m away",
            height = "Hip height, about 1 m — prop the phone on a bench or box",
            framingChecklist = listOf(
                "Stand side-on with the bar running across the frame",
                "Plates, feet and head all in frame at setup and at lockout",
                "Phone far enough back that the bar path stays visible the whole pull",
                "Phone level — a low angle exaggerates back rounding",
                "Keep the phone out of the plates' roll path"
            ),
            commonSetupMistakes = listOf(
                "Too close — the plates crop out and hide the bar path",
                "Phone on the floor tilted up, distorting hip hinge angles",
                "Diagonal angle instead of a true side view",
                "Other lifters or racks crossing the frame during the pull"
            )
        ),
        CameraSetupGuide(
            presetKey = "pushup",
            angle = "Side view (90°)",
            distance = "2.5–3 m away",
            height = "Low, about 0.5 m — prop the phone on a step, block or stacked plates",
            framingChecklist = listOf(
                "Lie side-on so your body runs across the frame, head to heels",
                "Whole body in frame — hands, hips and feet all visible",
                "Camera low and level with your body line, not looking down",
                "Leave headroom above your back for the top of each rep",
                "Plain floor behind you so your outline stands out"
            ),
            commonSetupMistakes = listOf(
                "Phone flat on the floor, which foreshortens your body line",
                "Camera up on a bench looking down, hiding hip sag",
                "Too close — feet or head crop out of frame",
                "Filming from the front, where hip and elbow angles can't be read"
            )
        ),
        CameraSetupGuide(
            presetKey = "pullup",
            angle = "Side view (90°)",
            distance = "3–4 m away",
            height = "Chest to shoulder height, about 1.4 m — prop the phone on a box or rack pin",
            framingChecklist = listOf(
                "Hang side-on to the camera, body across the frame",
                "Bar, head and feet all in frame — at a dead hang and chin over bar",
                "Step back until your full swing-free hang fits with room to spare",
                "Phone level, aimed at the middle of your hang",
                "Avoid a bright window or light directly behind the bar"
            ),
            commonSetupMistakes = listOf(
                "Too close — feet crop at the bottom or your head crops at the top",
                "Phone too low, tilted up at the bar, distorting elbow angles",
                "Filming from the front, where body swing is hard to judge",
                "Rack uprights or straps crossing in front of your body"
            )
        ),
        CameraSetupGuide(
            presetKey = "row",
            angle = "Side view (90°)",
            distance = "2.5–3.5 m away",
            height = "Hip height, about 1 m — prop the phone on a bench or box",
            framingChecklist = listOf(
                "Hinge side-on to the camera, torso running across the frame",
                "Head, hips, feet and the bar's full travel all in frame",
                "Phone level with your hips so torso angle reads true",
                "Enough room below your chest for the bar at the bottom of the rep",
                "Keep benches and dumbbell racks out of the background line"
            ),
            commonSetupMistakes = listOf(
                "Camera too high, looking down and flattening your hinge",
                "Too close — the bar or your head leaves the frame",
                "Diagonal angle, which hides torso rise during the pull",
                "Loose clothing hanging down and covering your hip line"
            )
        ),
        CameraSetupGuide(
            presetKey = "press",
            angle = "Side view (90°)",
            distance = "2.5–3.5 m away",
            height = "Chest height, about 1.2 m — prop the phone on a bench or box",
            framingChecklist = listOf(
                "Stand side-on to the camera, facing across the frame",
                "Feet in frame at the bottom, hands and bar in frame at lockout overhead",
                "Phone level with your chest, not tilted up at the ceiling",
                "Step back until the full overhead reach fits with headroom",
                "Plain background behind the bar path if you can manage it"
            ),
            commonSetupMistakes = listOf(
                "Too close — hands crop out at lockout, where form matters most",
                "Phone on the floor tilted up, exaggerating back arch",
                "Filming from the front, where lean-back can't be measured",
                "Ceiling lights glaring into the lens behind the bar"
            )
        ),
        CameraSetupGuide(
            presetKey = "curl",
            angle = "Side view (90°)",
            distance = "2–3 m away",
            height = "Waist to chest height, about 1.1 m — prop the phone on a bench or box",
            framingChecklist = listOf(
                "Stand side-on so your upper arm and the dumbbell cross the frame",
                "Head, hips and the dumbbell's full arc in frame",
                "Elbow visible for the whole rep — not hidden behind your torso",
                "Phone level, centred on your waist",
                "Step away from the dumbbell rack so weights don't clutter the outline"
            ),
            commonSetupMistakes = listOf(
                "Filming from the front, where elbow drift forward is invisible",
                "Too close — the dumbbell crops at the top of the curl",
                "Phone too low, tilted up, hiding shoulder swing",
                "Turning slightly toward the camera as the set gets hard"
            )
        ),
        CameraSetupGuide(
            presetKey = "lateral_raise",
            angle = "Front view, facing the camera",
            distance = "2.5–3 m away",
            height = "Chest height, about 1.2 m — prop the phone on a bench or box",
            framingChecklist = listOf(
                "Face the camera square-on, centred in the frame",
                "Both dumbbells stay in frame at the top, arms out to your sides",
                "Head, hips and feet visible so torso swing can be judged",
                "Phone level with your chest, not looking down",
                "Even light on your front — avoid a bright window behind you"
            ),
            commonSetupMistakes = listOf(
                "Too close — dumbbells crop out at shoulder height",
                "Standing side-on, which hides one arm behind your body",
                "Camera too high, making raises look higher than they are",
                "Mirror directly behind you confusing the outline of your arms"
            )
        )
    )

    private val byPresetKey: Map<String, CameraSetupGuide> =
        guides.associateBy { it.presetKey }

    /** All guides, in preset order. */
    val all: List<CameraSetupGuide> get() = guides

    /**
     * Guide for a trainer preset [key], or null when the exercise has no
     * form preset (Tier B/C) or the key is unknown. Lookup is
     * case-insensitive and ignores surrounding whitespace.
     */
    fun forPreset(key: String?): CameraSetupGuide? {
        val normalized = key?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return byPresetKey[normalized]
    }
}
