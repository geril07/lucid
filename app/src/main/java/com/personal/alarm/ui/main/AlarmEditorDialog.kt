package com.personal.alarm.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.personal.alarm.R
import com.personal.alarm.domain.model.Alarm
import com.personal.alarm.domain.model.RepeatMode
import com.personal.alarm.domain.schedule.AlarmScheduleCalculator
import com.personal.alarm.ui.common.AlarmUiStrings
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.math.abs

@Composable
fun AlarmEditorDialog(
    editingAlarm: Alarm?,
    onDismiss: () -> Unit,
    onSave: (id: Long, hour: Int, minute: Int, repeatMode: RepeatMode, customDays: Set<DayOfWeek>) -> Unit,
    onAutoSave: (id: Long, hour: Int, minute: Int, repeatMode: RepeatMode, customDays: Set<DayOfWeek>) -> Unit,
) {
    val context = LocalContext.current
    val defaultTime = remember { LocalTime.now().plusHours(1).withMinute(0) }

    var hour by remember(editingAlarm?.id) {
        mutableIntStateOf(editingAlarm?.hour ?: defaultTime.hour)
    }
    var minute by remember(editingAlarm?.id) {
        mutableIntStateOf(editingAlarm?.minute ?: defaultTime.minute)
    }
    var repeatMode by remember(editingAlarm?.id) {
        mutableStateOf(editingAlarm?.repeatMode ?: RepeatMode.ONCE)
    }
    var customDays by remember(editingAlarm?.id) {
        mutableStateOf(editingAlarm?.customDays ?: emptySet())
    }
    var repeatMenuExpanded by remember { mutableStateOf(false) }

    val canSave = repeatMode != RepeatMode.CUSTOM || customDays.isNotEmpty()

    val now = remember { ZonedDateTime.now() }
    val nextTrigger = remember(hour, minute, repeatMode, customDays, now) {
        if (repeatMode == RepeatMode.CUSTOM && customDays.isEmpty()) {
            null
        } else {
            AlarmScheduleCalculator.computeNextTrigger(hour, minute, repeatMode, customDays, now)
        }
    }
    val subtitle = nextTrigger?.let { target ->
        AlarmUiStrings.formatDurationUntil(context, now, target)?.let { duration ->
            stringResource(R.string.editor_alarm_in, duration)
        }
    }

    fun normalizedDays() = if (repeatMode == RepeatMode.CUSTOM) customDays else emptySet()

    fun saveIfChanged() {
        val edited = editingAlarm ?: return
        if (!canSave) return
        val days = normalizedDays()
        if (
            hour != edited.hour ||
            minute != edited.minute ||
            repeatMode != edited.repeatMode ||
            days != edited.customDays
        ) {
            onAutoSave(edited.id, hour, minute, repeatMode, days)
        }
    }

    fun dismissWithSave() {
        saveIfChanged()
        onDismiss()
    }

    // Debounced auto-save for existing alarms while the wheels settle
    LaunchedEffect(editingAlarm?.id, hour, minute, repeatMode, customDays) {
        val edited = editingAlarm ?: return@LaunchedEffect
        if (!canSave) return@LaunchedEffect
        delay(350L)
        val days = normalizedDays()
        if (
            hour != edited.hour ||
            minute != edited.minute ||
            repeatMode != edited.repeatMode ||
            days != edited.customDays
        ) {
            onAutoSave(edited.id, hour, minute, repeatMode, days)
        }
    }

    Dialog(
        onDismissRequest = { dismissWithSave() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            // Tapping outside the card dismisses the dialog
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { dismissWithSave() })
                    },
            )

            Surface(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {})
                    },
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = if (editingAlarm == null) {
                                    stringResource(R.string.editor_new_alarm)
                                } else {
                                    stringResource(R.string.editor_edit_alarm)
                                },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                            )
                            if (subtitle != null) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                        IconButton(
                            onClick = { dismissWithSave() },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.Top,
                    ) {
                        WheelPicker(
                            label = stringResource(R.string.editor_hour_label),
                            count = 24,
                            initialValue = hour,
                            onValueChange = { hour = it },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        WheelPicker(
                            label = stringResource(R.string.editor_minute_label),
                            count = 60,
                            initialValue = minute,
                            onValueChange = { minute = it },
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { repeatMenuExpanded = true }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.repeat_label),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Box {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = AlarmUiStrings.repeatModeLabel(context, repeatMode),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }

                                RightAlignedDropdownMenu(
                                    expanded = repeatMenuExpanded,
                                    onDismissRequest = { repeatMenuExpanded = false },
                                ) {
                                    RepeatMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(AlarmUiStrings.repeatModeLabel(context, mode))
                                            },
                                            onClick = {
                                                repeatMode = mode
                                                repeatMenuExpanded = false
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }

                        if (repeatMode == RepeatMode.CUSTOM) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(CircleShape)
                                            .background(
                                                if (selected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceVariant
                                                }
                                            )
                                            .border(
                                                width = 1.dp,
                                                color = if (selected) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.outlineVariant
                                                },
                                                shape = CircleShape,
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
                                            fontWeight = if (selected) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            },
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            if (customDays.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.repeat_select_at_least_one_day),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.padding(bottom = 12.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = {
                            if (editingAlarm == null) {
                                onSave(0L, hour, minute, repeatMode, normalizedDays())
                            } else {
                                dismissWithSave()
                            }
                        },
                        enabled = canSave,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(
                            text = if (editingAlarm == null) {
                                stringResource(R.string.action_save)
                            } else {
                                stringResource(R.string.action_done)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RightAlignedDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!expanded) return
    val density = LocalDensity.current
    val gapPx = with(density) { 8.dp.roundToPx() }
    val marginPx = with(density) { 8.dp.roundToPx() }
    Popup(
        popupPositionProvider = remember(gapPx, marginPx) {
            RightAlignedMenuPositionProvider(gapPx, marginPx)
        },
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 3.dp,
            shadowElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .padding(vertical = 8.dp),
                content = content,
            )
        }
    }
}

