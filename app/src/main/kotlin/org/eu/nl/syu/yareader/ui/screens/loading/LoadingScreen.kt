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

package org.eu.nl.syu.yareader.ui.screens.loading

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

object LoadingScreenDefaults {
    val ContentPadding = PaddingValues(horizontal = 28.dp, vertical = 32.dp)
    val StartupContentPadding = PaddingValues(horizontal = 24.dp, vertical = 28.dp)
    val StepContainerSize = 48.dp
    val StepIconSize = 32.dp
    val StartupStepIconSize = 32.dp
    val ReaderStepIconSize = 28.dp
    val ProgressIndicatorSize = 72.dp
    val StepRowSpacing = 18.dp
    const val InactiveStepAlpha = 0.12f
    const val StepBackgroundBaseAlpha = 0.06f
    const val StepBackgroundFillAlpha = 0.10f
    const val StepIconBaseAlpha = 0.10f
    const val StepIconFillAlpha = 0.70f
    const val StepAnimationMillis = 420
    const val ProgressAnimationMillis = 400
}

enum class LoadingProgressPresentation {
    Default,
    IndicatorOnly,
    PercentageOnly,
    IndicatorAndPercentage,
    Hidden
}

data class LoadingScreenStep<T : Any>(
    val label: String,
    val icon: ImageVector,
    val phase: T,
    val enabled: Boolean = true
)

