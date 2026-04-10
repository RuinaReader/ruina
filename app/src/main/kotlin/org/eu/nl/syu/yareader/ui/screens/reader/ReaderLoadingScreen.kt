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

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReaderLoadingScreen(state: ReaderViewModel.ReaderLoadingUiState) {
    val steps = listOf(
        LoadingStep("Resolve", Icons.Outlined.PlayArrow, ReaderViewModel.ReaderLoadingPhase.ResolvingSource),
        LoadingStep("Access", Icons.Outlined.LockOpen, ReaderViewModel.ReaderLoadingPhase.CheckingAccess),
        LoadingStep("Metadata", Icons.Outlined.Description, ReaderViewModel.ReaderLoadingPhase.LoadingMetadata),
        LoadingStep("Engine", Icons.Outlined.AutoFixHigh, ReaderViewModel.ReaderLoadingPhase.PreparingEngine),
        LoadingStep("Settings", Icons.Outlined.Settings, ReaderViewModel.ReaderLoadingPhase.ApplyingSettings),
        LoadingStep("Ready", Icons.Outlined.CheckCircleOutline, ReaderViewModel.ReaderLoadingPhase.RenderingFirstPage),
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Text(
                text = state.message.ifBlank { "Opening book" },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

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

            StepRow(steps = steps, state = state)

            if (state.indeterminate) {
                CircularWavyProgressIndicator(
                    modifier = Modifier.size(72.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                )
            } else {
                val animatedProgress by animateFloatAsState(
                    targetValue = (state.progress / 100f).coerceIn(0f, 1f),
                    animationSpec = tween(durationMillis = 400),
                    label = "reader_loading_progress"
                )
                Text(
                    text = "${(animatedProgress * 100).toInt()}%",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }

            state.errorMessage?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun StepRow(steps: List<LoadingStep>, state: ReaderViewModel.ReaderLoadingUiState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEach { step ->
            val fillTarget = when {
                state.phase == ReaderViewModel.ReaderLoadingPhase.Failed -> if (step.phase.ordinal <= state.phase.ordinal) 1f else 0.12f
                state.phase == ReaderViewModel.ReaderLoadingPhase.Ready -> 1f
                state.phase.ordinal > step.phase.ordinal -> 1f
                state.phase == step.phase -> (state.progress / 100f).coerceIn(0f, 1f)
                else -> 0.12f
            }
            val fill by animateFloatAsState(
                targetValue = fillTarget,
                animationSpec = tween(durationMillis = 420),
                label = "reader_loading_step_${step.label}"
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = step.icon,
                    contentDescription = step.label,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f + (0.70f * fill)),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

private data class LoadingStep(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val phase: ReaderViewModel.ReaderLoadingPhase
)
