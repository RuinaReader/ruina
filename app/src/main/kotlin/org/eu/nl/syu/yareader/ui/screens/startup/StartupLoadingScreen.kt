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

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.ViewModule
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.viewmodel.StartupPhase
import org.eu.nl.syu.yareader.viewmodel.StartupUiState

@Composable
fun StartupLoadingScreen(state: StartupUiState) {
    val steps = listOf(
        StartupStep("Launch", Icons.Outlined.PlayArrow, StartupPhase.ResolvingIntent),
        StartupStep("Settings", Icons.Outlined.Settings, StartupPhase.LoadingSettings),
        StartupStep("DB", Icons.Outlined.Storage, StartupPhase.BindingDatabase),
        StartupStep("Engine", Icons.Outlined.AutoFixHigh, StartupPhase.InitializingEngine),
        StartupStep("Storage", Icons.Outlined.FolderOpen, StartupPhase.ScanningStorage),
        StartupStep("UI", Icons.Outlined.ViewModule, StartupPhase.PreparingUi),
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                MaterialTheme.colorScheme.surface
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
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
                text = state.message.ifBlank { "Starting up" },
                style = MaterialTheme.typography.titleMedium,
                color = if (state.isFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                steps.forEach { step ->
                    val stepState = rememberStepState(state, step)
                    StepIcon(fill = stepState.fill, icon = step.icon, label = step.label)
                }
            }

            if (!state.isFailed) {
                CircularProgressIndicator()
            }

            if (state.errorMessage != null) {
                Text(
                    text = state.errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun rememberStepState(state: StartupUiState, step: StartupStep): StepState {
    val target = when {
        state.phase == StartupPhase.Failed -> if (step.phase.ordinal <= state.phase.ordinal) 1f else 0.12f
        state.phase.ordinal > step.phase.ordinal -> 1f
        state.phase == step.phase -> (state.progress / 100f).coerceIn(0f, 1f)
        else -> 0.12f
    }
    val fill by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 420),
        label = "startup_step_fill_${step.label}"
    )
    return StepState(fill)
}

@Composable
private fun StepIcon(fill: Float, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.06f + (0.10f * fill)))
        )
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f + (0.70f * fill)),
            modifier = Modifier.size(32.dp)
        )
    }
}

private data class StartupStep(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val phase: StartupPhase
)

private data class StepState(val fill: Float)
