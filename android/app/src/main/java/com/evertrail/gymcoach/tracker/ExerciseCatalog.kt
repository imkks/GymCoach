package com.evertrail.gymcoach.tracker

/**
 * Curated offline exercise library (48 lifts) linking all 10 built-in GymCoach pose presets
 * plus 3 ready-to-run starter routines.
 */
object ExerciseCatalog {

    val ALL: List<ExerciseDef> = listOf(
        // === LEGS: SQUAT / QUAD ===
        ExerciseDef(
            id = "bb_back_squat",
            name = "Barbell Back Squat",
            primaryMuscle = MuscleGroup.QUADS,
            secondaryMuscles = listOf(MuscleGroup.GLUTES, MuscleGroup.ADDUCTORS, MuscleGroup.LOWER_BACK, MuscleGroup.ABS),
            equipment = EquipmentKind.BARBELL,
            isCompound = true,
            posePresetKey = "squat",
            defaultIncrementKg = 2.5,
            aliases = listOf("back squat", "squat", "high bar squat", "low bar squat", "barbell squat")
        ),
        ExerciseDef(
            id = "bb_front_squat",
            name = "Barbell Front Squat",
            primaryMuscle = MuscleGroup.QUADS,
            secondaryMuscles = listOf(MuscleGroup.GLUTES, MuscleGroup.UPPER_BACK, MuscleGroup.ABS),
            equipment = EquipmentKind.BARBELL,
            isCompound = true,
            posePresetKey = "squat_front",
            defaultIncrementKg = 2.5,
            aliases = listOf("front squat")
        ),
        ExerciseDef(
            id = "goblet_squat",
            name = "Goblet Squat",
            primaryMuscle = MuscleGroup.QUADS,
            secondaryMuscles = listOf(MuscleGroup.GLUTES, MuscleGroup.ABS),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = true,
            posePresetKey = "squat",
            defaultIncrementKg = 2.5,
            aliases = listOf("kb goblet squat", "dumbbell goblet squat")
        ),
        ExerciseDef(
            id = "leg_press",
            name = "Leg Press",
            primaryMuscle = MuscleGroup.QUADS,
            secondaryMuscles = listOf(MuscleGroup.GLUTES, MuscleGroup.ADDUCTORS),
            equipment = EquipmentKind.MACHINE,
            isCompound = true,
            defaultIncrementKg = 5.0,
            aliases = listOf("45 degree leg press", "sled leg press")
        ),
        ExerciseDef(
            id = "hack_squat",
            name = "Hack Squat",
            primaryMuscle = MuscleGroup.QUADS,
            secondaryMuscles = listOf(MuscleGroup.GLUTES),
            equipment = EquipmentKind.MACHINE,
            isCompound = true,
            defaultIncrementKg = 5.0,
            aliases = listOf("machine hack squat")
        ),
        ExerciseDef(
            id = "leg_extension",
            name = "Leg Extension",
            primaryMuscle = MuscleGroup.QUADS,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.MACHINE,
            isCompound = false,
            defaultIncrementKg = 2.5,
            aliases = listOf("quad extension")
        ),
        ExerciseDef(
            id = "db_lunge",
            name = "Dumbbell Walking Lunge",
            primaryMuscle = MuscleGroup.QUADS,
            secondaryMuscles = listOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS, MuscleGroup.ADDUCTORS),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = true,
            isUnilateral = true,
            isPairedDumbbell = true,
            posePresetKey = "lunge",
            defaultIncrementKg = 2.0,
            aliases = listOf("lunges", "walking lunge", "reverse lunge", "dumbbell lunge")
        ),
        ExerciseDef(
            id = "bulgarian_split_squat",
            name = "Bulgarian Split Squat",
            primaryMuscle = MuscleGroup.GLUTES,
            secondaryMuscles = listOf(MuscleGroup.QUADS, MuscleGroup.ADDUCTORS),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = true,
            isUnilateral = true,
            isPairedDumbbell = true,
            posePresetKey = "lunge",
            defaultIncrementKg = 2.0,
            aliases = listOf("bss", "split squat", "rear foot elevated split squat")
        ),

