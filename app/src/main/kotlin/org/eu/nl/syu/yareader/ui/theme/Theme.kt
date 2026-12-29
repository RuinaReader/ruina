/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.eu.nl.syu.yareader.ui.theme

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.SchemeTonalSpot
import com.google.android.material.color.utilities.TonalPalette
import com.google.android.material.color.utilities.Variant
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.settings.SettingsManager
import androidx.core.graphics.toColorInt
import kotlin.math.min

/**
 * What the last book lends to the app.
 *
 * @property ground the main colour of its cover: backgrounds are a dark or light tone of it.
 * @property accent the colour that stands out against it: buttons and marks.
 */
@Immutable
data class BookTint(val ground: Int, val accent: Int)

/** The navy cloth and gold foil of the app icon. */
private val HouseTint = BookTint(ground = 0xFF1C2F60.toInt(), accent = 0xFFF0C26B.toInt())

private fun bookColorScheme(tint: BookTint, isDark: Boolean): ColorScheme {
    val ground = Hct.fromInt(tint.ground)
    val accent = Hct.fromInt(tint.accent)
    // Grey covers stay grey; the others colour the background just enough to be noticed
    val neutral = min(ground.chroma, if (isDark) 15.0 else 9.0)
    // Dark yellow is olive; the shadow of something yellow is brown
    val shade = if (isDark && ground.hue in 72.0..118.0) 55.0 else ground.hue
    val scheme = DynamicScheme(
        ground, Variant.TONAL_SPOT, isDark, 0.0,
        TonalPalette.fromHueAndChroma(accent.hue, accent.chroma.coerceIn(if (accent.chroma < 8) 0.0 else 32.0, 72.0)),
        TonalPalette.fromHueAndChroma(shade, min(ground.chroma, 26.0)),
        TonalPalette.fromHueAndChroma(shade, min(ground.chroma, 48.0)),
        TonalPalette.fromHueAndChroma(shade, neutral),
        TonalPalette.fromHueAndChroma(shade, min(ground.chroma, neutral + 5.0))
    )
    return scheme.toColorScheme()
}

fun dynamicColorSchemeFromSeed(seedColor: Color, isDark: Boolean): ColorScheme {
    val hct = Hct.fromInt(seedColor.toArgb())
    return SchemeTonalSpot(hct, isDark, 0.0).toColorScheme()
}

