package com.personal.alarm

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.personal.alarm.domain.model.Alarm
import com.personal.alarm.domain.model.TaskConfig
import com.personal.alarm.domain.session.AlarmPhase
import com.personal.alarm.service.AlarmService
import com.personal.alarm.ui.alarm.PreDismissScreen
import com.personal.alarm.ui.main.AlarmEditorBottomSheet
import com.personal.alarm.ui.main.AlarmListScreen
import com.personal.alarm.ui.main.MainViewModel
import com.personal.alarm.ui.settings.SettingsScreen
import com.personal.alarm.ui.settings.TaskPreviewScreen
import com.personal.alarm.ui.settings.TaskQueueScreen
import com.personal.alarm.ui.theme.AlarmTheme
import com.personal.alarm.ui.theme.isDarkThemeActive
import com.personal.alarm.update.UpdateState
import kotlinx.coroutines.flow.MutableStateFlow

private sealed interface AppScreen {
    data object AlarmList : AppScreen
    data object Settings : AppScreen
    data object TaskQueue : AppScreen
    data class TaskPreview(val config: TaskConfig) : AppScreen
    data class PreDismiss(val alarmId: Long, val occurrenceEpochMillis: Long) : AppScreen
}

class MainActivity : ComponentActivity() {

    private val pendingPreDismiss = MutableStateFlow<AppScreen.PreDismiss?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == ACTION_PRE_DISMISS) {
            val alarmId = intent.getLongExtra(EXTRA_PRE_DISMISS_ALARM_ID, -1L)
            val occurrenceMillis = intent.getLongExtra(EXTRA_PRE_DISMISS_OCCURRENCE_MILLIS, 0L)
            if (alarmId > 0L && occurrenceMillis > 0L) {
                pendingPreDismiss.value = AppScreen.PreDismiss(alarmId, occurrenceMillis)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (AlarmService.isSessionActive()) {
            startActivity(
                Intent(this, AlarmActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val vm: MainViewModel = viewModel()
            val settings by vm.settings.collectAsState()
            val darkTheme = isDarkThemeActive(settings.themeMode)

            LaunchedEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            AlarmTheme(themeMode = settings.themeMode) {
                val sessionState by AlarmService.sessionState.collectAsState()
                val alarms by vm.alarms.collectAsState()
                val ringtones by vm.ringtones.collectAsState()
                val isPreviewPlaying by vm.isPreviewPlaying.collectAsState()
                val previewPlayingUri by vm.previewPlayingUri.collectAsState()
                val updateState by vm.updateState.collectAsState()

                LaunchedEffect(sessionState.phase) {
                    if (sessionState.phase != AlarmPhase.IDLE) {
                        startActivity(
                            Intent(this@MainActivity, AlarmActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
                            }
                        )
                    }
                }

                var currentScreen by remember { mutableStateOf<AppScreen>(AppScreen.AlarmList) }
                var showAlarmSheet by remember { mutableStateOf(false) }
                var editingAlarm by remember { mutableStateOf<Alarm?>(null) }

                val incomingPreDismiss by pendingPreDismiss.collectAsState()
                LaunchedEffect(incomingPreDismiss) {
                    val target = incomingPreDismiss
                    if (target != null) {
                        showAlarmSheet = false
                        currentScreen = target
                        pendingPreDismiss.value = null
                    }
                }

                BackHandler(enabled = currentScreen != AppScreen.AlarmList) {
                    currentScreen = when (currentScreen) {
                        is AppScreen.TaskPreview -> AppScreen.TaskQueue
                        AppScreen.TaskQueue -> AppScreen.Settings
                        AppScreen.Settings -> AppScreen.AlarmList
                        is AppScreen.PreDismiss -> AppScreen.AlarmList
                        AppScreen.AlarmList -> AppScreen.AlarmList
                    }
                }

                when (val screen = currentScreen) {
                    AppScreen.AlarmList -> {
                        AlarmListScreen(
                            alarms = alarms,
                            hasUpdateAvailable = updateState is UpdateState.Available || updateState is UpdateState.ReadyToInstall,
                            onOpenSettings = { currentScreen = AppScreen.Settings },
                            onCreateAlarm = {
                                editingAlarm = null
                                showAlarmSheet = true
                            },
                            onEditAlarm = { alarm ->
                                editingAlarm = alarm
                                showAlarmSheet = true
                            },
                            onToggleAlarm = { alarm, enabled -> vm.toggleAlarm(alarm, enabled) },
                            onDeleteAlarms = { ids -> ids.forEach { vm.deleteAlarm(it) } },
                        )

                        if (showAlarmSheet) {
                            val liveEditingAlarm = editingAlarm?.let { ed ->
                                alarms.find { it.id == ed.id } ?: ed
                            }
                            AlarmEditorBottomSheet(
                                editingAlarm = liveEditingAlarm,
                                onDismiss = { showAlarmSheet = false },
                                onSave = { id, hour, minute, repeatMode, customDays ->
                                    vm.saveAlarm(id, hour, minute, repeatMode, customDays)
                                    showAlarmSheet = false
                                },
                                onAutoSave = { id, hour, minute, repeatMode, customDays ->
                                    vm.saveAlarm(id, hour, minute, repeatMode, customDays)
                                },
                            )
                        }
                    }

                    AppScreen.Settings -> {
                        SettingsScreen(
                            settings = settings,
                            ringtones = ringtones,
                            currentRingtoneTitle = vm.resolveRingtoneTitle(settings.ringtoneUri),
                            isPreviewPlaying = isPreviewPlaying,
                            previewPlayingUri = previewPlayingUri,
                            updateState = updateState,
                            onBack = { currentScreen = AppScreen.AlarmList },
                            onOpenTaskQueue = { currentScreen = AppScreen.TaskQueue },
                            onUpdateSettings = { transform -> vm.updateSettings(transform) },
                            onTogglePreview = { uri -> vm.toggleRingtonePreview(uri) },
                            onPlayPreview = { uri -> vm.playRingtonePreview(uri) },
                            onStopPreview = { vm.stopRingtonePreview() },
                            onScheduleTestAlarm = { vm.scheduleTestAlarm() },
                            onCheckUpdates = { vm.checkForUpdates(manual = true) },
                            onDownloadUpdate = { release -> vm.downloadAndInstallUpdate(release) },
                            onInstallReadyApk = { file -> vm.installReadyApk(file) },
                            onDismissUpdateError = { vm.resetUpdateError() },
                        )
                    }

                    AppScreen.TaskQueue -> {
                        TaskQueueScreen(
                            tasks = settings.tasks,
                            onBack = { currentScreen = AppScreen.Settings },
                            onAddMathTask = { vm.addMathTask() },
                            onAddSequenceTask = { vm.addSequenceTask() },
                            onUpdateTask = { vm.updateTask(it) },
                            onRemoveTask = { vm.removeTask(it) },
                            onMoveTask = { from, to -> vm.moveTask(from, to) },
                            onPreviewTask = { config -> currentScreen = AppScreen.TaskPreview(config) },
                        )
                    }

                    is AppScreen.TaskPreview -> {
                        TaskPreviewScreen(
                            config = screen.config,
                            onBack = { currentScreen = AppScreen.TaskQueue },
                        )
                    }

                    is AppScreen.PreDismiss -> {
                        val targetAlarm = alarms.find { it.id == screen.alarmId && it.isEnabled }
                        if (targetAlarm != null) {
                            PreDismissScreen(
                                alarm = targetAlarm,
                                tasks = settings.tasks,
                                onCancel = { currentScreen = AppScreen.AlarmList },
                                onCompleted = {
                                    vm.skipAlarmOccurrence(screen.alarmId, screen.occurrenceEpochMillis)
                                    currentScreen = AppScreen.AlarmList
                                },
                            )
                        } else if (alarms.isNotEmpty()) {
                            LaunchedEffect(screen) {
                                currentScreen = AppScreen.AlarmList
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_PRE_DISMISS = "com.personal.alarm.action.PRE_DISMISS"
        const val EXTRA_PRE_DISMISS_ALARM_ID = "extra_pre_dismiss_alarm_id"
        const val EXTRA_PRE_DISMISS_OCCURRENCE_MILLIS = "extra_pre_dismiss_occurrence_millis"
    }
}
