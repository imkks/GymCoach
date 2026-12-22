"""Canonical Top 200 gym exercise catalog & fuzzy name matcher.

Ranks 1-48 match the exact built-in IDs in:
  android/app/src/main/java/com/evertrail/gymcoach/tracker/ExerciseCatalog.kt
Ranks 49-200 cover the next 152 most popular strength, hypertrophy, core,
and conditioning exercises across all major muscle groups.
"""
from __future__ import annotations

from dataclasses import dataclass, asdict
from difflib import SequenceMatcher
import re
from typing import Optional


@dataclass(frozen=True)
class ExerciseSpec:
    rank: int
    id: str
    name: str
    category: str          # legs, glutes, chest, back, shoulders, arms, core, full_body
    primary_muscle: str
    secondary_muscles: tuple[str, ...]
    equipment: str
    expected_view: str     # "side" or "front"
    expected_start: str    # "bottom" or "top"
    aliases: tuple[str, ...] = ()
    search_terms: tuple[str, ...] = ()

    def to_dict(self) -> dict:
        d = asdict(self)
        d["secondary_muscles"] = list(self.secondary_muscles)
        d["aliases"] = list(self.aliases)
        d["search_terms"] = list(self.search_terms)
        return d


def _ex(
    rank: int,
    eid: str,
    name: str,
    category: str,
    primary_muscle: str,
    secondary: list[str],
    equipment: str,
    view: str = "side",
    start: str = "bottom",
    aliases: tuple[str, ...] = (),
    search: tuple[str, ...] = (),
) -> ExerciseSpec:
    s_terms = search if search else (name.lower(),) + tuple(a.lower() for a in aliases[:2])
    return ExerciseSpec(
        rank=rank,
        id=eid,
        name=name,
        category=category,
        primary_muscle=primary_muscle,
        secondary_muscles=tuple(secondary),
        equipment=equipment,
        expected_view=view,
        expected_start=start,
        aliases=aliases,
        search_terms=s_terms,
    )


