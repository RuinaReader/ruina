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

package org.eu.nl.syu.yareader.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.ui.screens.aboutGraph
import org.eu.nl.syu.yareader.ui.screens.onboarding.OnboardingScreen
import org.eu.nl.syu.yareader.ui.screens.settings.sync.ConnectDeviceScreen
import org.eu.nl.syu.yareader.ui.screens.settings.sync.DeviceSyncSettings
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel

fun NavGraphBuilder.settingsGraph(app: AppScreens, settingsModel: SettingsViewModel) {
    val navController = app.navController
    val parts = AndroidSettingsParts(settingsModel)

    composable(LibraryRoutes.Settings) {
        // The way back of the system has to apply the settings too. The screen goes back between its own pages by itself
        BackHandler(onBack = app::leaveSettings)
        Surface(modifier = Modifier.fillMaxSize()) {
            SettingsScreen(viewModel = settingsModel, parts = parts, showIncognitoStrip = app.hasStatusStrip, onBack = app::leaveSettings)
        }
    }

    // Pages of the settings, for a way there without the others
    composable(LibraryRoutes.HomeSettings) {
        BackHandler(onBack = app::leaveSettings)
        Surface(modifier = Modifier.fillMaxSize()) {
            HomeSettings(settingsModel, app.hasStatusStrip, onBack = app::leaveSettings)
        }
    }
    composable(LibraryRoutes.Devices) {
        BackHandler(onBack = app::leaveSettings)
        Surface(modifier = Modifier.fillMaxSize()) {
            DeviceSyncSettings(
                settingsModel, app.hasStatusStrip,
                onShowQuestions = { navController.navigate(LibraryRoutes.SyncQuestions) },
                onConnect = { navController.navigate(LibraryRoutes.ConnectDevice) },
                onBack = app::leaveSettings
            )
        }
    }
    composable(LibraryRoutes.ConnectDevice) {
        ConnectDeviceScreen(showIncognitoStrip = app.hasStatusStrip, onBack = app::back)
    }
    aboutGraph(app, BuildConfig.VERSION_NAME, BuildConfig.BUILD_TYPE.takeIf { BuildConfig.DEBUG }, onReplayIntro = app.window::replayFirstStart)

    composable(LibraryRoutes.Onboarding) {
        val context = LocalContext.current
        Surface(modifier = Modifier.fillMaxSize()) {
            OnboardingScreen(
                viewModel = settingsModel,
                isCovered = { app.window.isCovered },
                onComplete = {
                    app.window.applySettings()
                    app.back()
                },
                onRequestAllFilesAccess = context::askForAllFiles
            )
        }
    }
}

private fun Context.askForAllFiles() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    try {
        startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, "package:$packageName".toUri()))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
    }
}
