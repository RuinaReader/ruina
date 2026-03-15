package org.eu.nl.syu.yareader.ui.theme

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
import org.eu.nl.syu.yareader.SettingsManager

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
fun YAReaderTheme(
    themeMode: SettingsManager.Theme = SettingsManager.Theme.DAYNIGHT,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDarkTheme = when (themeMode) {
        SettingsManager.Theme.WHITE, SettingsManager.Theme.LIGHT -> false
        SettingsManager.Theme.BLACK, SettingsManager.Theme.DARK -> true
        SettingsManager.Theme.DAYNIGHT -> isSystemInDarkTheme()
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (isDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        themeMode == SettingsManager.Theme.WHITE -> WhiteColorScheme
        themeMode == SettingsManager.Theme.BLACK -> BlackColorScheme
        themeMode == SettingsManager.Theme.LIGHT -> LightColorScheme
        themeMode == SettingsManager.Theme.DARK -> DarkColorScheme
        themeMode == SettingsManager.Theme.DAYNIGHT -> {
            if (isDarkTheme) DarkColorScheme else LightColorScheme
        }
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                // Keep for now or use WindowInsetsController for background color if available.
                // statusBarColor is deprecated but there is no direct replacement for just setting the color
                // without using insets which might be overkill here.
                @Suppress("DEPRECATION")
                window.statusBarColor = colorScheme.surface.toArgb()
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = 
                    themeMode == SettingsManager.Theme.WHITE || (themeMode == SettingsManager.Theme.DAYNIGHT && !isDarkTheme)
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