TOP_200_EXERCISES: list[ExerciseSpec] = [
    # =========================================================================
    # RANKS 1-48: Exact GymCoach built-in ExerciseCatalog.kt IDs
    # =========================================================================
    # Legs: Squat / Quad
    _ex(1, "bb_back_squat", "Barbell Back Squat", "legs", "QUADS", ["GLUTES", "ADDUCTORS", "LOWER_BACK", "ABS"], "BARBELL", "side", "top",
        ("back squat", "squat", "squats", "high bar squat", "low bar squat", "barbell squat", "barbell full squat")),
    _ex(2, "bb_front_squat", "Barbell Front Squat", "legs", "QUADS", ["GLUTES", "UPPER_BACK", "ABS"], "BARBELL", "side", "top",
        ("front squat", "front squats")),
    _ex(3, "goblet_squat", "Goblet Squat", "legs", "QUADS", ["GLUTES", "ABS"], "DUMBBELL", "side", "top",
        ("kb goblet squat", "dumbbell goblet squat", "kettlebell goblet squat")),
    _ex(4, "leg_press", "Leg Press", "legs", "QUADS", ["GLUTES", "ADDUCTORS"], "MACHINE", "side", "top",
        ("45 degree leg press", "sled leg press", "machine leg press", "seated leg press")),
    _ex(5, "hack_squat", "Hack Squat", "legs", "QUADS", ["GLUTES"], "MACHINE", "side", "top",
        ("machine hack squat", "sled hack squat")),
    _ex(6, "leg_extension", "Leg Extension", "legs", "QUADS", [], "MACHINE", "side", "bottom",
        ("quad extension", "machine leg extension", "leg extensions", "seated leg extension")),
    _ex(7, "db_lunge", "Dumbbell Walking Lunge", "legs", "QUADS", ["GLUTES", "HAMSTRINGS", "ADDUCTORS"], "DUMBBELL", "side", "top",
        ("lunges", "lunge", "walking lunge", "dumbbell lunge", "forward lunge")),
    _ex(8, "bulgarian_split_squat", "Bulgarian Split Squat", "glutes", "GLUTES", ["QUADS", "ADDUCTORS"], "DUMBBELL", "side", "top",
        ("bss", "split squat", "rear foot elevated split squat", "bulgarian split squats", "dumbbell bulgarian split squat")),
    # Legs: Hinge / Posterior / Lower leg
    _ex(9, "bb_deadlift", "Barbell Deadlift", "legs", "LOWER_BACK", ["HAMSTRINGS", "GLUTES", "TRAPS", "FOREARMS", "UPPER_BACK"], "BARBELL", "side", "bottom",
        ("conventional deadlift", "deadlift", "deadlifts", "dl", "barbell conventional deadlift")),
    _ex(10, "bb_rdl", "Romanian Deadlift (Barbell)", "legs", "HAMSTRINGS", ["GLUTES", "LOWER_BACK", "FOREARMS"], "BARBELL", "side", "top",
        ("rdl", "barbell rdl", "romanian deadlift", "barbell romanian deadlift", "stiff leg deadlift", "romanian deadlifts")),
    _ex(11, "db_rdl", "Romanian Deadlift (Dumbbell)", "legs", "HAMSTRINGS", ["GLUTES", "LOWER_BACK"], "DUMBBELL", "side", "top",
        ("db rdl", "dumbbell rdl", "dumbbell romanian deadlift")),
    _ex(12, "bb_hip_thrust", "Barbell Hip Thrust", "glutes", "GLUTES", ["HAMSTRINGS", "ADDUCTORS"], "BARBELL", "side", "bottom",
        ("hip thrust", "hip thrusts", "barbell hip thrusts")),
    _ex(13, "lying_leg_curl", "Lying Leg Curl", "legs", "HAMSTRINGS", ["CALVES"], "MACHINE", "side", "bottom",
        ("hamstring curl", "leg curl", "prone leg curl", "machine lying leg curl")),
    _ex(14, "seated_leg_curl", "Seated Leg Curl", "legs", "HAMSTRINGS", [], "MACHINE", "side", "top",
        ("seated hamstring curl", "machine seated leg curl")),
    _ex(15, "standing_calf_raise", "Standing Calf Raise", "legs", "CALVES", [], "MACHINE", "side", "bottom",
        ("calf raise", "calf raises", "calves", "standing calf raises")),
    _ex(16, "seated_calf_raise", "Seated Calf Raise", "legs", "CALVES", [], "MACHINE", "side", "bottom",
        ("soleus raise", "seated calf raises")),
    _ex(17, "tibialis_raise", "Tibialis Raise", "legs", "TIBIALIS", [], "BODYWEIGHT", "side", "bottom",
        ("tib raise", "shin raise", "tibialis anterior raise")),
    _ex(18, "adductor_machine", "Hip Adduction Machine", "legs", "ADDUCTORS", [], "MACHINE", "front", "bottom",
        ("adductors", "inner thigh", "hip adduction", "seated hip adduction")),
    # Push: Chest
    _ex(19, "bb_bench_press", "Barbell Bench Press", "chest", "CHEST", ["FRONT_DELTS", "TRICEPS"], "BARBELL", "side", "top",
        ("bench press", "flat bench", "bb bench", "barbell flat bench press", "flat barbell bench press")),
    _ex(20, "bb_incline_bench", "Incline Barbell Bench Press", "chest", "CHEST", ["FRONT_DELTS", "TRICEPS"], "BARBELL", "side", "top",
        ("incline bench", "incline press", "incline barbell press", "barbell incline bench press", "incline bench press")),
    _ex(21, "db_bench_press", "Dumbbell Bench Press", "chest", "CHEST", ["FRONT_DELTS", "TRICEPS"], "DUMBBELL", "side", "top",
        ("db bench", "dumbbell chest press", "flat dumbbell press", "dumbbell flat bench press")),
    _ex(22, "db_incline_press", "Incline Dumbbell Press", "chest", "CHEST", ["FRONT_DELTS", "TRICEPS"], "DUMBBELL", "side", "top",
        ("incline db press", "incline dumbbell bench", "dumbbell incline bench press", "incline dumbbell chest press")),
    _ex(23, "cable_chest_fly", "Cable Chest Fly", "chest", "CHEST", ["FRONT_DELTS"], "CABLE", "front", "bottom",
        ("cable fly", "cable flyes", "chest fly", "cable crossover", "standing cable fly")),
    _ex(24, "machine_chest_press", "Machine Chest Press", "chest", "CHEST", ["FRONT_DELTS", "TRICEPS"], "MACHINE", "side", "bottom",
        ("chest press machine", "seated chest press", "lever chest press")),
    _ex(25, "push_up", "Push-Up", "chest", "CHEST", ["FRONT_DELTS", "TRICEPS", "ABS"], "BODYWEIGHT", "side", "top",
        ("pushup", "pushups", "push ups", "press up", "standard push-up")),
    _ex(26, "weighted_dip", "Weighted Dip", "chest", "CHEST", ["TRICEPS", "FRONT_DELTS"], "BODYWEIGHT", "side", "top",
        ("dips", "dip", "chest dip", "parallel bar dip", "tricep dip", "bodyweight dip")),
    # Push: Shoulders / Triceps
    _ex(27, "bb_ohp", "Barbell Overhead Press", "shoulders", "FRONT_DELTS", ["SIDE_DELTS", "TRICEPS", "UPPER_BACK", "ABS"], "BARBELL", "side", "bottom",
        ("ohp", "overhead press", "military press", "barbell shoulder press", "strict press", "standing barbell press")),
    _ex(28, "db_ohp", "Dumbbell Overhead Press", "shoulders", "FRONT_DELTS", ["SIDE_DELTS", "TRICEPS"], "DUMBBELL", "front", "bottom",
        ("db ohp", "dumbbell shoulder press", "seated db press", "seated dumbbell shoulder press", "shoulder press")),
    _ex(29, "db_lateral_raise", "Dumbbell Lateral Raise", "shoulders", "SIDE_DELTS", ["TRAPS"], "DUMBBELL", "front", "bottom",
        ("lateral raise", "lateral raises", "side raise", "side lateral raise", "dumbbell side raise")),
    _ex(30, "cable_lateral_raise", "Cable Lateral Raise", "shoulders", "SIDE_DELTS", [], "CABLE", "front", "bottom",
        ("single arm cable lateral raise", "one arm cable lateral raise")),
    _ex(31, "tricep_pushdown", "Cable Triceps Pushdown", "arms", "TRICEPS", [], "CABLE", "side", "top",
        ("rope pushdown", "triceps pushdown", "tricep pushdown", "cable pushdown", "tricep pressdown")),
    _ex(32, "overhead_tricep_ext", "Overhead Cable Triceps Extension", "arms", "TRICEPS", [], "CABLE", "side", "bottom",
        ("katana extension", "overhead tricep extension", "cable overhead triceps extension", "overhead extension")),
    _ex(33, "ez_skullcrusher", "EZ-Bar Skullcrusher", "arms", "TRICEPS", [], "EZ_BAR", "side", "top",
        ("lying tricep extension", "skull crusher", "skullcrusher", "skullcrushers", "lying triceps extension")),
    # Pull: Back / Biceps
    _ex(34, "pull_up", "Pull-Up", "back", "LATS", ["UPPER_BACK", "BICEPS", "FOREARMS"], "BODYWEIGHT", "front", "bottom",
        ("pullup", "pullups", "pull ups", "weighted pullup", "wide grip pull up")),
    _ex(35, "lat_pulldown", "Lat Pulldown", "back", "LATS", ["UPPER_BACK", "BICEPS"], "CABLE", "front", "top",
        ("pulldown", "wide grip pulldown", "cable pulldown", "cable lat pulldown", "lat pull down")),
    _ex(36, "bb_row", "Barbell Bent-Over Row", "back", "UPPER_BACK", ["LATS", "REAR_DELTS", "BICEPS", "LOWER_BACK"], "BARBELL", "side", "bottom",
        ("bent over row", "barbell row", "bb row", "bent-over barbell row", "barbell rows")),
    _ex(37, "db_single_row", "One-Arm Dumbbell Row", "back", "LATS", ["UPPER_BACK", "BICEPS", "REAR_DELTS"], "DUMBBELL", "side", "bottom",
        ("db row", "single arm row", "dumbbell row", "one arm row", "single arm dumbbell row")),
    _ex(38, "seated_cable_row", "Seated Cable Row", "back", "UPPER_BACK", ["LATS", "BICEPS", "REAR_DELTS"], "CABLE", "side", "bottom",
        ("cable row", "low row", "seated row", "cable seated row")),
    _ex(39, "chest_supported_row", "Chest-Supported Row", "back", "UPPER_BACK", ["LATS", "REAR_DELTS", "BICEPS"], "MACHINE", "side", "bottom",
        ("t bar row", "incline row", "chest supported machine row", "t-bar row")),
    _ex(40, "face_pull", "Cable Face Pull", "shoulders", "REAR_DELTS", ["UPPER_BACK", "TRAPS"], "CABLE", "side", "bottom",
        ("face pull", "face pulls", "rope face pull")),
    _ex(41, "rear_delt_fly", "Rear Delt Fly", "shoulders", "REAR_DELTS", ["UPPER_BACK"], "DUMBBELL", "side", "bottom",
        ("reverse fly", "bent over lateral raise", "dumbbell rear delt fly", "rear delt raise")),
    _ex(42, "bb_shrug", "Barbell Shrug", "shoulders", "TRAPS", ["FOREARMS"], "BARBELL", "front", "bottom",
        ("shrug", "shrugs", "barbell shrugs")),
    _ex(43, "db_bicep_curl", "Dumbbell Bicep Curl", "arms", "BICEPS", ["FOREARMS"], "DUMBBELL", "side", "bottom",
        ("bicep curl", "bicep curls", "curl", "db curl", "dumbbell curl", "biceps curl", "standing dumbbell curl")),
    _ex(44, "bb_curl", "Barbell / EZ-Bar Curl", "arms", "BICEPS", ["FOREARMS"], "EZ_BAR", "side", "bottom",
        ("ez curl", "ez bar curl", "barbell curl", "barbell biceps curl", "barbell curls")),
    _ex(45, "hammer_curl", "Dumbbell Hammer Curl", "arms", "BICEPS", ["FOREARMS"], "DUMBBELL", "side", "bottom",
        ("hammer curl", "hammer curls", "db hammer curl")),
    _ex(46, "wrist_curl", "Forearm Wrist Curl", "arms", "FOREARMS", [], "DUMBBELL", "side", "bottom",
        ("wrist curl", "wrist curls", "dumbbell wrist curl", "barbell wrist curl")),
    # Core
    _ex(47, "hanging_leg_raise", "Hanging Leg Raise", "core", "ABS", ["FOREARMS"], "BODYWEIGHT", "side", "bottom",
        ("leg raise", "leg raises", "captains chair leg raise", "hanging knee raise")),
    _ex(48, "cable_crunch", "Cable Crunch", "core", "ABS", [], "CABLE", "side", "top",
        ("ab crunch", "kneeling crunch", "kneeling cable crunch", "rope crunch")),

    # =========================================================================
    # RANKS 49-88: Legs & Glutes (40 exercises)
    # =========================================================================
    _ex(49, "sumo_deadlift", "Sumo Deadlift", "legs", "GLUTES", ["QUADS", "HAMSTRINGS", "ADDUCTORS", "LOWER_BACK"], "BARBELL", "front", "bottom", ("barbell sumo deadlift",)),
    _ex(50, "trap_bar_deadlift", "Trap Bar Deadlift", "legs", "QUADS", ["GLUTES", "HAMSTRINGS", "TRAPS", "LOWER_BACK"], "BARBELL", "side", "bottom", ("hex bar deadlift",)),
    _ex(51, "box_squat", "Barbell Box Squat", "legs", "GLUTES", ["QUADS", "HAMSTRINGS"], "BARBELL", "side", "top", ("box squat",)),
    _ex(52, "pause_squat", "Pause Back Squat", "legs", "QUADS", ["GLUTES", "LOWER_BACK"], "BARBELL", "side", "top", ("pause squat",)),
    _ex(53, "zercher_squat", "Zercher Squat", "legs", "QUADS", ["GLUTES", "UPPER_BACK", "ABS"], "BARBELL", "side", "top", ("barbell zercher squat",)),
    _ex(54, "smith_squat", "Smith Machine Squat", "legs", "QUADS", ["GLUTES"], "MACHINE", "side", "top", ("smith squat",)),
    _ex(55, "sissy_squat", "Sissy Squat", "legs", "QUADS", ["ABS"], "BODYWEIGHT", "side", "top", ("bodyweight sissy squat",)),
    _ex(56, "pendulum_squat", "Pendulum Squat", "legs", "QUADS", ["GLUTES"], "MACHINE", "side", "top", ("machine pendulum squat",)),
    _ex(57, "belt_squat", "Belt Squat", "legs", "QUADS", ["GLUTES"], "MACHINE", "side", "top", ("machine belt squat",)),
    _ex(58, "overhead_squat", "Barbell Overhead Squat", "legs", "QUADS", ["GLUTES", "FRONT_DELTS", "ABS"], "BARBELL", "side", "top", ("overhead squat",)),
    _ex(59, "pistol_squat", "Pistol Squat", "legs", "QUADS", ["GLUTES", "ABS"], "BODYWEIGHT", "side", "top", ("single leg squat", "one leg squat")),
    _ex(60, "bodyweight_squat", "Bodyweight Air Squat", "legs", "QUADS", ["GLUTES"], "BODYWEIGHT", "side", "top", ("air squat", "bodyweight squat", "free squat")),
    _ex(61, "jump_squat", "Jump Squat", "legs", "QUADS", ["GLUTES", "CALVES"], "BODYWEIGHT", "side", "top", ("squat jump", "plyometric squat")),
    _ex(62, "sumo_squat", "Dumbbell Sumo Squat", "legs", "ADDUCTORS", ["QUADS", "GLUTES"], "DUMBBELL", "front", "top", ("sumo squat", "plie squat")),
    _ex(63, "step_up", "Dumbbell Step-Up", "legs", "QUADS", ["GLUTES"], "DUMBBELL", "side", "bottom", ("step up", "step ups", "box step up")),
    _ex(64, "reverse_lunge", "Dumbbell Reverse Lunge", "legs", "GLUTES", ["QUADS", "HAMSTRINGS"], "DUMBBELL", "side", "top", ("reverse lunge", "backward lunge")),
    _ex(65, "lateral_lunge", "Side / Lateral Lunge", "legs", "ADDUCTORS", ["QUADS", "GLUTES"], "DUMBBELL", "front", "top", ("side lunge", "lateral lunge")),
    _ex(66, "curtsy_lunge", "Curtsy Lunge", "glutes", "GLUTES", ["QUADS", "ADDUCTORS"], "DUMBBELL", "front", "top", ("crossover lunge",)),
    _ex(67, "barbell_lunge", "Barbell Lunge", "legs", "QUADS", ["GLUTES", "HAMSTRINGS"], "BARBELL", "side", "top", ("barbell walking lunge",)),
    _ex(68, "glute_bridge", "Bodyweight Glute Bridge", "glutes", "GLUTES", ["HAMSTRINGS"], "BODYWEIGHT", "side", "bottom", ("glute bridge", "hip bridge", "floor bridge")),
    _ex(69, "single_leg_glute_bridge", "Single-Leg Glute Bridge", "glutes", "GLUTES", ["HAMSTRINGS"], "BODYWEIGHT", "side", "bottom", ("one leg glute bridge",)),
    _ex(70, "kas_glute_bridge", "Kas Glute Bridge", "glutes", "GLUTES", [], "BARBELL", "side", "bottom", ("short range hip thrust",)),
    _ex(71, "single_leg_rdl", "Single-Leg Romanian Deadlift", "glutes", "HAMSTRINGS", ["GLUTES", "LOWER_BACK"], "DUMBBELL", "side", "top", ("single leg rdl", "one leg rdl")),
    _ex(72, "stiff_leg_deadlift", "Stiff-Legged Deadlift", "legs", "HAMSTRINGS", ["GLUTES", "LOWER_BACK"], "BARBELL", "side", "bottom", ("stiff leg deadlift", "straight leg deadlift")),
    _ex(73, "good_morning", "Barbell Good Morning", "legs", "HAMSTRINGS", ["GLUTES", "LOWER_BACK"], "BARBELL", "side", "top", ("good morning", "good mornings")),
    _ex(74, "nordic_curl", "Nordic Hamstring Curl", "legs", "HAMSTRINGS", [], "BODYWEIGHT", "side", "top", ("nordic curl", "russian leg curl")),
    _ex(75, "glute_ham_raise", "Glute-Ham Raise", "legs", "HAMSTRINGS", ["GLUTES", "LOWER_BACK"], "BODYWEIGHT", "side", "top", ("ghr", "glute ham developer")),
    _ex(76, "back_extension", "45-Degree Back Extension", "glutes", "LOWER_BACK", ["GLUTES", "HAMSTRINGS"], "BODYWEIGHT", "side", "bottom", ("hyperextension", "hyperextensions", "roman chair")),
    _ex(77, "reverse_hyper", "Reverse Hyperextension", "glutes", "GLUTES", ["HAMSTRINGS", "LOWER_BACK"], "MACHINE", "side", "bottom", ("reverse hyper",)),
    _ex(78, "hip_abduction_machine", "Hip Abduction Machine", "glutes", "GLUTES", [], "MACHINE", "front", "bottom", ("abductor machine", "seated hip abduction", "hip abduction")),
    _ex(79, "cable_glute_kickback", "Cable Glute Kickback", "glutes", "GLUTES", ["HAMSTRINGS"], "CABLE", "side", "bottom", ("glute kickback", "cable kickback", "donkey kick")),
    _ex(80, "cable_pull_through", "Cable Pull-Through", "glutes", "GLUTES", ["HAMSTRINGS", "LOWER_BACK"], "CABLE", "side", "bottom", ("pull through", "rope pull through")),
    _ex(81, "smith_hip_thrust", "Smith Machine Hip Thrust", "glutes", "GLUTES", ["HAMSTRINGS"], "MACHINE", "side", "bottom", ("machine hip thrust",)),
    _ex(82, "frog_pump", "Frog Pump", "glutes", "GLUTES", [], "BODYWEIGHT", "side", "bottom", ("glute frog pump",)),
    _ex(83, "fire_hydrant", "Fire Hydrant", "glutes", "GLUTES", [], "BODYWEIGHT", "front", "bottom", ("hip circle", "quadruped hip abduction")),
    _ex(84, "clamshell", "Banded Clamshell", "glutes", "GLUTES", [], "BAND", "side", "bottom", ("clamshell", "side lying clamshell")),
    _ex(85, "single_leg_press", "Single-Leg Press", "legs", "QUADS", ["GLUTES"], "MACHINE", "side", "top", ("one leg press",)),
    _ex(86, "donkey_calf_raise", "Donkey Calf Raise", "legs", "CALVES", [], "MACHINE", "side", "bottom", ("bent over calf raise",)),
    _ex(87, "single_leg_calf_raise", "Single-Leg Calf Raise", "legs", "CALVES", [], "BODYWEIGHT", "side", "bottom", ("one leg calf raise",)),
    _ex(88, "wall_sit", "Wall Sit", "legs", "QUADS", ["GLUTES"], "BODYWEIGHT", "side", "bottom", ("isometric wall sit",)),

    # =========================================================================
    # RANKS 89-112: Chest (24 exercises)
    # =========================================================================
    _ex(89, "decline_bb_bench", "Decline Barbell Bench Press", "chest", "CHEST", ["TRICEPS", "FRONT_DELTS"], "BARBELL", "side", "top", ("decline bench press", "decline bench")),
    _ex(90, "decline_db_bench", "Decline Dumbbell Bench Press", "chest", "CHEST", ["TRICEPS", "FRONT_DELTS"], "DUMBBELL", "side", "top", ("decline db press",)),
    _ex(91, "close_grip_bench", "Close-Grip Barbell Bench Press", "chest", "TRICEPS", ["CHEST", "FRONT_DELTS"], "BARBELL", "side", "top", ("close grip bench press", "cgbp")),
    _ex(92, "floor_press", "Barbell Floor Press", "chest", "CHEST", ["TRICEPS", "FRONT_DELTS"], "BARBELL", "side", "bottom", ("barbell floor press",)),
    _ex(93, "db_floor_press", "Dumbbell Floor Press", "chest", "CHEST", ["TRICEPS"], "DUMBBELL", "side", "bottom", ("floor press dumbbell",)),
    _ex(94, "smith_bench_press", "Smith Machine Bench Press", "chest", "CHEST", ["TRICEPS", "FRONT_DELTS"], "MACHINE", "side", "top", ("smith bench",)),
    _ex(95, "smith_incline_press", "Smith Machine Incline Press", "chest", "CHEST", ["FRONT_DELTS", "TRICEPS"], "MACHINE", "side", "top", ("incline smith press",)),
    _ex(96, "incline_machine_chest_press", "Incline Machine Chest Press", "chest", "CHEST", ["FRONT_DELTS", "TRICEPS"], "MACHINE", "side", "bottom", ("incline chest press machine",)),
    _ex(97, "db_chest_fly", "Dumbbell Chest Fly", "chest", "CHEST", ["FRONT_DELTS"], "DUMBBELL", "front", "bottom", ("dumbbell fly", "flat db fly", "chest fly")),
    _ex(98, "incline_db_fly", "Incline Dumbbell Fly", "chest", "CHEST", ["FRONT_DELTS"], "DUMBBELL", "front", "bottom", ("incline fly", "incline dumbbell flye")),
    _ex(99, "pec_deck", "Pec Deck Machine Fly", "chest", "CHEST", ["FRONT_DELTS"], "MACHINE", "front", "bottom", ("pec deck", "butterfly machine", "machine chest fly")),
    _ex(100, "low_to_high_cable_fly", "Low-to-High Cable Fly", "chest", "CHEST", ["FRONT_DELTS"], "CABLE", "front", "bottom", ("incline cable fly", "low cable fly")),
    _ex(101, "high_to_low_cable_fly", "High-to-Low Cable Fly", "chest", "CHEST", ["FRONT_DELTS"], "CABLE", "front", "top", ("decline cable fly", "high cable fly")),
    _ex(102, "db_pullover", "Dumbbell Pullover", "chest", "CHEST", ["LATS", "TRICEPS"], "DUMBBELL", "side", "bottom", ("dumbbell pullover", "chest pullover")),
    _ex(103, "svend_press", "Plate Svend Press", "chest", "CHEST", ["FRONT_DELTS"], "BARBELL", "side", "bottom", ("svend press", "plate chest press")),
    _ex(104, "diamond_push_up", "Diamond Push-Up", "chest", "TRICEPS", ["CHEST", "FRONT_DELTS"], "BODYWEIGHT", "side", "top", ("triangle push up", "close grip push up")),
    _ex(105, "incline_push_up", "Incline Push-Up", "chest", "CHEST", ["TRICEPS", "FRONT_DELTS"], "BODYWEIGHT", "side", "top", ("elevated push up",)),
    _ex(106, "decline_push_up", "Decline Push-Up", "chest", "CHEST", ["FRONT_DELTS", "TRICEPS"], "BODYWEIGHT", "side", "top", ("feet elevated push up",)),
    _ex(107, "wide_push_up", "Wide-Grip Push-Up", "chest", "CHEST", ["FRONT_DELTS"], "BODYWEIGHT", "side", "top", ("wide push up",)),
    _ex(108, "archer_push_up", "Archer Push-Up", "chest", "CHEST", ["TRICEPS", "FRONT_DELTS"], "BODYWEIGHT", "front", "top", ("archer pushup",)),
    _ex(109, "deficit_push_up", "Deficit Push-Up", "chest", "CHEST", ["TRICEPS", "FRONT_DELTS"], "BODYWEIGHT", "side", "top", ("deep push up",)),
    _ex(110, "plyo_push_up", "Clap / Plyometric Push-Up", "chest", "CHEST", ["TRICEPS", "FRONT_DELTS"], "BODYWEIGHT", "side", "top", ("clap push up", "plyometric pushup")),
    _ex(111, "assisted_dip", "Machine Assisted Dip", "chest", "CHEST", ["TRICEPS", "FRONT_DELTS"], "MACHINE", "side", "top", ("assisted dip",)),
    _ex(112, "spoto_press", "Spoto Press", "chest", "CHEST", ["TRICEPS", "FRONT_DELTS"], "BARBELL", "side", "top", ("barbell spoto press",)),

    # =========================================================================
    # RANKS 113-138: Back (26 exercises)
    # =========================================================================
    _ex(113, "chin_up", "Chin-Up", "back", "LATS", ["BICEPS", "UPPER_BACK"], "BODYWEIGHT", "front", "bottom", ("chinup", "chin ups", "underhand pull up")),
    _ex(114, "neutral_pull_up", "Neutral-Grip Pull-Up", "back", "LATS", ["UPPER_BACK", "BICEPS"], "BODYWEIGHT", "front", "bottom", ("neutral grip pullup",)),
    _ex(115, "assisted_pull_up", "Assisted Pull-Up Machine", "back", "LATS", ["BICEPS", "UPPER_BACK"], "MACHINE", "front", "bottom", ("assisted pull up",)),
    _ex(116, "inverted_row", "Inverted Row", "back", "UPPER_BACK", ["LATS", "BICEPS", "REAR_DELTS"], "BODYWEIGHT", "side", "bottom", ("australian pull up", "bodyweight row")),
    _ex(117, "pendlay_row", "Pendlay Row", "back", "UPPER_BACK", ["LATS", "LOWER_BACK", "BICEPS"], "BARBELL", "side", "bottom", ("barbell pendlay row",)),
    _ex(118, "underhand_bb_row", "Underhand Barbell Row", "back", "LATS", ["UPPER_BACK", "BICEPS"], "BARBELL", "side", "bottom", ("yates row", "reverse grip row")),
    _ex(119, "seal_row", "Seal Row", "back", "UPPER_BACK", ["LATS", "REAR_DELTS", "BICEPS"], "BARBELL", "side", "bottom", ("bench supported barbell row",)),
    _ex(120, "meadows_row", "Meadows Row", "back", "LATS", ["UPPER_BACK", "REAR_DELTS"], "BARBELL", "side", "bottom", ("landmine single arm row",)),
    _ex(121, "landmine_row", "Landmine Row", "back", "UPPER_BACK", ["LATS", "BICEPS"], "BARBELL", "side", "bottom", ("t bar landmine row",)),
    _ex(122, "db_incline_row", "Incline Dumbbell Row", "back", "UPPER_BACK", ["LATS", "REAR_DELTS", "BICEPS"], "DUMBBELL", "side", "bottom", ("chest supported dumbbell row",)),
    _ex(123, "renegade_row", "Renegade Row", "back", "UPPER_BACK", ["ABS", "LATS", "BICEPS"], "DUMBBELL", "side", "bottom", ("plank dumbbell row",)),
    _ex(124, "wide_cable_row", "Wide-Grip Seated Cable Row", "back", "UPPER_BACK", ["REAR_DELTS", "LATS"], "CABLE", "side", "bottom", ("wide grip cable row",)),
    _ex(125, "single_arm_cable_row", "Single-Arm Cable Row", "back", "LATS", ["UPPER_BACK", "BICEPS"], "CABLE", "side", "bottom", ("one arm cable row",)),
    _ex(126, "close_grip_pulldown", "Close-Grip Lat Pulldown", "back", "LATS", ["BICEPS", "UPPER_BACK"], "CABLE", "side", "top", ("v bar pulldown", "neutral grip pulldown")),
    _ex(127, "underhand_pulldown", "Reverse-Grip Lat Pulldown", "back", "LATS", ["BICEPS"], "CABLE", "front", "top", ("supinated pulldown",)),
    _ex(128, "single_arm_pulldown", "Single-Arm Cable Lat Pulldown", "back", "LATS", ["BICEPS"], "CABLE", "front", "top", ("one arm lat pulldown",)),
    _ex(129, "straight_arm_pulldown", "Straight-Arm Cable Pulldown", "back", "LATS", ["ABS", "TRICEPS"], "CABLE", "side", "top", ("straight arm pulldown", "rope pullover")),
    _ex(130, "machine_row", "Seated Machine Row", "back", "UPPER_BACK", ["LATS", "BICEPS"], "MACHINE", "side", "bottom", ("hammer strength row", "lever row")),
    _ex(131, "machine_high_row", "Machine High Row", "back", "LATS", ["UPPER_BACK", "BICEPS"], "MACHINE", "side", "top", ("high row machine",)),
    _ex(132, "machine_pullover", "Machine Pullover", "back", "LATS", ["CHEST"], "MACHINE", "side", "top", ("nautilus pullover",)),
    _ex(133, "rack_pull", "Barbell Rack Pull", "back", "UPPER_BACK", ["TRAPS", "LOWER_BACK", "GLUTES"], "BARBELL", "side", "bottom", ("rack pull", "block pull")),
    _ex(134, "superman_hold", "Superman Back Extension", "back", "LOWER_BACK", ["GLUTES"], "BODYWEIGHT", "side", "bottom", ("superman",)),
    _ex(135, "muscle_up", "Bar Muscle-Up", "back", "LATS", ["CHEST", "TRICEPS", "ABS"], "BODYWEIGHT", "side", "bottom", ("muscle up",)),
    _ex(136, "scapular_pull_up", "Scapular Pull-Up", "back", "LATS", ["UPPER_BACK"], "BODYWEIGHT", "front", "bottom", ("scap pull up",)),
    _ex(137, "cable_lat_prayer", "Kneeling Cable Pullover", "back", "LATS", ["ABS"], "CABLE", "side", "top", ("lat prayer",)),
    _ex(138, "kroc_row", "Heavy Kroc Row", "back", "UPPER_BACK", ["LATS", "FOREARMS"], "DUMBBELL", "side", "bottom", ("kroc row",)),

    # =========================================================================
    # RANKS 139-158: Shoulders (20 exercises)
    # =========================================================================
    _ex(139, "arnold_press", "Arnold Dumbbell Press", "shoulders", "FRONT_DELTS", ["SIDE_DELTS", "TRICEPS"], "DUMBBELL", "front", "bottom", ("arnold press",)),
    _ex(140, "machine_shoulder_press", "Machine Shoulder Press", "shoulders", "FRONT_DELTS", ["SIDE_DELTS", "TRICEPS"], "MACHINE", "side", "bottom", ("shoulder press machine",)),
    _ex(141, "smith_shoulder_press", "Smith Machine Overhead Press", "shoulders", "FRONT_DELTS", ["TRICEPS"], "MACHINE", "side", "bottom", ("smith overhead press",)),
    _ex(142, "landmine_press", "Single-Arm Landmine Press", "shoulders", "FRONT_DELTS", ["CHEST", "TRICEPS", "ABS"], "BARBELL", "side", "bottom", ("landmine press",)),
    _ex(143, "push_press", "Barbell Push Press", "shoulders", "FRONT_DELTS", ["QUADS", "TRICEPS", "GLUTES"], "BARBELL", "side", "bottom", ("push press",)),
    _ex(144, "z_press", "Barbell Z-Press", "shoulders", "FRONT_DELTS", ["ABS", "TRICEPS"], "BARBELL", "side", "bottom", ("seated floor press",)),
    _ex(145, "pike_push_up", "Pike Push-Up", "shoulders", "FRONT_DELTS", ["TRICEPS"], "BODYWEIGHT", "side", "top", ("pike pushup",)),
    _ex(146, "handstand_push_up", "Handstand Push-Up", "shoulders", "FRONT_DELTS", ["TRICEPS", "UPPER_BACK"], "BODYWEIGHT", "side", "top", ("hspu", "wall handstand push up")),
    _ex(147, "upright_row", "Barbell / EZ Upright Row", "shoulders", "SIDE_DELTS", ["TRAPS", "BICEPS"], "BARBELL", "front", "bottom", ("upright row", "dumbbell upright row")),
    _ex(148, "db_front_raise", "Dumbbell Front Raise", "shoulders", "FRONT_DELTS", [], "DUMBBELL", "side", "bottom", ("front raise", "front raises")),
    _ex(149, "plate_front_raise", "Plate Front Raise", "shoulders", "FRONT_DELTS", [], "BARBELL", "side", "bottom", ("weight plate raise",)),
    _ex(150, "cable_front_raise", "Cable Front Raise", "shoulders", "FRONT_DELTS", [], "CABLE", "side", "bottom", ("front cable raise",)),
    _ex(151, "machine_lateral_raise", "Machine Lateral Raise", "shoulders", "SIDE_DELTS", [], "MACHINE", "front", "bottom", ("lateral raise machine",)),
    _ex(152, "lean_away_lateral_raise", "Lean-Away Cable Lateral Raise", "shoulders", "SIDE_DELTS", [], "CABLE", "front", "bottom", ("egyptian lateral raise",)),
    _ex(153, "lu_raise", "Full-ROM Lateral / Lu Raise", "shoulders", "SIDE_DELTS", ["TRAPS", "FRONT_DELTS"], "DUMBBELL", "front", "bottom", ("lu raise",)),
    _ex(154, "incline_y_raise", "Incline Y-Raise", "shoulders", "REAR_DELTS", ["TRAPS", "SIDE_DELTS"], "DUMBBELL", "front", "bottom", ("y raise", "cable y raise")),
    _ex(155, "reverse_pec_deck", "Reverse Pec Deck Fly", "shoulders", "REAR_DELTS", ["UPPER_BACK"], "MACHINE", "front", "bottom", ("rear delt machine", "reverse machine fly")),
    _ex(156, "cable_external_rotation", "Cable External Rotation", "shoulders", "REAR_DELTS", [], "CABLE", "front", "bottom", ("rotator cuff external rotation",)),
    _ex(157, "db_shrug", "Dumbbell Shrug", "shoulders", "TRAPS", ["FOREARMS"], "DUMBBELL", "front", "bottom", ("dumbbell shrugs", "db shrug")),
    _ex(158, "cuban_press", "Dumbbell Cuban Press", "shoulders", "REAR_DELTS", ["SIDE_DELTS", "FRONT_DELTS"], "DUMBBELL", "front", "bottom", ("cuban rotation",)),

    # =========================================================================
    # RANKS 159-180: Arms (22 exercises)
    # =========================================================================
    _ex(159, "incline_db_curl", "Incline Dumbbell Curl", "arms", "BICEPS", ["FOREARMS"], "DUMBBELL", "side", "bottom", ("incline curl",)),
    _ex(160, "preacher_curl", "Preacher Curl", "arms", "BICEPS", [], "EZ_BAR", "side", "bottom", ("ez preacher curl", "machine preacher curl")),
    _ex(161, "spider_curl", "Spider Curl", "arms", "BICEPS", [], "DUMBBELL", "side", "bottom", ("chest supported curl",)),
    _ex(162, "concentration_curl", "Concentration Curl", "arms", "BICEPS", [], "DUMBBELL", "front", "bottom", ("seated concentration curl",)),
    _ex(163, "cable_bicep_curl", "Cable Bicep Curl", "arms", "BICEPS", ["FOREARMS"], "CABLE", "side", "bottom", ("cable curl", "straight bar cable curl")),
    _ex(164, "bayesian_curl", "Bayesian Cable Curl", "arms", "BICEPS", [], "CABLE", "side", "bottom", ("behind back cable curl",)),
    _ex(165, "reverse_curl", "Barbell / EZ Reverse Curl", "arms", "FOREARMS", ["BICEPS"], "EZ_BAR", "side", "bottom", ("reverse bicep curl",)),
    _ex(166, "zottman_curl", "Zottman Curl", "arms", "BICEPS", ["FOREARMS"], "DUMBBELL", "side", "bottom", ("dumbbell zottman curl",)),
    _ex(167, "drag_curl", "Barbell Drag Curl", "arms", "BICEPS", [], "BARBELL", "side", "bottom", ("drag curl",)),
    _ex(168, "cross_body_hammer_curl", "Cross-Body Hammer Curl", "arms", "BICEPS", ["FOREARMS"], "DUMBBELL", "front", "bottom", ("pinwheel curl",)),
    _ex(169, "rope_hammer_curl", "Cable Rope Hammer Curl", "arms", "BICEPS", ["FOREARMS"], "CABLE", "side", "bottom", ("rope curl",)),
    _ex(170, "bench_dip", "Bench Dip", "arms", "TRICEPS", ["FRONT_DELTS"], "BODYWEIGHT", "side", "top", ("tricep bench dip", "chair dip")),
    _ex(171, "db_tricep_kickback", "Dumbbell Tricep Kickback", "arms", "TRICEPS", [], "DUMBBELL", "side", "bottom", ("tricep kickback", "tricep kickbacks", "kickback")),
    _ex(172, "db_overhead_tricep_ext", "Dumbbell Overhead Tricep Extension", "arms", "TRICEPS", [], "DUMBBELL", "side", "bottom", ("french press", "seated db tricep extension")),
    _ex(173, "single_arm_pushdown", "Single-Arm Cable Pushdown", "arms", "TRICEPS", [], "CABLE", "side", "top", ("one arm tricep pushdown",)),
    _ex(174, "reverse_grip_pushdown", "Reverse-Grip Tricep Pushdown", "arms", "TRICEPS", [], "CABLE", "side", "top", ("underhand pushdown",)),
    _ex(175, "jm_press", "JM Press", "arms", "TRICEPS", ["CHEST"], "BARBELL", "side", "top", ("barbell jm press",)),
    _ex(176, "tate_press", "Dumbbell Tate Press", "arms", "TRICEPS", [], "DUMBBELL", "front", "top", ("tate press",)),
    _ex(177, "machine_tricep_dip", "Seated Machine Tricep Dip", "arms", "TRICEPS", [], "MACHINE", "side", "top", ("tricep dip machine",)),
    _ex(178, "reverse_wrist_curl", "Reverse Wrist Curl", "arms", "FOREARMS", [], "DUMBBELL", "side", "bottom", ("wrist extension",)),
    _ex(179, "farmer_walk", "Farmer's Walk", "arms", "FOREARMS", ["TRAPS", "ABS", "UPPER_BACK"], "DUMBBELL", "side", "bottom", ("farmer carry", "farmers walk")),
    _ex(180, "dead_hang", "Dead Hang", "arms", "FOREARMS", ["LATS"], "BODYWEIGHT", "front", "bottom", ("bar hang", "pullup bar hang")),

    # =========================================================================
    # RANKS 181-200: Core & Full-Body / Conditioning (20 exercises)
    # =========================================================================
    _ex(181, "plank", "Forearm Plank", "core", "ABS", ["LOWER_BACK", "FRONT_DELTS"], "BODYWEIGHT", "side", "top", ("front plank", "elbow plank", "plank hold")),
    _ex(182, "side_plank", "Side Plank", "core", "ABS", ["GLUTES"], "BODYWEIGHT", "front", "top", ("lateral plank",)),
    _ex(183, "crunch", "Bodyweight Crunch", "core", "ABS", [], "BODYWEIGHT", "side", "bottom", ("abdominal crunch", "floor crunch", "sit up")),
    _ex(184, "russian_twist", "Russian Twist", "core", "ABS", [], "BODYWEIGHT", "front", "bottom", ("weighted russian twist",)),
    _ex(185, "bicycle_crunch", "Bicycle Crunch", "core", "ABS", [], "BODYWEIGHT", "side", "bottom", ("bicycle crunches",)),
    _ex(186, "lying_leg_raise", "Lying Floor Leg Raise", "core", "ABS", [], "BODYWEIGHT", "side", "bottom", ("floor leg raise", "leg raises")),
    _ex(187, "ab_wheel_rollout", "Ab Wheel Rollout", "core", "ABS", ["LATS", "FRONT_DELTS"], "BODYWEIGHT", "side", "top", ("ab rollout", "wheel rollout")),
    _ex(188, "pallof_press", "Cable Pallof Press", "core", "ABS", [], "CABLE", "front", "bottom", ("anti rotation press",)),
    _ex(189, "cable_woodchopper", "Cable Woodchopper", "core", "ABS", ["FRONT_DELTS"], "CABLE", "front", "bottom", ("woodchop", "cable chop")),
    _ex(190, "dead_bug", "Dead Bug", "core", "ABS", [], "BODYWEIGHT", "side", "top", ("deadbug",)),
    _ex(191, "bird_dog", "Bird Dog", "core", "LOWER_BACK", ["GLUTES", "ABS"], "BODYWEIGHT", "side", "bottom", ("birddog",)),
    _ex(192, "mountain_climber", "Mountain Climber", "core", "ABS", ["QUADS", "FRONT_DELTS"], "BODYWEIGHT", "side", "top", ("mountain climbers",)),
    _ex(193, "v_up", "V-Up", "core", "ABS", [], "BODYWEIGHT", "side", "bottom", ("v ups", "jackknife sit up")),
    _ex(194, "dragon_flag", "Dragon Flag", "core", "ABS", ["LATS"], "BODYWEIGHT", "side", "top", ("bruce lee flag",)),
    _ex(195, "hollow_body_hold", "Hollow Body Hold", "core", "ABS", [], "BODYWEIGHT", "side", "bottom", ("hollow hold",)),
    _ex(196, "kettlebell_swing", "Kettlebell Swing", "full_body", "GLUTES", ["HAMSTRINGS", "LOWER_BACK", "FRONT_DELTS", "ABS"], "KETTLEBELL", "side", "bottom", ("kb swing", "russian kettlebell swing")),
    _ex(197, "turkish_get_up", "Turkish Get-Up", "full_body", "ABS", ["FRONT_DELTS", "GLUTES", "QUADS"], "KETTLEBELL", "side", "bottom", ("tgu",)),
    _ex(198, "power_clean", "Barbell Power Clean", "full_body", "GLUTES", ["QUADS", "TRAPS", "HAMSTRINGS", "FRONT_DELTS"], "BARBELL", "side", "bottom", ("clean", "hang clean")),
    _ex(199, "dumbbell_thruster", "Dumbbell Thruster", "full_body", "QUADS", ["GLUTES", "FRONT_DELTS", "TRICEPS"], "DUMBBELL", "side", "top", ("thruster", "barbell thruster")),
    _ex(200, "burpee", "Burpee", "full_body", "QUADS", ["CHEST", "ABS", "FRONT_DELTS"], "BODYWEIGHT", "side", "top", ("burpees",)),
]

