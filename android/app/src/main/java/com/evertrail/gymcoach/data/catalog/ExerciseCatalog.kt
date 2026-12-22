package com.evertrail.gymcoach.data.catalog

import com.evertrail.gymcoach.data.ExerciseEntity

/**
 * Built-in exercise catalog (Batch 1): 60 exercises seeded into the
 * `exercises` table by [CatalogSeeder].
 *
 * Form tiers (legacy Batch-1 column, kept for storage/export compat):
 * A = trainer preset set ([ExerciseEntity.formPresetKey]), B/C = no preset.
 * UI capability labels no longer read this column — they derive from the
 * preset or the linked reference standard's audit gate
 * (reference/ExerciseCapability.kt), because most B/C rows gained a
 * standard (rep counting + comparison) after this catalog was written.
 *
 * Catalog rows use their slug as id so they stay stable across seed versions
 * and workout history keeps pointing at the same row after a catalog update.
 * Bump [VERSION] whenever any entry changes; the seeder then refreshes the
 * catalog fields of existing rows while preserving user state (favorite,
 * createdAt, soft-delete).
 */
object ExerciseCatalog {

    const val VERSION = 1

    fun seedEntities(now: Long): List<ExerciseEntity> = SPECS.map { spec ->
        ExerciseEntity(
            id = spec.slug,
            slug = spec.slug,
            name = spec.name,
            aliases = spec.aliases,
            primaryMuscle = spec.primaryMuscle,
            secondaryMuscles = spec.secondaryMuscles,
            equipment = spec.equipment,
            difficulty = spec.difficulty,
            movementPattern = spec.movementPattern,
            loggingType = spec.loggingType,
            formTier = spec.formTier,
            formPresetKey = spec.formPresetKey,
            cues = spec.cues.joinToString("\n"),
            commonMistakes = spec.commonMistakes.joinToString("\n"),
            alternatives = spec.alternatives,
            defaultRestSec = spec.defaultRestSec,
            incrementKg = spec.incrementKg,
            catalogVersion = VERSION,
            isCustom = false,
            isFavorite = false,
            createdAt = now,
            updatedAt = now,
            deletedAt = null
        )
    }

    /** Compact catalog entry; expanded to [ExerciseEntity] in [seedEntities]. */
    private data class Spec(
        val slug: String,
        val name: String,
        /** Comma-separated search aliases. */
        val aliases: String,
        val primaryMuscle: String,
        /** Comma-separated secondary muscle names. */
        val secondaryMuscles: String,
        val equipment: String,
        val difficulty: String,
        val movementPattern: String,
        val formTier: String,
        val formPresetKey: String?,
        val defaultRestSec: Int,
        val incrementKg: Double,
        val cues: List<String>,
        val commonMistakes: List<String>,
        /** Comma-separated slugs of alternative exercises in this catalog. */
        val alternatives: String,
        val loggingType: String = "weight_reps"
    )

