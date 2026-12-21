package com.personal.alarm.domain.session

import com.personal.alarm.domain.model.AlarmConstants
import com.personal.alarm.domain.model.AppSettings
import com.personal.alarm.domain.model.MathTaskConfig
import com.personal.alarm.domain.model.SequenceTaskConfig
import com.personal.alarm.domain.model.TaskConfig
import com.personal.alarm.domain.task.MathProblem
import com.personal.alarm.domain.task.MathProblemGenerator
import com.personal.alarm.domain.task.SequenceGenerator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

enum class AlarmPhase {
    IDLE,
    RINGING,
    SOLVING_MUTED,
    SOLVING_RE_RINGING,
    WAKE_CHECK_SHOWN,
}

sealed interface ActiveTaskState {
    data class Math(
        val config: MathTaskConfig,
        val problemIndex: Int,
        val currentProblem: MathProblem,
        val currentInput: String = "",
        val errorCount: Int = 0,
    ) : ActiveTaskState

    data class Sequence(
        val config: SequenceTaskConfig,
        val sequence: List<Int>,
        val inputIndex: Int = 0,
        val isShowingSequence: Boolean = true,
        val replayToken: Int = 1,
        val errorCellIndex: Int? = null,
    ) : ActiveTaskState
}

data class AlarmSessionState(
    val phase: AlarmPhase = AlarmPhase.IDLE,
    val alarmId: Long = 0L,
    val alarmHour: Int = 0,
    val alarmMinute: Int = 0,
    val isTestAlarm: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val tasks: List<TaskConfig> = emptyList(),
    val currentTaskIndex: Int = 0,
    val activeTaskState: ActiveTaskState? = null,
    val reRingCount: Int = 0,
    val inactivityRemainingSec: Int = 0,
    val backgroundGraceRemainingSec: Int? = null,
    val autoStopRemainingSec: Int = AlarmConstants.AUTO_STOP_MIN * 60,
    val wakeCheckRemainingSec: Int = AlarmConstants.WAKE_CHECK_WINDOW_SEC,
    val wakeCheckRepeatCount: Int = 0,
    val isCallPaused: Boolean = false,
    val isScreenInForeground: Boolean = true,
)

sealed interface AlarmSessionEffect {
    data class StartAudio(val rampDurationSec: Int, val vibrate: Boolean) : AlarmSessionEffect
    data object MuteAudio : AlarmSessionEffect
    data object StopAudioAndService : AlarmSessionEffect
    data class ScheduleSnooze(
        val alarmId: Long,
        val durationMin: Int,
        val isTestAlarm: Boolean,
    ) : AlarmSessionEffect
    data class ScheduleWakeCheck(
        val alarmId: Long,
        val delayMin: Int,
        val repeatCount: Int,
    ) : AlarmSessionEffect
    data class CancelWakeCheck(val alarmId: Long) : AlarmSessionEffect
    data object PlayWakeCheckCue : AlarmSessionEffect
    data object RePostFullScreenNotification : AlarmSessionEffect
    data object TriggerShortErrorHaptic : AlarmSessionEffect
    data object ScheduleSequenceErrorReplay : AlarmSessionEffect
}

