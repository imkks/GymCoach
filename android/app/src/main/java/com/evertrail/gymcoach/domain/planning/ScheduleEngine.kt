package com.evertrail.gymcoach.domain.planning

import com.evertrail.gymcoach.tracker.RoutineTemplate
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.floor

/**
 * Pure Kotlin schedule resolver supporting:
 * - Weekday Grid (Mon=1 through Sun=7) with single-day move overrides
 * - Rolling Rotation Queue (A -> B -> REST -> C -> A, repeats allowed)
 * - Scheduled Deload Cadence (4 to 12 weeks) with Shift +1 wk and Skip week controls
 */
data class DayPlan(
    val routine: RoutineTemplate?,
    val isRest: Boolean,
    val isDeloadWeek: Boolean,
    val weekNumber: Int,
    val label: String,
    val isOverride: Boolean
)

object ScheduleEngine {

    private const val MS_PER_DAY = 86_400_000L

    fun epochDayToDateKey(epochDay: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(epochDay * MS_PER_DAY))
    }

    fun currentEpochDay(nowMs: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance()
        cal.timeInMillis = nowMs
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH)
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month, day)
        }
        return utc.timeInMillis / MS_PER_DAY
    }

    fun isoDayOfWeek(nowMs: Long = System.currentTimeMillis()): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            Calendar.SUNDAY -> 7
            else -> 1
        }
    }

    fun resolveDay(
        schedule: TrainingSchedule,
        routines: List<RoutineTemplate>,
        epochDay: Long = currentEpochDay(),
        dayOfWeek1MonTo7Sun: Int = isoDayOfWeek()
    ): DayPlan {
        val byId = routines.associateBy { it.id }
        val dateKey = epochDayToDateKey(epochDay)
        val (weekNumber, isDeloadWeek) = evaluateDeloadWeek(schedule, epochDay)

        // 1. Check explicit single-day override first.
        if (schedule.dayOverrides.containsKey(dateKey)) {
            val token = schedule.dayOverrides[dateKey]
            return if (token == null || token == TrainingSchedule.REST_TOKEN) {
                DayPlan(null, isRest = true, isDeloadWeek = isDeloadWeek, weekNumber = weekNumber, label = "Rest Day (moved)", isOverride = true)
            } else {
                val r = byId[token]
                DayPlan(
                    routine = r,
                    isRest = r == null,
                    isDeloadWeek = isDeloadWeek,
                    weekNumber = weekNumber,
                    label = r?.name ?: "Rest Day",
                    isOverride = true
                )
            }
        }

        // 2. Normal mode resolution.
        return when (schedule.mode) {
            ScheduleMode.WEEKDAY_GRID -> {
                val token = schedule.weekdayMap[dayOfWeek1MonTo7Sun]
                if (token == null || token == TrainingSchedule.REST_TOKEN) {
                    DayPlan(null, isRest = true, isDeloadWeek = isDeloadWeek, weekNumber = weekNumber, label = "Rest Day", isOverride = false)
                } else {
                    val r = byId[token]
                    DayPlan(
                        routine = r,
                        isRest = r == null,
                        isDeloadWeek = isDeloadWeek,
                        weekNumber = weekNumber,
                        label = r?.name ?: "Rest Day",
                        isOverride = false
                    )
                }
            }
            ScheduleMode.ROTATION_QUEUE -> {
                if (schedule.rotationIds.isEmpty()) {
                    DayPlan(null, isRest = true, isDeloadWeek = isDeloadWeek, weekNumber = weekNumber, label = "No Queue Set", isOverride = false)
                } else {
                    val safeIdx = schedule.rotationIndex.mod(schedule.rotationIds.size)
                    val token = schedule.rotationIds[safeIdx]
                    if (token == TrainingSchedule.REST_TOKEN) {
                        DayPlan(null, isRest = true, isDeloadWeek = isDeloadWeek, weekNumber = weekNumber, label = "Queue Rest (${safeIdx + 1}/${schedule.rotationIds.size})", isOverride = false)
                    } else {
                        val r = byId[token]
                        DayPlan(
                            routine = r,
                            isRest = r == null,
                            isDeloadWeek = isDeloadWeek,
                            weekNumber = weekNumber,
                            label = if (r != null) "${r.name} (${safeIdx + 1}/${schedule.rotationIds.size})" else "Rest Day",
                            isOverride = false
                        )
                    }
                }
            }
        }
    }

    fun evaluateDeloadWeek(schedule: TrainingSchedule, epochDay: Long): Pair<Int, Boolean> {
        val cadence = schedule.deloadEveryWeeks
        if (cadence !in 4..12 || schedule.deloadAnchorEpochDay <= 0L) return 1 to false
        val diffDays = epochDay - schedule.deloadAnchorEpochDay
        val rawWeek = floor(diffDays / 7.0).toInt() + 1
        val weekNumber = rawWeek.coerceAtLeast(1)
        val shifted = weekNumber - schedule.deloadShiftWeeks
        val isDue = shifted >= cadence && shifted % cadence == 0 && weekNumber !in schedule.skippedDeloadWeeks
        return weekNumber to isDue
    }

    fun advanceRotation(schedule: TrainingSchedule): TrainingSchedule {
        if (schedule.mode != ScheduleMode.ROTATION_QUEUE || schedule.rotationIds.isEmpty()) return schedule
        val next = (schedule.rotationIndex + 1) % schedule.rotationIds.size
        return schedule.copy(rotationIndex = next)
    }

    fun moveSingleDay(
        schedule: TrainingSchedule,
        fromDateKey: String,
        toDateKey: String,
        routineId: String
    ): TrainingSchedule {
        val updated = schedule.dayOverrides.toMutableMap()
        updated[fromDateKey] = TrainingSchedule.REST_TOKEN
        updated[toDateKey] = routineId
        return schedule.copy(dayOverrides = updated)
    }

    fun shiftDeload(schedule: TrainingSchedule, deltaWeeks: Int = 1): TrainingSchedule =
        schedule.copy(deloadShiftWeeks = schedule.deloadShiftWeeks + deltaWeeks)

    fun skipDeloadWeek(schedule: TrainingSchedule, weekNumber: Int): TrainingSchedule =
        schedule.copy(skippedDeloadWeeks = schedule.skippedDeloadWeeks + weekNumber)
}
