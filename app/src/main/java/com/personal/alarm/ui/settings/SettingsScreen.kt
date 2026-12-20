package com.personal.alarm.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.personal.alarm.BuildConfig
import com.personal.alarm.R
import com.personal.alarm.audio.RingtoneItem
import com.personal.alarm.domain.model.AppSettings
import com.personal.alarm.domain.model.MathTaskConfig
import com.personal.alarm.domain.model.SequenceTaskConfig
import com.personal.alarm.domain.model.ThemeMode
import com.personal.alarm.ui.common.AlarmUiStrings
import com.personal.alarm.ui.theme.AlarmSuccess
import com.personal.alarm.update.ReleaseInfo
import com.personal.alarm.update.UpdateState
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    ringtones: List<RingtoneItem>,
    currentRingtoneTitle: String,
    isPreviewPlaying: Boolean,
    previewPlayingUri: String?,
    updateState: UpdateState,
    onBack: () -> Unit,
    onOpenTaskQueue: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTogglePreview: (String?) -> Unit,
    onPlayPreview: (String?) -> Unit,
    onStopPreview: () -> Unit,
    onScheduleTestAlarm: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: (ReleaseInfo) -> Unit,
    onInstallReadyApk: (File) -> Unit,
    onDismissUpdateError: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showRingtoneSheet by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var activePicker by remember { mutableStateOf<OptionPicker?>(null) }
    var showMissingPermsForTestDialog by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var permState by remember { mutableStateOf(DevicePermissionsHelper.readState(context)) }
    var phonePermAskedOnce by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { onStopPreview() }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permState = DevicePermissionsHelper.readState(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permState = DevicePermissionsHelper.readState(context)
        if (!granted) {
            DevicePermissionsHelper.openIntentSafe(
                context,
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                },
            )
        }
    }

    val phonePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permState = DevicePermissionsHelper.readState(context)
        if (!granted && phonePermAskedOnce) {
            DevicePermissionsHelper.openAppDetails(context)
        }
        phonePermAskedOnce = true
    }

    val taskSummary = remember(settings.tasks, context) {
        if (settings.tasks.isEmpty()) {
            context.getString(R.string.tasks_none_swipe)
        } else {
            settings.tasks.joinToString(" → ") { task ->
                when (task) {
                    is MathTaskConfig -> context.getString(R.string.task_math)
                    is SequenceTaskConfig -> context.getString(R.string.task_grid_short)
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                title = { Text(stringResource(R.string.settings_title), fontWeight = FontWeight.SemiBold) },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 0. APPEARANCE
            SettingsSection(title = stringResource(R.string.section_appearance)) {
                SettingsRow(
                    title = stringResource(R.string.setting_theme),
                    trailingValue = AlarmUiStrings.themeModeLabel(context, settings.themeMode),
                    onClick = { showThemeDialog = true },
                )
            }

            // 1. TASKS
            SettingsSection(title = stringResource(R.string.section_tasks)) {
                SettingsRow(
                    title = stringResource(R.string.setting_task_queue),
                    subtitle = taskSummary,
                    onClick = onOpenTaskQueue,
                )
            }

            // 2. SOUND & VIBRATION
            SettingsSection(title = stringResource(R.string.section_sound)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showRingtoneSheet = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.setting_ringtone), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = currentRingtoneTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val playingCurrent = isPreviewPlaying && previewPlayingUri == settings.ringtoneUri
                    IconButton(onClick = { onTogglePreview(settings.ringtoneUri) }) {
                        Icon(
                            imageVector = if (playingCurrent) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.action_preview),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                SettingsSwitchRow(
                    title = stringResource(R.string.setting_vibration),
                    checked = settings.vibrateEnabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(vibrateEnabled = checked) } },
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                SettingsRow(
                    title = stringResource(R.string.setting_rising_volume),
                    trailingValue = if (settings.risingVolumeSec == 0) {
                        stringResource(R.string.option_off)
                    } else {
                        stringResource(R.string.option_seconds, settings.risingVolumeSec)
                    },
                    onClick = {
                        activePicker = OptionPicker(
                            title = context.getString(R.string.setting_rising_volume),
                            options = listOf(
                                0 to context.getString(R.string.option_off),
                                15 to context.getString(R.string.option_seconds, 15),
                                30 to context.getString(R.string.option_seconds, 30),
                                60 to context.getString(R.string.option_seconds, 60),
                            ),
                            selected = settings.risingVolumeSec,
                            onSelect = { value -> onUpdateSettings { it.copy(risingVolumeSec = value) } },
                        )
                    },
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.sound_volume_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 3. BEHAVIOR & PROTECTION
            SettingsSection(title = stringResource(R.string.section_behavior)) {
                SettingsSwitchRow(
                    title = stringResource(R.string.setting_snooze_button),
                    checked = settings.snoozeEnabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(snoozeEnabled = checked) } },
                )

                if (settings.snoozeEnabled) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsRow(
                        title = stringResource(R.string.setting_snooze_duration),
                        trailingValue = stringResource(R.string.option_minutes, settings.snoozeDurationMin),
                        onClick = {
                            activePicker = OptionPicker(
                                title = context.getString(R.string.setting_snooze_duration),
                                options = listOf(1, 5, 10, 15).map {
                                    it to context.getString(R.string.option_minutes, it)
                                },
                                selected = settings.snoozeDurationMin,
                                onSelect = { value -> onUpdateSettings { it.copy(snoozeDurationMin = value) } },
                            )
                        },
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                SettingsRow(
                    title = stringResource(R.string.setting_inactivity_pause),
                    trailingValue = stringResource(R.string.option_seconds, settings.inactivityTimeoutSec),
                    onClick = {
                        activePicker = OptionPicker(
                            title = context.getString(R.string.setting_inactivity_dialog_title),
                            options = listOf(30, 60, 90, 120).map {
                                it to context.getString(R.string.option_seconds, it)
                            },
                            selected = settings.inactivityTimeoutSec,
                            onSelect = { value -> onUpdateSettings { it.copy(inactivityTimeoutSec = value) } },
                        )
                    },
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                SettingsSwitchRow(
                    title = stringResource(R.string.setting_wake_check),
                    checked = settings.wakeCheckEnabled,
                    onCheckedChange = { checked -> onUpdateSettings { it.copy(wakeCheckEnabled = checked) } },
                )

                if (settings.wakeCheckEnabled) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsRow(
                        title = stringResource(R.string.setting_wake_check_delay),
                        trailingValue = stringResource(R.string.option_minutes, settings.wakeCheckDelayMin),
                        onClick = {
                            activePicker = OptionPicker(
                                title = context.getString(R.string.setting_wake_check_dialog_title),
                                options = listOf(3, 5, 7, 10).map {
                                    it to context.getString(R.string.option_minutes, it)
                                },
                                selected = settings.wakeCheckDelayMin,
                                onSelect = { value -> onUpdateSettings { it.copy(wakeCheckDelayMin = value) } },
                            )
                        },
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                SettingsRow(
                    title = stringResource(R.string.setting_upcoming_reminder),
                    trailingValue = if (settings.upcomingReminderMin == 0) {
                        stringResource(R.string.option_off)
                    } else {
                        stringResource(R.string.option_minutes, settings.upcomingReminderMin)
                    },
                    onClick = {
                        activePicker = OptionPicker(
                            title = context.getString(R.string.setting_upcoming_reminder),
                            options = listOf(0 to context.getString(R.string.option_off)) +
                                listOf(5, 10, 15, 30).map {
                                    it to context.getString(R.string.option_minutes, it)
                                },
                            selected = settings.upcomingReminderMin,
                            onSelect = { value -> onUpdateSettings { it.copy(upcomingReminderMin = value) } },
                        )
                    },
                )
            }

            // 4. TEST ALARM
            SettingsSection(title = stringResource(R.string.section_test)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Button(
                        onClick = {
                            permState = DevicePermissionsHelper.readState(context)
                            if (!permState.allCriticalGranted) {
                                showMissingPermsForTestDialog = true
                            } else {
                                onScheduleTestAlarm()
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        context.getString(R.string.snackbar_test_alarm_scheduled)
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(R.string.button_test_alarm))
                    }
                }
            }

            // 5. PERMISSIONS & BACKGROUND CHECKLIST
            SettingsSection(title = stringResource(R.string.section_permissions)) {
                PermissionCheckRow(
                    title = stringResource(R.string.perm_notifications_title),
                    subtitle = stringResource(R.string.perm_notifications_desc),
                    status = permState.notifications,
                    onClick = {
                        if (ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            DevicePermissionsHelper.openIntentSafe(
                                context,
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                },
                            )
                        }
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PermissionCheckRow(
                    title = stringResource(R.string.perm_fsi_title),
                    subtitle = stringResource(R.string.perm_fsi_desc),
                    status = permState.fullScreenIntent,
                    onClick = {
                        DevicePermissionsHelper.openIntentSafe(
                            context,
                            Intent(
                                Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PermissionCheckRow(
                    title = stringResource(R.string.perm_exact_title),
                    subtitle = stringResource(R.string.perm_exact_desc),
                    status = permState.exactAlarm,
                    onClick = {
                        DevicePermissionsHelper.openIntentSafe(
                            context,
                            Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PermissionCheckRow(
                    title = stringResource(R.string.perm_battery_title),
                    subtitle = stringResource(R.string.perm_battery_desc),
                    status = permState.batteryUnrestricted,
                    onClick = {
                        DevicePermissionsHelper.openBatteryOptimizationRequest(context)
                    },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                PermissionCheckRow(
                    title = stringResource(R.string.perm_phone_title),
                    subtitle = stringResource(R.string.perm_phone_desc),
                    status = permState.readPhoneState,
                    onClick = {
                        if (permState.readPhoneState == CheckStatus.GRANTED) {
                            DevicePermissionsHelper.openAppDetails(context)
                        } else {
                            phonePermLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                        }
                    },
                )
                if (permState.isMiuiOrHyperOs) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    PermissionCheckRow(
                        title = stringResource(R.string.perm_miui_lockscreen_title),
                        subtitle = stringResource(R.string.perm_miui_lockscreen_desc),
                        status = permState.miuiShowOnLockScreen,
                        onClick = {
                            DevicePermissionsHelper.openMiuiPermissionsEditor(context)
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    PermissionCheckRow(
                        title = stringResource(R.string.perm_miui_popups_title),
                        subtitle = stringResource(R.string.perm_miui_popups_desc),
                        status = permState.miuiBackgroundPopups,
                        onClick = {
                            DevicePermissionsHelper.openMiuiPermissionsEditor(context)
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    PermissionCheckRow(
                        title = stringResource(R.string.perm_miui_autostart_title),
                        subtitle = stringResource(R.string.perm_miui_autostart_desc),
                        status = permState.miuiAutostart,
                        onClick = {
                            DevicePermissionsHelper.openMiuiAutostart(context)
                        },
                    )
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SettingsRow(
                        title = stringResource(R.string.perm_app_settings_title),
                        subtitle = stringResource(R.string.perm_app_settings_desc),
                        onClick = { DevicePermissionsHelper.openAppDetails(context) },
                    )
                }
            }

            // 6. ABOUT & UPDATES
            SettingsSection(title = stringResource(R.string.section_about)) {
                val updateSubtitle = when (val st = updateState) {
                    UpdateState.Idle -> stringResource(R.string.update_current_version, BuildConfig.VERSION_NAME)
                    UpdateState.Checking -> stringResource(R.string.update_checking)
                    UpdateState.UpToDate -> stringResource(R.string.update_up_to_date, BuildConfig.VERSION_NAME)
                    is UpdateState.Available -> stringResource(R.string.update_available_short, st.release.tagName)
                    is UpdateState.Downloading -> stringResource(
                        R.string.update_downloading_pct,
                        (st.progress * 100).toInt(),
                    )
                    is UpdateState.ReadyToInstall -> stringResource(R.string.update_ready_short, st.release.tagName)
                    is UpdateState.Error -> stringResource(R.string.update_error_short, st.message)
                }
                SettingsRow(
                    title = stringResource(R.string.setting_check_updates),
                    subtitle = updateSubtitle,
                    onClick = {
                        when (updateState) {
                            is UpdateState.Available,
                            is UpdateState.Downloading,
                            is UpdateState.ReadyToInstall,
                            -> showUpdateDialog = true
                            else -> onCheckUpdates()
                        }
                    },
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showUpdateDialog || updateState is UpdateState.Downloading) {
        val activeRelease = when (val st = updateState) {
            is UpdateState.Available -> st.release
            is UpdateState.Downloading -> st.release
            is UpdateState.ReadyToInstall -> st.release
            else -> null
        }
        if (activeRelease != null) {
            AlertDialog(
                onDismissRequest = {
                    if (updateState !is UpdateState.Downloading) {
                        showUpdateDialog = false
                    }
                },
                title = { Text(stringResource(R.string.update_dialog_title, activeRelease.tagName)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (activeRelease.releaseNotes.isNotBlank()) {
                            Text(
                                text = activeRelease.releaseNotes,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.update_dialog_default_notes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (updateState is UpdateState.Downloading) {
                            LinearProgressIndicator(
                                progress = { updateState.progress },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = stringResource(
                                    R.string.update_downloading_pct,
                                    (updateState.progress * 100).toInt(),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                confirmButton = {
                    when (val st = updateState) {
                        is UpdateState.Available -> {
                            TextButton(onClick = { onDownloadUpdate(st.release) }) {
                                Text(stringResource(R.string.action_update_now))
                            }
                        }
                        is UpdateState.ReadyToInstall -> {
                            TextButton(onClick = { onInstallReadyApk(st.apkFile) }) {
                                Text(stringResource(R.string.action_install_now))
                            }
                        }
                        else -> Unit
                    }
                },
                dismissButton = {
                    if (updateState !is UpdateState.Downloading) {
                        TextButton(onClick = { showUpdateDialog = false }) {
                            Text(stringResource(R.string.action_close))
                        }
                    }
                },
            )
        }
    }

    if (updateState is UpdateState.Error) {
        LaunchedEffect(updateState) {
            snackbarHostState.showSnackbar(
                context.getString(R.string.update_error_short, updateState.message)
            )
            onDismissUpdateError()
        }
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text(stringResource(R.string.setting_theme)) },
            text = {
                Column {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings { it.copy(themeMode = mode) }
                                    showThemeDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = mode == settings.themeMode,
                                onClick = {
                                    onUpdateSettings { it.copy(themeMode = mode) }
                                    showThemeDialog = false
                                },
                            )
                            Text(
                                text = AlarmUiStrings.themeModeLabel(context, mode),
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showRingtoneSheet) {
        val ringtoneSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                onStopPreview()
                showRingtoneSheet = false
            },
            sheetState = ringtoneSheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.ringtone_picker_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                ) {
                    items(ringtones, key = { it.uriString ?: "__default__" }) { item ->
                        val selected = item.uriString == settings.ringtoneUri
                        val playingThis = isPreviewPlaying && previewPlayingUri == item.uriString
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateSettings { it.copy(ringtoneUri = item.uriString) }
                                }
                                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    onUpdateSettings { it.copy(ringtoneUri = item.uriString) }
                                },
                            )
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 8.dp),
                            )
                            IconButton(onClick = { onTogglePreview(item.uriString) }) {
                                Icon(
                                    imageVector = if (playingThis) Icons.Default.Stop else Icons.Default.PlayArrow,
                                    contentDescription = stringResource(R.string.action_preview),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMissingPermsForTestDialog) {
        AlertDialog(
            onDismissRequest = { showMissingPermsForTestDialog = false },
            title = { Text(stringResource(R.string.dialog_missing_perms_title)) },
            text = {
                val missing = buildList {
                    if (permState.notifications != CheckStatus.GRANTED) {
                        add("• ${context.getString(R.string.perm_notifications_title)}")
                    }
                    if (permState.fullScreenIntent != CheckStatus.GRANTED) {
                        add("• ${context.getString(R.string.perm_fsi_title)}")
                    }
                    if (permState.exactAlarm != CheckStatus.GRANTED) {
                        add("• ${context.getString(R.string.perm_exact_title)}")
                    }
                    if (permState.isMiuiOrHyperOs && permState.miuiShowOnLockScreen == CheckStatus.MISSING) {
                        add("• ${context.getString(R.string.perm_miui_lockscreen_title)}")
                    }
                    if (permState.isMiuiOrHyperOs && permState.miuiBackgroundPopups == CheckStatus.MISSING) {
                        add("• ${context.getString(R.string.perm_miui_popups_title)}")
                    }
                }.joinToString("\n")
                Text(stringResource(R.string.dialog_missing_perms_body, missing))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMissingPermsForTestDialog = false
                        onScheduleTestAlarm()
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(R.string.snackbar_test_alarm_short)
                            )
                        }
                    },
                ) {
                    Text(stringResource(R.string.action_run_anyway))
                }
            },
            dismissButton = {
                TextButton(onClick = { showMissingPermsForTestDialog = false }) {
                    Text(stringResource(R.string.action_configure_first))
                }
            },
        )
    }

    activePicker?.let { picker ->
        AlertDialog(
            onDismissRequest = { activePicker = null },
            title = { Text(picker.title) },
            text = {
                Column {
                    picker.options.forEach { (value, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    picker.onSelect(value)
                                    activePicker = null
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = value == picker.selected,
                                onClick = {
                                    picker.onSelect(value)
                                    activePicker = null
                                },
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { activePicker = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

private data class OptionPicker(
    val title: String,
    val options: List<Pair<Int, String>>,
    val selected: Int,
    val onSelect: (Int) -> Unit,
)

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String? = null,
    trailingValue: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (trailingValue != null) {
            Text(
                text = trailingValue,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(end = 6.dp),
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PermissionCheckRow(
    title: String,
    subtitle: String,
    status: CheckStatus,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
        ) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (status) {
            CheckStatus.GRANTED -> {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = stringResource(R.string.perm_status_granted),
                    tint = AlarmSuccess,
                    modifier = Modifier.size(22.dp),
                )
            }

            CheckStatus.MISSING -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.perm_status_enable),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            CheckStatus.UNKNOWN -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.perm_status_check),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
