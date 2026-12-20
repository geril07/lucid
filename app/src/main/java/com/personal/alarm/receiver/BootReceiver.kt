package com.personal.alarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.personal.alarm.data.AlarmStore
import com.personal.alarm.scheduler.AlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = AlarmStore(context)
                val scheduler = AlarmScheduler(context)
                val settings = store.getSettings()
                scheduler.rescheduleAll(store.getAlarms(), upcomingReminderMin = settings.upcomingReminderMin)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
