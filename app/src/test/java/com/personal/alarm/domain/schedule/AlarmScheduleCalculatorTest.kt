package com.personal.alarm.domain.schedule

import com.personal.alarm.domain.model.Alarm
import com.personal.alarm.domain.model.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmScheduleCalculatorTest {

    private val zone = ZoneId.of("Europe/Moscow")

    @Test
    fun `disabled alarm returns null`() {
        val now = ZonedDateTime.of(2026, 6, 15, 6, 0, 0, 0, zone) // Monday
        val alarm = Alarm(id = 1, hour = 7, minute = 0, repeatMode = RepeatMode.DAILY, isEnabled = false)
        assertNull(AlarmScheduleCalculator.nextTriggerTime(alarm, now))
    }

    @Test
    fun `once alarm schedules today if in future, tomorrow if past or equal`() {
        val now = ZonedDateTime.of(2026, 6, 15, 7, 0, 0, 0, zone)

        val futureToday = Alarm(id = 1, hour = 7, minute = 1, repeatMode = RepeatMode.ONCE)
        assertEquals(
            ZonedDateTime.of(2026, 6, 15, 7, 1, 0, 0, zone),
            AlarmScheduleCalculator.nextTriggerTime(futureToday, now),
        )

        val exactSameMinute = Alarm(id = 2, hour = 7, minute = 0, repeatMode = RepeatMode.ONCE)
        assertEquals(
            ZonedDateTime.of(2026, 6, 16, 7, 0, 0, 0, zone),
            AlarmScheduleCalculator.nextTriggerTime(exactSameMinute, now),
        )

        val pastToday = Alarm(id = 3, hour = 6, minute = 30, repeatMode = RepeatMode.ONCE)
        assertEquals(
            ZonedDateTime.of(2026, 6, 16, 6, 30, 0, 0, zone),
            AlarmScheduleCalculator.nextTriggerTime(pastToday, now),
        )
    }

    @Test
    fun `weekdays skips Saturday and Sunday`() {
        val fridayAfterAlarm = ZonedDateTime.of(2026, 6, 19, 8, 0, 0, 0, zone) // Friday
        val alarm = Alarm(id = 1, hour = 7, minute = 0, repeatMode = RepeatMode.WEEKDAYS)

        val next = AlarmScheduleCalculator.nextTriggerTime(alarm, fridayAfterAlarm)
        assertEquals(ZonedDateTime.of(2026, 6, 22, 7, 0, 0, 0, zone), next) // Monday
        assertEquals(DayOfWeek.MONDAY, next?.dayOfWeek)
    }

    @Test
    fun `custom days wraps around week and returns null when empty`() {
        val wednesday = ZonedDateTime.of(2026, 6, 17, 10, 0, 0, 0, zone) // Wednesday

        val emptyCustom = Alarm(id = 1, hour = 7, minute = 0, repeatMode = RepeatMode.CUSTOM, customDays = emptySet())
        assertNull(AlarmScheduleCalculator.nextTriggerTime(emptyCustom, wednesday))

        val wedOnly = Alarm(
            id = 2,
            hour = 7,
            minute = 0,
            repeatMode = RepeatMode.CUSTOM,
            customDays = setOf(DayOfWeek.WEDNESDAY),
        )
        assertEquals(
            ZonedDateTime.of(2026, 6, 24, 7, 0, 0, 0, zone),
            AlarmScheduleCalculator.nextTriggerTime(wedOnly, wednesday),
        )

        val weekend = Alarm(
            id = 3,
            hour = 9,
            minute = 30,
            repeatMode = RepeatMode.CUSTOM,
            customDays = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
        )
        assertEquals(
            ZonedDateTime.of(2026, 6, 20, 9, 30, 0, 0, zone),
            AlarmScheduleCalculator.nextTriggerTime(weekend, wednesday),
        )
    }

    @Test
    fun `findNextAlarm picks earliest enabled alarm`() {
        val now = ZonedDateTime.of(2026, 6, 15, 6, 0, 0, 0, zone)
        val alarms = listOf(
            Alarm(id = 1, hour = 6, minute = 15, repeatMode = RepeatMode.DAILY, isEnabled = false),
            Alarm(id = 2, hour = 8, minute = 0, repeatMode = RepeatMode.DAILY, isEnabled = true),
            Alarm(id = 3, hour = 7, minute = 30, repeatMode = RepeatMode.ONCE, isEnabled = true),
        )

        val next = AlarmScheduleCalculator.findNextAlarm(alarms, now)
        assertEquals(3L, next?.first?.id)
        assertEquals(ZonedDateTime.of(2026, 6, 15, 7, 30, 0, 0, zone), next?.second)
    }

    @Test
    fun `formatTimeUntil formats hours, minutes, and days`() {
        val now = ZonedDateTime.of(2026, 6, 15, 0, 0, 0, 0, zone)
        assertEquals(
            "Следующий через 7 ч 14 мин",
            AlarmScheduleCalculator.formatTimeUntil(now, now.plusHours(7).plusMinutes(14)),
        )
        assertEquals(
            "Следующий через 1 д 2 ч 5 мин",
            AlarmScheduleCalculator.formatTimeUntil(now, now.plusDays(1).plusHours(2).plusMinutes(5)),
        )
        assertEquals(
            "Следующий меньше чем через минуту",
            AlarmScheduleCalculator.formatTimeUntil(now, now.plusSeconds(30)),
        )
    }

    @Test
    fun `formatScheduleLabel formats all repeat modes`() {
        val now = ZonedDateTime.of(2026, 6, 15, 8, 0, 0, 0, zone)
        assertEquals(
            "Одноразово · сегодня",
            AlarmScheduleCalculator.formatScheduleLabel(Alarm(1, 9, 0, RepeatMode.ONCE), now),
        )
        assertEquals(
            "Одноразово · завтра",
            AlarmScheduleCalculator.formatScheduleLabel(Alarm(2, 7, 0, RepeatMode.ONCE), now),
        )
        assertEquals(
            "Ежедневно",
            AlarmScheduleCalculator.formatScheduleLabel(Alarm(3, 7, 0, RepeatMode.DAILY), now),
        )
        assertEquals(
            "Пн–Пт",
            AlarmScheduleCalculator.formatScheduleLabel(Alarm(4, 7, 0, RepeatMode.WEEKDAYS), now),
        )
        assertEquals(
            "Сб, Вс",
            AlarmScheduleCalculator.formatScheduleLabel(
                Alarm(5, 9, 30, RepeatMode.CUSTOM, setOf(DayOfWeek.SUNDAY, DayOfWeek.SATURDAY)),
                now,
            ),
        )
    }

    @Test
    fun `skippedUntilEpochMillis skips only that occurrence for repeating alarm`() {
        val mondayBefore = ZonedDateTime.of(2026, 6, 15, 6, 52, 0, 0, zone) // Monday 06:52
        val mondayTrigger = ZonedDateTime.of(2026, 6, 15, 7, 0, 0, 0, zone)
        val skippedAlarm = Alarm(
            id = 1,
            hour = 7,
            minute = 0,
            repeatMode = RepeatMode.WEEKDAYS,
            skippedUntilEpochMillis = mondayTrigger.toInstant().toEpochMilli(),
        )

        assertTrue(AlarmScheduleCalculator.isNextOccurrenceSkipped(skippedAlarm, mondayBefore))
        assertEquals(
            ZonedDateTime.of(2026, 6, 16, 7, 0, 0, 0, zone), // Tuesday 07:00
            AlarmScheduleCalculator.nextTriggerTime(skippedAlarm, mondayBefore),
        )

        // Once Monday 07:00 passes, isNextOccurrenceSkipped becomes false automatically
        val mondayAfter = ZonedDateTime.of(2026, 6, 15, 7, 1, 0, 0, zone)
        assertFalse(AlarmScheduleCalculator.isNextOccurrenceSkipped(skippedAlarm, mondayAfter))
        assertEquals(
            ZonedDateTime.of(2026, 6, 16, 7, 0, 0, 0, zone),
            AlarmScheduleCalculator.nextTriggerTime(skippedAlarm, mondayAfter),
        )
    }

    @Test
    fun `upcomingReminderTime and shouldShowUpcomingImmediately handle all windows`() {
        val now = ZonedDateTime.of(2026, 6, 15, 6, 40, 0, 0, zone)
        val triggerFar = ZonedDateTime.of(2026, 6, 15, 7, 0, 0, 0, zone) // 20 min away
        val triggerNear = ZonedDateTime.of(2026, 6, 15, 6, 46, 0, 0, zone) // 6 min away

        // Disabled
        assertNull(AlarmScheduleCalculator.upcomingReminderTime(triggerFar, 0, now))
        assertFalse(AlarmScheduleCalculator.shouldShowUpcomingImmediately(triggerNear, 0, now))

        // Far alarm with 10 min reminder -> schedules at 06:50, not immediate
        assertEquals(
            ZonedDateTime.of(2026, 6, 15, 6, 50, 0, 0, zone),
            AlarmScheduleCalculator.upcomingReminderTime(triggerFar, 10, now),
        )
        assertFalse(AlarmScheduleCalculator.shouldShowUpcomingImmediately(triggerFar, 10, now))

        // Near alarm (6 min away) with 10 min reminder -> show immediately, no future schedule
        assertNull(AlarmScheduleCalculator.upcomingReminderTime(triggerNear, 10, now))
        assertTrue(AlarmScheduleCalculator.shouldShowUpcomingImmediately(triggerNear, 10, now))
    }
}