        // === LEGS: HINGE / POSTERIOR ===
        ExerciseDef(
            id = "bb_deadlift",
            name = "Barbell Deadlift",
            primaryMuscle = MuscleGroup.LOWER_BACK,
            secondaryMuscles = listOf(MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES, MuscleGroup.TRAPS, MuscleGroup.FOREARMS, MuscleGroup.UPPER_BACK),
            equipment = EquipmentKind.BARBELL,
            isCompound = true,
            posePresetKey = "deadlift",
            defaultIncrementKg = 5.0,
            aliases = listOf("conventional deadlift", "deadlift", "dl")
        ),
        ExerciseDef(
            id = "bb_rdl",
            name = "Romanian Deadlift (Barbell)",
            primaryMuscle = MuscleGroup.HAMSTRINGS,
            secondaryMuscles = listOf(MuscleGroup.GLUTES, MuscleGroup.LOWER_BACK, MuscleGroup.FOREARMS),
            equipment = EquipmentKind.BARBELL,
            isCompound = true,
            posePresetKey = "rdl",
            defaultIncrementKg = 2.5,
            aliases = listOf("rdl", "barbell rdl", "romanian deadlift", "stiff leg deadlift"),
            instructions = listOf("Keep knees softly bent and hinge hips straight back.", "Keep the bar grazing your thighs/shins until a deep hamstring stretch.", "Drive hips forward to tall lockout without leaning back."),
            mediaPath = "media/bb_rdl.webp"
        ),
        ExerciseDef(
            id = "db_rdl",
            name = "Romanian Deadlift (Dumbbell)",
            primaryMuscle = MuscleGroup.HAMSTRINGS,
            secondaryMuscles = listOf(MuscleGroup.GLUTES, MuscleGroup.LOWER_BACK),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = true,
            isPairedDumbbell = true,
            posePresetKey = "rdl",
            defaultIncrementKg = 2.5,
            aliases = listOf("db rdl", "dumbbell rdl"),
            mediaPath = "media/db_rdl.webp"
        ),
        ExerciseDef(
            id = "bb_hip_thrust",
            name = "Barbell Hip Thrust",
            primaryMuscle = MuscleGroup.GLUTES,
            secondaryMuscles = listOf(MuscleGroup.HAMSTRINGS, MuscleGroup.ADDUCTORS),
            equipment = EquipmentKind.BARBELL,
            isCompound = true,
            posePresetKey = "hip_thrust",
            defaultIncrementKg = 5.0,
            aliases = listOf("hip thrust", "glute bridge"),
            instructions = listOf("Set upper back on the bench with shins vertical at lockout.", "Tuck chin slightly, drive through heels, and pause 1s at full hip extension."),
            mediaPath = "media/bb_hip_thrust.webp"
        ),
        ExerciseDef(
            id = "lying_leg_curl",
            name = "Lying Leg Curl",
            primaryMuscle = MuscleGroup.HAMSTRINGS,
            secondaryMuscles = listOf(MuscleGroup.CALVES),
            equipment = EquipmentKind.MACHINE,
            isCompound = false,
            defaultIncrementKg = 2.5,
            aliases = listOf("hamstring curl", "leg curl")
        ),
        ExerciseDef(
            id = "seated_leg_curl",
            name = "Seated Leg Curl",
            primaryMuscle = MuscleGroup.HAMSTRINGS,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.MACHINE,
            isCompound = false,
            defaultIncrementKg = 2.5,
            aliases = listOf("seated hamstring curl")
        ),
        ExerciseDef(
            id = "standing_calf_raise",
            name = "Standing Calf Raise",
            primaryMuscle = MuscleGroup.CALVES,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.MACHINE,
            isCompound = false,
            posePresetKey = "calf_raise",
            defaultIncrementKg = 2.5,
            aliases = listOf("calf raise", "calves"),
            instructions = listOf("Lower into a full 2s ankle stretch.", "Drive onto balls of feet and squeeze 1s at the top."),
            mediaPath = "media/standing_calf_raise.webp"
        ),
        ExerciseDef(
            id = "seated_calf_raise",
            name = "Seated Calf Raise",
            primaryMuscle = MuscleGroup.CALVES,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.MACHINE,
            isCompound = false,
            posePresetKey = "calf_raise",
            defaultIncrementKg = 2.5,
            aliases = listOf("soleus raise"),
            mediaPath = "media/seated_calf_raise.webp"
        ),
        ExerciseDef(
            id = "tibialis_raise",
            name = "Tibialis Raise",
            primaryMuscle = MuscleGroup.TIBIALIS,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.BODYWEIGHT,
            isCompound = false,
            isBodyweight = true,
            defaultIncrementKg = 2.5,
            aliases = listOf("tib raise", "shin raise")
        ),
        ExerciseDef(
            id = "adductor_machine",
            name = "Hip Adduction Machine",
            primaryMuscle = MuscleGroup.ADDUCTORS,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.MACHINE,
            isCompound = false,
            defaultIncrementKg = 2.5,
            aliases = listOf("adductors", "inner thigh")
        ),