    private val SPECS: List<Spec> = listOf(
        // ---- Legs: squat pattern ----
        Spec(
            "barbell-back-squat", "Barbell Back Squat", "back squat, squat", "Quads",
            "Glutes, Hamstrings, Core", "Barbell", "Intermediate", "Squat", "A", "squat", 180, 2.5,
            listOf(
                "Brace your core before unracking and keep the bar over mid-foot",
                "Sit hips down between your heels, knees tracking over toes",
                "Drive the floor away and stand tall to finish each rep"
            ),
            listOf(
                "Knees caving inward on the way up",
                "Heels lifting off the floor",
                "Rounding the lower back at the bottom"
            ),
            "front-squat,goblet-squat"
        ),
        Spec(
            "front-squat", "Front Squat", "front barbell squat", "Quads",
            "Glutes, Core", "Barbell", "Advanced", "Squat", "B", null, 180, 2.5,
            listOf(
                "Rest the bar on your front delts with elbows high",
                "Keep your torso upright as you sit straight down",
                "Drive elbows up as you stand out of the bottom"
            ),
            listOf(
                "Elbows dropping and the bar rolling forward",
                "Leaning forward and turning it into a back squat"
            ),
            "barbell-back-squat,goblet-squat"
        ),
        Spec(
            "goblet-squat", "Goblet Squat", "dumbbell goblet squat", "Quads",
            "Glutes, Core", "Dumbbell", "Beginner", "Squat", "B", null, 90, 2.5,
            listOf(
                "Hold the dumbbell tight against your chest",
                "Sit down between your heels with an upright torso",
                "Push knees out in line with your toes"
            ),
            listOf(
                "Letting the weight drift away from the chest",
                "Cutting depth short as the weight gets heavier"
            ),
            "barbell-back-squat,leg-press"
        ),
        Spec(
            "smith-machine-squat", "Smith Machine Squat", "smith squat", "Quads",
            "Glutes, Hamstrings", "Smith Machine", "Beginner", "Squat", "C", null, 120, 2.5,
            listOf(
                "Set feet slightly in front of the bar path",
                "Keep your whole foot planted as you descend",
                "Stand up by pushing through mid-foot"
            ),
            listOf(
                "Feet too far back, forcing knees far forward",
                "Bouncing out of the bottom position"
            ),
            "barbell-back-squat,hack-squat"
        ),
        Spec(
            "leg-press", "Leg Press", "machine leg press, 45 degree leg press", "Quads",
            "Glutes, Hamstrings", "Machine", "Beginner", "Squat", "C", null, 120, 5.0,
            listOf(
                "Place feet shoulder-width on the platform",
                "Lower until knees reach about 90 degrees",
                "Push through your whole foot without locking knees hard"
            ),
            listOf(
                "Letting the lower back round off the pad",
                "Knees caving inward under load"
            ),
            "hack-squat,goblet-squat"
        ),
        Spec(
            "hack-squat", "Hack Squat", "machine hack squat", "Quads",
            "Glutes", "Machine", "Intermediate", "Squat", "C", null, 120, 5.0,
            listOf(
                "Keep your back flat against the pad",
                "Lower under control until thighs are near parallel",
                "Drive through mid-foot to stand"
            ),
            listOf(
                "Heels rising off the platform",
                "Using a partial range of motion with heavy load"
            ),
            "leg-press,smith-machine-squat"
        ),
        Spec(
            "bulgarian-split-squat", "Bulgarian Split Squat", "rear foot elevated split squat, split squat",
            "Quads", "Glutes, Hamstrings", "Dumbbell", "Intermediate", "Lunge", "B", null, 90, 1.25,
            listOf(
                "Set the rear foot on a bench and torso slightly forward",
                "Drop straight down until the front thigh is near parallel",
                "Push through the front foot to stand"
            ),
            listOf(
                "Front foot too close, cramping the knee forward",
                "Pushing off the rear leg instead of the front leg"
            ),
            "walking-lunge,goblet-squat"
        ),
        Spec(
            "walking-lunge", "Walking Lunge", "dumbbell walking lunge, lunges", "Quads",
            "Glutes, Hamstrings", "Dumbbell", "Beginner", "Lunge", "A", "lunge", 90, 1.25,
            listOf(
                "Take a long step and keep your torso tall",
                "Lower until both knees are near 90 degrees",
                "Drive through the front foot into the next step"
            ),
            listOf(
                "Steps too short, jamming the front knee forward",
                "Torso leaning and twisting side to side"
            ),
            "bulgarian-split-squat,goblet-squat"
        ),
        // ---- Legs: hinge / posterior chain ----
        Spec(
            "romanian-deadlift", "Romanian Deadlift", "RDL, stiff leg deadlift", "Hamstrings",
            "Glutes, Back", "Barbell", "Intermediate", "Hinge", "A", "deadlift", 150, 2.5,
            listOf(
                "Push hips back with soft knees, bar sliding down your thighs",
                "Keep your back flat and chest up throughout",
                "Stop when hips cannot travel back further, then stand tall"
            ),
            listOf(
                "Rounding the back to reach lower",
                "Bending the knees and turning it into a squat",
                "Letting the bar drift away from the legs"
            ),
            "conventional-deadlift,good-morning"
        ),
        Spec(
            "conventional-deadlift", "Conventional Deadlift", "deadlift, barbell deadlift", "Hamstrings",
            "Glutes, Back, Traps", "Barbell", "Intermediate", "Hinge", "A", "deadlift", 180, 5.0,
            listOf(
                "Bar over mid-foot, grip just outside your legs",
                "Brace hard, push the floor away, bar dragging up your shins",
                "Lock out by squeezing glutes, ribs down"
            ),
            listOf(
                "Hips shooting up before the bar moves",
                "Rounding the lower back off the floor",
                "Hyperextending and leaning back at lockout"
            ),
            "trap-bar-deadlift,romanian-deadlift"
        ),
        Spec(
            "trap-bar-deadlift", "Trap-Bar Deadlift", "hex bar deadlift", "Quads",
            "Glutes, Hamstrings, Traps", "Trap Bar", "Beginner", "Hinge", "B", null, 180, 5.0,
            listOf(
                "Stand in the middle of the bar, grip the handles",
                "Chest up, brace, and push the floor away",
                "Stand tall with hips and knees locking together"
            ),
            listOf(
                "Hips rising first, turning it into a stiff-leg pull",
                "Shrugging the weight up at the top"
            ),
            "conventional-deadlift,leg-press"
        ),
        Spec(
            "good-morning", "Good Morning", "barbell good morning", "Hamstrings",
            "Glutes, Back", "Barbell", "Advanced", "Hinge", "B", null, 120, 2.5,
            listOf(
                "Bar on upper back, soft knees, brace your core",
                "Push hips back until your torso is near parallel",
                "Drive hips forward to stand, squeezing glutes"
            ),
            listOf(
                "Rounding the back under load",
                "Going too heavy and losing the hip hinge"
            ),
            "romanian-deadlift,hyperextension"
        ),
        Spec(
            "hyperextension", "Hyperextension", "back extension, 45 degree hyperextension", "Hamstrings",
            "Glutes, Back", "Bodyweight", "Beginner", "Hinge", "B", null, 60, 1.25,
            listOf(
                "Pad at hip crease so you hinge at the hips",
                "Lower with a flat back until you feel a hamstring stretch",
                "Rise by squeezing glutes until body is straight"
            ),
            listOf(
                "Hyperextending past straight at the top",
                "Rounding the back and pulling with the lower back"
            ),
            "romanian-deadlift,glute-bridge"
        ),
        Spec(
            "hip-thrust", "Hip Thrust", "barbell hip thrust", "Glutes",
            "Hamstrings", "Barbell", "Intermediate", "Hinge", "B", null, 120, 5.0,
            listOf(
                "Upper back on bench, bar padded across hips",
                "Tuck chin and ribs down, drive through heels",
                "Pause at the top with shins vertical and glutes squeezed"
            ),
            listOf(
                "Arching the lower back instead of extending hips",
                "Feet too far away, feeling it only in hamstrings"
            ),
            "glute-bridge,cable-kickback"
        ),
        Spec(
            "glute-bridge", "Glute Bridge", "bridge, floor bridge", "Glutes",
            "Hamstrings, Core", "Bodyweight", "Beginner", "Hinge", "B", null, 60, 2.5,
            listOf(
                "Feet flat, knees bent, arms by your sides",
                "Drive through heels and lift hips until knees, hips and shoulders align",
                "Squeeze glutes for a second at the top"
            ),
            listOf(
                "Pushing through toes instead of heels",
                "Arching the back to get higher"
            ),
            "hip-thrust,cable-kickback"
        ),
        Spec(
            "cable-kickback", "Cable Kickback", "glute kickback, cable glute kickback", "Glutes",
            "Hamstrings", "Cable", "Beginner", "Isolation", "B", null, 60, 1.25,
            listOf(
                "Ankle strap on, slight hinge, hold the frame for balance",
                "Kick back by squeezing the glute, knee nearly straight",
                "Return slowly without letting the stack slam"
            ),
            listOf(
                "Swinging the leg with momentum",
                "Arching the lower back to kick higher"
            ),
            "hip-thrust,glute-bridge"
        ),
        // ---- Legs: isolation ----
        Spec(
            "leg-extension", "Leg Extension", "quad extension, machine leg extension", "Quads",
            "", "Machine", "Beginner", "Isolation", "C", null, 60, 2.5,
            listOf(
                "Align knees with the machine pivot, pad on shins",
                "Extend fully and squeeze quads at the top",
                "Lower slowly to just short of the stack resting"
            ),
            listOf(
                "Kicking the weight up with momentum",
                "Letting hips lift off the seat"
            ),
            "leg-press,hack-squat"
        ),
        Spec(
            "lying-leg-curl", "Lying Leg Curl", "hamstring curl, machine leg curl", "Hamstrings",
            "Calves", "Machine", "Beginner", "Isolation", "C", null, 60, 2.5,
            listOf(
                "Pad just above heels, hips pressed into the bench",
                "Curl heels toward glutes under control",
                "Lower slowly to a full stretch"
            ),
            listOf(
                "Hips lifting off the pad to cheat reps",
                "Dropping the weight on the way down"
            ),
            "romanian-deadlift,hyperextension"
        ),
        Spec(
            "hip-adductor-machine", "Hip Adductor Machine", "adductor machine, inner thigh machine", "Quads",
            "Glutes", "Machine", "Beginner", "Isolation", "C", null, 60, 2.5,
            listOf(
                "Sit tall with pads inside your knees",
                "Squeeze legs together under control",
                "Open slowly to a comfortable stretch"
            ),
            listOf(
                "Using momentum to slam pads together",
                "Forcing an excessive range of motion"
            ),
            "hip-abductor-machine,cable-kickback"
        ),
        Spec(
            "hip-abductor-machine", "Hip Abductor Machine", "abductor machine, outer thigh machine", "Glutes",
            "Quads", "Machine", "Beginner", "Isolation", "C", null, 60, 2.5,
            listOf(
                "Sit tall or lean slightly forward, pads outside knees",
                "Push knees apart by squeezing outer glutes",
                "Return slowly without the stack resting"
            ),
            listOf(
                "Rocking the torso to move the weight",
                "Rushing reps with no pause at the end range"
            ),
            "hip-adductor-machine,cable-kickback"
        ),
        Spec(
            "standing-calf-raise", "Standing Calf Raise", "calf raise, standing calf raises", "Calves",
            "", "Machine", "Beginner", "Isolation", "B", null, 60, 2.5,
            listOf(
                "Balls of feet on the edge, heels free to drop",
                "Lower into a deep stretch, pause briefly",
                "Rise as high as possible onto your toes"
            ),
            listOf(
                "Bouncing out of the stretch",
                "Bending knees to help the weight up"
            ),
            "seated-calf-raise,leg-press"
        ),
        Spec(
            "seated-calf-raise", "Seated Calf Raise", "seated calf raises", "Calves",
            "", "Machine", "Beginner", "Isolation", "C", null, 60, 2.5,
            listOf(
                "Pad snug on thighs, balls of feet on platform",
                "Drop heels for a full stretch at the bottom",
                "Press up and squeeze calves at the top"
            ),
            listOf(
                "Partial reps that skip the stretch",
                "Bouncing with momentum"
            ),
            "standing-calf-raise,leg-press"
        ),
        // ---- Chest ----
        Spec(
            "barbell-bench-press", "Barbell Bench Press", "bench press, flat bench", "Chest",
            "Triceps, Shoulders", "Barbell", "Intermediate", "Push", "B", null, 150, 2.5,
            listOf(
                "Shoulder blades pinched into the bench, feet planted",
                "Lower the bar to mid-chest with forearms vertical",
                "Press up and slightly back toward the rack"
            ),
            listOf(
                "Bouncing the bar off the chest",
                "Elbows flaring to 90 degrees",
                "Hips lifting off the bench"
            ),
            "dumbbell-bench-press,machine-chest-press"
        ),
        Spec(
            "incline-barbell-bench-press", "Incline Barbell Bench Press", "incline bench press, incline barbell press",
            "Chest", "Shoulders, Triceps", "Barbell", "Intermediate", "Push", "B", null, 150, 2.5,
            listOf(
                "Bench at 30-45 degrees, shoulder blades set",
                "Lower the bar to upper chest under control",
                "Press straight up without shrugging shoulders"
            ),
            listOf(
                "Bench angle too steep, turning it into a shoulder press",
                "Touching the bar too low on the chest"
            ),
            "incline-dumbbell-press,barbell-bench-press"
        ),
        Spec(
            "dumbbell-bench-press", "Dumbbell Bench Press", "DB bench press, dumbbell press", "Chest",
            "Triceps, Shoulders", "Dumbbell", "Beginner", "Push", "B", null, 120, 1.25,
            listOf(
                "Start with dumbbells at chest level, wrists stacked over elbows",
                "Lower until upper arms are near parallel to the floor",
                "Press up and slightly together without clanking weights"
            ),
            listOf(
                "Dumbbells drifting toward the face or belly",
                "Cutting the range short at the bottom"
            ),
            "barbell-bench-press,machine-chest-press"
        ),
        Spec(
            "incline-dumbbell-press", "Incline Dumbbell Press", "incline DB press", "Chest",
            "Shoulders, Triceps", "Dumbbell", "Beginner", "Push", "B", null, 120, 1.25,
            listOf(
                "Bench at 30-45 degrees, dumbbells at upper chest",
                "Lower with elbows about 45 degrees from torso",
                "Press up over your upper chest, not your face"
            ),
            listOf(
                "Shrugging shoulders toward ears",
                "Elbows flaring wide at the bottom"
            ),
            "incline-barbell-bench-press,dumbbell-bench-press"
        ),
        Spec(
            "machine-chest-press", "Machine Chest Press", "chest press machine, seated chest press", "Chest",
            "Triceps, Shoulders", "Machine", "Beginner", "Push", "C", null, 90, 2.5,
            listOf(
                "Set seat so handles align with mid-chest",
                "Press forward without shrugging shoulders",
                "Return until you feel a gentle chest stretch"
            ),
            listOf(
                "Locking elbows aggressively each rep",
                "Letting the stack slam between reps"
            ),
            "dumbbell-bench-press,push-up"
        ),
        Spec(
            "cable-fly", "Cable Fly", "cable chest fly, cable crossover", "Chest",
            "Shoulders", "Cable", "Intermediate", "Isolation", "B", null, 60, 1.25,
            listOf(
                "Slight bend in elbows, kept fixed throughout",
                "Bring hands together in a wide hugging arc",
                "Squeeze chest at the middle, return to a stretch"
            ),
            listOf(
                "Bending elbows and turning it into a press",
                "Using momentum and rocking the torso"
            ),
            "pec-deck,dumbbell-bench-press"
        ),
        Spec(
            "pec-deck", "Pec Deck", "machine fly, pec deck fly", "Chest",
            "Shoulders", "Machine", "Beginner", "Isolation", "C", null, 60, 2.5,
            listOf(
                "Seat set so elbows align with mid-chest",
                "Bring pads together by squeezing chest",
                "Open slowly to a comfortable stretch"
            ),
            listOf(
                "Shrugging shoulders up as pads close",
                "Forcing an excessive stretch at the back"
            ),
            "cable-fly,machine-chest-press"
        ),
        Spec(
            "push-up", "Push-Up", "pushup, press-up", "Chest",
            "Triceps, Shoulders, Core", "Bodyweight", "Beginner", "Push", "A", "pushup", 60, 1.25,
            listOf(
                "Body in one straight line, hands under shoulders",
                "Lower chest to just above the floor, elbows near 45 degrees",
                "Push the floor away until arms are straight"
            ),
            listOf(
                "Hips sagging or piking up",
                "Half reps that stop well above the floor",
                "Head dropping instead of chest leading"
            ),
            "dumbbell-bench-press,machine-chest-press",
            loggingType = "reps"
        ),
        // ---- Back ----
        Spec(
            "pull-up", "Pull-Up", "pullup, chin-up grip pull-up", "Back",
            "Biceps, Shoulders", "Bodyweight", "Intermediate", "Pull", "A", "pullup", 120, 1.25,
            listOf(
                "Overhand grip just outside shoulders, hang with active shoulders",
                "Pull chest toward the bar, elbows driving down",
                "Lower to straight arms under control"
            ),
            listOf(
                "Kipping or swinging to get over the bar",
                "Half reps that never reach a dead hang",
                "Shrugging instead of pulling with the back"
            ),
            "lat-pulldown,straight-arm-pulldown",
            loggingType = "reps"
        ),
        Spec(
            "lat-pulldown", "Lat Pulldown", "cable lat pulldown, pulldown", "Back",
            "Biceps, Shoulders", "Cable", "Beginner", "Pull", "B", null, 90, 2.5,
            listOf(
                "Grip wide, chest up, slight lean back",
                "Pull the bar to upper chest, elbows down and back",
                "Let arms straighten fully at the top for a stretch"
            ),
            listOf(
                "Pulling behind the neck",
                "Rocking the torso to heave the weight down"
            ),
            "pull-up,straight-arm-pulldown"
        ),
        Spec(
            "barbell-bent-over-row", "Barbell Bent-Over Row", "barbell row, bent over row", "Back",
            "Biceps, Hamstrings", "Barbell", "Intermediate", "Pull", "A", "row", 150, 2.5,
            listOf(
                "Hinge to about 45 degrees with a flat back, brace hard",
                "Pull the bar into your lower ribs, elbows back",
                "Lower under control without rounding your back"
            ),
            listOf(
                "Standing up with each rep to cheat the weight",
                "Rounding the lower back as fatigue sets in",
                "Jerking the bar off the floor position"
            ),
            "single-arm-dumbbell-row,t-bar-row"
        ),
        Spec(
            "single-arm-dumbbell-row", "Single-Arm Dumbbell Row", "one arm row, DB row", "Back",
            "Biceps, Shoulders", "Dumbbell", "Beginner", "Pull", "B", null, 90, 1.25,
            listOf(
                "Free hand and knee on bench, back flat",
                "Pull dumbbell to your hip, elbow close to body",
                "Lower to a full stretch without rotating torso"
            ),
            listOf(
                "Twisting the torso to lift heavier",
                "Pulling to the chest instead of the hip"
            ),
            "barbell-bent-over-row,seated-cable-row"
        ),
        Spec(
            "seated-cable-row", "Seated Cable Row", "cable row, seated row", "Back",
            "Biceps, Shoulders", "Cable", "Beginner", "Pull", "C", null, 90, 2.5,
            listOf(
                "Sit tall, chest up, slight knee bend",
                "Pull handle to stomach, squeezing shoulder blades",
                "Reach forward to a stretch without rounding back"
            ),
            listOf(
                "Rocking back and forth with momentum",
                "Shrugging shoulders toward ears"
            ),
            "chest-supported-row,single-arm-dumbbell-row"
        ),
        Spec(
            "chest-supported-row", "Chest-Supported Row", "machine row, incline row", "Back",
            "Biceps, Shoulders", "Machine", "Beginner", "Pull", "C", null, 90, 2.5,
            listOf(
                "Chest glued to the pad throughout",
                "Pull elbows back and squeeze shoulder blades",
                "Lower to straight arms for a full stretch"
            ),
            listOf(
                "Lifting chest off the pad to cheat",
                "Shrugging instead of rowing"
            ),
            "seated-cable-row,t-bar-row"
        ),
        Spec(
            "t-bar-row", "T-Bar Row", "tbar row, landmine row", "Back",
            "Biceps, Hamstrings", "Barbell", "Intermediate", "Pull", "B", null, 120, 2.5,
            listOf(
                "Hinge with flat back, chest over the bar",
                "Pull handle into stomach, elbows tucked",
                "Lower slowly without rounding your back"
            ),
            listOf(
                "Standing more upright as weight increases",
                "Using leg drive to bounce reps up"
            ),
            "barbell-bent-over-row,chest-supported-row"
        ),
        Spec(
            "straight-arm-pulldown", "Straight-Arm Pulldown", "cable pullover, straight arm lat pulldown", "Back",
            "Triceps, Core", "Cable", "Intermediate", "Pull", "B", null, 60, 1.25,
            listOf(
                "Slight hinge, arms straight with soft elbows",
                "Sweep the bar down to thighs using your lats",
                "Return slowly to an overhead stretch"
            ),
            listOf(
                "Bending elbows and turning it into a pushdown",
                "Rocking the torso for momentum"
            ),
            "lat-pulldown,pull-up"
        ),
        // ---- Shoulders ----
        Spec(
            "overhead-press", "Overhead Press", "OHP, military press, barbell shoulder press", "Shoulders",
            "Triceps, Core", "Barbell", "Intermediate", "Push", "A", "press", 150, 1.25,
            listOf(
                "Bar on front delts, grip just outside shoulders, glutes squeezed",
                "Press up and slightly back, head through at the top",
                "Lower to chin level under control, forearms vertical"
            ),
            listOf(
                "Arching the lower back to lean away from the bar",
                "Pressing the bar forward instead of overhead",
                "Using leg drive when strict reps are intended"
            ),
            "dumbbell-shoulder-press,machine-chest-press"
        ),
        Spec(
            "dumbbell-shoulder-press", "Dumbbell Shoulder Press", "DB shoulder press, seated dumbbell press",
            "Shoulders", "Triceps", "Dumbbell", "Beginner", "Push", "B", null, 90, 1.25,
            listOf(
                "Dumbbells at ear level, forearms vertical",
                "Press up until arms are nearly straight overhead",
                "Lower slowly to ear level each rep"
            ),
            listOf(
                "Arching the back and flaring ribs",
                "Clanking dumbbells together at the top"
            ),
            "overhead-press,lateral-raise"
        ),
        Spec(
            "lateral-raise", "Lateral Raise", "dumbbell lateral raise, side raise", "Shoulders",
            "Traps", "Dumbbell", "Beginner", "Isolation", "A", "lateral_raise", 60, 1.25,
            listOf(
                "Slight bend in elbows, dumbbells by your sides",
                "Lead with elbows and raise to shoulder height",
                "Lower slowly, resisting gravity all the way down"
            ),
            listOf(
                "Swinging weights up with body momentum",
                "Shrugging traps instead of lifting with delts",
                "Raising far above shoulder height"
            ),
            "cable-lateral-raise,dumbbell-shoulder-press"
        ),
        Spec(
            "cable-lateral-raise", "Cable Lateral Raise", "cable side raise", "Shoulders",
            "Traps", "Cable", "Intermediate", "Isolation", "B", null, 60, 1.25,
            listOf(
                "Stand side-on, handle in far hand across body",
                "Raise arm out to shoulder height, elbow leading",
                "Lower slowly across your body to a stretch"
            ),
            listOf(
                "Leaning away to heave the weight up",
                "Rotating the torso as the arm rises"
            ),
            "lateral-raise,rear-delt-fly"
        ),
        Spec(
            "rear-delt-fly", "Rear-Delt Fly", "reverse fly, rear delt raise", "Shoulders",
            "Back, Traps", "Dumbbell", "Beginner", "Isolation", "B", null, 60, 1.25,
            listOf(
                "Hinge forward with flat back, dumbbells hanging",
                "Raise arms out to the sides, elbows slightly bent",
                "Squeeze rear delts, lower under control"
            ),
            listOf(
                "Standing up and turning it into a row",
                "Swinging weights with momentum"
            ),
            "face-pull,cable-lateral-raise"
        ),
        Spec(
            "face-pull", "Face Pull", "cable face pull, rope face pull", "Shoulders",
            "Back, Traps", "Cable", "Beginner", "Pull", "B", null, 60, 1.25,
            listOf(
                "Rope at face height, thumbs pointing back",
                "Pull rope to forehead, elbows high and wide",
                "Squeeze shoulder blades, return slowly"
            ),
            listOf(
                "Pulling to the chest instead of the face",
                "Using body English and leaning back"
            ),
            "rear-delt-fly,seated-cable-row"
        ),
        // ---- Arms: biceps ----
        Spec(
            "barbell-curl", "Barbell Curl", "standing barbell curl", "Biceps",
            "Shoulders", "Barbell", "Beginner", "Isolation", "B", null, 60, 1.25,
            listOf(
                "Grip shoulder-width, elbows pinned to sides",
                "Curl bar up by flexing elbows only",
                "Lower slowly to straight arms"
            ),
            listOf(
                "Swinging hips to start each rep",
                "Elbows drifting forward at the top"
            ),
            "dumbbell-curl,cable-curl"
        ),
        Spec(
            "dumbbell-curl", "Dumbbell Curl", "DB curl, alternating curl", "Biceps",
            "Shoulders", "Dumbbell", "Beginner", "Isolation", "A", "curl", 60, 1.25,
            listOf(
                "Elbows pinned to sides, palms facing forward",
                "Curl dumbbells up without moving upper arms",
                "Lower slowly to a full stretch each rep"
            ),
            listOf(
                "Swinging torso to lift the weight",
                "Half reps that skip the bottom stretch",
                "Elbows travelling forward as you curl"
            ),
            "barbell-curl,hammer-curl"
        ),
        Spec(
            "hammer-curl", "Hammer Curl", "neutral grip curl", "Biceps",
            "Shoulders", "Dumbbell", "Beginner", "Isolation", "B", null, 60, 1.25,
            listOf(
                "Palms facing each other throughout",
                "Curl up keeping elbows at your sides",
                "Lower under control to straight arms"
            ),
            listOf(
                "Rotating wrists mid-rep",
                "Swinging weights with the shoulders"
            ),
            "dumbbell-curl,incline-dumbbell-curl"
        ),
        Spec(
            "incline-dumbbell-curl", "Incline Dumbbell Curl", "incline curl", "Biceps",
            "Shoulders", "Dumbbell", "Intermediate", "Isolation", "B", null, 60, 1.25,
            listOf(
                "Bench at 45-60 degrees, arms hanging behind torso",
                "Curl without letting elbows drift forward",
                "Lower to a deep stretch each rep"
            ),
            listOf(
                "Shoulders rolling forward at the bottom",
                "Using momentum out of the stretch"
            ),
            "dumbbell-curl,preacher-curl"
        ),
        Spec(
            "cable-curl", "Cable Curl", "cable biceps curl, standing cable curl", "Biceps",
            "Shoulders", "Cable", "Beginner", "Isolation", "B", null, 60, 1.25,
            listOf(
                "Elbows at sides, stand tall facing the stack",
                "Curl bar up keeping upper arms still",
                "Resist the cable on the way down"
            ),
            listOf(
                "Leaning back to pull the weight up",
                "Letting elbows flare out wide"
            ),
            "barbell-curl,preacher-curl"
        ),
        Spec(
            "preacher-curl", "Preacher Curl", "machine preacher curl, EZ bar preacher curl", "Biceps",
            "Shoulders", "Machine", "Beginner", "Isolation", "C", null, 60, 1.25,
            listOf(
                "Armpits snug on pad, upper arms flat",
                "Curl up without lifting elbows off pad",
                "Lower slowly, stopping just short of lockout"
            ),
            listOf(
                "Bouncing out of the bottom position",
                "Shoulders taking over at the top"
            ),
            "cable-curl,incline-dumbbell-curl"
        ),
        // ---- Arms: triceps ----
        Spec(
            "triceps-pushdown", "Triceps Pushdown", "cable pushdown, rope pushdown", "Triceps",
            "Shoulders", "Cable", "Beginner", "Isolation", "B", null, 60, 1.25,
            listOf(
                "Elbows pinned to sides, slight forward lean",
                "Push rope down until arms are straight, spread ends apart",
                "Return until forearms are just above parallel"
            ),
            listOf(
                "Elbows flaring and shoulders rolling in",
                "Using body weight to press down"
            ),
            "overhead-cable-extension,parallel-bar-dips"
        ),
        Spec(
            "overhead-cable-extension", "Overhead Cable Extension", "cable overhead extension, rope extension",
            "Triceps", "Shoulders, Core", "Cable", "Intermediate", "Isolation", "B", null, 60, 1.25,
            listOf(
                "Face away, rope behind head, elbows pointing forward",
                "Extend arms overhead without moving upper arms",
                "Lower to a deep triceps stretch"
            ),
            listOf(
                "Elbows flaring wide",
                "Arching the back as arms extend"
            ),
            "triceps-pushdown,skull-crusher"
        ),
        Spec(
            "skull-crusher", "Skull Crusher", "lying triceps extension, French press", "Triceps",
            "Shoulders", "Barbell", "Intermediate", "Isolation", "B", null, 60, 1.25,
            listOf(
                "Upper arms vertical, slight angle toward head",
                "Lower bar toward forehead by bending elbows only",
                "Extend back up without moving upper arms"
            ),
            listOf(
                "Elbows flaring out wide",
                "Turning it into a close-grip press"
            ),
            "overhead-cable-extension,triceps-pushdown"
        ),
        Spec(
            "parallel-bar-dips", "Parallel-Bar Dips", "dips, chest dips, tricep dips", "Triceps",
            "Chest, Shoulders", "Bodyweight", "Intermediate", "Push", "B", null, 90, 1.25,
            listOf(
                "Support yourself with straight arms, slight forward lean",
                "Lower until upper arms are near parallel",
                "Press up to straight arms without shrugging"
            ),
            listOf(
                "Half reps with minimal elbow bend",
                "Shoulders rolling forward at the bottom"
            ),
            "push-up,triceps-pushdown",
            loggingType = "reps"
        ),
        // ---- Traps / carry ----
        Spec(
            "dumbbell-shrug", "Dumbbell Shrug", "shrug, DB shrug", "Traps",
            "Shoulders", "Dumbbell", "Beginner", "Isolation", "B", null, 60, 2.5,
            listOf(
                "Dumbbells at sides, arms straight",
                "Shrug shoulders straight up toward ears",
                "Pause at top, lower to a full stretch"
            ),
            listOf(
                "Rolling shoulders in circles",
                "Bending elbows to lift the weight"
            ),
            "farmers-carry,face-pull"
        ),
        Spec(
            "farmers-carry", "Farmer's Carry", "farmers walk, farmer carry", "Full Body",
            "Traps, Core", "Dumbbell", "Beginner", "Carry", "C", null, 90, 2.5,
            listOf(
                "Heavy dumbbells at sides, stand tall with ribs down",
                "Walk with short, controlled steps, shoulders level",
                "Grip hard and keep torso from leaning"
            ),
            listOf(
                "Leaning to one side under load",
                "Rushing steps and losing posture"
            ),
            "dumbbell-shrug,plank",
            loggingType = "time"
        ),
        // ---- Core ----
        Spec(
            "plank", "Plank", "forearm plank, front plank", "Core",
            "Shoulders, Glutes", "Bodyweight", "Beginner", "Core", "B", null, 60, 1.25,
            listOf(
                "Forearms down, body in one straight line",
                "Squeeze glutes and brace abs like expecting a poke",
                "Breathe steadily without hips sagging"
            ),
            listOf(
                "Hips sagging toward the floor",
                "Piking hips up to make it easier"
            ),
            "crunch,cable-crunch",
            loggingType = "time"
        ),
        Spec(
            "crunch", "Crunch", "ab crunch, floor crunch", "Core",
            "", "Bodyweight", "Beginner", "Core", "B", null, 60, 1.25,
            listOf(
                "Knees bent, fingertips lightly behind head",
                "Curl ribs toward pelvis, lifting shoulder blades",
                "Lower slowly without fully relaxing"
            ),
            listOf(
                "Pulling on the neck with hands",
                "Using momentum to sit all the way up"
            ),
            "cable-crunch,plank",
            loggingType = "reps"
        ),
        Spec(
            "hanging-leg-raise", "Hanging Leg Raise", "hanging knee raise, leg raise", "Core",
            "Shoulders", "Bodyweight", "Intermediate", "Core", "B", null, 60, 1.25,
            listOf(
                "Hang with active shoulders, body still",
                "Raise legs by curling pelvis up, not just lifting thighs",
                "Lower slowly without swinging"
            ),
            listOf(
                "Swinging to generate momentum",
                "Only lifting legs with hip flexors, pelvis never curling"
            ),
            "cable-crunch,crunch",
            loggingType = "reps"
        ),
        Spec(
            "cable-crunch", "Cable Crunch", "kneeling cable crunch, rope crunch", "Core",
            "", "Cable", "Intermediate", "Core", "B", null, 60, 1.25,
            listOf(
                "Kneel facing stack, rope behind head",
                "Curl ribs toward pelvis, hips staying still",
                "Return slowly to a stretch without sitting back"
            ),
            listOf(
                "Hinging at hips instead of curling spine",
                "Pulling rope down with arms"
            ),
            "crunch,hanging-leg-raise"
        )
    )
}