@Composable
fun <T : Any> LoadingScreen(
    title: String,
    state: LoadingUiState<T>,
    steps: List<LoadingScreenStep<T>> = emptyList(),
    modifier: Modifier = Modifier,
    backgroundColor: Color = MaterialTheme.colorScheme.surface,
    contentPadding: PaddingValues = LoadingScreenDefaults.ContentPadding,
    stepRowSpacing: Dp = LoadingScreenDefaults.StepRowSpacing,
    progressPresentation: LoadingProgressPresentation = LoadingProgressPresentation.Default,
    progressIndicator: @Composable (() -> Unit)? = null,
    isCompletePhase: (T) -> Boolean = { state.isComplete },
    isFailedPhase: (T) -> Boolean = { state.isFailed },
    showStepBackground: Boolean = false,
    stepContainerSize: Dp = LoadingScreenDefaults.StepContainerSize,
    stepIconSize: Dp = LoadingScreenDefaults.StepIconSize,
    stepInactiveAlpha: Float = LoadingScreenDefaults.InactiveStepAlpha,
    stepBackgroundBaseAlpha: Float = LoadingScreenDefaults.StepBackgroundBaseAlpha,
    stepBackgroundFillAlpha: Float = LoadingScreenDefaults.StepBackgroundFillAlpha,
    stepIconBaseAlpha: Float = LoadingScreenDefaults.StepIconBaseAlpha,
    stepIconFillAlpha: Float = LoadingScreenDefaults.StepIconFillAlpha,
    titleStyle: TextStyle = MaterialTheme.typography.headlineMedium,
    messageStyle: TextStyle = MaterialTheme.typography.titleMedium,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    var completedStepIndex by remember(steps) { mutableIntStateOf(-1) }

    val currentIndex = state.phase.let { phase -> steps.indexOfFirst { it.phase == phase }.takeIf { it >= 0 } }
    val terminalPhase = isCompletePhase(state.phase) || isFailedPhase(state.phase)
    val lastEnabledStepIndex = steps.indexOfLast { it.enabled }
    val completedEnabledStepCount = if (completedStepIndex >= 0) {
        steps.take(completedStepIndex + 1).count { it.enabled }
    } else {
        0
    }

    LaunchedEffect(currentIndex, state.progress, terminalPhase) {
        val nextCompletedIndex = when {
            terminalPhase -> lastEnabledStepIndex
            currentIndex == null -> completedStepIndex
            state.progress >= 100 -> currentIndex
            else -> findLastEnabledStepBefore(steps, currentIndex)
        }
        if (nextCompletedIndex > completedStepIndex) {
            completedStepIndex = nextCompletedIndex
        }
    }

    val displayProgress = calculateOverallProgress(
        totalSteps = steps.count { it.enabled },
        completedStepCount = completedEnabledStepCount,
        completedStepIndex = completedStepIndex,
        currentIndex = currentIndex,
        progress = state.progress,
        terminalPhase = terminalPhase
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(stepRowSpacing)
            ) {
            Text(
                text = title,
                style = titleStyle,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Text(
                text = state.message.ifBlank { state.defaultMessage.ifBlank { "Loading" } },
                style = messageStyle,
                color = if (state.errorMessage != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center
            )

            content()

            if (steps.isNotEmpty()) {
                LoadingStepRow(
                    steps = steps,
                    currentPhase = state.phase,
                    completedStepIndex = completedStepIndex,
                    progress = state.progress,
                    isCompletePhase = isCompletePhase,
                    isFailedPhase = isFailedPhase,
                    showStepBackground = showStepBackground,
                    stepContainerSize = stepContainerSize,
                    stepIconSize = stepIconSize,
                    stepInactiveAlpha = stepInactiveAlpha,
                    stepBackgroundBaseAlpha = stepBackgroundBaseAlpha,
                    stepBackgroundFillAlpha = stepBackgroundFillAlpha,
                    stepIconBaseAlpha = stepIconBaseAlpha,
                    stepIconFillAlpha = stepIconFillAlpha
                )
            }

            LoadingProgressArea(
                progress = displayProgress,
                indeterminate = state.indeterminate,
                presentation = progressPresentation,
                progressIndicator = progressIndicator
            )

            state.errorMessage?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            }

            state.errorDetails?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun LoadingProgressArea(
    progress: Int,
    indeterminate: Boolean,
    presentation: LoadingProgressPresentation,
    progressIndicator: @Composable (() -> Unit)?
) {
    when (presentation) {
        LoadingProgressPresentation.Hidden -> Unit
        LoadingProgressPresentation.Default -> {
            if (indeterminate) {
                progressIndicator?.invoke() ?: CircularProgressIndicator()
            } else {
                DeterminateProgressText(progress)
            }
        }
        LoadingProgressPresentation.IndicatorOnly -> {
            progressIndicator?.invoke() ?: CircularProgressIndicator()
        }
        LoadingProgressPresentation.PercentageOnly -> {
            if (!indeterminate) {
                DeterminateProgressText(progress)
            }
        }
        LoadingProgressPresentation.IndicatorAndPercentage -> {
            progressIndicator?.invoke() ?: CircularProgressIndicator()
            if (!indeterminate) {
                DeterminateProgressText(progress)
            }
        }
    }
}

private fun calculateOverallProgress(
    totalSteps: Int,
    completedStepCount: Int,
    completedStepIndex: Int,
    currentIndex: Int?,
    progress: Int,
    terminalPhase: Boolean
): Int {
    if (terminalPhase) return 100
    if (totalSteps <= 0) return progress.coerceIn(0, 100)

    val clampedProgress = progress.coerceIn(0, 100)
    val completedSteps = completedStepCount.coerceIn(0, totalSteps)
    val currentStepFraction = if (
        currentIndex != null &&
        currentIndex > completedStepIndex &&
        currentIndex >= 0
    ) {
        clampedProgress / 100f
    } else {
        0f
    }

    return (((completedSteps + currentStepFraction) / totalSteps) * 100f)
        .roundToInt()
        .coerceIn(0, 100)
}

@Composable
private fun DeterminateProgressText(progress: Int) {
    val animatedProgress by animateFloatAsState(
        targetValue = (progress / 100f).coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = LoadingScreenDefaults.ProgressAnimationMillis),
        label = "loading_screen_progress"
    )
    Text(
        text = "${(animatedProgress * 100).toInt()}%",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Medium
    )
}

@Composable
private fun <T : Any> LoadingStepRow(
    steps: List<LoadingScreenStep<T>>,
    currentPhase: T?,
    completedStepIndex: Int,
    progress: Int,
    isCompletePhase: (T) -> Boolean,
    isFailedPhase: (T) -> Boolean,
    showStepBackground: Boolean,
    stepContainerSize: Dp,
    stepIconSize: Dp,
    stepInactiveAlpha: Float,
    stepBackgroundBaseAlpha: Float,
    stepBackgroundFillAlpha: Float,
    stepIconBaseAlpha: Float,
    stepIconFillAlpha: Float,
) {
    val currentIndex = currentPhase?.let { phase -> steps.indexOfFirst { it.phase == phase } }
    val terminalPhase = currentPhase != null && (isCompletePhase(currentPhase) || isFailedPhase(currentPhase))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        steps.forEachIndexed { index, step ->
            val target = when {
                !step.enabled -> 0f
                currentPhase == null -> stepInactiveAlpha
                terminalPhase -> 1f
                index <= completedStepIndex -> 1f
                currentIndex == null || currentIndex < 0 -> stepInactiveAlpha
                index == currentIndex -> (progress / 100f).coerceIn(0f, 1f)
                else -> stepInactiveAlpha
            }
            val fill by animateFloatAsState(
                targetValue = target,
                animationSpec = tween(durationMillis = LoadingScreenDefaults.StepAnimationMillis),
                label = "loading_screen_step_${step.label}"
            )
            StepIcon(
                fill = fill,
                icon = step.icon,
                label = step.label,
                disabled = !step.enabled,
                showBackground = showStepBackground,
                stepContainerSize = stepContainerSize,
                stepIconSize = stepIconSize,
                stepBackgroundBaseAlpha = stepBackgroundBaseAlpha,
                stepBackgroundFillAlpha = stepBackgroundFillAlpha,
                stepIconBaseAlpha = stepIconBaseAlpha,
                stepIconFillAlpha = stepIconFillAlpha
            )
        }
    }
}

@Composable
private fun StepIcon(
    fill: Float,
    icon: ImageVector,
    label: String,
    disabled: Boolean,
    showBackground: Boolean,
    stepContainerSize: Dp,
    stepIconSize: Dp,
    stepBackgroundBaseAlpha: Float,
    stepBackgroundFillAlpha: Float,
    stepIconBaseAlpha: Float,
    stepIconFillAlpha: Float,
) {
    Box(
        modifier = Modifier
            .size(stepContainerSize)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (showBackground) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = stepBackgroundBaseAlpha + (stepBackgroundFillAlpha * fill)))
            )
        }
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (disabled) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = stepIconBaseAlpha + (stepIconFillAlpha * fill))
            },
            modifier = Modifier.size(stepIconSize)
        )
        if (disabled) {
            androidx.compose.material3.Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                modifier = Modifier.size(stepIconSize)
            )
        }
    }
}

private fun <T : Any> findLastEnabledStepBefore(
    steps: List<LoadingScreenStep<T>>,
    currentIndex: Int
): Int {
    for (index in (currentIndex - 1).coerceAtLeast(-1) downTo 0) {
        if (steps.getOrNull(index)?.enabled == true) return index
    }
    return -1
}