        // === PUSH: CHEST ===
        ExerciseDef(
            id = "bb_bench_press",
            name = "Barbell Bench Press",
            primaryMuscle = MuscleGroup.CHEST,
            secondaryMuscles = listOf(MuscleGroup.FRONT_DELTS, MuscleGroup.TRICEPS),
            equipment = EquipmentKind.BARBELL,
            isCompound = true,
            posePresetKey = "bench",
            defaultIncrementKg = 2.5,
            aliases = listOf("bench press", "flat bench", "bb bench", "chest press"),
            instructions = listOf("Retract shoulder blades and plant feet firmly.", "Lower smoothly to mid-chest with elbows ~45-60°.", "Press up and slightly back to full lockout."),
            mediaPath = "media/bb_bench_press.webp"
        ),
        ExerciseDef(
            id = "bb_incline_bench",
            name = "Incline Barbell Bench Press",
            primaryMuscle = MuscleGroup.CHEST,
            secondaryMuscles = listOf(MuscleGroup.FRONT_DELTS, MuscleGroup.TRICEPS),
            equipment = EquipmentKind.BARBELL,
            isCompound = true,
            posePresetKey = "bench",
            defaultIncrementKg = 2.5,
            aliases = listOf("incline bench", "incline press"),
            mediaPath = "media/bb_incline_bench.webp"
        ),
        ExerciseDef(
            id = "db_bench_press",
            name = "Dumbbell Bench Press",
            primaryMuscle = MuscleGroup.CHEST,
            secondaryMuscles = listOf(MuscleGroup.FRONT_DELTS, MuscleGroup.TRICEPS),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = true,
            isPairedDumbbell = true,
            posePresetKey = "bench",
            defaultIncrementKg = 2.5,
            aliases = listOf("db bench", "dumbbell chest press"),
            mediaPath = "media/db_bench_press.webp"
        ),
        ExerciseDef(
            id = "db_incline_press",
            name = "Incline Dumbbell Press",
            primaryMuscle = MuscleGroup.CHEST,
            secondaryMuscles = listOf(MuscleGroup.FRONT_DELTS, MuscleGroup.TRICEPS),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = true,
            isPairedDumbbell = true,
            defaultIncrementKg = 2.5,
            aliases = listOf("incline db press", "incline dumbbell bench")
        ),
        ExerciseDef(
            id = "cable_chest_fly",
            name = "Cable Chest Fly",
            primaryMuscle = MuscleGroup.CHEST,
            secondaryMuscles = listOf(MuscleGroup.FRONT_DELTS),
            equipment = EquipmentKind.CABLE,
            isCompound = false,
            defaultIncrementKg = 2.5,
            aliases = listOf("cable fly", "pec deck", "chest fly")
        ),
        ExerciseDef(
            id = "machine_chest_press",
            name = "Machine Chest Press",
            primaryMuscle = MuscleGroup.CHEST,
            secondaryMuscles = listOf(MuscleGroup.FRONT_DELTS, MuscleGroup.TRICEPS),
            equipment = EquipmentKind.MACHINE,
            isCompound = true,
            defaultIncrementKg = 2.5,
            aliases = listOf("chest press machine")
        ),
        ExerciseDef(
            id = "push_up",
            name = "Push-Up",
            primaryMuscle = MuscleGroup.CHEST,
            secondaryMuscles = listOf(MuscleGroup.FRONT_DELTS, MuscleGroup.TRICEPS, MuscleGroup.ABS),
            equipment = EquipmentKind.BODYWEIGHT,
            isCompound = true,
            isBodyweight = true,
            posePresetKey = "pushup",
            defaultIncrementKg = 2.5,
            aliases = listOf("pushup", "pushups", "press up")
        ),
        ExerciseDef(
            id = "weighted_dip",
            name = "Weighted Dip",
            primaryMuscle = MuscleGroup.CHEST,
            secondaryMuscles = listOf(MuscleGroup.TRICEPS, MuscleGroup.FRONT_DELTS),
            equipment = EquipmentKind.BODYWEIGHT,
            isCompound = true,
            isBodyweight = true,
            defaultIncrementKg = 2.5,
            aliases = listOf("dips", "chest dip", "parallel bar dip", "tricep dip")
        ),

