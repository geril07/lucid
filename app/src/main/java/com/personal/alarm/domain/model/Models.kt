package com.personal.alarm.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.DayOfWeek

object AlarmConstants {
    const val BACKGROUND_GRACE_SEC = 10
    const val MAX_MUTE_RE_ENTRIES = 3
    const val RE_RING_RAMP_SEC = 5
    const val AUTO_STOP_MIN = 30
    const val EMERGENCY_HOLD_SEC = 10
    const val WAKE_CHECK_WINDOW_SEC = 120
    const val WAKE_CHECK_HOLD_MS = 1500L
    const val WAKE_CHECK_MAX_REPEATS = 2
    const val TEST_ALARM_DELAY_SEC = 15
    const val TEST_ALARM_ID = -1L
}

@Serializable
enum class RepeatMode {
    ONCE,
    DAILY,
    WEEKDAYS,
    CUSTOM,
}

@Serializable
enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT,
}

@Serializable
data class Alarm(
    val id: Long,
    val hour: Int,
    val minute: Int,
    val repeatMode: RepeatMode = RepeatMode.ONCE,
    val customDays: Set<DayOfWeek> = emptySet(),
    val isEnabled: Boolean = true,
    val skippedUntilEpochMillis: Long? = null,
) {
    init {
        require(hour in 0..23) { "hour must be in 0..23, was $hour" }
        require(minute in 0..59) { "minute must be in 0..59, was $minute" }
    }
}

@Serializable
enum class MathDifficulty {
    EASY,
    MEDIUM,
    HARD,
    VERY_HARD,
}

@Serializable
sealed interface TaskConfig {
    val id: String
}

@Serializable
@SerialName("math")
data class MathTaskConfig(
    override val id: String,
    val difficulty: MathDifficulty = MathDifficulty.MEDIUM,
    val problemCount: Int = 3,
) : TaskConfig {
    init {
        require(problemCount in 1..10) { "problemCount must be in 1..10, was $problemCount" }
    }
}

@Serializable
@SerialName("sequence")
data class SequenceTaskConfig(
    override val id: String,
    val gridSize: Int = 3,
    val sequenceLength: Int = 4,
) : TaskConfig {
    init {
        require(gridSize in 2..5) { "gridSize must be in 2..5, was $gridSize" }
        require(sequenceLength in 3..10) { "sequenceLength must be in 3..10, was $sequenceLength" }
    }
}

@Serializable
data class AppSettings(
    val tasks: List<TaskConfig> = listOf(
        MathTaskConfig(
            id = "default-math-task",
            difficulty = MathDifficulty.MEDIUM,
            problemCount = 3,
        )
    ),
    val ringtoneUri: String? = null,
    val vibrateEnabled: Boolean = true,
    val risingVolumeSec: Int = 15,
    val snoozeEnabled: Boolean = true,
    val snoozeDurationMin: Int = 5,
    val inactivityTimeoutSec: Int = 60,
    val wakeCheckEnabled: Boolean = true,
    val wakeCheckDelayMin: Int = 7,
    val upcomingReminderMin: Int = 10,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
)