class AlarmSessionStateMachine(
    private val random: Random = Random.Default,
) {
    private val _state = MutableStateFlow(AlarmSessionState())
    val state: StateFlow<AlarmSessionState> = _state.asStateFlow()

    val isActive: Boolean
        get() = _state.value.phase != AlarmPhase.IDLE

    fun startAlarm(
        alarmId: Long,
        hour: Int,
        minute: Int,
        settings: AppSettings,
        isTestAlarm: Boolean = false,
        wakeCheckRepeatCount: Int = 0,
    ): List<AlarmSessionEffect> {
        if (_state.value.phase != AlarmPhase.IDLE) {
            return emptyList()
        }

        _state.value = AlarmSessionState(
            phase = AlarmPhase.RINGING,
            alarmId = alarmId,
            alarmHour = hour,
            alarmMinute = minute,
            isTestAlarm = isTestAlarm,
            settings = settings,
            tasks = settings.tasks,
            currentTaskIndex = 0,
            activeTaskState = null,
            reRingCount = 0,
            inactivityRemainingSec = settings.inactivityTimeoutSec,
            backgroundGraceRemainingSec = null,
            autoStopRemainingSec = AlarmConstants.AUTO_STOP_MIN * 60,
            wakeCheckRemainingSec = AlarmConstants.WAKE_CHECK_WINDOW_SEC,
            wakeCheckRepeatCount = wakeCheckRepeatCount,
            isCallPaused = false,
            isScreenInForeground = true,
        )

        return listOf(
            AlarmSessionEffect.StartAudio(
                rampDurationSec = settings.risingVolumeSec,
                vibrate = settings.vibrateEnabled,
            )
        )
    }

    fun startWakeCheck(
        alarmId: Long,
        hour: Int,
        minute: Int,
        settings: AppSettings,
        repeatCount: Int,
    ): List<AlarmSessionEffect> {
        if (_state.value.phase != AlarmPhase.IDLE) {
            return emptyList()
        }

        _state.value = AlarmSessionState(
            phase = AlarmPhase.WAKE_CHECK_SHOWN,
            alarmId = alarmId,
            alarmHour = hour,
            alarmMinute = minute,
            isTestAlarm = false,
            settings = settings,
            tasks = settings.tasks,
            wakeCheckRemainingSec = AlarmConstants.WAKE_CHECK_WINDOW_SEC,
            wakeCheckRepeatCount = repeatCount,
            isCallPaused = false,
            isScreenInForeground = true,
        )

        return listOf(AlarmSessionEffect.PlayWakeCheckCue)
    }

    fun onSwipeToSolve(): List<AlarmSessionEffect> {
        val current = _state.value
        if (current.phase != AlarmPhase.RINGING) return emptyList()

        if (current.tasks.isEmpty()) {
            return finishDismissNormally(current)
        }

        val firstTask = createInitialTaskState(current.tasks.first())
        _state.value = current.copy(
            phase = AlarmPhase.SOLVING_MUTED,
            currentTaskIndex = 0,
            activeTaskState = firstTask,
            inactivityRemainingSec = current.settings.inactivityTimeoutSec,
            backgroundGraceRemainingSec = null,
        )
        return listOf(AlarmSessionEffect.MuteAudio)
    }

    fun onSnooze(): List<AlarmSessionEffect> {
        val current = _state.value
        if (current.phase != AlarmPhase.RINGING || !current.settings.snoozeEnabled) {
            return emptyList()
        }

        _state.value = AlarmSessionState()
        return listOf(
            AlarmSessionEffect.ScheduleSnooze(
                alarmId = current.alarmId,
                durationMin = current.settings.snoozeDurationMin,
                isTestAlarm = current.isTestAlarm,
            ),
            AlarmSessionEffect.StopAudioAndService,
        )
    }

    fun onMathDigit(digit: Int): List<AlarmSessionEffect> {
        require(digit in 0..9)
        val current = _state.value
        if (!isSolving(current.phase)) return emptyList()
        val task = current.activeTaskState as? ActiveTaskState.Math ?: return emptyList()

        val (updatedState, interactionEffects) = registerUserInteraction(current)
        if (task.currentInput.length >= 6) {
            _state.value = updatedState
            return interactionEffects
        }

        val nextInput = if (task.currentInput == "0") digit.toString() else task.currentInput + digit
        _state.value = updatedState.copy(
            activeTaskState = task.copy(currentInput = nextInput),
        )
        return interactionEffects
    }

    fun onMathBackspace(): List<AlarmSessionEffect> {
        val current = _state.value
        if (!isSolving(current.phase)) return emptyList()
        val task = current.activeTaskState as? ActiveTaskState.Math ?: return emptyList()

        val (updatedState, interactionEffects) = registerUserInteraction(current)
        _state.value = updatedState.copy(
            activeTaskState = task.copy(currentInput = task.currentInput.dropLast(1)),
        )
        return interactionEffects
    }

    fun onMathSubmit(): List<AlarmSessionEffect> {
        val current = _state.value
        if (!isSolving(current.phase)) return emptyList()
        val task = current.activeTaskState as? ActiveTaskState.Math ?: return emptyList()
        if (task.currentInput.isEmpty()) return emptyList()

        val (updatedState, interactionEffects) = registerUserInteraction(current)
        val parsed = task.currentInput.toIntOrNull()
        return if (parsed == task.currentProblem.answer) {
            val nextProblemIndex = task.problemIndex + 1
            if (nextProblemIndex < task.config.problemCount) {
                val nextProblem = MathProblemGenerator.generate(task.config.difficulty, random)
                _state.value = updatedState.copy(
                    activeTaskState = task.copy(
                        problemIndex = nextProblemIndex,
                        currentProblem = nextProblem,
                        currentInput = "",
                    ),
                )
                interactionEffects
            } else {
                interactionEffects + advanceToNextTaskOrDismiss(updatedState)
            }
        } else {
            _state.value = updatedState.copy(
                activeTaskState = task.copy(
                    currentInput = "",
                    errorCount = task.errorCount + 1,
                ),
            )
            interactionEffects + AlarmSessionEffect.TriggerShortErrorHaptic
        }
    }

    fun onSequencePlaybackFinished(): List<AlarmSessionEffect> {
        val current = _state.value
        if (!isSolving(current.phase)) return emptyList()
        val task = current.activeTaskState as? ActiveTaskState.Sequence ?: return emptyList()
        if (!task.isShowingSequence) return emptyList()

        _state.value = current.copy(
            activeTaskState = task.copy(isShowingSequence = false),
        )
        return emptyList()
    }

    fun onSequenceCellTap(cellIndex: Int): List<AlarmSessionEffect> {
        val current = _state.value
        if (!isSolving(current.phase)) return emptyList()
        val task = current.activeTaskState as? ActiveTaskState.Sequence ?: return emptyList()
        if (task.isShowingSequence || task.errorCellIndex != null) return emptyList()

        val (updatedState, interactionEffects) = registerUserInteraction(current)
        val expectedCell = task.sequence.getOrNull(task.inputIndex) ?: return interactionEffects

        return if (cellIndex == expectedCell) {
            val nextIndex = task.inputIndex + 1
            if (nextIndex >= task.sequence.size) {
                interactionEffects + advanceToNextTaskOrDismiss(updatedState)
            } else {
                _state.value = updatedState.copy(
                    activeTaskState = task.copy(inputIndex = nextIndex),
                )
                interactionEffects
            }
        } else {
            _state.value = updatedState.copy(
                activeTaskState = task.copy(
                    inputIndex = 0,
                    errorCellIndex = cellIndex,
                ),
            )
            interactionEffects + listOf(
                AlarmSessionEffect.TriggerShortErrorHaptic,
                AlarmSessionEffect.ScheduleSequenceErrorReplay,
            )
        }
    }

    fun onSequenceErrorReplayReady(): List<AlarmSessionEffect> {
        val current = _state.value
        if (!isSolving(current.phase)) return emptyList()
        val task = current.activeTaskState as? ActiveTaskState.Sequence ?: return emptyList()
        if (task.errorCellIndex == null) return emptyList()

        _state.value = current.copy(
            activeTaskState = task.copy(
                errorCellIndex = null,
                isShowingSequence = true,
                replayToken = task.replayToken + 1,
            ),
        )
        return emptyList()
    }

    fun onSequenceReplayRequested(): List<AlarmSessionEffect> {
        val current = _state.value
        if (!isSolving(current.phase)) return emptyList()
        val task = current.activeTaskState as? ActiveTaskState.Sequence ?: return emptyList()
        if (task.isShowingSequence) return emptyList()

        val (updatedState, interactionEffects) = registerUserInteraction(current)
        _state.value = updatedState.copy(
            activeTaskState = task.copy(
                inputIndex = 0,
                errorCellIndex = null,
                isShowingSequence = true,
                replayToken = task.replayToken + 1,
            ),
        )
        return interactionEffects
    }

    fun onScreenVisibilityChanged(inForeground: Boolean): List<AlarmSessionEffect> {
        val current = _state.value
        if (current.phase == AlarmPhase.IDLE) return emptyList()

        if (
            inForeground &&
            current.phase == AlarmPhase.SOLVING_RE_RINGING &&
            current.reRingCount < AlarmConstants.MAX_MUTE_RE_ENTRIES
        ) {
            _state.value = current.copy(
                phase = AlarmPhase.SOLVING_MUTED,
                isScreenInForeground = true,
                inactivityRemainingSec = current.settings.inactivityTimeoutSec,
                backgroundGraceRemainingSec = null,
            )
            return listOf(AlarmSessionEffect.MuteAudio)
        }

        val nextGrace = when {
            inForeground -> null
            isSolving(current.phase) -> current.backgroundGraceRemainingSec ?: AlarmConstants.BACKGROUND_GRACE_SEC
            else -> null
        }
        _state.value = current.copy(
            isScreenInForeground = inForeground,
            backgroundGraceRemainingSec = nextGrace,
        )
        return emptyList()
    }

    fun onCallStateChanged(inCall: Boolean): List<AlarmSessionEffect> {
        val current = _state.value
        if (current.phase == AlarmPhase.IDLE || current.isCallPaused == inCall) {
            return emptyList()
        }

        _state.value = current.copy(isCallPaused = inCall)

        return if (inCall) {
            if (current.phase == AlarmPhase.RINGING || current.phase == AlarmPhase.SOLVING_RE_RINGING) {
                listOf(AlarmSessionEffect.MuteAudio)
            } else {
                emptyList()
            }
        } else {
            when (current.phase) {
                AlarmPhase.RINGING -> listOf(
                    AlarmSessionEffect.StartAudio(
                        rampDurationSec = 0,
                        vibrate = current.settings.vibrateEnabled,
                    )
                )

                AlarmPhase.SOLVING_RE_RINGING -> listOf(
                    AlarmSessionEffect.StartAudio(
                        rampDurationSec = AlarmConstants.RE_RING_RAMP_SEC,
                        vibrate = current.settings.vibrateEnabled,
                    )
                )

                else -> emptyList()
            }
        }
    }

    fun onEmergencyExit(): List<AlarmSessionEffect> {
        val current = _state.value
        if (!isSolving(current.phase)) return emptyList()

        _state.value = AlarmSessionState()
        return listOf(
            AlarmSessionEffect.CancelWakeCheck(current.alarmId),
            AlarmSessionEffect.StopAudioAndService,
        )
    }

    fun onWakeCheckConfirmed(): List<AlarmSessionEffect> {
        val current = _state.value
        if (current.phase != AlarmPhase.WAKE_CHECK_SHOWN) return emptyList()

        _state.value = AlarmSessionState()
        return listOf(AlarmSessionEffect.StopAudioAndService)
    }

    fun onTickOneSecond(): List<AlarmSessionEffect> {
        val current = _state.value
        if (current.phase == AlarmPhase.IDLE || current.isCallPaused) {
            return emptyList()
        }

        return when (current.phase) {
            AlarmPhase.RINGING -> handleRingingTick(current)
            AlarmPhase.SOLVING_MUTED -> handleSolvingMutedTick(current)
            AlarmPhase.SOLVING_RE_RINGING -> handleSolvingReRingingTick(current)
            AlarmPhase.WAKE_CHECK_SHOWN -> handleWakeCheckTick(current)
            AlarmPhase.IDLE -> emptyList()
        }
    }

    fun reset() {
        _state.value = AlarmSessionState()
    }

    private fun handleRingingTick(current: AlarmSessionState): List<AlarmSessionEffect> {
        val nextAutoStop = current.autoStopRemainingSec - 1
        if (nextAutoStop <= 0) {
            _state.value = AlarmSessionState()
            return listOf(AlarmSessionEffect.StopAudioAndService)
        }
        _state.value = current.copy(autoStopRemainingSec = nextAutoStop)
        return emptyList()
    }

    private fun handleSolvingMutedTick(current: AlarmSessionState): List<AlarmSessionEffect> {
        // 1. Background grace countdown (10s) takes priority when screen is not in foreground
        if (!current.isScreenInForeground) {
            val grace = (current.backgroundGraceRemainingSec ?: AlarmConstants.BACKGROUND_GRACE_SEC) - 1
            if (grace <= 0) {
                return enterReRinging(current, fromBackground = true)
            }
            _state.value = current.copy(backgroundGraceRemainingSec = grace)
            return emptyList()
        }

        // 2. While sequence animation is playing, inactivity timer does NOT tick
        val isSequenceShowing = (current.activeTaskState as? ActiveTaskState.Sequence)?.isShowingSequence == true
        if (isSequenceShowing) {
            return emptyList()
        }

        val nextInactivity = current.inactivityRemainingSec - 1
        if (nextInactivity <= 0) {
            return enterReRinging(current, fromBackground = false)
        }
        _state.value = current.copy(inactivityRemainingSec = nextInactivity)
        return emptyList()
    }

    private fun handleSolvingReRingingTick(current: AlarmSessionState): List<AlarmSessionEffect> {
        val effects = mutableListOf<AlarmSessionEffect>()
        var updated = current

        // Background grace can still re-post FSI notification if user leaves again
        if (!updated.isScreenInForeground && updated.backgroundGraceRemainingSec != null) {
            val grace = updated.backgroundGraceRemainingSec!! - 1
            if (grace <= 0) {
                updated = updated.copy(backgroundGraceRemainingSec = null)
                effects.add(AlarmSessionEffect.RePostFullScreenNotification)
            } else {
                updated = updated.copy(backgroundGraceRemainingSec = grace)
            }
        }

        val nextAutoStop = updated.autoStopRemainingSec - 1
        if (nextAutoStop <= 0) {
            _state.value = AlarmSessionState()
            return listOf(AlarmSessionEffect.StopAudioAndService)
        }

        _state.value = updated.copy(autoStopRemainingSec = nextAutoStop)
        return effects
    }

    private fun handleWakeCheckTick(current: AlarmSessionState): List<AlarmSessionEffect> {
        val remaining = current.wakeCheckRemainingSec - 1
        if (remaining <= 0) {
            // Wake-up check expired -> escalate to full RINGING with full task queue
            val nextRepeat = current.wakeCheckRepeatCount + 1
            _state.value = current.copy(
                phase = AlarmPhase.RINGING,
                currentTaskIndex = 0,
                activeTaskState = null,
                reRingCount = 0,
                inactivityRemainingSec = current.settings.inactivityTimeoutSec,
                backgroundGraceRemainingSec = null,
                autoStopRemainingSec = AlarmConstants.AUTO_STOP_MIN * 60,
                wakeCheckRepeatCount = nextRepeat,
            )
            return listOf(
                AlarmSessionEffect.StartAudio(
                    rampDurationSec = current.settings.risingVolumeSec,
                    vibrate = current.settings.vibrateEnabled,
                ),
                AlarmSessionEffect.RePostFullScreenNotification,
            )
        }
        _state.value = current.copy(wakeCheckRemainingSec = remaining)
        return emptyList()
    }

    private fun enterReRinging(
        current: AlarmSessionState,
        fromBackground: Boolean,
    ): List<AlarmSessionEffect> {
        _state.value = current.copy(
            phase = AlarmPhase.SOLVING_RE_RINGING,
            reRingCount = current.reRingCount + 1,
            inactivityRemainingSec = 0,
            backgroundGraceRemainingSec = null,
        )
        return buildList {
            add(
                AlarmSessionEffect.StartAudio(
                    rampDurationSec = AlarmConstants.RE_RING_RAMP_SEC,
                    vibrate = current.settings.vibrateEnabled,
                )
            )
            if (fromBackground) {
                add(AlarmSessionEffect.RePostFullScreenNotification)
            }
        }
    }

    private fun registerUserInteraction(
        current: AlarmSessionState,
    ): Pair<AlarmSessionState, List<AlarmSessionEffect>> {
        val resetTimerState = current.copy(
            inactivityRemainingSec = current.settings.inactivityTimeoutSec,
        )
        return if (
            current.phase == AlarmPhase.SOLVING_RE_RINGING &&
            current.reRingCount < AlarmConstants.MAX_MUTE_RE_ENTRIES
        ) {
            resetTimerState.copy(phase = AlarmPhase.SOLVING_MUTED) to listOf(AlarmSessionEffect.MuteAudio)
        } else {
            resetTimerState to emptyList()
        }
    }

    private fun advanceToNextTaskOrDismiss(current: AlarmSessionState): List<AlarmSessionEffect> {
        val nextTaskIndex = current.currentTaskIndex + 1
        if (nextTaskIndex < current.tasks.size) {
            val nextTaskState = createInitialTaskState(current.tasks[nextTaskIndex])
            _state.value = current.copy(
                currentTaskIndex = nextTaskIndex,
                activeTaskState = nextTaskState,
                inactivityRemainingSec = current.settings.inactivityTimeoutSec,
                // Note: reRingCount is intentionally NOT reset across tasks in the same alarm session!
            )
            return emptyList()
        }
        return finishDismissNormally(current)
    }

    private fun finishDismissNormally(current: AlarmSessionState): List<AlarmSessionEffect> {
        val shouldScheduleWakeCheck = !current.isTestAlarm &&
            current.settings.wakeCheckEnabled &&
            current.wakeCheckRepeatCount <= AlarmConstants.WAKE_CHECK_MAX_REPEATS

        _state.value = AlarmSessionState()

        return buildList {
            if (shouldScheduleWakeCheck) {
                add(
                    AlarmSessionEffect.ScheduleWakeCheck(
                        alarmId = current.alarmId,
                        delayMin = current.settings.wakeCheckDelayMin,
                        repeatCount = current.wakeCheckRepeatCount,
                    )
                )
            }
            add(AlarmSessionEffect.StopAudioAndService)
        }
    }

    private fun createInitialTaskState(config: TaskConfig): ActiveTaskState {
        return when (config) {
            is MathTaskConfig -> ActiveTaskState.Math(
                config = config,
                problemIndex = 0,
                currentProblem = MathProblemGenerator.generate(config.difficulty, random),
            )

            is SequenceTaskConfig -> ActiveTaskState.Sequence(
                config = config,
                sequence = SequenceGenerator.generate(config.gridSize, config.sequenceLength, random),
                inputIndex = 0,
                isShowingSequence = true,
                replayToken = 1,
            )
        }
    }

    private fun isSolving(phase: AlarmPhase): Boolean {
        return phase == AlarmPhase.SOLVING_MUTED || phase == AlarmPhase.SOLVING_RE_RINGING
    }
}
