package com.personal.alarm.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.personal.alarm.R
import com.personal.alarm.domain.model.MathDifficulty
import com.personal.alarm.domain.model.MathTaskConfig
import com.personal.alarm.domain.model.SequenceTaskConfig
import com.personal.alarm.domain.model.TaskConfig
import com.personal.alarm.domain.session.ActiveTaskState
import com.personal.alarm.domain.task.MathProblemGenerator
import com.personal.alarm.domain.task.SequenceGenerator
import com.personal.alarm.ui.alarm.MathTaskContent
import com.personal.alarm.ui.alarm.SequenceTaskContent
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskQueueScreen(
    tasks: List<TaskConfig>,
    onBack: () -> Unit,
    onAddMathTask: () -> Unit,
    onAddSequenceTask: () -> Unit,
    onUpdateTask: (TaskConfig) -> Unit,
    onRemoveTask: (String) -> Unit,
    onMoveTask: (fromIndex: Int, toIndex: Int) -> Unit,
    onPreviewTask: (TaskConfig) -> Unit,
) {
    var showAddSheet by remember { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<TaskConfig?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                title = { Text(stringResource(R.string.task_queue_title), fontWeight = FontWeight.SemiBold) },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            if (tasks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.task_queue_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    itemsIndexed(tasks, key = { _, task -> task.id }) { index, task ->
                        TaskQueueRow(
                            task = task,
                            canMoveUp = index > 0,
                            canMoveDown = index < tasks.lastIndex,
                            onMoveUp = { onMoveTask(index, index - 1) },
                            onMoveDown = { onMoveTask(index, index + 1) },
                            onEdit = { editingTask = task },
                            onPreview = { onPreviewTask(task) },
                            onDelete = { onRemoveTask(task.id) },
                        )
                    }
                }
            }

            Button(
                onClick = { showAddSheet = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(vertical = 14.dp)
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text(stringResource(R.string.action_add_task), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAddSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.action_add_task),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showAddSheet = false
                            onAddMathTask()
                        },
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.task_math), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(R.string.add_task_math_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            showAddSheet = false
                            onAddSequenceTask()
                        },
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.add_task_sequence_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.add_task_sequence_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    editingTask?.let { initialTask ->
        val liveTask = tasks.find { it.id == initialTask.id } ?: initialTask
        TaskConfigEditorSheet(
            task = liveTask,
            onDismiss = { editingTask = null },
            onChange = { updated -> onUpdateTask(updated) },
            onPreview = { draft ->
                editingTask = null
                onPreviewTask(draft)
            },
        )
    }
}

