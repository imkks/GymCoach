package com.evertrail.gymcoach.domain.planning

import com.evertrail.gymcoach.domain.progression.FullProgressionEngine
import com.evertrail.gymcoach.tracker.ExerciseDef
import com.evertrail.gymcoach.tracker.GymPlace
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure Kotlin mesocycle / programme engine (1 to 16 weeks) with weekly %1RM, RPE,
 * deload weeks, pause/resume, and cycle load bump.
 */
object ProgrammeEngine {

    val BUILT_IN_TEMPLATES: List<TrainingProgramme> = listOf(
        TrainingProgramme(
            id = "prog_hypertrophy_4w",
            name = "4-Week Hypertrophy Accumulation",
            description = "Gradual weekly volume and RPE ramp peaking in week 3 with a crisp week 4 deload.",
            durationWeeks = 4,
            routineIds = emptyList(),
            weeks = listOf(
                ProgrammeWeek(1, "Intro Volume", 0.70, 7.5, setMultiplier = 1.0),
                ProgrammeWeek(2, "Build Volume", 0.74, 8.0, setMultiplier = 1.25),
                ProgrammeWeek(3, "Overreach", 0.78, 9.0, setMultiplier = 1.4),
                ProgrammeWeek(4, "Deload", 0.60, 6.0, setMultiplier = 0.6, isDeload = true)
            )
        ),
        TrainingProgramme(
            id = "prog_strength_8w",
            name = "8-Week Strength Peaking",
            description = "Classic linear-to-peak block moving from 75% volume into 92% singles with mid-block deload.",
            durationWeeks = 8,
            routineIds = emptyList(),
            weeks = listOf(
                ProgrammeWeek(1, "Base 1", 0.75, 7.5, 1.0),
                ProgrammeWeek(2, "Base 2", 0.78, 8.0, 1.1),
                ProgrammeWeek(3, "Base 3", 0.82, 8.5, 1.1),
                ProgrammeWeek(4, "Mid Deload", 0.60, 6.0, 0.6, isDeload = true),
                ProgrammeWeek(5, "Intensity 1", 0.85, 8.5, 0.9),
                ProgrammeWeek(6, "Intensity 2", 0.88, 9.0, 0.85),
                ProgrammeWeek(7, "Peak", 0.92, 9.5, 0.75),
                ProgrammeWeek(8, "Taper / Test", 0.65, 6.5, 0.5, isDeload = true)
            )
        ),
        TrainingProgramme(
            id = "prog_wendler_4w",
            name = "4-Week Wendler 5/3/1 Wave",
            description = "5s, 3s, 5/3/1 AMRAP waves off a 90% Training Max followed by a deload week.",
            durationWeeks = 4,
            routineIds = emptyList(),
            weeks = listOf(
                ProgrammeWeek(1, "5s Week", 0.85, 8.5, 1.0),
                ProgrammeWeek(2, "3s Week", 0.90, 9.0, 1.0),
                ProgrammeWeek(3, "5/3/1 Week", 0.95, 9.5, 1.0),
                ProgrammeWeek(4, "Deload", 0.60, 6.0, 0.6, isDeload = true)
            )
        ),
        TrainingProgramme(
            id = "prog_powerbuilding_12w",
            name = "12-Week Powerbuilding",
            description = "Three 4-week waves combining compound strength progression and hypertrophy accessories.",
            durationWeeks = 12,
            routineIds = emptyList(),
            weeks = listOf(
                ProgrammeWeek(1, "Wave 1 • Accumulate", 0.72, 7.5, 1.0),
                ProgrammeWeek(2, "Wave 1 • Build", 0.76, 8.0, 1.15),
                ProgrammeWeek(3, "Wave 1 • Push", 0.80, 8.5, 1.25),
                ProgrammeWeek(4, "Wave 1 • Deload", 0.60, 6.0, 0.6, isDeload = true),
                ProgrammeWeek(5, "Wave 2 • Accumulate", 0.77, 8.0, 1.0),
                ProgrammeWeek(6, "Wave 2 • Build", 0.81, 8.5, 1.1),
                ProgrammeWeek(7, "Wave 2 • Push", 0.85, 9.0, 1.15),
                ProgrammeWeek(8, "Wave 2 • Deload", 0.62, 6.0, 0.6, isDeload = true),
                ProgrammeWeek(9, "Wave 3 • Intensify", 0.84, 8.5, 0.95),
                ProgrammeWeek(10, "Wave 3 • Heavy", 0.88, 9.0, 0.9),
                ProgrammeWeek(11, "Wave 3 • Peak", 0.93, 9.5, 0.8),
                ProgrammeWeek(12, "Wave 3 • Deload", 0.60, 6.0, 0.5, isDeload = true)
            )
        )
    )

    fun resolveCurrentWeek(programme: TrainingProgramme): ProgrammeWeek? {
        if (programme.isPaused || programme.weeks.isEmpty()) return null
        val target = programme.currentWeek.coerceIn(1, programme.durationWeeks)
        return programme.weeks.firstOrNull { it.weekNumber == target }
            ?: programme.weeks[(target - 1).coerceIn(0, programme.weeks.lastIndex)]
    }

    fun prescribeWeight(
        base1RmKg: Double,
        week: ProgrammeWeek,
        def: ExerciseDef,
        place: GymPlace
    ): Double {
        if (base1RmKg <= 0.0) return 0.0
        val raw = base1RmKg * week.pct1Rm
        return FullProgressionEngine.snapLoad(raw, def.defaultIncrementKg.coerceAtLeast(0.5), def, place)
    }

    fun advanceWeek(programme: TrainingProgramme): TrainingProgramme {
        val next = programme.currentWeek + 1
        return if (next > programme.durationWeeks) {
            programme.copy(currentWeek = 1, completedCycles = programme.completedCycles + 1)
        } else {
            programme.copy(currentWeek = next)
        }
    }

    fun togglePause(programme: TrainingProgramme): TrainingProgramme =
        programme.copy(isPaused = !programme.isPaused)

    fun cycleBumpKg(isLowerBody: Boolean): Double = if (isLowerBody) 5.0 else 2.5

    fun fmtPct(pct: Double): String {
        val v = pct * 100.0
        return if (abs(v - v.roundToInt()) < 0.05) "${v.roundToInt()}%" else String.format(java.util.Locale.US, "%.1f%%", v)
    }
}