        // === PUSH: SHOULDERS / TRICEPS ===
        ExerciseDef(
            id = "bb_ohp",
            name = "Barbell Overhead Press",
            primaryMuscle = MuscleGroup.FRONT_DELTS,
            secondaryMuscles = listOf(MuscleGroup.SIDE_DELTS, MuscleGroup.TRICEPS, MuscleGroup.UPPER_BACK, MuscleGroup.ABS),
            equipment = EquipmentKind.BARBELL,
            isCompound = true,
            posePresetKey = "press",
            defaultIncrementKg = 2.5,
            aliases = listOf("ohp", "overhead press", "military press", "shoulder press", "strict press")
        ),
        ExerciseDef(
            id = "db_ohp",
            name = "Dumbbell Overhead Press",
            primaryMuscle = MuscleGroup.FRONT_DELTS,
            secondaryMuscles = listOf(MuscleGroup.SIDE_DELTS, MuscleGroup.TRICEPS),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = true,
            isPairedDumbbell = true,
            posePresetKey = "press",
            defaultIncrementKg = 2.0,
            aliases = listOf("db ohp", "dumbbell shoulder press", "seated db press")
        ),
        ExerciseDef(
            id = "db_lateral_raise",
            name = "Dumbbell Lateral Raise",
            primaryMuscle = MuscleGroup.SIDE_DELTS,
            secondaryMuscles = listOf(MuscleGroup.TRAPS),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = false,
            isPairedDumbbell = true,
            posePresetKey = "lateral_raise",
            defaultIncrementKg = 1.0,
            aliases = listOf("lateral raise", "side raise", "side lateral")
        ),
        ExerciseDef(
            id = "cable_lateral_raise",
            name = "Cable Lateral Raise",
            primaryMuscle = MuscleGroup.SIDE_DELTS,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.CABLE,
            isCompound = false,
            isUnilateral = true,
            defaultIncrementKg = 1.25,
            aliases = listOf("single arm cable lateral raise")
        ),
        ExerciseDef(
            id = "tricep_pushdown",
            name = "Cable Triceps Pushdown",
            primaryMuscle = MuscleGroup.TRICEPS,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.CABLE,
            isCompound = false,
            posePresetKey = "tricep_pushdown",
            defaultIncrementKg = 2.5,
            aliases = listOf("rope pushdown", "triceps pushdown", "tricep extension"),
            instructions = listOf("Pin elbows to your ribs with a tall neutral torso.", "Extend down to full lockout and control the return."),
            mediaPath = "media/tricep_pushdown.webp"
        ),
        ExerciseDef(
            id = "overhead_tricep_ext",
            name = "Overhead Cable Triceps Extension",
            primaryMuscle = MuscleGroup.TRICEPS,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.CABLE,
            isCompound = false,
            defaultIncrementKg = 2.5,
            aliases = listOf("katana extension", "overhead extension", "skullcrusher")
        ),
        ExerciseDef(
            id = "ez_skullcrusher",
            name = "EZ-Bar Skullcrusher",
            primaryMuscle = MuscleGroup.TRICEPS,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.EZ_BAR,
            isCompound = false,
            defaultIncrementKg = 2.5,
            aliases = listOf("lying tricep extension", "skull crusher")
        ),

