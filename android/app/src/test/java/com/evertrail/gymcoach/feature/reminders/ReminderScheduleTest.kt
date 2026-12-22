package com.evertrail.gymcoach.feature.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderScheduleTest {

    private val utc: ZoneId = ZoneId.of("UTC")

    private fun millis(dateTime: String, zone: ZoneId = utc): Long =
        LocalDateTime.parse(dateTime).atZone(zone).toInstant().toEpochMilli()

    // 2026-12-21 is a Monday; 2026-12-25 a Friday; 2026-12-28 a Monday.

    @Test
    fun laterTodayOnSelectedDayFiresToday() {
        val now = millis("2026-12-21T09:00") // Monday morning
        val next = ReminderSchedule.nextTriggerMillis(now, setOf(1, 3, 5), 17, 30, utc)
        assertEquals(millis("2026-12-21T17:30"), next)
    }

    @Test
    fun earlierTodayOnSelectedDayRollsToNextSelectedDay() {
        val now = millis("2026-12-21T18:00") // Monday, after 17:30
        val next = ReminderSchedule.nextTriggerMillis(now, setOf(1, 3, 5), 17, 30, utc)
        assertEquals(millis("2026-12-23T17:30"), next) // Wednesday
    }

    @Test
    fun unselectedDayRollsForwardToSelectedDay() {
        val now = millis("2026-12-22T09:00") // Tuesday, not selected
        val next = ReminderSchedule.nextTriggerMillis(now, setOf(1, 3, 5), 17, 30, utc)
        assertEquals(millis("2026-12-23T17:30"), next) // Wednesday
    }

    @Test
    fun exactlyAtTriggerTimeIsStrictlyAfter() {
        // A worker rescheduling in the minute it fired must not re-fire.
        val now = millis("2026-12-25T17:30") // Friday, exactly on time
        val next = ReminderSchedule.nextTriggerMillis(now, setOf(5), 17, 30, utc)
        assertEquals(millis("2027-01-01T17:30"), next) // next Friday
    }

    @Test
    fun wrapsAcrossWeekBoundary() {
        val now = millis("2026-12-25T18:00") // Friday evening
        val next = ReminderSchedule.nextTriggerMillis(now, setOf(1), 7, 0, utc)
        assertEquals(millis("2026-12-28T07:00"), next) // Monday
    }

    @Test
    fun emptyOrInvalidDaysMeanNoReminder() {
        val now = millis("2026-12-21T09:00")
        assertNull(ReminderSchedule.nextTriggerMillis(now, emptySet(), 17, 30, utc))
        assertNull(ReminderSchedule.nextTriggerMillis(now, setOf(0, 8, -1), 17, 30, utc))
    }

    @Test
    fun invalidDaysAreIgnoredWhenValidOnesRemain() {
        val now = millis("2026-12-21T09:00") // Monday
        val next = ReminderSchedule.nextTriggerMillis(now, setOf(0, 1, 99), 17, 30, utc)
        assertEquals(millis("2026-12-21T17:30"), next)
    }

    @Test
    fun outOfRangeTimeIsCoerced() {
        val now = millis("2026-12-21T09:00") // Monday
        val next = ReminderSchedule.nextTriggerMillis(now, setOf(1), 25, 90, utc)
        assertEquals(millis("2026-12-21T23:59"), next)
    }

    @Test
    fun dstGapShiftsForwardInsteadOfCrashing() {
        // 2026-03-08 (Sunday) US spring-forward: 02:30 does not exist in
        // New York; java.time shifts it to 03:30 EDT.
        val newYork = ZoneId.of("America/New_York")
        val now = millis("2026-03-07T12:00", newYork) // Saturday
        val next = ReminderSchedule.nextTriggerMillis(now, setOf(7), 2, 30, newYork)
        assertEquals(millis("2026-03-08T03:30", newYork), next)
    }

    @Test
    fun zoneChangesWhichDayItIs() {
        // Monday 01:00 UTC is still Sunday evening in New York, so a
        // Monday 17:30 New York reminder is later that local Monday.
        val newYork = ZoneId.of("America/New_York")
        val now = millis("2026-12-21T01:00", utc)
        val next = ReminderSchedule.nextTriggerMillis(now, setOf(1), 17, 30, newYork)
        assertEquals(millis("2026-12-21T17:30", newYork), next)
    }
}
