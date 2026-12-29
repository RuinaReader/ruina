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

package org.eu.nl.syu.yareader.ui.screens.debug

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.viewmodel.LibraryNavigationViewModel
import org.eu.nl.syu.yareader.viewmodel.StartupViewModel

/** Only debug builds have a way there. */
fun NavGraphBuilder.debugGraph(app: AppScreens, launch: LibraryNavigationViewModel, startup: StartupViewModel) {
    val navController = app.navController

    composable(LibraryRoutes.Debug) {
        Surface(modifier = Modifier.fillMaxSize()) {
            DebugHomeScreen(
                showIncognitoStrip = app.hasStatusStrip,
                onNavigateToNavigation = { navController.navigate(LibraryRoutes.DebugNavigation) },
                onNavigateToProgress = { navController.navigate(LibraryRoutes.DebugProgress) },
                onNavigateToStartup = { navController.navigate(LibraryRoutes.DebugStartup) },
                onNavigateToOnboarding = { navController.navigate(LibraryRoutes.Onboarding) },
                onNavigateToBook = { navController.navigate(LibraryRoutes.DebugBook) }
            )
        }
    }
    composable(LibraryRoutes.DebugNavigation) {
        NavigationDebugScreen(
            launchSource = launch.launchSource.name,
            returnTarget = launch.returnTarget.name,
            readerSessionId = launch.readerSessionId,
            showIncognitoStrip = app.hasStatusStrip,
            onNavigateBack = app::back
        )
    }
    composable(LibraryRoutes.DebugProgress) {
        ProgressDebugScreen(showIncognitoStrip = app.hasStatusStrip, onNavigateBack = app::back)
    }
    composable(LibraryRoutes.DebugStartup) {
        StartupDebugScreen(startupViewModel = startup, showIncognitoStrip = app.hasStatusStrip, onNavigateBack = app::back)
    }
    composable(LibraryRoutes.DebugBook) {
        DebugBookInfoScreen(showIncognitoStrip = app.hasStatusStrip, onNavigateBack = app::back)
    }
}
