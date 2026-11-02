package nl.haddem.financetracker.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Richting B: navy achtergrond, indigo als hoofdkleur, groen = inkomen/goed, rood = uitgave/over. */
private val NavyColorScheme = darkColorScheme(
    primary = AccentIndigo,
    onPrimary = NavyBackground,
    primaryContainer = NavySelected,
    onPrimaryContainer = NavyText,
    secondary = AccentGreen,
    onSecondary = NavyBackground,
    secondaryContainer = NavySelected,
    onSecondaryContainer = NavyText,
    tertiary = AccentOrange,
    onTertiary = NavyBackground,
    error = AccentRed,
    onError = NavyBackground,
    background = NavyBackground,
    onBackground = NavyText,
    surface = NavyBackground,
    onSurface = NavyText,
    surfaceVariant = NavyTrack,
    onSurfaceVariant = NavyTextMuted,
    surfaceContainerLowest = NavyBackground,
    surfaceContainerLow = NavySurfaceLow,
    surfaceContainer = NavyCard,
    surfaceContainerHigh = NavyCard,
    surfaceContainerHighest = NavyTrack,
    inverseSurface = NavyText,
    inverseOnSurface = NavyBackground,
    outline = NavyOutline,
    outlineVariant = NavyCardBorder
)

/** Puur zwart voor OLED, met dezelfde accentkleuren als richting B. */
private val AmoledColorScheme = NavyColorScheme.copy(
    background = AmoledBlack,
    surface = AmoledBlack,
    surfaceVariant = AmoledSurfaceHighest,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = AmoledSurfaceLow,
    surfaceContainer = AmoledSurface,
    surfaceContainerHigh = AmoledSurfaceHigh,
    surfaceContainerHighest = AmoledSurfaceHighest,
    outlineVariant = Color(0xFF2A2A2A)
)

private val LightColorScheme = lightColorScheme(
    primary = LightIndigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE1FF),
    onPrimaryContainer = Color(0xFF0B1530),
    secondary = LightGreen,
    secondaryContainer = Color(0xFFDDE1FF),
    onSecondaryContainer = Color(0xFF0B1530),
    tertiary = LightOrange,
    error = LightRed,
    background = Color(0xFFF5F7FF),
    surface = Color(0xFFF5F7FF),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFE6E9F7),
    surfaceVariant = Color(0xFFE6E9F7),
    onSurfaceVariant = Color(0xFF4A5478),
    outlineVariant = Color(0xFFDDE1F0)
)

/** Kleuren met een betekenis (inkomen, uitgave, waarschuwing) die niet in Material zitten. */
@Immutable
data class FinanceColors(
    val income: Color,
    val expense: Color,
    val warning: Color,
    val track: Color,
    val cardBorder: Color,
    val chip: Color,
    val faint: Color
)

private val DarkFinanceColors = FinanceColors(
    income = AccentGreen, expense = AccentRed, warning = AccentOrange,
    track = NavyTrack, cardBorder = NavyCardBorder, chip = NavyChip, faint = NavyTextFaint
)
private val AmoledFinanceColors = DarkFinanceColors.copy(
    track = AmoledSurfaceHighest, cardBorder = Color(0xFF2A2A2A), chip = AmoledSurfaceHigh
)
private val LightFinanceColors = FinanceColors(
    income = LightGreen, expense = LightRed, warning = LightOrange,
    track = Color(0xFFE6E9F7), cardBorder = Color(0xFFDDE1F0), chip = Color(0xFFE6E9F7),
    faint = Color(0xFF6B7499)
)

val LocalFinanceColors = staticCompositionLocalOf { DarkFinanceColors }

@Composable
fun FinanceTrackerTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val (colorScheme, financeColors) = when {
        themeMode == ThemeMode.AMOLED -> AmoledColorScheme to AmoledFinanceColors
        useDark -> NavyColorScheme to DarkFinanceColors
        else -> LightColorScheme to LightFinanceColors
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !useDark
                isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    CompositionLocalProvider(LocalFinanceColors provides financeColors) {
        MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
    }
}