assert len(TOP_200_EXERCISES) == 200, f"Expected 200 exercises, got {len(TOP_200_EXERCISES)}"
assert len({e.id for e in TOP_200_EXERCISES}) == 200, "Duplicate exercise IDs detected"

BY_ID: dict[str, ExerciseSpec] = {e.id: e for e in TOP_200_EXERCISES}

# Equipment & common gym shorthand expansions for fuzzy matching
_SYNONYMS: dict[str, str] = {
    "bb": "barbell",
    "db": "dumbbell",
    "dbs": "dumbbell",
    "kb": "kettlebell",
    "bw": "bodyweight",
    "ohp": "overhead press",
    "rdl": "romanian deadlift",
    "sldl": "stiff leg deadlift",
    "bss": "bulgarian split squat",
    "cgbp": "close grip bench press",
    "hspu": "handstand push up",
    "tgu": "turkish get up",
    "ez": "ez bar",
    "biceps": "bicep",
    "triceps": "tricep",
    "pushups": "push up",
    "pushup": "push up",
    "pullups": "pull up",
    "pullup": "pull up",
    "chinups": "chin up",
    "chinup": "chin up",
    "squats": "squat",
    "deadlifts": "deadlift",
    "lunges": "lunge",
    "curls": "curl",
    "rows": "row",
    "raises": "raise",
    "dips": "dip",
    "shrugs": "shrug",
    "crunches": "crunch",
    "flyes": "fly",
    "flies": "fly",
    "pressdown": "pushdown",
    "extensions": "extension",
    "pulldowns": "pulldown",
}