        // === PULL: BACK / BICEPS ===
        ExerciseDef(
            id = "pull_up",
            name = "Pull-Up",
            primaryMuscle = MuscleGroup.LATS,
            secondaryMuscles = listOf(MuscleGroup.UPPER_BACK, MuscleGroup.BICEPS, MuscleGroup.FOREARMS),
            equipment = EquipmentKind.BODYWEIGHT,
            isCompound = true,
            isBodyweight = true,
            posePresetKey = "pullup",
            defaultIncrementKg = 2.5,
            aliases = listOf("pullup", "weighted pullup", "chin up", "chinup")
        ),
        ExerciseDef(
            id = "lat_pulldown",
            name = "Lat Pulldown",
            primaryMuscle = MuscleGroup.LATS,
            secondaryMuscles = listOf(MuscleGroup.UPPER_BACK, MuscleGroup.BICEPS),
            equipment = EquipmentKind.CABLE,
            isCompound = true,
            posePresetKey = "lat_pulldown",
            defaultIncrementKg = 2.5,
            aliases = listOf("pulldown", "wide grip pulldown", "cable pulldown"),
            instructions = listOf("Start with full overhead stretch and depressed shoulders.", "Pull elbows down toward hips while keeping torso steady."),
            mediaPath = "media/lat_pulldown.webp"
        ),
        ExerciseDef(
            id = "bb_row",
            name = "Barbell Bent-Over Row",
            primaryMuscle = MuscleGroup.UPPER_BACK,
            secondaryMuscles = listOf(MuscleGroup.LATS, MuscleGroup.REAR_DELTS, MuscleGroup.BICEPS, MuscleGroup.LOWER_BACK),
            equipment = EquipmentKind.BARBELL,
            isCompound = true,
            posePresetKey = "row",
            defaultIncrementKg = 2.5,
            aliases = listOf("bent over row", "barbell row", "pendlay row", "bb row")
        ),
        ExerciseDef(
            id = "db_single_row",
            name = "One-Arm Dumbbell Row",
            primaryMuscle = MuscleGroup.LATS,
            secondaryMuscles = listOf(MuscleGroup.UPPER_BACK, MuscleGroup.BICEPS, MuscleGroup.REAR_DELTS),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = true,
            isUnilateral = true,
            posePresetKey = "row",
            defaultIncrementKg = 2.5,
            aliases = listOf("db row", "single arm row", "dumbbell row")
        ),
        ExerciseDef(
            id = "seated_cable_row",
            name = "Seated Cable Row",
            primaryMuscle = MuscleGroup.UPPER_BACK,
            secondaryMuscles = listOf(MuscleGroup.LATS, MuscleGroup.BICEPS, MuscleGroup.REAR_DELTS),
            equipment = EquipmentKind.CABLE,
            isCompound = true,
            defaultIncrementKg = 2.5,
            aliases = listOf("cable row", "low row")
        ),
        ExerciseDef(
            id = "chest_supported_row",
            name = "Chest-Supported Row",
            primaryMuscle = MuscleGroup.UPPER_BACK,
            secondaryMuscles = listOf(MuscleGroup.LATS, MuscleGroup.REAR_DELTS, MuscleGroup.BICEPS),
            equipment = EquipmentKind.MACHINE,
            isCompound = true,
            defaultIncrementKg = 2.5,
            aliases = listOf("t bar row", "incline row")
        ),
        ExerciseDef(
            id = "face_pull",
            name = "Cable Face Pull",
            primaryMuscle = MuscleGroup.REAR_DELTS,
            secondaryMuscles = listOf(MuscleGroup.UPPER_BACK, MuscleGroup.TRAPS),
            equipment = EquipmentKind.CABLE,
            isCompound = false,
            defaultIncrementKg = 2.5,
            aliases = listOf("face pull", "rope face pull")
        ),
        ExerciseDef(
            id = "rear_delt_fly",
            name = "Rear Delt Fly",
            primaryMuscle = MuscleGroup.REAR_DELTS,
            secondaryMuscles = listOf(MuscleGroup.UPPER_BACK),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = false,
            isPairedDumbbell = true,
            defaultIncrementKg = 1.0,
            aliases = listOf("reverse fly", "rear delt machine")
        ),
        ExerciseDef(
            id = "bb_shrug",
            name = "Barbell Shrug",
            primaryMuscle = MuscleGroup.TRAPS,
            secondaryMuscles = listOf(MuscleGroup.FOREARMS),
            equipment = EquipmentKind.BARBELL,
            isCompound = false,
            defaultIncrementKg = 5.0,
            aliases = listOf("shrug", "db shrug")
        ),
        ExerciseDef(
            id = "db_bicep_curl",
            name = "Dumbbell Bicep Curl",
            primaryMuscle = MuscleGroup.BICEPS,
            secondaryMuscles = listOf(MuscleGroup.FOREARMS),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = false,
            isPairedDumbbell = true,
            posePresetKey = "curl",
            defaultIncrementKg = 1.0,
            aliases = listOf("bicep curl", "curl", "db curl", "dumbbell curl")
        ),
        ExerciseDef(
            id = "bb_curl",
            name = "Barbell / EZ-Bar Curl",
            primaryMuscle = MuscleGroup.BICEPS,
            secondaryMuscles = listOf(MuscleGroup.FOREARMS),
            equipment = EquipmentKind.EZ_BAR,
            isCompound = false,
            posePresetKey = "curl",
            defaultIncrementKg = 2.5,
            aliases = listOf("ez curl", "barbell curl", "preacher curl")
        ),
        ExerciseDef(
            id = "hammer_curl",
            name = "Dumbbell Hammer Curl",
            primaryMuscle = MuscleGroup.BICEPS,
            secondaryMuscles = listOf(MuscleGroup.FOREARMS),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = false,
            isPairedDumbbell = true,
            posePresetKey = "curl",
            defaultIncrementKg = 1.0,
            aliases = listOf("hammer curl")
        ),
        ExerciseDef(
            id = "wrist_curl",
            name = "Forearm Wrist Curl",
            primaryMuscle = MuscleGroup.FOREARMS,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.DUMBBELL,
            isCompound = false,
            defaultIncrementKg = 1.0,
            aliases = listOf("wrist curl", "reverse curl")
        ),

