package com.personal.alarm.domain.session

import com.personal.alarm.domain.model.AlarmConstants
import com.personal.alarm.domain.model.AppSettings
import com.personal.alarm.domain.model.MathDifficulty
import com.personal.alarm.domain.model.MathTaskConfig
import com.personal.alarm.domain.model.SequenceTaskConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AlarmSessionStateMachineTest {

    private fun createMachine() = AlarmSessionStateMachine(Random(42))

    private fun defaultSettings(
        tasks: List<com.personal.alarm.domain.model.TaskConfig> = listOf(
            MathTaskConfig("m1", MathDifficulty.EASY, problemCount = 2),
            SequenceTaskConfig("s1", gridSize = 3, sequenceLength = 3),
        ),
        inactivityTimeoutSec: Int = 30,
        wakeCheckEnabled: Boolean = true,
        snoozeEnabled: Boolean = true,
    ) = AppSettings(
        tasks = tasks,
        inactivityTimeoutSec = inactivityTimeoutSec,
        wakeCheckEnabled = wakeCheckEnabled,
        snoozeEnabled = snoozeEnabled,
    )

    @Test
    fun `empty task queue dismisses immediately on swipe and schedules wake check`() {
        val sm = createMachine()
        val settings = defaultSettings(tasks = emptyList(), wakeCheckEnabled = true)

        val startEffects = sm.startAlarm(1L, 7, 0, settings)
        assertEquals(AlarmPhase.RINGING, sm.state.value.phase)
        assertEquals(
            listOf(AlarmSessionEffect.StartAudio(settings.risingVolumeSec, settings.vibrateEnabled)),
            startEffects,
        )

        val swipeEffects = sm.onSwipeToSolve()
        assertEquals(AlarmPhase.IDLE, sm.state.value.phase)
        assertTrue(swipeEffects.any { it is AlarmSessionEffect.ScheduleWakeCheck })
        assertTrue(swipeEffects.contains(AlarmSessionEffect.StopAudioAndService))
    }

    @Test
    fun `test alarm never schedules wake check on dismiss`() {
        val sm = createMachine()
        val settings = defaultSettings(tasks = emptyList(), wakeCheckEnabled = true)

        sm.startAlarm(AlarmConstants.TEST_ALARM_ID, 7, 0, settings, isTestAlarm = true)
        val effects = sm.onSwipeToSolve()

        assertEquals(AlarmPhase.IDLE, sm.state.value.phase)
        assertFalse(effects.any { it is AlarmSessionEffect.ScheduleWakeCheck })
        assertTrue(effects.contains(AlarmSessionEffect.StopAudioAndService))
    }

    @Test
    fun `snooze works only when enabled and in RINGING phase`() {
        val sm = createMachine()
        sm.startAlarm(10L, 7, 0, defaultSettings(snoozeEnabled = false))
        assertTrue(sm.onSnooze().isEmpty())
        assertEquals(AlarmPhase.RINGING, sm.state.value.phase)

        sm.reset()
        sm.startAlarm(10L, 7, 0, defaultSettings(snoozeEnabled = true))
        val effects = sm.onSnooze()
        assertEquals(AlarmPhase.IDLE, sm.state.value.phase)
        assertTrue(effects.contains(AlarmSessionEffect.ScheduleSnooze(10L, 5, false)))
        assertTrue(effects.contains(AlarmSessionEffect.StopAudioAndService))
    }

    @Test
    fun `solving math then sequence completes session and schedules wake check`() {
        val sm = createMachine()
        val settings = defaultSettings()
        sm.startAlarm(5L, 7, 0, settings)

        val muteEffects = sm.onSwipeToSolve()
        assertEquals(AlarmPhase.SOLVING_MUTED, sm.state.value.phase)
        assertEquals(listOf(AlarmSessionEffect.MuteAudio), muteEffects)

        // Wrong answer keeps the same problem, clears input, triggers haptic
        val firstMath = sm.state.value.activeTaskState as ActiveTaskState.Math
        val wrongAnswer = firstMath.currentProblem.answer + 1
        wrongAnswer.toString().forEach { sm.onMathDigit(it.digitToInt()) }
        val wrongEffects = sm.onMathSubmit()
        assertTrue(wrongEffects.contains(AlarmSessionEffect.TriggerShortErrorHaptic))
        val afterWrong = sm.state.value.activeTaskState as ActiveTaskState.Math
        assertEquals(firstMath.currentProblem, afterWrong.currentProblem)
        assertEquals("", afterWrong.currentInput)
        assertEquals(1, afterWrong.errorCount)

        // Solve 2 math problems
        repeat(2) {
            val math = sm.state.value.activeTaskState as ActiveTaskState.Math
            math.currentProblem.answer.toString().forEach { sm.onMathDigit(it.digitToInt()) }
            sm.onMathSubmit()
        }

        // Now on sequence task
        val seqTask = sm.state.value.activeTaskState as ActiveTaskState.Sequence
        assertEquals(1, sm.state.value.currentTaskIndex)
        assertTrue(seqTask.isShowingSequence)

        // Taps ignored while showing sequence; inactivity does not tick while showing
        val initialTimer = sm.state.value.inactivityRemainingSec
        sm.onTickOneSecond()
        assertEquals(initialTimer, sm.state.value.inactivityRemainingSec)
        sm.onSequenceCellTap(seqTask.sequence.first())
        assertEquals(0, (sm.state.value.activeTaskState as ActiveTaskState.Sequence).inputIndex)

        // Finish playback
        sm.onSequencePlaybackFinished()
        assertFalse((sm.state.value.activeTaskState as ActiveTaskState.Sequence).isShowingSequence)

        // Wrong cell resets progress & schedules replay
        val wrongCell = (seqTask.sequence.first() + 1) % 9
        val seqWrongEffects = sm.onSequenceCellTap(wrongCell)
        assertTrue(seqWrongEffects.contains(AlarmSessionEffect.ScheduleSequenceErrorReplay))
        sm.onSequenceErrorReplayReady()
        assertTrue((sm.state.value.activeTaskState as ActiveTaskState.Sequence).isShowingSequence)
        sm.onSequencePlaybackFinished()

        // Tap correct sequence
        var finalEffects: List<AlarmSessionEffect> = emptyList()
        seqTask.sequence.forEach { cell ->
            finalEffects = sm.onSequenceCellTap(cell)
        }

        assertEquals(AlarmPhase.IDLE, sm.state.value.phase)
        assertTrue(finalEffects.contains(AlarmSessionEffect.ScheduleWakeCheck(5L, 7, 0)))
        assertTrue(finalEffects.contains(AlarmSessionEffect.StopAudioAndService))
    }

    @Test
    fun `inactivity triggers re-ringing and fuse locks sound after 3 re-entries`() {
        val sm = createMachine()
        val settings = defaultSettings(
            tasks = listOf(MathTaskConfig("m1", MathDifficulty.EASY, problemCount = 5)),
            inactivityTimeoutSec = 3,
        )
        sm.startAlarm(1L, 7, 0, settings)
        sm.onSwipeToSolve()
        val originalProblem = (sm.state.value.activeTaskState as ActiveTaskState.Math).currentProblem

        // Re-ring #1 -> user interacts -> mutes again
        repeat(3) { sm.onTickOneSecond() }
        assertEquals(AlarmPhase.SOLVING_RE_RINGING, sm.state.value.phase)
        assertEquals(1, sm.state.value.reRingCount)
        assertEquals(originalProblem, (sm.state.value.activeTaskState as ActiveTaskState.Math).currentProblem)

        val mute1 = sm.onMathDigit(1)
        assertEquals(AlarmPhase.SOLVING_MUTED, sm.state.value.phase)
        assertTrue(mute1.contains(AlarmSessionEffect.MuteAudio))

        // Re-ring #2 -> user interacts -> mutes again
        repeat(3) { sm.onTickOneSecond() }
        assertEquals(AlarmPhase.SOLVING_RE_RINGING, sm.state.value.phase)
        assertEquals(2, sm.state.value.reRingCount)

        val mute2 = sm.onMathBackspace()
        assertEquals(AlarmPhase.SOLVING_MUTED, sm.state.value.phase)
        assertTrue(mute2.contains(AlarmSessionEffect.MuteAudio))

        // Re-ring #3 -> fuse trips! User interaction does NOT mute anymore
        repeat(3) { sm.onTickOneSecond() }
        assertEquals(AlarmPhase.SOLVING_RE_RINGING, sm.state.value.phase)
        assertEquals(3, sm.state.value.reRingCount)

        val noMute = sm.onMathDigit(2)
        assertEquals(AlarmPhase.SOLVING_RE_RINGING, sm.state.value.phase)
        assertFalse(noMute.contains(AlarmSessionEffect.MuteAudio))
    }

    @Test
    fun `background grace triggers re-ringing and re-posts FSI after 10 seconds`() {
        val sm = createMachine()
        sm.startAlarm(1L, 7, 0, defaultSettings(inactivityTimeoutSec = 60))
        sm.onSwipeToSolve()

        sm.onScreenVisibilityChanged(inForeground = false)
        repeat(AlarmConstants.BACKGROUND_GRACE_SEC - 1) {
            assertTrue(sm.onTickOneSecond().isEmpty())
            assertEquals(AlarmPhase.SOLVING_MUTED, sm.state.value.phase)
        }

        val effects = sm.onTickOneSecond()
        assertEquals(AlarmPhase.SOLVING_RE_RINGING, sm.state.value.phase)
        assertEquals(1, sm.state.value.reRingCount)
        assertTrue(effects.contains(AlarmSessionEffect.RePostFullScreenNotification))
        assertTrue(
            effects.contains(
                AlarmSessionEffect.StartAudio(AlarmConstants.RE_RING_RAMP_SEC, true)
            )
        )
    }

    @Test
    fun `returning to foreground cancels background grace`() {
        val sm = createMachine()
        sm.startAlarm(1L, 7, 0, defaultSettings(inactivityTimeoutSec = 60))
        sm.onSwipeToSolve()

        sm.onScreenVisibilityChanged(inForeground = false)
        repeat(5) { sm.onTickOneSecond() }
        sm.onScreenVisibilityChanged(inForeground = true)
        assertNull(sm.state.value.backgroundGraceRemainingSec)

        repeat(10) { sm.onTickOneSecond() }
        assertEquals(AlarmPhase.SOLVING_MUTED, sm.state.value.phase)
    }

    @Test
    fun `returning to foreground after background re-ring mutes audio immediately`() {
        val sm = createMachine()
        sm.startAlarm(1L, 7, 0, defaultSettings(inactivityTimeoutSec = 60))
        sm.onSwipeToSolve()

        sm.onScreenVisibilityChanged(inForeground = false)
        repeat(AlarmConstants.BACKGROUND_GRACE_SEC) { sm.onTickOneSecond() }
        assertEquals(AlarmPhase.SOLVING_RE_RINGING, sm.state.value.phase)

        val effects = sm.onScreenVisibilityChanged(inForeground = true)
        assertEquals(AlarmPhase.SOLVING_MUTED, sm.state.value.phase)
        assertTrue(effects.contains(AlarmSessionEffect.MuteAudio))
        assertNull(sm.state.value.backgroundGraceRemainingSec)
        assertTrue(sm.state.value.inactivityRemainingSec > 0)
    }

    @Test
    fun `returning to foreground during re-ring respects mute fuse`() {
        val sm = createMachine()
        val settings = defaultSettings(
            tasks = listOf(MathTaskConfig("m1", MathDifficulty.EASY, problemCount = 5)),
            inactivityTimeoutSec = 3,
        )
        sm.startAlarm(1L, 7, 0, settings)
        sm.onSwipeToSolve()

        repeat(3) {
            repeat(3) { sm.onTickOneSecond() }
            if (it < 2) sm.onMathDigit(1)
        }
        assertEquals(AlarmPhase.SOLVING_RE_RINGING, sm.state.value.phase)
        assertEquals(3, sm.state.value.reRingCount)

        sm.onScreenVisibilityChanged(inForeground = false)
        val effects = sm.onScreenVisibilityChanged(inForeground = true)
        assertEquals(AlarmPhase.SOLVING_RE_RINGING, sm.state.value.phase)
        assertFalse(effects.contains(AlarmSessionEffect.MuteAudio))
    }

    @Test
    fun `emergency exit dismisses without scheduling wake check`() {
        val sm = createMachine()
        sm.startAlarm(7L, 7, 0, defaultSettings(wakeCheckEnabled = true))
        sm.onSwipeToSolve()

        val effects = sm.onEmergencyExit()
        assertEquals(AlarmPhase.IDLE, sm.state.value.phase)
        assertTrue(effects.contains(AlarmSessionEffect.CancelWakeCheck(7L)))
        assertTrue(effects.contains(AlarmSessionEffect.StopAudioAndService))
        assertFalse(effects.any { it is AlarmSessionEffect.ScheduleWakeCheck })
    }

    @Test
    fun `auto stop stops ringing after 30 minutes without wake check`() {
        val sm = createMachine()
        sm.startAlarm(7L, 7, 0, defaultSettings(wakeCheckEnabled = true))

        var lastEffects: List<AlarmSessionEffect> = emptyList()
        repeat(AlarmConstants.AUTO_STOP_MIN * 60) {
            lastEffects = sm.onTickOneSecond()
        }
        assertEquals(AlarmPhase.IDLE, sm.state.value.phase)
        assertEquals(listOf(AlarmSessionEffect.StopAudioAndService), lastEffects)
    }

    @Test
    fun `incoming call pauses audio and timers and resumes after call ends`() {
        val sm = createMachine()
        sm.startAlarm(1L, 7, 0, defaultSettings(inactivityTimeoutSec = 10))
        sm.onSwipeToSolve()

        // Pause during call in SOLVING_MUTED: inactivity timer freezes
        sm.onCallStateChanged(inCall = true)
        val before = sm.state.value.inactivityRemainingSec
        repeat(15) { sm.onTickOneSecond() }
        assertEquals(before, sm.state.value.inactivityRemainingSec)
        assertEquals(AlarmPhase.SOLVING_MUTED, sm.state.value.phase)

        // End call -> timer resumes
        sm.onCallStateChanged(inCall = false)
        sm.onTickOneSecond()
        assertEquals(before - 1, sm.state.value.inactivityRemainingSec)

        // Pause during RINGING mutes audio and resumes on call end
        sm.reset()
        sm.startAlarm(1L, 7, 0, defaultSettings())
        assertEquals(listOf(AlarmSessionEffect.MuteAudio), sm.onCallStateChanged(inCall = true))
        val resumeEffects = sm.onCallStateChanged(inCall = false)
        assertTrue(resumeEffects.any { it is AlarmSessionEffect.StartAudio })
    }

    @Test
    fun `wake check confirmation ends session and timeout escalates up to max repeats`() {
        val sm = createMachine()
        val settings = defaultSettings(tasks = emptyList(), wakeCheckEnabled = true)

        // Confirm wake check
        val cue = sm.startWakeCheck(3L, 7, 0, settings, repeatCount = 0)
        assertEquals(listOf(AlarmSessionEffect.PlayWakeCheckCue), cue)
        assertEquals(AlarmPhase.WAKE_CHECK_SHOWN, sm.state.value.phase)

        val confirmEffects = sm.onWakeCheckConfirmed()
        assertEquals(AlarmPhase.IDLE, sm.state.value.phase)
        assertEquals(listOf(AlarmSessionEffect.StopAudioAndService), confirmEffects)

        // Timeout wake check -> escalates to RINGING with incremented repeatCount
        sm.startWakeCheck(3L, 7, 0, settings, repeatCount = AlarmConstants.WAKE_CHECK_MAX_REPEATS)
        var escalationEffects: List<AlarmSessionEffect> = emptyList()
        repeat(AlarmConstants.WAKE_CHECK_WINDOW_SEC) {
            escalationEffects = sm.onTickOneSecond()
        }
        assertEquals(AlarmPhase.RINGING, sm.state.value.phase)
        assertEquals(AlarmConstants.WAKE_CHECK_MAX_REPEATS + 1, sm.state.value.wakeCheckRepeatCount)
        assertTrue(escalationEffects.any { it is AlarmSessionEffect.StartAudio })

        // Solving after max repeats does NOT schedule another wake check
        val dismissEffects = sm.onSwipeToSolve()
        assertEquals(AlarmPhase.IDLE, sm.state.value.phase)
        assertFalse(dismissEffects.any { it is AlarmSessionEffect.ScheduleWakeCheck })
    }

    @Test
    fun `overlapping second alarm is ignored while session is active`() {
        val sm = createMachine()
        sm.startAlarm(1L, 7, 0, defaultSettings())
        val secondEffects = sm.startAlarm(2L, 7, 5, defaultSettings())
        assertTrue(secondEffects.isEmpty())
        assertEquals(1L, sm.state.value.alarmId)
    }
}
