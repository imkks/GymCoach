package com.evertrail.gymcoach.domain.planning

import com.evertrail.gymcoach.tracker.ProgressionPolicy
import com.evertrail.gymcoach.tracker.RoutineExerciseSlot
import com.evertrail.gymcoach.tracker.RoutineTemplate
import com.evertrail.gymcoach.tracker.SetScheme

data class StarterProgram(
    val id: String,
    val name: String,
    val level: String,
    val daysPerWeek: Int,
    val summary: String,
    val routines: List<RoutineTemplate>,
    val scheduleMode: ScheduleMode,
    // Maps ISO weekday (1=Mon..7=Sun) to index inside `routines`.
    val weekdayPreset: Map<Int, Int>
)

/**
 * 7 ready-to-install starter programs using verified IDs from ExerciseCatalog.ALL.
 */
object StarterProgramGallery {

    val ALL: List<StarterProgram> = listOf(
        // 1. Push / Pull / Legs (PPL)
        StarterProgram(
            id = "sp_ppl",
            name = "Push / Pull / Legs",
            level = "Intermediate",
            daysPerWeek = 6,
            summary = "Classic high-frequency hypertrophy split hitting every muscle twice per week.",
            scheduleMode = ScheduleMode.ROTATION_QUEUE,
            weekdayPreset = mapOf(1 to 0, 2 to 1, 3 to 2, 4 to 0, 5 to 1, 6 to 2),
            routines = listOf(
                RoutineTemplate(
                    id = "sp_ppl_push", name = "PPL • Push", splitTag = "PPL",
                    slots = listOf(
                        RoutineExerciseSlot("bb_bench_press", 3, 6, 10, 2.0, 150, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("bb_ohp", 3, 8, 12, 2.0, 120, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("db_incline_press", 3, 8, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("db_lateral_raise", 3, 12, 20, 1.0, 60, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("tricep_pushdown", 3, 10, 15, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_ppl_pull", name = "PPL • Pull", splitTag = "PPL",
                    slots = listOf(
                        RoutineExerciseSlot("pull_up", 3, 6, 12, 2.0, 150, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("bb_row", 3, 8, 12, 2.0, 120, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("seated_cable_row", 3, 10, 14, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("face_pull", 3, 12, 20, 1.0, 60, ProgressionPolicy.STEADY),
                        RoutineExerciseSlot("db_bicep_curl", 3, 10, 15, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_ppl_legs", name = "PPL • Legs", splitTag = "PPL",
                    slots = listOf(
                        RoutineExerciseSlot("bb_back_squat", 3, 5, 8, 2.0, 180, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("bb_rdl", 3, 8, 12, 2.0, 150, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("db_lunge", 3, 8, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("lying_leg_curl", 3, 10, 15, 1.0, 75, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("standing_calf_raise", 3, 12, 16, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                )
            )
        ),

        // 2. Upper / Lower (4-Day)
        StarterProgram(
            id = "sp_ul",
            name = "Upper / Lower (4-Day)",
            level = "Intermediate",
            daysPerWeek = 4,
            summary = "Balanced 4-day split pairing upper compounds and lower squat/hinge days.",
            scheduleMode = ScheduleMode.WEEKDAY_GRID,
            weekdayPreset = mapOf(1 to 0, 2 to 1, 4 to 2, 5 to 3),
            routines = listOf(
                RoutineTemplate(
                    id = "sp_ul_u1", name = "Upper A", splitTag = "Upper/Lower",
                    slots = listOf(
                        RoutineExerciseSlot("bb_bench_press", 4, 5, 8, 2.0, 150, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("bb_row", 4, 6, 10, 2.0, 120, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("db_ohp", 3, 8, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("lat_pulldown", 3, 8, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("ez_skullcrusher", 3, 10, 14, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_ul_l1", name = "Lower A", splitTag = "Upper/Lower",
                    slots = listOf(
                        RoutineExerciseSlot("bb_back_squat", 4, 5, 8, 2.0, 180, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("bb_rdl", 3, 8, 10, 2.0, 150, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("leg_press", 3, 10, 12, 1.5, 120, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("seated_leg_curl", 3, 10, 15, 1.0, 75, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("standing_calf_raise", 4, 12, 16, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_ul_u2", name = "Upper B", splitTag = "Upper/Lower",
                    slots = listOf(
                        RoutineExerciseSlot("bb_ohp", 4, 6, 10, 2.0, 150, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("pull_up", 3, 6, 12, 1.5, 120, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("db_incline_press", 3, 8, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("chest_supported_row", 3, 10, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("hammer_curl", 3, 10, 14, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_ul_l2", name = "Lower B", splitTag = "Upper/Lower",
                    slots = listOf(
                        RoutineExerciseSlot("bb_deadlift", 3, 4, 6, 2.0, 180, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("bb_front_squat", 3, 6, 10, 2.0, 150, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("bulgarian_split_squat", 3, 8, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("leg_extension", 3, 12, 15, 1.0, 60, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("hanging_leg_raise", 3, 10, 15, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                )
            )
        ),

        // 3. Full Body (3-Day Undulating)
        StarterProgram(
            id = "sp_fb",
            name = "Full Body (3-Day DUP)",
            level = "Beginner",
            daysPerWeek = 3,
            summary = "Daily Undulating Periodization hitting big lifts 3x/week on Mon/Wed/Fri.",
            scheduleMode = ScheduleMode.WEEKDAY_GRID,
            weekdayPreset = mapOf(1 to 0, 3 to 1, 5 to 2),
            routines = listOf(
                RoutineTemplate(
                    id = "sp_fb_a", name = "Full Body A (Heavy)", splitTag = "Full Body",
                    slots = listOf(
                        RoutineExerciseSlot("bb_back_squat", 3, 5, 6, 2.0, 180, ProgressionPolicy.UNDULATING),
                        RoutineExerciseSlot("bb_bench_press", 3, 5, 6, 2.0, 150, ProgressionPolicy.UNDULATING),
                        RoutineExerciseSlot("bb_row", 3, 6, 8, 2.0, 120, ProgressionPolicy.UNDULATING),
                        RoutineExerciseSlot("db_lateral_raise", 3, 12, 15, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_fb_b", name = "Full Body B (Moderate)", splitTag = "Full Body",
                    slots = listOf(
                        RoutineExerciseSlot("bb_rdl", 3, 8, 10, 2.0, 150, ProgressionPolicy.UNDULATING),
                        RoutineExerciseSlot("bb_ohp", 3, 8, 10, 2.0, 120, ProgressionPolicy.UNDULATING),
                        RoutineExerciseSlot("pull_up", 3, 6, 10, 1.5, 120, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("db_bicep_curl", 2, 10, 15, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_fb_c", name = "Full Body C (Volume)", splitTag = "Full Body",
                    slots = listOf(
                        RoutineExerciseSlot("bb_front_squat", 3, 8, 12, 2.0, 150, ProgressionPolicy.UNDULATING),
                        RoutineExerciseSlot("db_incline_press", 3, 10, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("seated_cable_row", 3, 10, 14, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("cable_crunch", 3, 12, 16, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                )
            )
        ),

        // 4. StrongLifts 5x5
        StarterProgram(
            id = "sp_sl5x5",
            name = "StrongLifts 5×5",
            level = "Beginner",
            daysPerWeek = 3,
            summary = "Time-tested linear barbell progression alternating Workout A and B three times weekly.",
            scheduleMode = ScheduleMode.ROTATION_QUEUE,
            weekdayPreset = mapOf(1 to 0, 3 to 1, 5 to 0),
            routines = listOf(
                RoutineTemplate(
                    id = "sp_sl_a", name = "5×5 Workout A", splitTag = "5x5",
                    slots = listOf(
                        RoutineExerciseSlot("bb_back_squat", 5, 5, 5, 2.0, 180, ProgressionPolicy.LINEAR),
                        RoutineExerciseSlot("bb_bench_press", 5, 5, 5, 2.0, 150, ProgressionPolicy.LINEAR),
                        RoutineExerciseSlot("bb_row", 5, 5, 5, 2.0, 150, ProgressionPolicy.LINEAR)
                    )
                ),
                RoutineTemplate(
                    id = "sp_sl_b", name = "5×5 Workout B", splitTag = "5x5",
                    slots = listOf(
                        RoutineExerciseSlot("bb_back_squat", 5, 5, 5, 2.0, 180, ProgressionPolicy.LINEAR),
                        RoutineExerciseSlot("bb_ohp", 5, 5, 5, 2.0, 150, ProgressionPolicy.LINEAR),
                        RoutineExerciseSlot("bb_deadlift", 1, 5, 5, 2.0, 180, ProgressionPolicy.LINEAR)
                    )
                )
            )
        ),

        // 5. GZCLP
        StarterProgram(
            id = "sp_gzclp",
            name = "GZCLP (Tier 1/2/3)",
            level = "Beginner",
            daysPerWeek = 4,
            summary = "Smart tiered progression pairing heavy Greyskull AMRAP compounds with volume work.",
            scheduleMode = ScheduleMode.ROTATION_QUEUE,
            weekdayPreset = mapOf(1 to 0, 2 to 1, 4 to 2, 5 to 3),
            routines = listOf(
                RoutineTemplate(
                    id = "sp_gz_d1", name = "GZCLP Day 1 (Squat T1)", splitTag = "GZCLP",
                    slots = listOf(
                        RoutineExerciseSlot("bb_back_squat", 5, 3, 3, 1.5, 180, ProgressionPolicy.GREYSKULL),
                        RoutineExerciseSlot("bb_bench_press", 3, 10, 10, 2.0, 120, ProgressionPolicy.LINEAR),
                        RoutineExerciseSlot("lat_pulldown", 3, 12, 15, 1.0, 75, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_gz_d2", name = "GZCLP Day 2 (OHP T1)", splitTag = "GZCLP",
                    slots = listOf(
                        RoutineExerciseSlot("bb_ohp", 5, 3, 3, 1.5, 180, ProgressionPolicy.GREYSKULL),
                        RoutineExerciseSlot("bb_deadlift", 3, 10, 10, 2.0, 150, ProgressionPolicy.LINEAR),
                        RoutineExerciseSlot("db_single_row", 3, 12, 15, 1.0, 75, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_gz_d3", name = "GZCLP Day 3 (Bench T1)", splitTag = "GZCLP",
                    slots = listOf(
                        RoutineExerciseSlot("bb_bench_press", 5, 3, 3, 1.5, 180, ProgressionPolicy.GREYSKULL),
                        RoutineExerciseSlot("bb_back_squat", 3, 10, 10, 2.0, 150, ProgressionPolicy.LINEAR),
                        RoutineExerciseSlot("lat_pulldown", 3, 12, 15, 1.0, 75, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_gz_d4", name = "GZCLP Day 4 (Deadlift T1)", splitTag = "GZCLP",
                    slots = listOf(
                        RoutineExerciseSlot("bb_deadlift", 5, 3, 3, 1.5, 180, ProgressionPolicy.GREYSKULL),
                        RoutineExerciseSlot("bb_ohp", 3, 10, 10, 2.0, 120, ProgressionPolicy.LINEAR),
                        RoutineExerciseSlot("db_single_row", 3, 12, 15, 1.0, 75, ProgressionPolicy.DOUBLE)
                    )
                )
            )
        ),

        // 6. Wendler 5/3/1 (4-Day)
        StarterProgram(
            id = "sp_531",
            name = "Wendler 5/3/1",
            level = "Intermediate",
            daysPerWeek = 4,
            summary = "Monthly wave progression built on 90% Training Max with sustainable AMRAP top sets.",
            scheduleMode = ScheduleMode.WEEKDAY_GRID,
            weekdayPreset = mapOf(1 to 0, 2 to 1, 4 to 2, 5 to 3),
            routines = listOf(
                RoutineTemplate(
                    id = "sp_531_ohp", name = "5/3/1 • OHP Day", splitTag = "5/3/1",
                    slots = listOf(
                        RoutineExerciseSlot("bb_ohp", 3, 1, 5, 1.0, 180, ProgressionPolicy.WENDLER, setScheme = SetScheme.TOPSET_BACKOFF),
                        RoutineExerciseSlot("weighted_dip", 4, 8, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("pull_up", 4, 6, 10, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("face_pull", 3, 15, 20, 1.0, 60, ProgressionPolicy.STEADY)
                    )
                ),
                RoutineTemplate(
                    id = "sp_531_dl", name = "5/3/1 • Deadlift Day", splitTag = "5/3/1",
                    slots = listOf(
                        RoutineExerciseSlot("bb_deadlift", 3, 1, 5, 1.0, 210, ProgressionPolicy.WENDLER, setScheme = SetScheme.TOPSET_BACKOFF),
                        RoutineExerciseSlot("bb_rdl", 3, 8, 10, 2.0, 120, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("hanging_leg_raise", 4, 10, 15, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_531_bench", name = "5/3/1 • Bench Day", splitTag = "5/3/1",
                    slots = listOf(
                        RoutineExerciseSlot("bb_bench_press", 3, 1, 5, 1.0, 180, ProgressionPolicy.WENDLER, setScheme = SetScheme.TOPSET_BACKOFF),
                        RoutineExerciseSlot("db_incline_press", 3, 10, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("bb_row", 4, 8, 10, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("tricep_pushdown", 3, 12, 15, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_531_sq", name = "5/3/1 • Squat Day", splitTag = "5/3/1",
                    slots = listOf(
                        RoutineExerciseSlot("bb_back_squat", 3, 1, 5, 1.0, 210, ProgressionPolicy.WENDLER, setScheme = SetScheme.TOPSET_BACKOFF),
                        RoutineExerciseSlot("leg_press", 3, 10, 12, 1.5, 120, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("lying_leg_curl", 3, 10, 15, 1.0, 75, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("standing_calf_raise", 4, 12, 16, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                )
            )
        ),

        // 7. PHUL
        StarterProgram(
            id = "sp_phul",
            name = "PHUL (Power Hypertrophy)",
            level = "Advanced",
            daysPerWeek = 4,
            summary = "Two heavy power days paired with two high-volume hypertrophy days each week.",
            scheduleMode = ScheduleMode.WEEKDAY_GRID,
            weekdayPreset = mapOf(1 to 0, 2 to 1, 4 to 2, 5 to 3),
            routines = listOf(
                RoutineTemplate(
                    id = "sp_phul_up", name = "Upper Power", splitTag = "PHUL",
                    slots = listOf(
                        RoutineExerciseSlot("bb_bench_press", 4, 3, 5, 1.5, 180, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("bb_incline_bench", 3, 6, 8, 1.5, 120, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("bb_row", 4, 3, 5, 1.5, 150, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("bb_ohp", 3, 5, 8, 1.5, 120, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("bb_curl", 3, 6, 10, 1.0, 75, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_phul_lp", name = "Lower Power", splitTag = "PHUL",
                    slots = listOf(
                        RoutineExerciseSlot("bb_back_squat", 4, 3, 5, 1.5, 180, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("bb_deadlift", 3, 3, 5, 1.5, 210, ProgressionPolicy.FORM_GATED),
                        RoutineExerciseSlot("leg_press", 3, 8, 12, 1.5, 120, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("lying_leg_curl", 3, 6, 10, 1.0, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("standing_calf_raise", 4, 6, 10, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_phul_uh", name = "Upper Hypertrophy", splitTag = "PHUL",
                    slots = listOf(
                        RoutineExerciseSlot("db_incline_press", 4, 8, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("cable_chest_fly", 3, 12, 15, 1.0, 60, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("seated_cable_row", 4, 8, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("cable_lateral_raise", 4, 12, 16, 1.0, 60, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("overhead_tricep_ext", 3, 10, 15, 1.0, 60, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("hammer_curl", 3, 10, 14, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                ),
                RoutineTemplate(
                    id = "sp_phul_lh", name = "Lower Hypertrophy", splitTag = "PHUL",
                    slots = listOf(
                        RoutineExerciseSlot("hack_squat", 4, 8, 12, 1.5, 120, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("db_rdl", 4, 8, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("db_lunge", 3, 10, 12, 1.5, 90, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("leg_extension", 3, 12, 15, 1.0, 60, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("seated_leg_curl", 3, 12, 15, 1.0, 60, ProgressionPolicy.DOUBLE),
                        RoutineExerciseSlot("seated_calf_raise", 4, 12, 20, 1.0, 60, ProgressionPolicy.DOUBLE)
                    )
                )
            )
        )
    )
}
