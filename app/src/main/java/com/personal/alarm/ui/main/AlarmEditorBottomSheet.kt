package com.personal.alarm.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.personal.alarm.R
import com.personal.alarm.domain.model.Alarm
import com.personal.alarm.domain.model.RepeatMode
import com.personal.alarm.ui.common.AlarmUiStrings
import java.time.DayOfWeek
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmEditorBottomSheet(
    editingAlarm: Alarm?,
    onDismiss: () -> Unit,
    onSave: (id: Long, hour: Int, minute: Int, repeatMode: RepeatMode, customDays: Set<DayOfWeek>) -> Unit,
    onAutoSave: (id: Long, hour: Int, minute: Int, repeatMode: RepeatMode, customDays: Set<DayOfWeek>) -> Unit,
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val neutralFocus = remember { FocusRequester() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val defaultTime = remember { LocalTime.now().plusHours(1).withMinute(0) }

    val timePickerState = rememberTimePickerState(
        initialHour = editingAlarm?.hour ?: defaultTime.hour,
        initialMinute = editingAlarm?.minute ?: defaultTime.minute,
        is24Hour = true,
    )

    var repeatMode by remember(editingAlarm?.id) {
        mutableStateOf(editingAlarm?.repeatMode ?: RepeatMode.ONCE)
    }
    var customDays by remember(editingAlarm?.id) {
        mutableStateOf(editingAlarm?.customDays ?: emptySet())
    }
    var repeatMenuExpanded by remember { mutableStateOf(false) }

    val canSave = repeatMode != RepeatMode.CUSTOM || customDays.isNotEmpty()

    // Prevent TimeInput from grabbing focus and popping the keyboard on sheet open
    LaunchedEffect(Unit) {
        runCatching { neutralFocus.requestFocus() }
        keyboardController?.hide()
    }

    // Auto-save edits immediately for existing alarms
    LaunchedEffect(
        editingAlarm?.id,
        timePickerState.hour,
        timePickerState.minute,
        repeatMode,
        customDays,
    ) {
        if (editingAlarm != null && canSave) {
            val normalizedDays = if (repeatMode == RepeatMode.CUSTOM) customDays else emptySet()
            val changed = timePickerState.hour != editingAlarm.hour ||
                timePickerState.minute != editingAlarm.minute ||
                repeatMode != editingAlarm.repeatMode ||
                normalizedDays != editingAlarm.customDays
            if (changed) {
                onAutoSave(
                    editingAlarm.id,
                    timePickerState.hour,
                    timePickerState.minute,
                    repeatMode,
                    normalizedDays,
                )
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Neutral focus target placed before TimeInput so IME stays hidden until user taps
            Box(
                modifier = Modifier
                    .size(1.dp)
                    .focusRequester(neutralFocus)
                    .focusable(),
            )

            Text(
                text = if (editingAlarm == null) {
                    stringResource(R.string.editor_new_alarm)
                } else {
                    stringResource(R.string.editor_edit_alarm)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                TimeInput(state = timePickerState)
            }

            // Compact repeat selector row (no cluttered pills)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.repeat_label),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Box {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(12.dp),
                            )
                            .clickable { repeatMenuExpanded = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = AlarmUiStrings.repeatModeLabel(context, repeatMode),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = repeatMenuExpanded,
                        onDismissRequest = { repeatMenuExpanded = false },
                    ) {
                        RepeatMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(AlarmUiStrings.repeatModeLabel(context, mode)) },
                                onClick = {
                                    repeatMode = mode
                                    repeatMenuExpanded = false
                                },
                            )
                        }
                    }
                }
            }

            // Day circles appear ONLY when CUSTOM mode is selected
            if (repeatMode == RepeatMode.CUSTOM) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val orderedDays = listOf(
                        DayOfWeek.MONDAY,
                        DayOfWeek.TUESDAY,
                        DayOfWeek.WEDNESDAY,
                        DayOfWeek.THURSDAY,
                        DayOfWeek.FRIDAY,
                        DayOfWeek.SATURDAY,
                        DayOfWeek.SUNDAY,
                    )
                    orderedDays.forEach { day ->
                        val selected = day in customDays
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    }
                                )
                                .clickable {
                                    customDays = if (selected) {
                                        customDays - day
                                    } else {
                                        customDays + day
                                    }
                                },
                        ) {
                            Text(
                                text = AlarmUiStrings.dayShortName(context, day),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                }
                if (customDays.isEmpty()) {
                    Text(
                        text = stringResource(R.string.repeat_select_at_least_one_day),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            if (editingAlarm == null) {
                Button(
                    onClick = {
                        onSave(
                            0L,
                            timePickerState.hour,
                            timePickerState.minute,
                            repeatMode,
                            customDays,
                        )
                    },
                    enabled = canSave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}
