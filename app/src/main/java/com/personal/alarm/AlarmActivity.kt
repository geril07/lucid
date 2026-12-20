package com.personal.alarm

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.alarm.domain.model.AlarmConstants
import com.personal.alarm.domain.schedule.AlarmScheduleCalculator
import com.personal.alarm.domain.session.ActiveTaskState
import com.personal.alarm.domain.session.AlarmPhase
import com.personal.alarm.domain.session.AlarmSessionState
import com.personal.alarm.service.AlarmService
import com.personal.alarm.ui.alarm.MathTaskContent
import com.personal.alarm.ui.alarm.SequenceTaskContent
import com.personal.alarm.ui.theme.AlarmTheme
import com.personal.alarm.ui.theme.isDarkThemeActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class AlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()

        setContent {
            val state by AlarmService.sessionState.collectAsState()
            val darkTheme = isDarkThemeActive(state.settings.themeMode)

            LaunchedEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            AlarmTheme(themeMode = state.settings.themeMode) {
                // Block back button & gesture on active alarm screens
                BackHandler(enabled = true) { /* intentionally blocked */ }

                LaunchedEffect(state.phase) {
                    if (state.phase == AlarmPhase.IDLE) {
                        finishAndRemoveTask()
                    }
                }

                AlarmSessionScreen(state = state)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AlarmService.current()?.onScreenVisibilityChanged(inForeground = true)
    }

    override fun onStop() {
        super.onStop()
        AlarmService.current()?.onScreenVisibilityChanged(inForeground = false)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (
            event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
            event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
        ) {
            // Completely block hardware volume buttons on the alarm screen
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

@Composable
private fun AlarmSessionScreen(state: AlarmSessionState) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        when (state.phase) {
            AlarmPhase.RINGING -> RingingPhaseScreen(state)
            AlarmPhase.SOLVING_MUTED, AlarmPhase.SOLVING_RE_RINGING -> SolvingPhaseScreen(state)
            AlarmPhase.WAKE_CHECK_SHOWN -> WakeCheckPhaseScreen(state)
            AlarmPhase.IDLE -> Unit
        }
    }
}

@Composable
private fun RingingPhaseScreen(state: AlarmSessionState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 64.dp),
        ) {
            if (state.isTestAlarm) {
                Text(
                    text = stringResource(R.string.test_alarm_badge),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Text(
                text = AlarmScheduleCalculator.formatTime(state.alarmHour, state.alarmMinute),
                fontSize = 72.sp,
                fontWeight = FontWeight.Light,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (state.isCallPaused) {
                Text(
                    text = stringResource(R.string.call_paused_banner),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SwipeActionBar(
                label = if (state.tasks.isEmpty()) {
                    stringResource(R.string.swipe_dismiss)
                } else {
                    stringResource(R.string.swipe_solve_dismiss)
                },
                onCompleted = { AlarmService.current()?.onSwipeToSolve() },
            )

            if (state.settings.snoozeEnabled) {
                OutlinedButton(
                    onClick = { AlarmService.current()?.onSnooze() },
                    modifier = Modifier.height(52.dp),
                ) {
                    Text(stringResource(R.string.button_snooze_min, state.settings.snoozeDurationMin))
                }
            }
        }
    }
}

@Composable
private fun SolvingPhaseScreen(state: AlarmSessionState) {
    var menuExpanded by remember { mutableStateOf(false) }
    var showEmergencyDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 36.dp, bottom = 24.dp),
    ) {
        // Top status banner
        val isReRinging = state.phase == AlarmPhase.SOLVING_RE_RINGING
        Surface(
            color = if (isReRinging) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val statusText = when {
                        state.isCallPaused -> stringResource(R.string.status_call_paused_short)
                        isReRinging -> stringResource(R.string.status_sound_returned)
                        else -> {
                            val min = state.inactivityRemainingSec / 60
                            val sec = state.inactivityRemainingSec % 60
                            stringResource(R.string.status_sound_returns_in, "$min:${"%02d".format(sec)}")
                        }
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isReRinging) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    val taskTitle = when (state.activeTaskState) {
                        is ActiveTaskState.Math -> stringResource(R.string.task_math)
                        is ActiveTaskState.Sequence -> stringResource(R.string.task_sequence)
                        null -> ""
                    }
                    Text(
                        text = stringResource(
                            R.string.task_progress_header,
                            state.currentTaskIndex + 1,
                            state.tasks.size,
                            taskTitle,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isReRinging) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.action_menu),
                            tint = if (isReRinging) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_emergency_exit)) },
                            onClick = {
                                menuExpanded = false
                                showEmergencyDialog = true
                            },
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (val task = state.activeTaskState) {
                is ActiveTaskState.Math -> MathTaskContent(
                    state = task,
                    onDigit = { AlarmService.current()?.onMathDigit(it) },
                    onBackspace = { AlarmService.current()?.onMathBackspace() },
                    onSubmit = { AlarmService.current()?.onMathSubmit() },
                )

                is ActiveTaskState.Sequence -> SequenceTaskContent(
                    state = task,
                    onPlaybackFinished = { AlarmService.current()?.onSequencePlaybackFinished() },
                    onCellTap = { AlarmService.current()?.onSequenceCellTap(it) },
                    onReplayRequested = { AlarmService.current()?.onSequenceReplayRequested() },
                )

                null -> Unit
            }
        }
    }

    if (showEmergencyDialog) {
        EmergencyExitDialog(
            onDismiss = { showEmergencyDialog = false },
            onConfirmed = {
                showEmergencyDialog = false
                AlarmService.current()?.onEmergencyExit()
            },
        )
    }
}