private fun DynamicScheme.toColorScheme(): ColorScheme {
    val scheme = this
    return if (isDark) {
        darkColorScheme(
            primary = Color(scheme.primary),
            onPrimary = Color(scheme.onPrimary),
            primaryContainer = Color(scheme.primaryContainer),
            onPrimaryContainer = Color(scheme.onPrimaryContainer),
            secondary = Color(scheme.secondary),
            onSecondary = Color(scheme.onSecondary),
            secondaryContainer = Color(scheme.secondaryContainer),
            onSecondaryContainer = Color(scheme.onSecondaryContainer),
            tertiary = Color(scheme.tertiary),
            onTertiary = Color(scheme.onTertiary),
            tertiaryContainer = Color(scheme.tertiaryContainer),
            onTertiaryContainer = Color(scheme.onTertiaryContainer),
            error = Color(scheme.error),
            onError = Color(scheme.onError),
            errorContainer = Color(scheme.errorContainer),
            onErrorContainer = Color(scheme.onErrorContainer),
            background = Color(scheme.background),
            onBackground = Color(scheme.onBackground),
            surface = Color(scheme.surface),
            onSurface = Color(scheme.onSurface),
            surfaceVariant = Color(scheme.surfaceVariant),
            onSurfaceVariant = Color(scheme.onSurfaceVariant),
            outline = Color(scheme.outline),
            outlineVariant = Color(scheme.outlineVariant),
            scrim = Color(scheme.scrim),
            inverseSurface = Color(scheme.inverseSurface),
            inverseOnSurface = Color(scheme.inverseOnSurface),
            inversePrimary = Color(scheme.inversePrimary),
            surfaceDim = Color(scheme.surfaceDim),
            surfaceBright = Color(scheme.surfaceBright),
            surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
            surfaceContainerLow = Color(scheme.surfaceContainerLow),
            surfaceContainer = Color(scheme.surfaceContainer),
            surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
            surfaceContainerHighest = Color(scheme.surfaceContainerHighest)
        )
    } else {
        lightColorScheme(
            primary = Color(scheme.primary),
            onPrimary = Color(scheme.onPrimary),
            primaryContainer = Color(scheme.primaryContainer),
            onPrimaryContainer = Color(scheme.onPrimaryContainer),
            secondary = Color(scheme.secondary),
            onSecondary = Color(scheme.onSecondary),
            secondaryContainer = Color(scheme.secondaryContainer),
            onSecondaryContainer = Color(scheme.onSecondaryContainer),
            tertiary = Color(scheme.tertiary),
            onTertiary = Color(scheme.onTertiary),
            tertiaryContainer = Color(scheme.tertiaryContainer),
            onTertiaryContainer = Color(scheme.onTertiaryContainer),
            error = Color(scheme.error),
            onError = Color(scheme.onError),
            errorContainer = Color(scheme.errorContainer),
            onErrorContainer = Color(scheme.onErrorContainer),
            background = Color(scheme.background),
            onBackground = Color(scheme.onBackground),
            surface = Color(scheme.surface),
            onSurface = Color(scheme.onSurface),
            surfaceVariant = Color(scheme.surfaceVariant),
            onSurfaceVariant = Color(scheme.onSurfaceVariant),
            outline = Color(scheme.outline),
            outlineVariant = Color(scheme.outlineVariant),
            scrim = Color(scheme.scrim),
            inverseSurface = Color(scheme.inverseSurface),
            inverseOnSurface = Color(scheme.inverseOnSurface),
            inversePrimary = Color(scheme.inversePrimary),
            surfaceDim = Color(scheme.surfaceDim),
            surfaceBright = Color(scheme.surfaceBright),
            surfaceContainerLowest = Color(scheme.surfaceContainerLowest),
            surfaceContainerLow = Color(scheme.surfaceContainerLow),
            surfaceContainer = Color(scheme.surfaceContainer),
            surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
            surfaceContainerHighest = Color(scheme.surfaceContainerHighest)
        )
    }
}

/** The colours of one book, for the screen that is about it. */
@Composable
fun BookTheme(tint: BookTint?, content: @Composable () -> Unit) {
    val isDark = LocalIsDarkTheme.current
    val current = MaterialTheme.colorScheme
    val scheme = remember(tint, isDark, current) { tint?.let { bookColorScheme(it, isDark) } ?: current }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
    }
}

/**
 * For what lies on the page of a book: made of the same [paper], also when that is dark in a light app
 * or the other way round.
 */
