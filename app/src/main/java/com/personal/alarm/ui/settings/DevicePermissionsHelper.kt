package com.personal.alarm.ui.settings

import android.Manifest
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

enum class CheckStatus {
    GRANTED,
    MISSING,
    UNKNOWN, // Cannot be reliably read via public API -> user should verify manually
}

data class PermissionChecklistState(
    val notifications: CheckStatus,
    val fullScreenIntent: CheckStatus,
    val exactAlarm: CheckStatus,
    val batteryUnrestricted: CheckStatus,
    val readPhoneState: CheckStatus,
    val isMiuiOrHyperOs: Boolean,
    val miuiShowOnLockScreen: CheckStatus,
    val miuiBackgroundPopups: CheckStatus,
    val miuiAutostart: CheckStatus,
) {
    val allCriticalGranted: Boolean
        get() = notifications == CheckStatus.GRANTED &&
            fullScreenIntent == CheckStatus.GRANTED &&
            exactAlarm == CheckStatus.GRANTED &&
            (!isMiuiOrHyperOs || (miuiShowOnLockScreen != CheckStatus.MISSING && miuiBackgroundPopups != CheckStatus.MISSING))
}

object DevicePermissionsHelper {

    private const val MIUI_OP_AUTOSTART = 10008
    private const val MIUI_OP_SHOW_WHEN_LOCKED = 10020
    private const val MIUI_OP_BACKGROUND_START_LEGACY = 10021
    private const val MIUI_OP_BACKGROUND_START_HYPEROS = 10053

    fun readState(context: Context): PermissionChecklistState {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager

        val notifOk = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

        val phoneOk = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED

        val isMiui = isMiuiPermEditorAvailable(context)

        return PermissionChecklistState(
            notifications = if (notifOk) CheckStatus.GRANTED else CheckStatus.MISSING,
            fullScreenIntent = if (nm.canUseFullScreenIntent()) CheckStatus.GRANTED else CheckStatus.MISSING,
            exactAlarm = if (am.canScheduleExactAlarms()) CheckStatus.GRANTED else CheckStatus.MISSING,
            batteryUnrestricted = if (pm.isIgnoringBatteryOptimizations(context.packageName)) {
                CheckStatus.GRANTED
            } else {
                CheckStatus.MISSING
            },
            readPhoneState = if (phoneOk) CheckStatus.GRANTED else CheckStatus.MISSING,
            isMiuiOrHyperOs = isMiui,
            miuiShowOnLockScreen = if (isMiui) checkMiuiOp(context, MIUI_OP_SHOW_WHEN_LOCKED) else CheckStatus.UNKNOWN,
            miuiBackgroundPopups = if (isMiui) checkMiuiBackgroundPopups(context) else CheckStatus.UNKNOWN,
            miuiAutostart = if (isMiui) checkMiuiOp(context, MIUI_OP_AUTOSTART) else CheckStatus.UNKNOWN,
        )
    }

    fun openBatteryOptimizationRequest(context: Context) {
        val direct = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        )
        openIntentSafe(
            context,
            direct,
            fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )
    }

    fun openMiuiPermissionsEditor(context: Context) {
        val intent = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
            setClassName(
                "com.miui.securitycenter",
                "com.miui.permcenter.permissions.PermissionsEditorActivity",
            )
            putExtra("extra_pkgname", context.packageName)
        }
        openIntentSafe(context, intent, fallback = appDetailsIntent(context))
    }

    fun openMiuiAutostart(context: Context) {
        val intent = Intent().apply {
            component = ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity",
            )
        }
        openIntentSafe(context, intent, fallback = appDetailsIntent(context))
    }

    fun openAppDetails(context: Context) {
        openIntentSafe(context, appDetailsIntent(context))
    }

    fun openIntentSafe(context: Context, intent: Intent, fallback: Intent? = null) {
        runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            val target = fallback ?: appDetailsIntent(context)
            runCatching {
                context.startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun appDetailsIntent(context: Context): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}"),
    )

    private fun isMiuiPermEditorAvailable(context: Context): Boolean {
        val intent = Intent("miui.intent.action.APP_PERM_EDITOR")
        return context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
    }

    private fun checkMiuiBackgroundPopups(context: Context): CheckStatus {
        val hyperOs = checkMiuiOp(context, MIUI_OP_BACKGROUND_START_HYPEROS)
        if (hyperOs == CheckStatus.GRANTED) return CheckStatus.GRANTED
        val legacy = checkMiuiOp(context, MIUI_OP_BACKGROUND_START_LEGACY)
        if (legacy == CheckStatus.GRANTED) return CheckStatus.GRANTED
        return if (hyperOs == CheckStatus.MISSING || legacy == CheckStatus.MISSING) {
            CheckStatus.MISSING
        } else {
            CheckStatus.UNKNOWN
        }
    }

    private fun checkMiuiOp(context: Context, opCode: Int): CheckStatus {
        return runCatching {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
            val method = AppOpsManager::class.java.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java,
            )
            val result = method.invoke(appOps, opCode, Process.myUid(), context.packageName) as Int
            when (result) {
                AppOpsManager.MODE_ALLOWED -> CheckStatus.GRANTED
                AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED, AppOpsManager.MODE_DEFAULT, 5 -> CheckStatus.MISSING
                else -> CheckStatus.UNKNOWN
            }
        }.getOrDefault(CheckStatus.UNKNOWN)
    }
}
