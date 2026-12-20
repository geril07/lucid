package com.personal.alarm.ui.main

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.personal.alarm.audio.RingtoneItem
import com.personal.alarm.audio.RingtonePreviewPlayer
import com.personal.alarm.audio.RingtoneRepository
import com.personal.alarm.data.AlarmStore
import com.personal.alarm.domain.model.Alarm
import com.personal.alarm.domain.model.AppSettings
import com.personal.alarm.domain.model.MathDifficulty
import com.personal.alarm.domain.model.MathTaskConfig
import com.personal.alarm.domain.model.RepeatMode
import com.personal.alarm.domain.model.SequenceTaskConfig
import com.personal.alarm.domain.model.TaskConfig
import com.personal.alarm.scheduler.AlarmScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.util.UUID

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val store = AlarmStore(application)
    private val scheduler = AlarmScheduler(application)
    private val ringtoneRepository = RingtoneRepository(application)
    private val previewPlayer = RingtonePreviewPlayer(application)

    val alarms: StateFlow<List<Alarm>> = store.alarms.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val settings: StateFlow<AppSettings> = store.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings(),
    )

    val previewPlayingUri: StateFlow<String?> = previewPlayer.playingUri
    val isPreviewPlaying: StateFlow<Boolean> = previewPlayer.isPlaying

    private val _ringtones = MutableStateFlow<List<RingtoneItem>>(emptyList())
    val ringtones: StateFlow<List<RingtoneItem>> = _ringtones.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _ringtones.value = ringtoneRepository.loadAlarmRingtones()
        }
    }

    fun resolveRingtoneTitle(uri: String?): String {
        val loaded = _ringtones.value.find { it.uriString == uri }
        return loaded?.title ?: ringtoneRepository.resolveTitle(uri)
    }

    fun saveAlarm(
        id: Long,
        hour: Int,
        minute: Int,
        repeatMode: RepeatMode,
        customDays: Set<DayOfWeek>,
    ) {
        viewModelScope.launch {
            val saved = store.upsertAlarm(
                Alarm(
                    id = id,
                    hour = hour,
                    minute = minute,
                    repeatMode = repeatMode,
                    customDays = if (repeatMode == RepeatMode.CUSTOM) customDays else emptySet(),
                    isEnabled = true,
                    skippedUntilEpochMillis = null,
                )
            )
            val currentSettings = store.getSettings()
            scheduler.scheduleAlarm(saved, upcomingReminderMin = currentSettings.upcomingReminderMin)
        }
    }

    fun toggleAlarm(alarm: Alarm, enabled: Boolean) {
        viewModelScope.launch {
            val updated = store.setAlarmEnabled(alarm.id, enabled) ?: return@launch
            if (enabled) {
                val currentSettings = store.getSettings()
                scheduler.scheduleAlarm(updated, upcomingReminderMin = currentSettings.upcomingReminderMin)
            } else {
                scheduler.cancelAlarm(updated.id)
            }
        }
    }

    fun skipAlarmOccurrence(alarmId: Long, occurrenceEpochMillis: Long) {
        viewModelScope.launch {
            scheduler.cancelUpcomingReminder(alarmId)
            val updated = store.skipAlarmOccurrence(alarmId, occurrenceEpochMillis) ?: return@launch
            if (updated.isEnabled) {
                val currentSettings = store.getSettings()
                scheduler.scheduleAlarm(updated, upcomingReminderMin = currentSettings.upcomingReminderMin)
            } else {
                scheduler.cancelAlarm(alarmId)
            }
        }
    }

    fun deleteAlarm(alarmId: Long) {
        viewModelScope.launch {
            scheduler.cancelAlarm(alarmId)
            store.deleteAlarm(alarmId)
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            val previousReminderMin = store.getSettings().upcomingReminderMin
            val updated = store.updateSettings(transform)
            if (updated.upcomingReminderMin != previousReminderMin) {
                scheduler.rescheduleAll(store.getAlarms(), upcomingReminderMin = updated.upcomingReminderMin)
            }
        }
    }

    fun addMathTask(difficulty: MathDifficulty = MathDifficulty.MEDIUM, problemCount: Int = 3) {
        val task = MathTaskConfig(
            id = UUID.randomUUID().toString(),
            difficulty = difficulty,
            problemCount = problemCount,
        )
        updateSettings { it.copy(tasks = it.tasks + task) }
    }

    fun addSequenceTask(gridSize: Int = 3, sequenceLength: Int = 4) {
        val task = SequenceTaskConfig(
            id = UUID.randomUUID().toString(),
            gridSize = gridSize,
            sequenceLength = sequenceLength,
        )
        updateSettings { it.copy(tasks = it.tasks + task) }
    }

    fun updateTask(updated: TaskConfig) {
        updateSettings { current ->
            current.copy(
                tasks = current.tasks.map { if (it.id == updated.id) updated else it }
            )
        }
    }

    fun removeTask(taskId: String) {
        updateSettings { current ->
            current.copy(tasks = current.tasks.filterNot { it.id == taskId })
        }
    }

    fun moveTask(fromIndex: Int, toIndex: Int) {
        updateSettings { current ->
            if (fromIndex !in current.tasks.indices || toIndex !in current.tasks.indices || fromIndex == toIndex) {
                current
            } else {
                val mutable = current.tasks.toMutableList()
                val item = mutable.removeAt(fromIndex)
                mutable.add(toIndex, item)
                current.copy(tasks = mutable)
            }
        }
    }

    fun toggleRingtonePreview(uriString: String?) {
        previewPlayer.toggle(uriString)
    }

    fun playRingtonePreview(uriString: String?) {
        previewPlayer.play(uriString)
    }

    fun stopRingtonePreview() {
        previewPlayer.stop()
    }

    fun scheduleTestAlarm() {
        scheduler.scheduleTestAlarm()
    }

    override fun onCleared() {
        previewPlayer.stop()
        super.onCleared()
    }
}
