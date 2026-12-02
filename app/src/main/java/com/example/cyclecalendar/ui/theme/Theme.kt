package com.example.cyclecalendar.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

enum class ThemeMode { LIGHT, DARK, SYSTEM }

// Светлая палитра
private val LightColors = lightColorScheme(
    primary = Color(0xFFB3265B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFC2D1),
    onPrimaryContainer = Color(0xFF3E001D),
    secondary = Color(0xFF74565F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFD9E1),
    onSecondaryContainer = Color(0xFF2B1519),
    tertiary = Color(0xFFA9C7E8),
    onTertiary = Color(0xFF10375C),
    tertiaryContainer = Color(0xFFBFD9F2),
    onTertiaryContainer = Color(0xFF0F3355),
    background = Color(0xFFFFF8F8),
    onBackground = Color(0xFF22191B),
    surface = Color(0xFFFFF8F8),
    onSurface = Color(0xFF22191B),
    surfaceVariant = Color(0xFFF2DDE1),
    onSurfaceVariant = Color(0xFF514347),
    outlineVariant = Color(0xFFD5C2C6),
    error = Color(0xFFBA1A1A),
    onError = Color.White
)

// Тёмная палитра
private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB1C1),
    onPrimary = Color(0xFF670028),
    primaryContainer = Color(0xFF8E1B45),
    onPrimaryContainer = Color(0xFFFFD9E1),
    secondary = Color(0xFFE3BDC4),
    onSecondary = Color(0xFF432A30),
    secondaryContainer = Color(0xFF5B4046),
    onSecondaryContainer = Color(0xFFFFD9E1),
    tertiary = Color(0xFFA9C7F0),
    onTertiary = Color(0xFF0E2E4E),
    tertiaryContainer = Color(0xFF33526F),
    onTertiaryContainer = Color(0xFFD3E2F2),
    background = Color(0xFF191113),
    onBackground = Color(0xFFEEE1E3),
    surface = Color(0xFF191113),
    onSurface = Color(0xFFEEE1E3),
    surfaceVariant = Color(0xFF514347),
    onSurfaceVariant = Color(0xFFD5C2C6),
    outlineVariant = Color(0xFF514347),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

// Цвета прогнозных дней месячных (отдельно от tertiary — там теперь голубая фертильность)
val PredictedLight = Color(0xFF7C56A9)        // фиолетовый, светлая тема
val OnPredictedLight = Color(0xFF2D0F44)

val PredictedDark = Color(0xFFB79BD9)         // приглушённый сиреневый, тёмная тема
val OnPredictedDark = Color(0xFFE7DBF5)

@Composable
fun CycleCalendarTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    MaterialTheme(
        colorScheme = if (useDark) DarkColors else LightColors,
        content = content
    )
}