        // === CORE ===
        ExerciseDef(
            id = "hanging_leg_raise",
            name = "Hanging Leg Raise",
            primaryMuscle = MuscleGroup.ABS,
            secondaryMuscles = listOf(MuscleGroup.FOREARMS),
            equipment = EquipmentKind.BODYWEIGHT,
            isCompound = false,
            isBodyweight = true,
            defaultIncrementKg = 2.5,
            aliases = listOf("leg raise", "captains chair")
        ),
        ExerciseDef(
            id = "cable_crunch",
            name = "Cable Crunch",
            primaryMuscle = MuscleGroup.ABS,
            secondaryMuscles = emptyList(),
            equipment = EquipmentKind.CABLE,
            isCompound = false,
            defaultIncrementKg = 2.5,
            aliases = listOf("ab crunch", "kneeling crunch")
        )
    )

    private val BY_ID: Map<String, ExerciseDef> = ALL.associateBy { it.id }

    fun findById(id: String, custom: List<ExerciseDef> = emptyList()): ExerciseDef? =
        BY_ID[id] ?: custom.firstOrNull { it.id == id }

    fun findByPosePreset(presetKey: String, custom: List<ExerciseDef> = emptyList()): ExerciseDef? =
        ALL.firstOrNull { it.posePresetKey == presetKey } ?: custom.firstOrNull { it.posePresetKey == presetKey }

    val STARTER_ROUTINES: List<RoutineTemplate> = listOf(
        RoutineTemplate(
            id = "starter_push",
            name = "Push • Hypertrophy",
            splitTag = "PPL",
            slots = listOf(
                RoutineExerciseSlot("bb_bench_press", targetSets = 3, targetRepMin = 6, targetRepMax = 10, targetRir = 2.0, restSeconds = 150),
                RoutineExerciseSlot("bb_ohp", targetSets = 3, targetRepMin = 8, targetRepMax = 12, targetRir = 2.0, restSeconds = 120),
                RoutineExerciseSlot("db_incline_press", targetSets = 3, targetRepMin = 8, targetRepMax = 12, targetRir = 1.5, restSeconds = 90),
                RoutineExerciseSlot("db_lateral_raise", targetSets = 3, targetRepMin = 12, targetRepMax = 20, targetRir = 1.0, restSeconds = 60),
                RoutineExerciseSlot("tricep_pushdown", targetSets = 3, targetRepMin = 10, targetRepMax = 15, targetRir = 1.0, restSeconds = 60)
            )
        ),
        RoutineTemplate(
            id = "starter_pull",
            name = "Pull • Back & Arms",
            splitTag = "PPL",
            slots = listOf(
                RoutineExerciseSlot("pull_up", targetSets = 3, targetRepMin = 6, targetRepMax = 12, targetRir = 2.0, restSeconds = 150),
                RoutineExerciseSlot("bb_row", targetSets = 3, targetRepMin = 8, targetRepMax = 12, targetRir = 2.0, restSeconds = 120),
                RoutineExerciseSlot("seated_cable_row", targetSets = 3, targetRepMin = 10, targetRepMax = 14, targetRir = 1.5, restSeconds = 90),
                RoutineExerciseSlot("face_pull", targetSets = 3, targetRepMin = 12, targetRepMax = 20, targetRir = 1.0, restSeconds = 60),
                RoutineExerciseSlot("db_bicep_curl", targetSets = 3, targetRepMin = 10, targetRepMax = 15, targetRir = 1.0, restSeconds = 60)
            )
        ),
        RoutineTemplate(
            id = "starter_legs",
            name = "Legs • Squat & Hinge",
            splitTag = "PPL",
            slots = listOf(
                RoutineExerciseSlot("bb_back_squat", targetSets = 3, targetRepMin = 5, targetRepMax = 8, targetRir = 2.0, restSeconds = 180),
                RoutineExerciseSlot("bb_rdl", targetSets = 3, targetRepMin = 8, targetRepMax = 12, targetRir = 2.0, restSeconds = 150),
                RoutineExerciseSlot("db_lunge", targetSets = 3, targetRepMin = 8, targetRepMax = 12, targetRir = 1.5, restSeconds = 90),
                RoutineExerciseSlot("lying_leg_curl", targetSets = 3, targetRepMin = 10, targetRepMax = 15, targetRir = 1.0, restSeconds = 75),
                RoutineExerciseSlot("standing_calf_raise", targetSets = 3, targetRepMin = 12, targetRepMax = 16, targetRir = 1.0, restSeconds = 60)
            )
        )
    )
}
