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

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import com.materialkolor.scheme.DynamicScheme
import com.materialkolor.scheme.SchemeTonalSpot
import com.materialkolor.scheme.Variant
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.platform.LocalSystemIsDark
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

internal fun bookColorScheme(tint: BookTint, isDark: Boolean): ColorScheme {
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

internal fun paperColorScheme(paper: Color, accent: Color): ColorScheme {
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

/** Whether the app is dark now: the user can choose that apart from the system. */
val LocalIsDarkTheme = compositionLocalOf { false }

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
        SettingsManager.Theme.DAYNIGHT -> LocalSystemIsDark.current ?: isSystemInDarkTheme()
    }

    val systemScheme = if (SettingsManager.ThemeColor.DYNAMIC.code in listOf(themeColorCode, marbleCode)) systemColorScheme(isDarkTheme) else null
    fun schemeOf(code: String) = when (code) {
        SettingsManager.ThemeColor.CUSTOM.code -> dynamicColorSchemeFromSeed(colorOfHex(customSeedHex) ?: Color.Black, isDarkTheme)
        SettingsManager.ThemeColor.DEFAULT.code -> bookColorScheme(HouseTint, isDarkTheme)
        SettingsManager.ThemeColor.ICON.code -> bookColorScheme(IconColors.of(appIcon).tint, isDarkTheme)
        SettingsManager.ThemeColor.DYNAMIC.code -> systemScheme ?: bookColorScheme(bookTint ?: HouseTint, isDarkTheme)
        else -> bookColorScheme(bookTint ?: HouseTint, isDarkTheme)
    }
    val colorScheme = remember(themeColorCode, customSeedHex, bookTint, appIcon, isDarkTheme, systemScheme) { schemeOf(themeColorCode) }
    val marble = remember(colorScheme, themeColorCode, marbleCode, customSeedHex, bookTint, appIcon, systemScheme) {
        when (val code = if (marbleCode == SettingsManager.MARBLE_APP) themeColorCode else marbleCode) {
            SettingsManager.MARBLE_NONE -> intArrayOf()
            SettingsManager.ThemeColor.ICON.code -> IconColors.of(appIcon).marble
            themeColorCode -> colorScheme.marble()
            else -> schemeOf(code).marble()
        }
    }
    SystemBarColors(colorScheme.surface, isDarkTheme)

    val literata = literata()
    val typography = remember(literata) { typography(literata) }
    CompositionLocalProvider(
        LocalIsDarkTheme provides isDarkTheme, LocalAppIcon provides appIcon, LocalMarble provides marble, LocalLiterata provides literata
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content
        )
    }
}

/** Of "RRGGBB" or "AARRGGBB". */
internal fun colorOfHex(hex: String): Color? {
    if (hex.any { it.digitToIntOrNull(16) == null }) return null
    return when (hex.length) {
        6 -> Color(hex.toInt(16) or 0xFF000000.toInt())
        8 -> Color(hex.toUInt(16).toInt())
        else -> null
    }
}

/** The colours of the system, or null if it has none to offer. */
@Composable
internal expect fun systemColorScheme(isDark: Boolean): ColorScheme?

/** Around the app, where the system shows the time and the battery. */
@Composable
internal expect fun SystemBarColors(ground: Color, isDark: Boolean)
