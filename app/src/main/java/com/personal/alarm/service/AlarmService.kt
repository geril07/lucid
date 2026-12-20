package com.personal.alarm.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.personal.alarm.AlarmActivity
import com.personal.alarm.R
import com.personal.alarm.audio.AlarmAudioController
import com.personal.alarm.data.AlarmStore
import com.personal.alarm.domain.schedule.AlarmScheduleCalculator
import com.personal.alarm.domain.session.AlarmPhase
import com.personal.alarm.domain.session.AlarmSessionEffect
import com.personal.alarm.domain.session.AlarmSessionState
import com.personal.alarm.domain.session.AlarmSessionStateMachine
import com.personal.alarm.receiver.AlarmReceiver
import com.personal.alarm.scheduler.AlarmScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AlarmService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var store: AlarmStore
    private lateinit var scheduler: AlarmScheduler
    private lateinit var audioController: AlarmAudioController
    private lateinit var callStateMonitor: CallStateMonitor
    private lateinit var notificationManager: NotificationManager

    private val stateMachine = AlarmSessionStateMachine()
    private var wakeLock: PowerManager.WakeLock? = null
    private var tickerJob: Job? = null
    private var sequenceReplayJob: Job? = null

    private var currentNotificationId = BASE_NOTIFICATION_ID

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        store = AlarmStore(this)
        scheduler = AlarmScheduler(this)
        audioController = AlarmAudioController(this, serviceScope)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureNotificationChannel()

        callStateMonitor = CallStateMonitor(this) { inCall ->
            executeEffects(stateMachine.onCallStateChanged(inCall))
        }

        // Mirror internal stateMachine flow into shared StateFlow for AlarmActivity
        serviceScope.launch {
            stateMachine.state.collect { newState ->
                _sessionState.value = newState
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val alarmId = intent?.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L) ?: -1L
        val hour = intent?.getIntExtra(AlarmReceiver.EXTRA_HOUR, 0) ?: 0
        val minute = intent?.getIntExtra(AlarmReceiver.EXTRA_MINUTE, 0) ?: 0
        val isTest = intent?.getBooleanExtra(AlarmReceiver.EXTRA_IS_TEST, false) ?: false
        val wakeCheckRepeat = intent?.getIntExtra(AlarmReceiver.EXTRA_WAKE_CHECK_REPEAT, 0) ?: 0

        if (stateMachine.isActive) {
            return START_NOT_STICKY
        }

        val initialNotification = buildAlarmNotification(
            title = if (action == ACTION_START_WAKE_CHECK) {
                getString(R.string.wake_check_title)
            } else {
                getString(R.string.notif_alarm_title, AlarmScheduleCalculator.formatTime(hour, minute))
            },
            text = if (action == ACTION_START_WAKE_CHECK) {
                getString(R.string.notif_tap_confirm)
            } else {
                getString(R.string.notif_tap_open)
            },
        )
        startForeground(
            currentNotificationId,
            initialNotification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        notificationManager.notify(currentNotificationId, initialNotification)

        acquireWakeLock()
        callStateMonitor.start()

        serviceScope.launch {
            val settings = store.getSettings()
            val effects = when (action) {
                ACTION_START_WAKE_CHECK -> stateMachine.startWakeCheck(
                    alarmId = alarmId,
                    hour = hour,
                    minute = minute,
                    settings = settings,
                    repeatCount = wakeCheckRepeat,
                )

                else -> stateMachine.startAlarm(
                    alarmId = alarmId,
                    hour = hour,
                    minute = minute,
                    settings = settings,
                    isTestAlarm = isTest,
                    wakeCheckRepeatCount = wakeCheckRepeat,
                )
            }
            executeEffects(effects)
            startTicker()
            launchAlarmActivity()
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        tickerJob?.cancel()
        sequenceReplayJob?.cancel()
        callStateMonitor.stop()
        audioController.stop()
        releaseWakeLock()
        stateMachine.reset()
        _sessionState.value = AlarmSessionState()
        if (activeInstance === this) {
            activeInstance = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    // --- Actions invoked by AlarmActivity ---

    fun onSwipeToSolve() = executeEffects(stateMachine.onSwipeToSolve())
    fun onSnooze() = executeEffects(stateMachine.onSnooze())
    fun onMathDigit(digit: Int) = executeEffects(stateMachine.onMathDigit(digit))
    fun onMathBackspace() = executeEffects(stateMachine.onMathBackspace())
    fun onMathSubmit() = executeEffects(stateMachine.onMathSubmit())
    fun onSequencePlaybackFinished() = executeEffects(stateMachine.onSequencePlaybackFinished())
    fun onSequenceCellTap(cellIndex: Int) = executeEffects(stateMachine.onSequenceCellTap(cellIndex))
    fun onSequenceReplayRequested() = executeEffects(stateMachine.onSequenceReplayRequested())
    fun onEmergencyExit() = executeEffects(stateMachine.onEmergencyExit())
    fun onWakeCheckConfirmed() = executeEffects(stateMachine.onWakeCheckConfirmed())
    fun onScreenVisibilityChanged(inForeground: Boolean) =
        executeEffects(stateMachine.onScreenVisibilityChanged(inForeground))

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = serviceScope.launch {
            while (isActive && stateMachine.isActive) {
                delay(1000L)
                executeEffects(stateMachine.onTickOneSecond())
            }
        }
    }

    private fun executeEffects(effects: List<AlarmSessionEffect>) {
        val currentState = stateMachine.state.value
        for (effect in effects) {
            when (effect) {
                is AlarmSessionEffect.StartAudio -> {
                    audioController.startRinging(
                        ringtoneUri = currentState.settings.ringtoneUri,
                        rampDurationSec = effect.rampDurationSec,
                        vibrate = effect.vibrate,
                    )
                }

                AlarmSessionEffect.MuteAudio -> {
                    audioController.mute()
                }

                AlarmSessionEffect.PlayWakeCheckCue -> {
                    audioController.playWakeCheckCue(vibrate = currentState.settings.vibrateEnabled)
                }

                AlarmSessionEffect.TriggerShortErrorHaptic -> {
                    audioController.triggerShortErrorHaptic()
                }

                AlarmSessionEffect.ScheduleSequenceErrorReplay -> {
                    sequenceReplayJob?.cancel()
                    sequenceReplayJob = serviceScope.launch {
                        delay(600L)
                        executeEffects(stateMachine.onSequenceErrorReplayReady())
                    }
                }

                is AlarmSessionEffect.ScheduleSnooze -> {
                    scheduler.scheduleSnooze(
                        alarmId = effect.alarmId,
                        hour = currentState.alarmHour,
                        minute = currentState.alarmMinute,
                        durationMin = effect.durationMin,
                        isTestAlarm = effect.isTestAlarm,
                    )
                }

                is AlarmSessionEffect.ScheduleWakeCheck -> {
                    scheduler.scheduleWakeCheck(
                        alarmId = effect.alarmId,
                        hour = currentState.alarmHour,
                        minute = currentState.alarmMinute,
                        delayMin = effect.delayMin,
                        repeatCount = effect.repeatCount,
                    )
                }

                is AlarmSessionEffect.CancelWakeCheck -> {
                    scheduler.cancelWakeCheck(effect.alarmId)
                }

                AlarmSessionEffect.RePostFullScreenNotification -> {
                    repostFullScreenNotification(currentState)
                }

                AlarmSessionEffect.StopAudioAndService -> {
                    audioController.stop()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
    }

    private fun repostFullScreenNotification(state: AlarmSessionState) {
        val oldId = currentNotificationId
        currentNotificationId += 1
        notificationManager.cancel(oldId)

        val title = when (state.phase) {
            AlarmPhase.SOLVING_RE_RINGING -> getString(R.string.status_sound_returned)
            AlarmPhase.WAKE_CHECK_SHOWN -> getString(R.string.wake_check_title)
            else -> getString(
                R.string.notif_alarm_title,
                AlarmScheduleCalculator.formatTime(state.alarmHour, state.alarmMinute),
            )
        }
        val notification = buildAlarmNotification(
            title = title,
            text = getString(R.string.notif_return_to_alarm),
        )
        startForeground(
            currentNotificationId,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        notificationManager.notify(currentNotificationId, notification)
    }

    private fun launchAlarmActivity() {
        val intent = Intent(this, AlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_NO_USER_ACTION
        }
        runCatching { startActivity(intent) }
    }

    private fun buildAlarmNotification(title: String, text: String): Notification {
        val activityIntent = Intent(this, AlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            currentNotificationId,
            activityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(pendingIntent)
            .setFullScreenIntent(pendingIntent, true)
            .build()
    }

    private fun ensureNotificationChannel() {
        notificationManager.deleteNotificationChannel("alarm_active_channel")
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(null, null)
            enableVibration(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "com.personal.alarm:AlarmSessionWakeLock",
        ).apply {
            setReferenceCounted(false)
            acquire(35 * 60 * 1000L) // safety cap slightly above 30 min auto-stop
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { wl ->
            if (wl.isHeld) runCatching { wl.release() }
        }
        wakeLock = null
    }

    companion object {
        const val ACTION_START_ALARM = "com.personal.alarm.service.START_ALARM"
        const val ACTION_START_WAKE_CHECK = "com.personal.alarm.service.START_WAKE_CHECK"
        private const val CHANNEL_ID = "alarm_active_channel_v2"
        private const val BASE_NOTIFICATION_ID = 1001

        @Volatile
        private var activeInstance: AlarmService? = null

        private val _sessionState = MutableStateFlow(AlarmSessionState())
        val sessionState: StateFlow<AlarmSessionState> = _sessionState.asStateFlow()

        fun isSessionActive(): Boolean = _sessionState.value.phase != AlarmPhase.IDLE

        fun current(): AlarmService? = activeInstance
    }
}
