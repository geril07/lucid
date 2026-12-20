package com.personal.alarm.domain.schedule

import com.personal.alarm.domain.model.Alarm
import com.personal.alarm.domain.model.RepeatMode
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZonedDateTime

object AlarmScheduleCalculator {

    private val WEEKDAY_SET = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    )

    private val ALL_DAYS_ORDERED = listOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
        DayOfWeek.SATURDAY,
        DayOfWeek.SUNDAY,
    )

    /**
     * Computes the next trigger [ZonedDateTime] strictly after [now] (respecting [Alarm.skippedUntilEpochMillis]),
     * or `null` if the alarm is disabled or has `CUSTOM` mode with no days selected.
     */
    fun nextTriggerTime(alarm: Alarm, now: ZonedDateTime): ZonedDateTime? {
        if (!alarm.isEnabled) return null
        val skippedUntil = alarm.skippedUntilEpochMillis
        val effectiveNow = if (skippedUntil != null && skippedUntil > now.toInstant().toEpochMilli()) {
            Instant.ofEpochMilli(skippedUntil).atZone(now.zone)
        } else {
            now
        }
        return computeNextTrigger(
            hour = alarm.hour,
            minute = alarm.minute,
            repeatMode = alarm.repeatMode,
            customDays = alarm.customDays,
            now = effectiveNow,
        )
    }

    /**
     * Returns `true` when a repeating alarm's upcoming occurrence has been skipped early and that
     * skipped timestamp is still in the future.
     */
    fun isNextOccurrenceSkipped(alarm: Alarm, now: ZonedDateTime): Boolean {
        val skippedUntil = alarm.skippedUntilEpochMillis ?: return false
        return alarm.isEnabled &&
            alarm.repeatMode != RepeatMode.ONCE &&
            skippedUntil > now.toInstant().toEpochMilli()
    }

    /**
     * Returns the exact time to fire the silent upcoming reminder notification, or `null` if disabled
     * or already inside the reminder window.
     */
    fun upcomingReminderTime(
        nextTrigger: ZonedDateTime,
        reminderMinutes: Int,
        now: ZonedDateTime,
    ): ZonedDateTime? {
        if (reminderMinutes <= 0) return null
        val reminderAt = nextTrigger.minusMinutes(reminderMinutes.toLong())
        return if (reminderAt.isAfter(now)) reminderAt else null
    }

    /**
     * Returns `true` when the alarm is already within the upcoming reminder window (so the silent
     * reminder notification should be displayed immediately rather than scheduled in the past).
     */
    fun shouldShowUpcomingImmediately(
        nextTrigger: ZonedDateTime,
        reminderMinutes: Int,
        now: ZonedDateTime,
    ): Boolean {
        if (reminderMinutes <= 0) return false
        if (!nextTrigger.isAfter(now)) return false
        val reminderAt = nextTrigger.minusMinutes(reminderMinutes.toLong())
        return !reminderAt.isAfter(now)
    }

    /**
     * Computes the next trigger [ZonedDateTime] strictly after [now] regardless of `isEnabled`.
     */
    fun computeNextTrigger(
        hour: Int,
        minute: Int,
        repeatMode: RepeatMode,
        customDays: Set<DayOfWeek>,
        now: ZonedDateTime,
    ): ZonedDateTime? {
        val targetTime = LocalTime.of(hour, minute)
        val zone = now.zone
        val today = now.toLocalDate()

        return when (repeatMode) {
            RepeatMode.ONCE, RepeatMode.DAILY -> {
                val todayCandidate = ZonedDateTime.of(today, targetTime, zone)
                if (todayCandidate.isAfter(now)) {
                    todayCandidate
                } else {
                    ZonedDateTime.of(today.plusDays(1), targetTime, zone)
                }
            }

            RepeatMode.WEEKDAYS -> findNextMatchingDay(today, targetTime, zone, now, WEEKDAY_SET)

            RepeatMode.CUSTOM -> {
                if (customDays.isEmpty()) {
                    null
                } else {
                    findNextMatchingDay(today, targetTime, zone, now, customDays)
                }
            }
        }
    }

    private fun findNextMatchingDay(
        today: java.time.LocalDate,
        targetTime: LocalTime,
        zone: java.time.ZoneId,
        now: ZonedDateTime,
        allowedDays: Set<DayOfWeek>,
    ): ZonedDateTime? {
        for (offset in 0L..7L) {
            val date = today.plusDays(offset)
            if (date.dayOfWeek in allowedDays) {
                val candidate = ZonedDateTime.of(date, targetTime, zone)
                if (candidate.isAfter(now)) {
                    return candidate
                }
            }
        }
        return null
    }

    fun findNextAlarm(alarms: List<Alarm>, now: ZonedDateTime): Pair<Alarm, ZonedDateTime>? {
        return alarms
            .mapNotNull { alarm -> nextTriggerTime(alarm, now)?.let { alarm to it } }
            .minByOrNull { it.second.toInstant() }
    }

    fun formatTimeUntil(now: ZonedDateTime, target: ZonedDateTime): String {
        val duration = Duration.between(now, target)
        val totalMinutes = duration.toMinutes()
        if (totalMinutes <= 0L) {
            return "Следующий меньше чем через минуту"
        }
        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val minutes = totalMinutes % 60

        val parts = buildList {
            if (days > 0) add("$days д")
            if (hours > 0) add("$hours ч")
            if (minutes > 0 || (days == 0L && hours == 0L)) add("$minutes мин")
        }
        return "Следующий через ${parts.joinToString(" ")}"
    }

    fun formatScheduleLabel(alarm: Alarm, now: ZonedDateTime): String {
        return when (alarm.repeatMode) {
            RepeatMode.ONCE -> {
                val next = computeNextTrigger(alarm.hour, alarm.minute, RepeatMode.ONCE, emptySet(), now)
                if (next != null && next.toLocalDate() == now.toLocalDate()) {
                    "Одноразово · сегодня"
                } else {
                    "Одноразово · завтра"
                }
            }

            RepeatMode.DAILY -> "Ежедневно"
            RepeatMode.WEEKDAYS -> "Пн–Пт"
            RepeatMode.CUSTOM -> {
                when {
                    alarm.customDays.isEmpty() -> "Одноразово"
                    alarm.customDays.size == 7 -> "Ежедневно"
                    alarm.customDays == WEEKDAY_SET -> "Пн–Пт"
                    else -> ALL_DAYS_ORDERED
                        .filter { it in alarm.customDays }
                        .joinToString(", ") { dayShortNameRu(it) }
                }
            }
        }
    }

    fun dayShortNameRu(day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> "Пн"
        DayOfWeek.TUESDAY -> "Вт"
        DayOfWeek.WEDNESDAY -> "Ср"
        DayOfWeek.THURSDAY -> "Чт"
        DayOfWeek.FRIDAY -> "Пт"
        DayOfWeek.SATURDAY -> "Сб"
        DayOfWeek.SUNDAY -> "Вс"
    }

    fun formatTime(hour: Int, minute: Int): String = "%02d:%02d".format(hour, minute)
}