@Composable
private fun WakeCheckPhaseScreen(state: AlarmSessionState) {
    val min = state.wakeCheckRemainingSec / 60
    val sec = state.wakeCheckRemainingSec % 60

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 64.dp),
        ) {
            Text(
                text = stringResource(R.string.wake_check_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = AlarmScheduleCalculator.formatTime(state.alarmHour, state.alarmMinute),
                fontSize = 64.sp,
                fontWeight = FontWeight.Light,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.wake_check_remaining, "$min:${"%02d".format(sec)}"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        CircularHoldToConfirmButton(
            label = stringResource(R.string.wake_check_hold_label),
            holdDurationMs = AlarmConstants.WAKE_CHECK_HOLD_MS,
            onConfirmed = { AlarmService.current()?.onWakeCheckConfirmed() },
            modifier = Modifier.padding(bottom = 32.dp),
        )
    }
}

@Composable
private fun SwipeActionBar(
    label: String,
    onCompleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val thumbSizeDp = 56.dp
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    var trackWidthPx by remember { mutableFloatStateOf(0f) }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }

    val maxDrag = (trackWidthPx - thumbSizePx - with(density) { 12.dp.toPx() }).coerceAtLeast(1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .onSizeChanged { trackWidthPx = it.width.toFloat() }
            .padding(6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        Box(
            modifier = Modifier
                .offset { IntOffset(dragOffsetPx.roundToInt(), 0) }
                .size(thumbSizeDp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .pointerInput(maxDrag) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragOffsetPx >= maxDrag * 0.8f) {
                                onCompleted()
                            }
                            dragOffsetPx = 0f
                        },
                        onDragCancel = { dragOffsetPx = 0f },
                        onHorizontalDrag = { _, dragAmount ->
                            dragOffsetPx = (dragOffsetPx + dragAmount).coerceIn(0f, maxDrag)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

@Composable
private fun CircularHoldToConfirmButton(
    label: String,
    holdDurationMs: Long,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(0f) }
    var holdJob by remember { mutableStateOf<Job?>(null) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(156.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .pointerInput(holdDurationMs) {
                detectTapGestures(
                    onPress = {
                        holdJob?.cancel()
                        holdJob = scope.launch {
                            val stepMs = 30L
                            var elapsed = 0L
                            while (elapsed < holdDurationMs) {
                                delay(stepMs)
                                elapsed += stepMs
                                progress = (elapsed.toFloat() / holdDurationMs).coerceIn(0f, 1f)
                            }
                            onConfirmed()
                        }
                        tryAwaitRelease()
                        holdJob?.cancel()
                        progress = 0f
                    },
                )
            },
    ) {
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.size(144.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outline,
            strokeWidth = 6.dp,
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(118.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimary,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 10.dp),
            )
        }
    }
}

@Composable
private fun EmergencyExitDialog(
    onDismiss: () -> Unit,
    onConfirmed: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val totalMs = AlarmConstants.EMERGENCY_HOLD_SEC * 1000L
    var progress by remember { mutableFloatStateOf(0f) }
    var holdJob by remember { mutableStateOf<Job?>(null) }

    AlertDialog(
        onDismissRequest = {
            holdJob?.cancel()
            onDismiss()
        },
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.emergency_dialog_title)) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.emergency_dialog_desc, AlarmConstants.EMERGENCY_HOLD_SEC),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(120.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(2.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f), CircleShape)
                        .pointerInput(totalMs) {
                            detectTapGestures(
                                onPress = {
                                    holdJob?.cancel()
                                    holdJob = scope.launch {
                                        val stepMs = 50L
                                        var elapsed = 0L
                                        while (elapsed < totalMs) {
                                            delay(stepMs)
                                            elapsed += stepMs
                                            progress = (elapsed.toFloat() / totalMs).coerceIn(0f, 1f)
                                        }
                                        onConfirmed()
                                    }
                                    tryAwaitRelease()
                                    holdJob?.cancel()
                                    progress = 0f
                                },
                            )
                        },
                ) {
                    CircularProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.size(108.dp),
                        color = MaterialTheme.colorScheme.error,
                        trackColor = MaterialTheme.colorScheme.outlineVariant,
                        strokeWidth = 6.dp,
                    )
                    val remainingSec = ((1f - progress) * AlarmConstants.EMERGENCY_HOLD_SEC)
                        .roundToInt()
                        .coerceAtLeast(0)
                    Text(
                        text = if (progress > 0f) {
                            stringResource(R.string.option_seconds, remainingSec)
                        } else {
                            stringResource(R.string.emergency_hold_label)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = {
                holdJob?.cancel()
                onDismiss()
            }) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
