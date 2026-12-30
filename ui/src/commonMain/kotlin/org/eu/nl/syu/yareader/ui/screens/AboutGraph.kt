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

package org.eu.nl.syu.yareader.ui.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.savedstate.read
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.ui.screens.licenses.LicenseDetailScreen

/**
 * @param buildType only if it isn't the one for everybody
 * @param onReplayIntro null where there is no intro
 */
fun NavGraphBuilder.aboutGraph(app: AppScreens, version: String, buildType: String? = null, onReplayIntro: (() -> Unit)?) {
    val navController = app.navController

    composable(LibraryRoutes.About) {
        Surface(modifier = Modifier.fillMaxSize()) {
            AboutScreen(
                version = version,
                buildType = buildType,
                showIncognitoStrip = app.hasStatusStrip,
                onNavigateBack = { app.backOr(LibraryRoutes.Library) },
                onReplayIntro = onReplayIntro,
                onOpenOpenSourceLicenses = { navController.navigate(LibraryRoutes.OpenSourceLicenses) }
            )
        }
    }
    composable(LibraryRoutes.OpenSourceLicenses) {
        Surface(modifier = Modifier.fillMaxSize()) {
            OpenSourceLicensesScreen(
                showIncognitoStrip = app.hasStatusStrip,
                onNavigateBack = { app.backOr(LibraryRoutes.About) },
                onComponentSelected = { id -> navController.navigate("${LibraryRoutes.OpenSourceLicenses}/$id") }
            )
        }
    }
    composable("${LibraryRoutes.OpenSourceLicenses}/{componentId}") { entry ->
        val id = entry.arguments?.read { getStringOrNull("componentId") }
        val license = AppServices.current.licenses.firstOrNull { it.id == id }
        if (license != null) LicenseDetailScreen(license = license, onNavigateBack = app::back)
        else LaunchedEffect(Unit) { app.back() }
    }
}
