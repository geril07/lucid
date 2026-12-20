package com.personal.alarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.personal.alarm.data.AlarmStore
import com.personal.alarm.domain.model.RepeatMode
import com.personal.alarm.domain.schedule.AlarmScheduleCalculator
import com.personal.alarm.scheduler.AlarmScheduler
import com.personal.alarm.service.AlarmService
import com.personal.alarm.service.UpcomingAlarmNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import kotlin.math.abs

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val alarmId = intent.getLongExtra(EXTRA_ALARM_ID, -1L)
        val hour = intent.getIntExtra(EXTRA_HOUR, 0)
        val minute = intent.getIntExtra(EXTRA_MINUTE, 0)
        val isTest = intent.getBooleanExtra(EXTRA_IS_TEST, false)
        val wakeCheckRepeat = intent.getIntExtra(EXTRA_WAKE_CHECK_REPEAT, 0)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = AlarmStore(context)
                val scheduler = AlarmScheduler(context)
                val settings = store.getSettings()

                // Silent upcoming reminder: never starts AlarmService
                if (action == ACTION_UPCOMING_REMINDER) {
                    if (alarmId > 0L && !AlarmService.isSessionActive() && settings.upcomingReminderMin > 0) {
                        val alarm = store.getAlarm(alarmId)
                        val expectedMillis = intent.getLongExtra(EXTRA_OCCURRENCE_MILLIS, 0L)
                        val now = ZonedDateTime.now()
                        val actualNext = alarm?.let { AlarmScheduleCalculator.nextTriggerTime(it, now) }
                        val actualMillis = actualNext?.toInstant()?.toEpochMilli() ?: 0L
                        if (
                            alarm != null &&
                            alarm.isEnabled &&
                            expectedMillis > 0L &&
                            abs(actualMillis - expectedMillis) < 60_000L
                        ) {
                            UpcomingAlarmNotifier(context).show(
                                alarmId = alarm.id,
                                hour = alarm.hour,
                                minute = alarm.minute,
                                occurrenceEpochMillis = actualMillis,
                            )
                        }
                    }
                    return@launch
                }

                // Clear any upcoming notification for this alarm as it fires
                if (alarmId > 0L) {
                    UpcomingAlarmNotifier(context).cancel(alarmId)
                }

                // Update persistence & reschedule next occurrence for regular alarms
                if (action == ACTION_TRIGGER_ALARM && alarmId > 0L) {
                    val alarm = store.getAlarm(alarmId)
                    if (alarm != null) {
                        if (alarm.repeatMode == RepeatMode.ONCE) {
                            store.setAlarmEnabled(alarmId, false)
                        } else if (alarm.isEnabled) {
                            scheduler.scheduleAlarm(
                                alarm = alarm,
                                upcomingReminderMin = settings.upcomingReminderMin,
                                now = ZonedDateTime.now().plusSeconds(1),
                            )
                        }
                    }
                }

                // Overlap rule: if another alarm session is already active, skip this trigger
                if (AlarmService.isSessionActive()) {
                    return@launch
                }

                // If wake-check fires for an alarm that was manually disabled/deleted, ignore it
                if (action == ACTION_TRIGGER_WAKE_CHECK && alarmId > 0L) {
                    val alarm = store.getAlarm(alarmId)
                    if (alarm == null || (alarm.repeatMode != RepeatMode.ONCE && !alarm.isEnabled)) {
                        return@launch
                    }
                }

                val serviceIntent = Intent(context, AlarmService::class.java).apply {
                    this.action = when (action) {
                        ACTION_TRIGGER_WAKE_CHECK -> AlarmService.ACTION_START_WAKE_CHECK
                        else -> AlarmService.ACTION_START_ALARM
                    }
                    putExtra(EXTRA_ALARM_ID, alarmId)
                    putExtra(EXTRA_HOUR, hour)
                    putExtra(EXTRA_MINUTE, minute)
                    putExtra(EXTRA_IS_TEST, isTest || action == ACTION_TRIGGER_TEST_ALARM)
                    putExtra(EXTRA_WAKE_CHECK_REPEAT, wakeCheckRepeat)
                }
                ContextCompat.startForegroundService(context, serviceIntent)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_TRIGGER_ALARM = "com.personal.alarm.action.TRIGGER_ALARM"
        const val ACTION_TRIGGER_SNOOZE = "com.personal.alarm.action.TRIGGER_SNOOZE"
        const val ACTION_TRIGGER_WAKE_CHECK = "com.personal.alarm.action.TRIGGER_WAKE_CHECK"
        const val ACTION_TRIGGER_TEST_ALARM = "com.personal.alarm.action.TRIGGER_TEST_ALARM"
        const val ACTION_UPCOMING_REMINDER = "com.personal.alarm.action.UPCOMING_REMINDER"

        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_HOUR = "extra_hour"
        const val EXTRA_MINUTE = "extra_minute"
        const val EXTRA_IS_TEST = "extra_is_test"
        const val EXTRA_WAKE_CHECK_REPEAT = "extra_wake_check_repeat"
        const val EXTRA_OCCURRENCE_MILLIS = "extra_occurrence_millis"
    }
}