_STOP_WORDS = {"the", "with", "on", "a", "an", "and", "of", "for", "to", "in", "by", "at"}


def normalize_text(raw: str) -> str:
    """Lowercase, expand common gym abbreviations, strip punctuation."""
    s = raw.lower().replace("-", " ").replace("_", " ").replace("/", " ")
    s = re.sub(r"[^a-z0-9\s]", " ", s)
    out_tokens: list[str] = []
    for tok in s.split():
        if tok in _STOP_WORDS:
            continue
        expanded = _SYNONYMS.get(tok, tok)
        out_tokens.extend(expanded.split())
    return " ".join(out_tokens)


# Precompute normalized names & aliases once for fast matching
_NORM_INDEX: list[tuple[ExerciseSpec, str, set[str]]] = []
_EXACT_MAP: dict[str, ExerciseSpec] = {}
for _spec in TOP_200_EXERCISES:
    _candidates = (_spec.id.replace("_", " "), _spec.name) + _spec.aliases
    for _c in _candidates:
        _nc = normalize_text(_c)
        if not _nc:
            continue
        _EXACT_MAP.setdefault(_nc, _spec)
        _NORM_INDEX.append((_spec, _nc, set(_nc.split())))


def match_exercise_name(
    raw_name: str,
    min_score: float = 0.55,
) -> tuple[Optional[ExerciseSpec], float]:
    """Match a dataset/folder/API exercise name to a canonical Top-200 ExerciseSpec.

    Returns (spec_or_None, confidence_score in [0.0, 1.0]).
    """
    norm = normalize_text(raw_name)
    if not norm:
        return None, 0.0

    # 1. Exact ID match
    raw_id = raw_name.strip().lower()
    if raw_id in BY_ID:
        return BY_ID[raw_id], 1.0

    # 2. Exact normalized name / alias match
    exact = _EXACT_MAP.get(norm)
    if exact is not None:
        return exact, 1.0

    # 3. Token Jaccard + SequenceMatcher similarity
    q_tokens = set(norm.split())
    best_spec: Optional[ExerciseSpec] = None
    best_score = 0.0
    for spec, cand_norm, cand_tokens in _NORM_INDEX:
        inter = len(q_tokens & cand_tokens)
        if inter == 0:
            continue
        union = len(q_tokens | cand_tokens)
        jaccard = inter / union
        containment = inter / min(len(q_tokens), len(cand_tokens))
        seq = SequenceMatcher(None, norm, cand_norm).ratio()
        score = 0.45 * jaccard + 0.35 * seq + 0.20 * containment
        if score > best_score:
            best_score = score
            best_spec = spec

    if best_spec is not None and best_score >= min_score:
        return best_spec, round(best_score, 4)
    return None, round(best_score, 4)


def export_top200_catalog() -> dict:
    return {
        "version": 1,
        "count": len(TOP_200_EXERCISES),
        "builtin_gymcoach_count": 48,
        "exercises": [e.to_dict() for e in TOP_200_EXERCISES],
    }
