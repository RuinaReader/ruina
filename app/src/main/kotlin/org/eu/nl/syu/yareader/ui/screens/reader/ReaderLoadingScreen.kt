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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingProgressPresentation
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingScreen
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingScreenDefaults
import org.eu.nl.syu.yareader.ui.screens.loading.readerLoadingSteps
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReaderLoadingScreen(state: ReaderViewModel.ReaderLoadingUiState) {
    LoadingScreen(
        title = stringResource(R.string.app_name),
        state = state,
        steps = readerLoadingSteps(),
        progressPresentation = when {
            state.indeterminate -> LoadingProgressPresentation.IndicatorOnly
            else -> LoadingProgressPresentation.PercentageOnly
        },
        progressIndicator = {
            CircularWavyProgressIndicator(
                modifier = Modifier.size(LoadingScreenDefaults.ProgressIndicatorSize),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
            )
        },
        isCompletePhase = { it == ReaderViewModel.ReaderLoadingPhase.Ready },
        isFailedPhase = { it == ReaderViewModel.ReaderLoadingPhase.Failed },
        showStepBackground = false,
        stepIconSize = LoadingScreenDefaults.ReaderStepIconSize
    ) {
        ReaderLoadingMetadata(
            filePath = state.filePath,
            title = state.title,
            authors = state.authors,
            format = state.format
        )
    }
}
