package com.personal.alarm.ui.common

import android.content.Context
import com.personal.alarm.R
import com.personal.alarm.domain.model.Alarm
import com.personal.alarm.domain.model.RepeatMode
import com.personal.alarm.domain.model.ThemeMode
import com.personal.alarm.domain.schedule.AlarmScheduleCalculator
import java.time.DayOfWeek
import java.time.Duration
import java.time.ZonedDateTime

object AlarmUiStrings {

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

    fun formatDurationUntil(context: Context, now: ZonedDateTime, target: ZonedDateTime): String? {
        val totalMinutes = Duration.between(now, target).toMinutes()
        if (totalMinutes <= 0L) return null
        val days = totalMinutes / (24 * 60)
        val hours = (totalMinutes % (24 * 60)) / 60
        val minutes = totalMinutes % 60

        val parts = buildList {
            if (days > 0) add(context.getString(R.string.unit_days_short, days))
            if (hours > 0) add(context.getString(R.string.unit_hours_short, hours))
            if (minutes > 0 || (days == 0L && hours == 0L)) {
                add(context.getString(R.string.unit_minutes_short, minutes))
            }
        }
        return parts.joinToString(" ")
    }

    fun formatTimeUntil(context: Context, now: ZonedDateTime, target: ZonedDateTime): String {
        val duration = formatDurationUntil(context, now, target)
            ?: return context.getString(R.string.next_in_less_than_min)
        return context.getString(R.string.next_in_prefix, duration)
    }

    fun formatScheduleLabel(context: Context, alarm: Alarm, now: ZonedDateTime): String {
        val base = when (alarm.repeatMode) {
            RepeatMode.ONCE -> {
                val next = AlarmScheduleCalculator.computeNextTrigger(
                    alarm.hour,
                    alarm.minute,
                    RepeatMode.ONCE,
                    emptySet(),
                    now,
                )
                if (next != null && next.toLocalDate() == now.toLocalDate()) {
                    context.getString(R.string.repeat_once_today)
                } else {
                    context.getString(R.string.repeat_once_tomorrow)
                }
            }

            RepeatMode.DAILY -> context.getString(R.string.repeat_daily)
            RepeatMode.WEEKDAYS -> context.getString(R.string.repeat_weekdays)
            RepeatMode.CUSTOM -> when {
                alarm.customDays.isEmpty() -> context.getString(R.string.repeat_once)
                alarm.customDays.size == 7 -> context.getString(R.string.repeat_daily)
                alarm.customDays == WEEKDAY_SET -> context.getString(R.string.repeat_weekdays)
                else -> ALL_DAYS_ORDERED
                    .filter { it in alarm.customDays }
                    .joinToString(", ") { dayShortName(context, it) }
            }
        }
        return if (AlarmScheduleCalculator.isNextOccurrenceSkipped(alarm, now)) {
            context.getString(R.string.schedule_skipped_suffix, base)
        } else {
            base
        }
    }

    fun dayShortName(context: Context, day: DayOfWeek): String = when (day) {
        DayOfWeek.MONDAY -> context.getString(R.string.day_mon)
        DayOfWeek.TUESDAY -> context.getString(R.string.day_tue)
        DayOfWeek.WEDNESDAY -> context.getString(R.string.day_wed)
        DayOfWeek.THURSDAY -> context.getString(R.string.day_thu)
        DayOfWeek.FRIDAY -> context.getString(R.string.day_fri)
        DayOfWeek.SATURDAY -> context.getString(R.string.day_sat)
        DayOfWeek.SUNDAY -> context.getString(R.string.day_sun)
    }

    fun repeatModeLabel(context: Context, mode: RepeatMode): String = when (mode) {
        RepeatMode.ONCE -> context.getString(R.string.repeat_once)
        RepeatMode.DAILY -> context.getString(R.string.repeat_daily)
        RepeatMode.WEEKDAYS -> context.getString(R.string.repeat_weekdays)
        RepeatMode.CUSTOM -> context.getString(R.string.repeat_custom)
    }

    fun themeModeLabel(context: Context, mode: ThemeMode): String = when (mode) {
        ThemeMode.SYSTEM -> context.getString(R.string.theme_system)
        ThemeMode.DARK -> context.getString(R.string.theme_dark)
        ThemeMode.LIGHT -> context.getString(R.string.theme_light)
    }
}
