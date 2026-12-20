package com.personal.alarm.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.personal.alarm.MainActivity
import com.personal.alarm.R
import com.personal.alarm.domain.schedule.AlarmScheduleCalculator

class UpcomingAlarmNotifier(private val context: Context) {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun show(
        alarmId: Long,
        hour: Int,
        minute: Int,
        occurrenceEpochMillis: Long,
    ) {
        ensureChannel()

        val timeText = AlarmScheduleCalculator.formatTime(hour, minute)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_PRE_DISMISS
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_PRE_DISMISS_ALARM_ID, alarmId)
            putExtra(MainActivity.EXTRA_PRE_DISMISS_OCCURRENCE_MILLIS, occurrenceEpochMillis)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId(alarmId),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(context.getString(R.string.notif_upcoming_title, timeText))
            .setContentText(context.getString(R.string.notif_upcoming_text))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setSilent(true)
            .setAutoCancel(false)
            .setContentIntent(pendingIntent)
            .addAction(
                0,
                context.getString(R.string.action_dismiss_early),
                pendingIntent,
            )
            .build()

        notificationManager.notify(notificationId(alarmId), notification)
    }

    fun cancel(alarmId: Long) {
        notificationManager.cancel(notificationId(alarmId))
    }

    private fun ensureChannel() {
        val existing = notificationManager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notif_channel_upcoming_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.notif_channel_upcoming_desc)
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "alarm_upcoming_channel"
        private const val BASE_ID = 20_000

        private fun notificationId(alarmId: Long): Int = BASE_ID + (alarmId.toInt() and 0x0FFF)
    }
}
