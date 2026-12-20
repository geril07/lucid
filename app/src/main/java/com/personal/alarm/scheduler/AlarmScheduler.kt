package com.personal.alarm.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.personal.alarm.MainActivity
import com.personal.alarm.domain.model.Alarm
import com.personal.alarm.domain.model.AlarmConstants
import com.personal.alarm.domain.schedule.AlarmScheduleCalculator
import com.personal.alarm.receiver.AlarmReceiver
import com.personal.alarm.service.UpcomingAlarmNotifier
import java.time.ZonedDateTime

class AlarmScheduler(private val context: Context) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val upcomingNotifier = UpcomingAlarmNotifier(context)

    fun scheduleAlarm(
        alarm: Alarm,
        upcomingReminderMin: Int = 0,
        now: ZonedDateTime = ZonedDateTime.now(),
    ): ZonedDateTime? {
        cancelUpcomingReminder(alarm.id)
        if (!alarm.isEnabled) {
            cancelAlarm(alarm.id)
            return null
        }
        val next = AlarmScheduleCalculator.nextTriggerTime(alarm, now)
        if (next == null) {
            cancelAlarm(alarm.id)
            return null
        }

        val triggerAtMillis = next.toInstant().toEpochMilli()
        val triggerIntent = createTriggerPendingIntent(
            action = AlarmReceiver.ACTION_TRIGGER_ALARM,
            requestCode = regularRequestCode(alarm.id),
            alarmId = alarm.id,
            hour = alarm.hour,
            minute = alarm.minute,
        )
        scheduleExactClock(triggerAtMillis, triggerIntent)

        // Schedule or immediately display silent upcoming reminder
        val reminderAt = AlarmScheduleCalculator.upcomingReminderTime(next, upcomingReminderMin, now)
        if (reminderAt != null) {
            val upcomingIntent = createUpcomingPendingIntent(
                alarmId = alarm.id,
                hour = alarm.hour,
                minute = alarm.minute,
                occurrenceEpochMillis = triggerAtMillis,
            )
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                reminderAt.toInstant().toEpochMilli(),
                upcomingIntent,
            )
        } else if (AlarmScheduleCalculator.shouldShowUpcomingImmediately(next, upcomingReminderMin, now)) {
            upcomingNotifier.show(
                alarmId = alarm.id,
                hour = alarm.hour,
                minute = alarm.minute,
                occurrenceEpochMillis = triggerAtMillis,
            )
        }
        return next
    }

    fun cancelAlarm(alarmId: Long) {
        cancelPending(regularRequestCode(alarmId), AlarmReceiver.ACTION_TRIGGER_ALARM)
        cancelPending(snoozeRequestCode(alarmId), AlarmReceiver.ACTION_TRIGGER_SNOOZE)
        cancelWakeCheck(alarmId)
        cancelUpcomingReminder(alarmId)
    }

    fun cancelUpcomingReminder(alarmId: Long) {
        cancelPending(upcomingRequestCode(alarmId), AlarmReceiver.ACTION_UPCOMING_REMINDER)
        upcomingNotifier.cancel(alarmId)
    }

    fun scheduleSnooze(
        alarmId: Long,
        hour: Int,
        minute: Int,
        durationMin: Int,
        isTestAlarm: Boolean,
    ) {
        val triggerAtMillis = System.currentTimeMillis() + durationMin * 60_000L
        val triggerIntent = createTriggerPendingIntent(
            action = AlarmReceiver.ACTION_TRIGGER_SNOOZE,
            requestCode = snoozeRequestCode(alarmId),
            alarmId = alarmId,
            hour = hour,
            minute = minute,
            isTestAlarm = isTestAlarm,
        )
        scheduleExactClock(triggerAtMillis, triggerIntent)
    }

    fun scheduleWakeCheck(
        alarmId: Long,
        hour: Int,
        minute: Int,
        delayMin: Int,
        repeatCount: Int,
    ) {
        val triggerAtMillis = System.currentTimeMillis() + delayMin * 60_000L
        val triggerIntent = createTriggerPendingIntent(
            action = AlarmReceiver.ACTION_TRIGGER_WAKE_CHECK,
            requestCode = wakeCheckRequestCode(alarmId),
            alarmId = alarmId,
            hour = hour,
            minute = minute,
            wakeCheckRepeatCount = repeatCount,
        )
        scheduleExactClock(triggerAtMillis, triggerIntent)
    }

    fun cancelWakeCheck(alarmId: Long) {
        cancelPending(wakeCheckRequestCode(alarmId), AlarmReceiver.ACTION_TRIGGER_WAKE_CHECK)
    }

    fun scheduleTestAlarm(): Long {
        val now = ZonedDateTime.now().plusSeconds(AlarmConstants.TEST_ALARM_DELAY_SEC.toLong())
        val triggerAtMillis = now.toInstant().toEpochMilli()
        val triggerIntent = createTriggerPendingIntent(
            action = AlarmReceiver.ACTION_TRIGGER_TEST_ALARM,
            requestCode = TEST_REQUEST_CODE,
            alarmId = AlarmConstants.TEST_ALARM_ID,
            hour = now.hour,
            minute = now.minute,
            isTestAlarm = true,
        )
        scheduleExactClock(triggerAtMillis, triggerIntent)
        return triggerAtMillis
    }

    fun rescheduleAll(
        alarms: List<Alarm>,
        upcomingReminderMin: Int = 0,
        now: ZonedDateTime = ZonedDateTime.now(),
    ) {
        alarms.forEach { alarm ->
            if (alarm.isEnabled) {
                scheduleAlarm(alarm, upcomingReminderMin = upcomingReminderMin, now = now)
            } else {
                cancelPending(regularRequestCode(alarm.id), AlarmReceiver.ACTION_TRIGGER_ALARM)
                cancelUpcomingReminder(alarm.id)
            }
        }
    }

    private fun scheduleExactClock(triggerAtMillis: Long, pendingIntent: PendingIntent) {
        val showIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val info = AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent)
        alarmManager.setAlarmClock(info, pendingIntent)
    }

    private fun cancelPending(requestCode: Int, action: String) {
        val intent = Intent(context, AlarmReceiver::class.java).setAction(action)
        val existing = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (existing != null) {
            alarmManager.cancel(existing)
            existing.cancel()
        }
    }

    private fun createTriggerPendingIntent(
        action: String,
        requestCode: Int,
        alarmId: Long,
        hour: Int,
        minute: Int,
        isTestAlarm: Boolean = false,
        wakeCheckRepeatCount: Int = 0,
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            this.action = action
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_HOUR, hour)
            putExtra(AlarmReceiver.EXTRA_MINUTE, minute)
            putExtra(AlarmReceiver.EXTRA_IS_TEST, isTestAlarm)
            putExtra(AlarmReceiver.EXTRA_WAKE_CHECK_REPEAT, wakeCheckRepeatCount)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createUpcomingPendingIntent(
        alarmId: Long,
        hour: Int,
        minute: Int,
        occurrenceEpochMillis: Long,
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_UPCOMING_REMINDER
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_HOUR, hour)
            putExtra(AlarmReceiver.EXTRA_MINUTE, minute)
            putExtra(AlarmReceiver.EXTRA_OCCURRENCE_MILLIS, occurrenceEpochMillis)
        }
        return PendingIntent.getBroadcast(
            context,
            upcomingRequestCode(alarmId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private companion object {
        const val MASK = 0x0FFFFFFF
        const val SNOOZE_PREFIX = 0x10000000
        const val WAKE_CHECK_PREFIX = 0x20000000
        const val TEST_REQUEST_CODE = 0x30000001
        const val UPCOMING_PREFIX = 0x40000000

        fun regularRequestCode(alarmId: Long): Int = (alarmId.toInt() and MASK)
        fun snoozeRequestCode(alarmId: Long): Int = SNOOZE_PREFIX or (alarmId.toInt() and MASK)
        fun wakeCheckRequestCode(alarmId: Long): Int = WAKE_CHECK_PREFIX or (alarmId.toInt() and MASK)
        fun upcomingRequestCode(alarmId: Long): Int = UPCOMING_PREFIX or (alarmId.toInt() and MASK)
    }
}