private class RightAlignedMenuPositionProvider(
    private val gapPx: Int,
    private val marginPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(marginPx)
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(marginPx, maxX)
        val belowY = anchorBounds.bottom + gapPx
        val y = if (belowY + popupContentSize.height <= windowSize.height - marginPx) {
            belowY
        } else {
            (anchorBounds.top - gapPx - popupContentSize.height).coerceAtLeast(marginPx)
        }
        return IntOffset(x, y)
    }
}

@Composable
private fun WheelPicker(
    label: String,
    count: Int,
    initialValue: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val itemHeight = 48.dp
    val visibleItems = 5
    val repeatCount = 1000
    val totalVirtual = count * repeatCount
    val baseVirtual = (repeatCount / 2) * count
    val startVirtual = baseVirtual + initialValue.coerceIn(0, count - 1)
    val initialFirstVisibleItem = (startVirtual - 1).coerceAtLeast(0)

    val state = rememberLazyListState(initialFirstVisibleItemIndex = initialFirstVisibleItem)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = state)
    val scope = rememberCoroutineScope()
    val itemHeightPx = with(LocalDensity.current) { itemHeight.toPx() }

    val selectedValue by remember(count, totalVirtual) {
        derivedStateOf {
            val layoutInfo = state.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            val closest = layoutInfo.visibleItemsInfo
                .filter { it.index in 1..totalVirtual }
                .minByOrNull { abs(it.offset + it.size / 2 - viewportCenter) }
            if (closest != null) {
                ((closest.index - 1) % count + count) % count
            } else {
                initialValue
            }
        }
    }

    LaunchedEffect(selectedValue) {
        onValueChange(selectedValue)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight * visibleItems),
        ) {
            LazyColumn(
                state = state,
                flingBehavior = flingBehavior,
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item {
                    Spacer(modifier = Modifier.height(itemHeight * 2))
                }
                items(count = totalVirtual) { virtualIndex ->
                    val itemIndex = virtualIndex + 1
                    val value = virtualIndex % count
                    val isSelected = value == selectedValue
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeight)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                scope.launch {
                                    val target = (itemIndex - 2).coerceAtLeast(0)
                                    if (target <= state.firstVisibleItemIndex) {
                                        state.scrollToItem(target)
                                    } else {
                                        state.animateScrollToItem(target)
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "%02d".format(value),
                            fontSize = if (isSelected) 40.sp else 26.sp,
                            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                            },
                        )
                    }
                }
                item {
                    Spacer(modifier = Modifier.height(itemHeight * 2))
                }
            }
        }
    }
}
