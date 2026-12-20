package com.personal.alarm.ui.alarm

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.alarm.R
import com.personal.alarm.domain.session.ActiveTaskState
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun MathTaskContent(
    state: ActiveTaskState.Math,
    onDigit: (Int) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shakeOffset = remember { Animatable(0f) }
    var showErrorFlash by remember { mutableStateOf(false) }

    LaunchedEffect(state.errorCount) {
        if (state.errorCount > 0) {
            showErrorFlash = true
            listOf(-16f, 16f, -10f, 10f, -5f, 0f).forEach { target ->
                shakeOffset.animateTo(target, animationSpec = tween(40))
            }
            delay(250L)
            showErrorFlash = false
        }
    }

    val borderColor by animateColorAsState(
        targetValue = if (showErrorFlash) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
        },
        label = "mathBorder",
    )

    val answerBg by animateColorAsState(
        targetValue = if (showErrorFlash) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        label = "answerBg",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Progress dots
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(state.config.problemCount) { idx ->
                val color = when {
                    idx < state.problemIndex -> MaterialTheme.colorScheme.primary
                    idx == state.problemIndex -> MaterialTheme.colorScheme.secondary
                    else -> MaterialTheme.colorScheme.outline
                }
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(color),
                )
            }
            Text(
                text = stringResource(R.string.math_progress_of, state.problemIndex + 1, state.config.problemCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp),
            )
        }

        // Expression card with subtle blue border (like reference)
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 320.dp)
                .offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
                .border(1.5.dp, borderColor, RoundedCornerShape(16.dp)),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "${state.currentProblem.expression} =",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.size(12.dp))
                Surface(
                    color = answerBg,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .widthIn(min = 76.dp)
                        .border(1.dp, borderColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                ) {
                    Text(
                        text = state.currentInput.ifEmpty { " " },
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (showErrorFlash) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Compact, comfortable built-in numpad (no system keyboard)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 296.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("⌫", "0", "✓"),
            )
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    row.forEach { key ->
                        val isSubmit = key == "✓"
                        val isBackspace = key == "⌫"
                        FilledTonalButton(
                            onClick = {
                                when (key) {
                                    "⌫" -> onBackspace()
                                    "✓" -> onSubmit()
                                    else -> onDigit(key.toInt())
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = when {
                                isSubmit -> ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                )
                                isBackspace -> ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                else -> ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                )
                            },
                        ) {
                            Text(
                                text = key,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SequenceTaskContent(
    state: ActiveTaskState.Sequence,
    onPlaybackFinished: () -> Unit,
    onCellTap: (Int) -> Unit,
    onReplayRequested: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var highlightedCell by remember { mutableStateOf<Int?>(null) }
    var tappedFeedbackCell by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(state.replayToken, state.isShowingSequence) {
        if (state.isShowingSequence) {
            highlightedCell = null
            delay(300L)
            for (cell in state.sequence) {
                highlightedCell = cell
                delay(450L)
                highlightedCell = null
                delay(250L)
            }
            onPlaybackFinished()
        }
    }

    LaunchedEffect(tappedFeedbackCell) {
        if (tappedFeedbackCell != null) {
            delay(180L)
            tappedFeedbackCell = null
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            text = when {
                state.isShowingSequence -> stringResource(R.string.seq_memorize)
                state.errorCellIndex != null -> stringResource(R.string.seq_error_replay)
                else -> stringResource(R.string.seq_repeat_progress, state.inputIndex, state.sequence.size)
            },
            style = MaterialTheme.typography.titleMedium,
            color = if (state.errorCellIndex != null) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )

        val gridSize = state.config.gridSize
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 280.dp)
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (row in 0 until gridSize) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (col in 0 until gridSize) {
                        val index = row * gridSize + col
                        val isHighlighted = highlightedCell == index
                        val isError = state.errorCellIndex == index
                        val isTapped = tappedFeedbackCell == index

                        val bgColor by animateColorAsState(
                            targetValue = when {
                                isError -> MaterialTheme.colorScheme.error
                                isHighlighted -> MaterialTheme.colorScheme.primary
                                isTapped -> MaterialTheme.colorScheme.secondary
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            },
                            label = "cellBg_$index",
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(bgColor)
                                .border(
                                    width = if (isHighlighted) 1.5.dp else 1.dp,
                                    color = if (isHighlighted) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                )
                                .clickable(
                                    enabled = !state.isShowingSequence && state.errorCellIndex == null,
                                ) {
                                    tappedFeedbackCell = index
                                    onCellTap(index)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Medium,
                                color = when {
                                    isError -> MaterialTheme.colorScheme.onError
                                    isHighlighted -> MaterialTheme.colorScheme.onPrimary
                                    isTapped -> MaterialTheme.colorScheme.onSecondary
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onReplayRequested,
            enabled = !state.isShowingSequence && state.errorCellIndex == null,
        ) {
            Text(stringResource(R.string.action_show_again))
        }
    }
}
