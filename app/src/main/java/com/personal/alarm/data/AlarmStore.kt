package com.personal.alarm.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.personal.alarm.domain.model.Alarm
import com.personal.alarm.domain.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.alarmDataStore: DataStore<Preferences> by preferencesDataStore(name = "alarm_store")

class AlarmStore(context: Context) {

    private val dataStore = context.applicationContext.alarmDataStore

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private companion object {
        val KEY_ALARMS = stringPreferencesKey("alarms_json")
        val KEY_NEXT_ID = longPreferencesKey("next_alarm_id")
        val KEY_SETTINGS = stringPreferencesKey("app_settings_json")
    }

    val alarms: Flow<List<Alarm>> = dataStore.data.map { prefs ->
        parseAlarms(prefs[KEY_ALARMS])
    }

    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        parseSettings(prefs[KEY_SETTINGS])
    }

    suspend fun getAlarms(): List<Alarm> = alarms.first()

    suspend fun getAlarm(id: Long): Alarm? = getAlarms().find { it.id == id }

    suspend fun getSettings(): AppSettings = settings.first()

    suspend fun upsertAlarm(alarm: Alarm): Alarm {
        var saved: Alarm = alarm
        dataStore.edit { prefs ->
            val current = parseAlarms(prefs[KEY_ALARMS]).toMutableList()
            if (alarm.id <= 0L) {
                val nextId = (prefs[KEY_NEXT_ID] ?: 1L).coerceAtLeast(
                    (current.maxOfOrNull { it.id } ?: 0L) + 1L
                )
                saved = alarm.copy(id = nextId)
                prefs[KEY_NEXT_ID] = nextId + 1L
                current.add(saved)
            } else {
                val idx = current.indexOfFirst { it.id == alarm.id }
                if (idx >= 0) {
                    current[idx] = alarm
                } else {
                    current.add(alarm)
                }
                saved = alarm
            }
            prefs[KEY_ALARMS] = json.encodeToString(sortAlarms(current))
        }
        return saved
    }

    suspend fun deleteAlarm(id: Long) {
        dataStore.edit { prefs ->
            val updated = parseAlarms(prefs[KEY_ALARMS]).filterNot { it.id == id }
            prefs[KEY_ALARMS] = json.encodeToString(sortAlarms(updated))
        }
    }

    suspend fun setAlarmEnabled(id: Long, enabled: Boolean): Alarm? {
        var updatedAlarm: Alarm? = null
        dataStore.edit { prefs ->
            val updated = parseAlarms(prefs[KEY_ALARMS]).map { alarm ->
                if (alarm.id == id) {
                    alarm.copy(isEnabled = enabled, skippedUntilEpochMillis = null).also { updatedAlarm = it }
                } else {
                    alarm
                }
            }
            prefs[KEY_ALARMS] = json.encodeToString(sortAlarms(updated))
        }
        return updatedAlarm
    }

    suspend fun skipAlarmOccurrence(id: Long, occurrenceEpochMillis: Long): Alarm? {
        var updatedAlarm: Alarm? = null
        dataStore.edit { prefs ->
            val updated = parseAlarms(prefs[KEY_ALARMS]).map { alarm ->
                if (alarm.id == id) {
                    val next = if (alarm.repeatMode == com.personal.alarm.domain.model.RepeatMode.ONCE) {
                        alarm.copy(isEnabled = false, skippedUntilEpochMillis = null)
                    } else {
                        alarm.copy(skippedUntilEpochMillis = occurrenceEpochMillis)
                    }
                    next.also { updatedAlarm = it }
                } else {
                    alarm
                }
            }
            prefs[KEY_ALARMS] = json.encodeToString(sortAlarms(updated))
        }
        return updatedAlarm
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings {
        var result = AppSettings()
        dataStore.edit { prefs ->
            val current = parseSettings(prefs[KEY_SETTINGS])
            result = transform(current)
            prefs[KEY_SETTINGS] = json.encodeToString(result)
        }
        return result
    }

    private fun parseAlarms(raw: String?): List<Alarm> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            sortAlarms(json.decodeFromString<List<Alarm>>(raw))
        }.getOrDefault(emptyList())
    }

    private fun parseSettings(raw: String?): AppSettings {
        if (raw.isNullOrBlank()) return AppSettings()
        return runCatching {
            json.decodeFromString<AppSettings>(raw)
        }.getOrDefault(AppSettings())
    }

    private fun sortAlarms(list: List<Alarm>): List<Alarm> {
        return list.sortedWith(compareBy<Alarm>({ it.hour }, { it.minute }, { it.id }))
    }
}
