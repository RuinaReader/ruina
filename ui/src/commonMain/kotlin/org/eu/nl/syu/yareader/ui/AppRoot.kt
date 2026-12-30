/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.components.AppStatusBar
import org.eu.nl.syu.yareader.ui.components.AppStatusBarCoordinator
import org.eu.nl.syu.yareader.ui.components.Incognito
import org.eu.nl.syu.yareader.ui.components.LocalIncognito
import org.eu.nl.syu.yareader.ui.components.MessageDialogHost
import org.eu.nl.syu.yareader.ui.components.book.ribbonScale
import org.eu.nl.syu.yareader.ui.platform.hasMouse
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderRoute
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.RuinaTheme

private val SLIDE = tween<IntOffset>(durationMillis = 220)
private val FADE = tween<Float>(durationMillis = 120)

/** The shelf stays in sight until the book is in front of it. */
private val BELOW_A_BOOK = tween<Float>(durationMillis = 1, delayMillis = 700)

/**
 * What is around all screens: the colours, the strip at the top, the way from one screen to the next, and dialogs.
 *
 * @param bookTint the colours of the book that was open last
 * @param onSetIncognito the user has turned the incognito mode on or off
 * @param beside what stays beside the screens
 * @param overlays what covers the screens
 * @param screens must stay the same: with another one all screens are made again
 */
@Composable
fun AppRoot(
    navController: NavHostController,
    startDestination: String,
    settings: SRProperties,
    bookTint: BookTint?,
    onSetIncognito: (Boolean) -> Unit,
    beside: @Composable () -> Unit = {},
    overlays: @Composable () -> Unit,
    screens: NavGraphBuilder.() -> Unit,
) {
    val isIncognito = settings.getBool(PropNames.App.INCOGNITO_MODE, false)
    val isEyeEverywhere = settings.getBool(PropNames.App.INCOGNITO_EYE_EVERYWHERE, true)
    val isEyeAlwaysThere = settings.getBool(PropNames.App.INCOGNITO_EYE_ALWAYS, false)
    val isIncognitoGray = settings.getBool(PropNames.App.INCOGNITO_GRAY, true)
    val setIncognito by rememberUpdatedState(onSetIncognito)
    val incognito = remember(isIncognito, isEyeEverywhere, isEyeAlwaysThere, isIncognitoGray) {
        Incognito(isIncognito, isEyeEverywhere, isEyeAlwaysThere, isIncognitoGray) { setIncognito(it) }
    }
    val bookmarkWidth = SettingsManager.BookmarkWidth.fromCode(settings.getProperty(PropNames.App.BOOKMARK_WIDTH))
    SideEffect { ribbonScale = bookmarkWidth.scale }
    val themeName = settings.getProperty(PropNames.App.THEME)
    RuinaTheme(
        themeMode = SettingsManager.Theme.entries.find { it.name == themeName } ?: SettingsManager.Theme.DAYNIGHT,
        themeColorCode = settings.getProperty(PropNames.App.THEME_COLOR) ?: SettingsManager.ThemeColor.BOOK.code,
        customSeedHex = settings.getProperty(PropNames.App.CUSTOM_SEED_COLOR) ?: "FF000000",
        bookTint = bookTint,
        appIcon = LocalAppIcon.current,
        marbleCode = settings.getProperty(PropNames.App.MARBLE) ?: SettingsManager.MARBLE_APP
    ) { CompositionLocalProvider(LocalIncognito provides incognito) {
        val statusItems by AppStatusBarCoordinator.items.collectAsState()
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            // Each screen makes room for the bars of the system by itself
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { if (statusItems.isNotEmpty()) AppStatusBar(statusItems, modifier = Modifier.fillMaxWidth()) }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                Row(modifier = Modifier.fillMaxSize()) {
                    beside()
                    NavHost(
                        navController = navController,
                        startDestination = startDestination,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        // A whole window that slides away is a lot of movement on a large screen
                        enterTransition = { if (hasMouse) fadeIn(FADE) else slideInHorizontally(SLIDE) { width -> width } },
                        exitTransition = { if (hasMouse) fadeOut(if (targetState.destination.hasRoute<ReaderRoute>()) BELOW_A_BOOK else FADE) else slideOutHorizontally(SLIDE) { width -> -width } },
                        popEnterTransition = { if (hasMouse) fadeIn(FADE) else slideInHorizontally(SLIDE) { width -> -width } },
                        popExitTransition = { if (hasMouse) fadeOut(FADE) else slideOutHorizontally(SLIDE) { width -> width } },
                        sizeTransform = { null },
                        builder = screens
                    )
                }
                MessageDialogHost()
                overlays()
            }
        }
    } }
}
