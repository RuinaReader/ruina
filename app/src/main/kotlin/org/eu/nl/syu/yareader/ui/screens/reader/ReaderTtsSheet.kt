/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.reader.ReaderTtsUiState
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun ReaderTtsSheet(
    state: ReaderTtsUiState,
    onPlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSetVolume: (Int) -> Unit,
    onSetSpeechRate: (Float) -> Unit,
    onOpenOptions: () -> Unit,
    onStopAndClose: () -> Unit
) {
    val safeMaxVolume = state.maxVolume.coerceAtLeast(1)
    val safeVolume = state.volume.coerceIn(0, safeMaxVolume)
    val safeSpeechRate = state.speechRate.coerceIn(0.3f, 3.5f)
    val volumePercent = (100f * safeVolume / safeMaxVolume).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onPrev, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.SkipPrevious, stringResource(Res.string.back_to_previous), Modifier.size(34.dp))
            }
            FilledIconButton(onClick = onPlayPause, modifier = Modifier.size(84.dp)) {
                Icon(
                    if (state.isSpeaking) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    stringResource(if (state.isSpeaking) Res.string.pause_reading else Res.string.start_reading),
                    Modifier.size(44.dp)
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.SkipNext, stringResource(Res.string.skip_to_next), Modifier.size(34.dp))
            }
        }

        SliderRow(Icons.AutoMirrored.Outlined.VolumeUp, stringResource(Res.string.volume_arg, volumePercent)) {
            Slider(
                value = safeVolume.toFloat(),
                onValueChange = { onSetVolume(it.roundToInt().coerceIn(0, safeMaxVolume)) },
                valueRange = 0f..safeMaxVolume.toFloat()
            )
        }
        SliderRow(Icons.Outlined.Speed, stringResource(Res.string.rate_arg, "%.2f".format(safeSpeechRate))) {
            Slider(
                value = safeSpeechRate,
                onValueChange = { onSetSpeechRate(it.coerceIn(0.3f, 3.5f)) },
                valueRange = 0.3f..3.5f
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onOpenOptions) { Text(stringResource(Res.string.open_options)) }
            TextButton(onClick = onStopAndClose) { Text(stringResource(Res.string.stop_and_close)) }
        }
    }
}

@Composable
private fun SliderRow(icon: ImageVector, label: String, slider: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            slider()
        }
    }
}
