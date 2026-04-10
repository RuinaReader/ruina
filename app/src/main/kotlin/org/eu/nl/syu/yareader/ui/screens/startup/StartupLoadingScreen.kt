/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.ui.screens.startup

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingProgressPresentation
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingScreen
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingScreenDefaults
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingScreenStep
import org.eu.nl.syu.yareader.viewmodel.StartupPhase
import org.eu.nl.syu.yareader.viewmodel.StartupUiState

@Composable
fun StartupLoadingScreen(state: StartupUiState) {
    val steps = listOf(
        LoadingScreenStep("Launch", Icons.Outlined.PlayArrow, StartupPhase.ResolvingIntent),
        LoadingScreenStep("Settings", Icons.Outlined.Settings, StartupPhase.LoadingSettings),
        LoadingScreenStep("DB", Icons.Outlined.Storage, StartupPhase.BindingDatabase),
        LoadingScreenStep("Engine", Icons.Outlined.AutoFixHigh, StartupPhase.InitializingEngine),
        LoadingScreenStep("Storage", Icons.Outlined.FolderOpen, StartupPhase.ScanningStorage),
        LoadingScreenStep("UI", Icons.Outlined.ViewModule, StartupPhase.PreparingUi),
    )

    LoadingScreen(
        title = stringResource(R.string.app_name),
        message = state.message.ifBlank { "Starting up" },
        steps = steps,
        currentPhase = state.phase,
        progress = state.progress,
        indeterminate = state.indeterminate,
        errorMessage = state.errorMessage,
        backgroundColor = MaterialTheme.colorScheme.surface,
        contentPadding = LoadingScreenDefaults.StartupContentPadding,
        progressPresentation = LoadingProgressPresentation.IndicatorOnly,
        progressIndicator = { CircularProgressIndicator() },
        isFailedPhase = { it == StartupPhase.Failed },
        isCompletePhase = { it == StartupPhase.Ready },
        showStepBackground = true,
        stepContainerSize = LoadingScreenDefaults.StepContainerSize,
        stepIconSize = LoadingScreenDefaults.StartupStepIconSize
    )
}
