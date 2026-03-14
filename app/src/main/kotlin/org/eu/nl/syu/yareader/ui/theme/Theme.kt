package io.gitlab.coolreader_ng.project_s.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import io.gitlab.coolreader_ng.project_s.SettingsManager

private val LightColorScheme = lightColorScheme(
    primary = LightGray,
    onPrimary = White,
    surface = White,
    onSurface = DarkGray,
)

private val DarkColorScheme = darkColorScheme(
    primary = LightGray,
    onPrimary = Black,
    surface = DarkGray,
    onSurface = LightLightGray,
)

private val WhiteColorScheme = lightColorScheme(
    primary = Black,
    onPrimary = White,
    surface = White,
    onSurface = Black,
    surfaceVariant = LightLightGray,
    onSurfaceVariant = DarkGray,
    outline = LightGray
)

private val BlackColorScheme = darkColorScheme(
    primary = White,
    onPrimary = Black,
    surface = Black,
    onSurface = White,
    surfaceVariant = DarkGray,
    onSurfaceVariant = LightLightGray,
    outline = LightGray
)

@Composable
fun LxReaderTheme(
    themeMode: SettingsManager.Theme = SettingsManager.Theme.DAYNIGHT,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when (themeMode) {
        SettingsManager.Theme.WHITE -> WhiteColorScheme
        SettingsManager.Theme.BLACK -> BlackColorScheme
        SettingsManager.Theme.LIGHT -> LightColorScheme
        SettingsManager.Theme.DARK -> DarkColorScheme
        SettingsManager.Theme.DAYNIGHT -> {
            if (isSystemInDarkTheme()) DarkColorScheme else LightColorScheme
        }
    }

    val isDarkTheme = isSystemInDarkTheme()
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colorScheme.surface.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = 
                themeMode == SettingsManager.Theme.WHITE || (themeMode == SettingsManager.Theme.DAYNIGHT && !isDarkTheme)
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