@Composable
fun PaperTheme(paper: Color, content: @Composable () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val scheme = remember(paper, accent) { paperColorScheme(paper, accent) }
    CompositionLocalProvider(LocalIsDarkTheme provides (paper.luminance() < .5f)) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

private fun paperColorScheme(paper: Color, accent: Color): ColorScheme {
    val ground = Hct.fromInt(paper.toArgb())
    val ink = Hct.fromInt(accent.toArgb())
    val neutral = min(ground.chroma, 12.0)
    val scheme = DynamicScheme(
        ground, Variant.TONAL_SPOT, paper.luminance() < .5f, 0.0,
        TonalPalette.fromHueAndChroma(ink.hue, ink.chroma),
        TonalPalette.fromHueAndChroma(ink.hue, min(ink.chroma, 18.0)),
        TonalPalette.fromHueAndChroma(ink.hue, min(ink.chroma, 36.0)),
        TonalPalette.fromHueAndChroma(ground.hue, neutral),
        TonalPalette.fromHueAndChroma(ground.hue, neutral + 2.0)
    )
    return scheme.toColorScheme()
}

/** While a book is open, the system bars have the colour of its page. */
internal var isPageBehindBars = false

/** Whether the app is dark now: the user can choose that apart from the system. */
val LocalIsDarkTheme = compositionLocalOf { false }

/** @param code one of [SettingsManager.ThemeColor]. */
private fun appColorScheme(
    context: Context, code: String, customSeedHex: String, bookTint: BookTint?, appIcon: AppIcon, isDark: Boolean
): ColorScheme = when (code) {
    SettingsManager.ThemeColor.DYNAMIC.code -> when {
        // Before Android 12 the system has no colours to offer
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> bookColorScheme(bookTint ?: HouseTint, isDark)
        isDark -> dynamicDarkColorScheme(context)
        else -> dynamicLightColorScheme(context)
    }

    SettingsManager.ThemeColor.CUSTOM.code -> {
        val seedInt = try {
            "#$customSeedHex".toColorInt()
        } catch (_: Exception) {
            android.graphics.Color.BLACK
        }
        dynamicColorSchemeFromSeed(Color(seedInt), isDark)
    }

    SettingsManager.ThemeColor.DEFAULT.code -> bookColorScheme(HouseTint, isDark)
    SettingsManager.ThemeColor.ICON.code -> bookColorScheme(IconColors.of(appIcon).tint, isDark)
    else -> bookColorScheme(bookTint ?: HouseTint, isDark)
}

@Composable
fun RuinaTheme(
    themeMode: SettingsManager.Theme = SettingsManager.Theme.DAYNIGHT,
    themeColorCode: String = SettingsManager.ThemeColor.DYNAMIC.code,
    customSeedHex: String = "FF000000",
    bookTint: BookTint? = null,
    appIcon: AppIcon = AppIcon.DEFAULT,
    marbleCode: String = SettingsManager.MARBLE_APP,
    content: @Composable () -> Unit
) {
    val isDarkTheme = when (themeMode) {
        SettingsManager.Theme.LIGHT -> false
        SettingsManager.Theme.DARK -> true
        SettingsManager.Theme.DAYNIGHT -> isSystemInDarkTheme()
    }

    val context = LocalContext.current
    val colorScheme = remember(themeColorCode, customSeedHex, bookTint, appIcon, isDarkTheme, context) {
        appColorScheme(context, themeColorCode, customSeedHex, bookTint, appIcon, isDarkTheme)
    }

    val marble = remember(colorScheme, themeColorCode, marbleCode, customSeedHex, bookTint, appIcon) {
        val code = if (marbleCode == SettingsManager.MARBLE_APP) themeColorCode else marbleCode
        when (code) {
            SettingsManager.MARBLE_NONE -> intArrayOf()
            SettingsManager.ThemeColor.ICON.code -> IconColors.of(appIcon).marble
            themeColorCode -> colorScheme.marble()
            else -> appColorScheme(context, code, customSeedHex, bookTint, appIcon, isDarkTheme).marble()
        }
    }

    val view = LocalView.current
    val lastSurface = remember { intArrayOf(colorScheme.surface.toArgb()) }
    if (!view.isInEditMode) {
        @Suppress("DEPRECATION")
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = colorScheme.surface.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDarkTheme
                // The reader leaves it in the colour that the app had then
                val surface = colorScheme.surface.toArgb()
                if (surface != lastSurface[0] && !isPageBehindBars) {
                    window.navigationBarColor = surface
                    controller.isAppearanceLightNavigationBars = !isDarkTheme
                }
                lastSurface[0] = surface
            }
        }
    }

    CompositionLocalProvider(LocalIsDarkTheme provides isDarkTheme, LocalAppIcon provides appIcon, LocalMarble provides marble) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
