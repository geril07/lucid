package com.personal.alarm.ui.alarm

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personal.alarm.R
import com.personal.alarm.domain.model.Alarm
import com.personal.alarm.domain.model.AlarmConstants
import com.personal.alarm.domain.model.MathTaskConfig
import com.personal.alarm.domain.model.RepeatMode
import com.personal.alarm.domain.model.SequenceTaskConfig
import com.personal.alarm.domain.model.TaskConfig
import com.personal.alarm.domain.schedule.AlarmScheduleCalculator
import com.personal.alarm.domain.session.ActiveTaskState
import com.personal.alarm.domain.task.MathProblemGenerator
import com.personal.alarm.domain.task.SequenceGenerator
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreDismissScreen(
    alarm: Alarm,
    tasks: List<TaskConfig>,
    onCancel: () -> Unit,
    onCompleted: () -> Unit,
) {
    val timeText = AlarmScheduleCalculator.formatTime(alarm.hour, alarm.minute)
    val subtitle = if (alarm.repeatMode == RepeatMode.ONCE) {
        stringResource(R.string.pre_dismiss_subtitle_once)
    } else {
        stringResource(R.string.pre_dismiss_subtitle_repeating)
    }

    var currentTaskIndex by remember(tasks) { mutableIntStateOf(0) }
    var activeTask by remember(tasks, currentTaskIndex) {
        mutableStateOf(
            tasks.getOrNull(currentTaskIndex)?.let { createTaskState(it) }
        )
    }

    // After a wrong tap in Sequence, show error briefly and then replay the sequence
    val seqState = activeTask as? ActiveTaskState.Sequence
    LaunchedEffect(seqState?.errorCellIndex) {
        val current = activeTask as? ActiveTaskState.Sequence ?: return@LaunchedEffect
        if (current.errorCellIndex == null) return@LaunchedEffect
        delay(650L)
        activeTask = (activeTask as? ActiveTaskState.Sequence)?.copy(
            inputIndex = 0,
            isShowingSequence = true,
            replayToken = current.replayToken + 1,
            errorCellIndex = null,
        )
    }

    fun advanceOrFinish() {
        val nextIndex = currentTaskIndex + 1
        if (nextIndex >= tasks.size) {
            onCompleted()
        } else {
            currentTaskIndex = nextIndex
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.pre_dismiss_title, timeText),
                        fontWeight = FontWeight.SemiBold,
                    )
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            if (tasks.isEmpty()) {
                Spacer(modifier = Modifier.weight(1f))
                PreDismissHoldButton(onConfirmed = onCompleted)
                Spacer(modifier = Modifier.weight(1f))
            } else {
                Spacer(modifier = Modifier.height(12.dp))
                val taskTitle = when (activeTask) {
                    is ActiveTaskState.Math -> stringResource(R.string.task_math)
                    is ActiveTaskState.Sequence -> stringResource(R.string.task_sequence)
                    null -> ""
                }
                Text(
                    text = stringResource(
                        R.string.task_progress_header,
                        currentTaskIndex + 1,
                        tasks.size,
                        taskTitle,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(modifier = Modifier.height(20.dp))

                when (val task = activeTask) {
                    is ActiveTaskState.Math -> {
                        MathTaskContent(
                            state = task,
                            onDigit = { digit ->
                                if (task.currentInput.length < 6) {
                                    activeTask = task.copy(currentInput = task.currentInput + digit.toString())
                                }
                            },
                            onBackspace = {
                                if (task.currentInput.isNotEmpty()) {
                                    activeTask = task.copy(currentInput = task.currentInput.dropLast(1))
                                }
                            },
                            onSubmit = {
                                val entered = task.currentInput.toIntOrNull()
                                if (entered == task.currentProblem.answer) {
                                    val nextProblem = task.problemIndex + 1
                                    if (nextProblem >= task.config.problemCount) {
                                        advanceOrFinish()
                                    } else {
                                        activeTask = task.copy(
                                            problemIndex = nextProblem,
                                            currentProblem = MathProblemGenerator.generate(task.config.difficulty),
                                            currentInput = "",
                                        )
                                    }
                                } else {
                                    activeTask = task.copy(
                                        currentInput = "",
                                        errorCount = task.errorCount + 1,
                                    )
                                }
                            },
                        )
                    }

                    is ActiveTaskState.Sequence -> {
                        SequenceTaskContent(
                            state = task,
                            onPlaybackFinished = {
                                activeTask = task.copy(isShowingSequence = false)
                            },
                            onCellTap = { cell ->
                                if (task.isShowingSequence || task.errorCellIndex != null) return@SequenceTaskContent
                                val expected = task.sequence[task.inputIndex]
                                if (cell == expected) {
                                    val nextInput = task.inputIndex + 1
                                    if (nextInput >= task.sequence.size) {
                                        advanceOrFinish()
                                    } else {
                                        activeTask = task.copy(inputIndex = nextInput)
                                    }
                                } else {
                                    activeTask = task.copy(errorCellIndex = cell)
                                }
                            },
                            onReplayRequested = {
                                activeTask = task.copy(
                                    inputIndex = 0,
                                    isShowingSequence = true,
                                    replayToken = task.replayToken + 1,
                                    errorCellIndex = null,
                                )
                            },
                        )
                    }

                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun PreDismissHoldButton(onConfirmed: () -> Unit) {
    var holding by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(holding) {
        if (!holding) {
            progress = 0f
            return@LaunchedEffect
        }
        val stepMs = 30L
        val totalMs = AlarmConstants.WAKE_CHECK_HOLD_MS
        var elapsed = 0L
        while (holding && elapsed < totalMs) {
            delay(stepMs)
            elapsed += stepMs
            progress = (elapsed.toFloat() / totalMs).coerceIn(0f, 1f)
        }
        if (holding && elapsed >= totalMs) {
            holding = false
            onConfirmed()
        }
    }

    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val primaryColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(188.dp)
                .pointerInput(Unit) {
                    while (true) {
                        awaitPointerEventScope {
                            awaitFirstDown(requireUnconsumed = false)
                            holding = true
                            waitForUpOrCancellation()
                            holding = false
                        }
                    }
                },
        ) {
            Canvas(modifier = Modifier.size(188.dp)) {
                val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = stroke,
                )
                if (progress > 0f) {
                    drawArc(
                        color = primaryColor,
                        startAngle = -90f,
                        sweepAngle = 360f * progress,
                        useCenter = false,
                        style = stroke,
                    )
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = CircleShape,
                modifier = Modifier.size(152.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.pre_dismiss_hold_label),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

private fun createTaskState(config: TaskConfig): ActiveTaskState {
    return when (config) {
        is MathTaskConfig -> ActiveTaskState.Math(
            config = config,
            problemIndex = 0,
            currentProblem = MathProblemGenerator.generate(config.difficulty),
        )

        is SequenceTaskConfig -> ActiveTaskState.Sequence(
            config = config,
            sequence = SequenceGenerator.generate(config.gridSize, config.sequenceLength),
            isShowingSequence = true,
        )
    }
}