@Composable
private fun TaskQueueRow(
    task: TaskConfig,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onEdit: () -> Unit,
    onPreview: () -> Unit,
    onDelete: () -> Unit,
) {
    val title = when (task) {
        is MathTaskConfig -> stringResource(R.string.task_math)
        is SequenceTaskConfig -> stringResource(R.string.task_sequence)
    }
    val subtitle = when (task) {
        is MathTaskConfig -> stringResource(
            R.string.task_math_summary,
            difficultyLabel(task.difficulty),
            task.problemCount,
        )

        is SequenceTaskConfig -> stringResource(
            R.string.task_sequence_summary,
            task.gridSize,
            task.sequenceLength,
        )
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                IconButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                ) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = stringResource(R.string.action_move_up))
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                ) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.action_move_down),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onPreview) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = stringResource(R.string.action_try),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.action_delete),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskConfigEditorSheet(
    task: TaskConfig,
    onDismiss: () -> Unit,
    onChange: (TaskConfig) -> Unit,
    onPreview: (TaskConfig) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        when (task) {
            is MathTaskConfig -> {
                var count by remember(task.id, task.problemCount) { mutableIntStateOf(task.problemCount) }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.task_math),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        OutlinedButton(
                            onClick = { onPreview(task.copy(problemCount = count)) },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            Text(stringResource(R.string.action_try))
                        }
                    }

                    Text(stringResource(R.string.math_difficulty_label), style = MaterialTheme.typography.labelLarge)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        MathDifficulty.entries.forEach { diff ->
                            FilterChip(
                                selected = task.difficulty == diff,
                                onClick = { onChange(task.copy(difficulty = diff, problemCount = count)) },
                                label = { Text(difficultyFullLabel(diff)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    Text(stringResource(R.string.math_count_label, count), style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = count.toFloat(),
                        onValueChange = { count = it.roundToInt().coerceIn(1, 10) },
                        onValueChangeFinished = {
                            if (count != task.problemCount) {
                                onChange(task.copy(problemCount = count))
                            }
                        },
                        valueRange = 1f..10f,
                        steps = 8,
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }

            is SequenceTaskConfig -> {
                var length by remember(task.id, task.sequenceLength) { mutableIntStateOf(task.sequenceLength) }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.add_task_sequence_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        OutlinedButton(
                            onClick = { onPreview(task.copy(sequenceLength = length)) },
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            Text(stringResource(R.string.action_try))
                        }
                    }

                    Text(stringResource(R.string.seq_grid_size_label), style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        (2..5).forEach { size ->
                            FilterChip(
                                selected = task.gridSize == size,
                                onClick = { onChange(task.copy(gridSize = size, sequenceLength = length)) },
                                label = { Text("${size}×${size}") },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    Text(stringResource(R.string.seq_length_label, length), style = MaterialTheme.typography.labelLarge)
                    Slider(
                        value = length.toFloat(),
                        onValueChange = { length = it.roundToInt().coerceIn(3, 10) },
                        onValueChangeFinished = {
                            if (length != task.sequenceLength) {
                                onChange(task.copy(sequenceLength = length))
                            }
                        },
                        valueRange = 3f..10f,
                        steps = 6,
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaskPreviewScreen(
    config: TaskConfig,
    onBack: () -> Unit,
) {
    var taskState by remember(config) {
        mutableStateOf<ActiveTaskState>(
            when (config) {
                is MathTaskConfig -> ActiveTaskState.Math(
                    config = config,
                    problemIndex = 0,
                    currentProblem = MathProblemGenerator.generate(config.difficulty),
                )

                is SequenceTaskConfig -> ActiveTaskState.Sequence(
                    config = config,
                    sequence = SequenceGenerator.generate(config.gridSize, config.sequenceLength),
                    inputIndex = 0,
                    isShowingSequence = true,
                    replayToken = 1,
                )
            }
        )
    }
    var completed by remember(config) { mutableStateOf(false) }

    val seqState = taskState as? ActiveTaskState.Sequence
    LaunchedEffect(seqState?.errorCellIndex) {
        if (seqState?.errorCellIndex != null) {
            delay(600L)
            val current = taskState as? ActiveTaskState.Sequence ?: return@LaunchedEffect
            taskState = current.copy(
                errorCellIndex = null,
                isShowingSequence = true,
                replayToken = current.replayToken + 1,
            )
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
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                title = { Text(stringResource(R.string.task_preview_title), fontWeight = FontWeight.SemiBold) },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (completed) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.task_preview_done),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Button(onClick = onBack) {
                        Text(stringResource(R.string.task_preview_return))
                    }
                }
            } else {
                when (val current = taskState) {
                    is ActiveTaskState.Math -> MathTaskContent(
                        state = current,
                        onDigit = { digit ->
                            if (current.currentInput.length < 6) {
                                val next = if (current.currentInput == "0") digit.toString() else current.currentInput + digit
                                taskState = current.copy(currentInput = next)
                            }
                        },
                        onBackspace = {
                            taskState = current.copy(currentInput = current.currentInput.dropLast(1))
                        },
                        onSubmit = {
                            if (current.currentInput.toIntOrNull() == current.currentProblem.answer) {
                                val nextIdx = current.problemIndex + 1
                                if (nextIdx >= current.config.problemCount) {
                                    completed = true
                                } else {
                                    taskState = current.copy(
                                        problemIndex = nextIdx,
                                        currentProblem = MathProblemGenerator.generate(current.config.difficulty),
                                        currentInput = "",
                                    )
                                }
                            } else {
                                taskState = current.copy(
                                    currentInput = "",
                                    errorCount = current.errorCount + 1,
                                )
                            }
                        },
                    )

                    is ActiveTaskState.Sequence -> SequenceTaskContent(
                        state = current,
                        onPlaybackFinished = {
                            taskState = current.copy(isShowingSequence = false)
                        },
                        onCellTap = { cell ->
                            if (!current.isShowingSequence && current.errorCellIndex == null) {
                                if (current.sequence.getOrNull(current.inputIndex) == cell) {
                                    val nextIdx = current.inputIndex + 1
                                    if (nextIdx >= current.sequence.size) {
                                        completed = true
                                    } else {
                                        taskState = current.copy(inputIndex = nextIdx)
                                    }
                                } else {
                                    taskState = current.copy(
                                        inputIndex = 0,
                                        errorCellIndex = cell,
                                    )
                                }
                            }
                        },
                        onReplayRequested = {
                            taskState = current.copy(
                                inputIndex = 0,
                                errorCellIndex = null,
                                isShowingSequence = true,
                                replayToken = current.replayToken + 1,
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun difficultyLabel(difficulty: MathDifficulty): String = when (difficulty) {
    MathDifficulty.EASY -> stringResource(R.string.diff_easy)
    MathDifficulty.MEDIUM -> stringResource(R.string.diff_medium)
    MathDifficulty.HARD -> stringResource(R.string.diff_hard)
    MathDifficulty.VERY_HARD -> stringResource(R.string.diff_very_hard)
}

@Composable
private fun difficultyFullLabel(difficulty: MathDifficulty): String = when (difficulty) {
    MathDifficulty.EASY -> stringResource(R.string.diff_easy_full)
    MathDifficulty.MEDIUM -> stringResource(R.string.diff_medium_full)
    MathDifficulty.HARD -> stringResource(R.string.diff_hard_full)
    MathDifficulty.VERY_HARD -> stringResource(R.string.diff_very_hard_full)
}
