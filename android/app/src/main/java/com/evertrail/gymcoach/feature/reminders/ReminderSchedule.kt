package com.evertrail.gymcoach.feature.reminders

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Pure next-trigger calculation for workout reminders (Batch 7). Kept free
 * of Android/WorkManager types so the day/time arithmetic is unit-testable
 * on the JVM; [WorkoutReminders] turns the result into a WorkManager delay.
 *
 * Days use ISO day-of-week numbering (Mon = 1 .. Sun = 7), matching
 * [java.time.DayOfWeek.getValue] and the persisted settings.
 */
object ReminderSchedule {

    /**
     * Epoch millis of the next reminder strictly after [nowMillis], or null
     * when [days] contains no valid day (reminders effectively off).
     *
     * "Strictly after" matters for rescheduling: a worker that fires at
     * exactly the scheduled minute and immediately asks for the next trigger
     * must get the following occurrence, never itself. The wall-clock time
     * is interpreted in [zoneId]; a local time that falls in a DST gap is
     * shifted forward by the gap (java.time semantics), and one in a DST
     * overlap resolves to the earlier offset.
     */
    fun nextTriggerMillis(
        nowMillis: Long,
        days: Set<Int>,
        hour: Int,
        minute: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val validDays = days.filter { it in 1..7 }.toSet()
        if (validDays.isEmpty()) return null

        val time = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        val today: LocalDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()

        // Today through today+7 always contains a selected day at a time
        // strictly after now (today+7 is the same weekday next week).
        for (offset in 0..7) {
            val date = today.plusDays(offset.toLong())
            if (date.dayOfWeek.value !in validDays) continue
            val candidate = date.atTime(time).atZone(zoneId).toInstant().toEpochMilli()
            if (candidate > nowMillis) return candidate
        }
        return null // Unreachable given the offset range, but stay total.
    }
}
