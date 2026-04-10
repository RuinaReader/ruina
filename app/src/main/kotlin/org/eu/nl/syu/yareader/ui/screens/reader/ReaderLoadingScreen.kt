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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingProgressPresentation
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingScreen
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingScreenDefaults
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingScreenStep
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReaderLoadingScreen(state: ReaderViewModel.ReaderLoadingUiState) {
    val steps = listOf(
        LoadingScreenStep("Resolve", Icons.Outlined.PlayArrow, ReaderViewModel.ReaderLoadingPhase.ResolvingSource),
        LoadingScreenStep("Access", Icons.Outlined.LockOpen, ReaderViewModel.ReaderLoadingPhase.CheckingAccess),
        LoadingScreenStep("Metadata", Icons.Outlined.Description, ReaderViewModel.ReaderLoadingPhase.LoadingMetadata),
        LoadingScreenStep("Engine", Icons.Outlined.AutoFixHigh, ReaderViewModel.ReaderLoadingPhase.PreparingEngine),
        LoadingScreenStep("Settings", Icons.Outlined.Settings, ReaderViewModel.ReaderLoadingPhase.ApplyingSettings),
        LoadingScreenStep("Ready", Icons.Outlined.CheckCircleOutline, ReaderViewModel.ReaderLoadingPhase.RenderingFirstPage),
    )

    LoadingScreen(
        title = stringResource(R.string.app_name),
        message = state.message.ifBlank { "Opening book" },
        steps = steps,
        currentPhase = state.phase,
        progress = state.progress,
        indeterminate = state.indeterminate,
        errorMessage = state.errorMessage,
        backgroundColor = MaterialTheme.colorScheme.surface,
        contentPadding = LoadingScreenDefaults.ContentPadding,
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
        val fileName = state.filePath.substringAfterLast('/')
        val displayTitle = state.title?.takeIf { it.isNotBlank() } ?: fileName
        if (displayTitle.isNotBlank()) {
            Text(
                text = displayTitle,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!state.authors.isNullOrBlank()) {
            Text(
                text = state.authors,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!state.format.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .background(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = CircleShape
                    )
            ) {
                Text(
                    text = state.format,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
        }
    }
}
