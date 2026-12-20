package com.personal.alarm.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.personal.alarm.domain.model.ThemeMode

val AlarmDarkBackground = Color(0xFF0E1117)
val AlarmDarkSurface = Color(0xFF151922)
val AlarmDarkCard = Color(0xFF1B212C)
val AlarmDarkCardElevated = Color(0xFF232B39)
val AlarmBluePrimary = Color(0xFF3B82F6)
val AlarmBlueContainer = Color(0xFF1B2E4B)
val AlarmBlueOnContainer = Color(0xFFDBEAFE)
val AlarmTextPrimary = Color(0xFFF3F6FA)
val AlarmTextSecondary = Color(0xFF8E98A8)
val AlarmOutline = Color(0xFF2D3748)
val AlarmError = Color(0xFFEF4444)
val AlarmErrorContainerDark = Color(0xFF2B1418)
val AlarmOnErrorContainerDark = Color(0xFFFFD6DC)
val AlarmSuccess = Color(0xFF22C55E)

private val AlarmDarkColorScheme = darkColorScheme(
    primary = AlarmBluePrimary,
    onPrimary = Color.White,
    primaryContainer = AlarmBlueContainer,
    onPrimaryContainer = AlarmBlueOnContainer,
    secondary = Color(0xFF60A5FA),
    onSecondary = Color(0xFF0B192C),
    secondaryContainer = AlarmDarkCardElevated,
    onSecondaryContainer = AlarmTextPrimary,
    tertiary = Color(0xFF38BDF8),
    onTertiary = Color(0xFF082F49),
    background = AlarmDarkBackground,
    onBackground = AlarmTextPrimary,
    surface = AlarmDarkSurface,
    onSurface = AlarmTextPrimary,
    surfaceVariant = AlarmDarkCard,
    onSurfaceVariant = AlarmTextSecondary,
    surfaceContainerLow = AlarmDarkSurface,
    surfaceContainer = AlarmDarkCard,
    surfaceContainerHigh = AlarmDarkCardElevated,
    outline = AlarmOutline,
    outlineVariant = Color(0xFF263040),
    error = AlarmError,
    onError = Color.White,
    errorContainer = AlarmErrorContainerDark,
    onErrorContainer = AlarmOnErrorContainerDark,
)

private val AlarmLightColorScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF3B82F6),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEFF6FF),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF0284C7),
    onTertiary = Color.White,
    background = Color(0xFFF5F7FB),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF64748B),
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE2E8F0),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B),
)

@Composable
fun isDarkThemeActive(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}

@Composable
fun AlarmTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (isDarkThemeActive(themeMode)) {
        AlarmDarkColorScheme
    } else {
        AlarmLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content,
    )
}
