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

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingProgressPresentation
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingScreen
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingScreenDefaults
import org.eu.nl.syu.yareader.ui.screens.loading.startupLoadingSteps
import org.eu.nl.syu.yareader.viewmodel.StartupPhase
import org.eu.nl.syu.yareader.viewmodel.StartupUiState

@Composable
fun StartupLoadingScreen(state: StartupUiState) {
    LoadingScreen(
        title = stringResource(R.string.app_name),
        state = state,
        steps = startupLoadingSteps(),
        progressPresentation = LoadingProgressPresentation.IndicatorOnly,
        isCompletePhase = { it == StartupPhase.Ready },
        isFailedPhase = { it == StartupPhase.Failed },
        showStepBackground = true,
        stepIconSize = LoadingScreenDefaults.StartupStepIconSize,
        contentPadding = LoadingScreenDefaults.StartupContentPadding
    )
}
