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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.reader.ReaderTtsUiState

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
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.action_read_aloud),
            style = MaterialTheme.typography.headlineSmall
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = onPlayPause, modifier = Modifier.weight(1f)) {
                Text(
                    text = if (state.isSpeaking) {
                        stringResource(R.string.pause_reading)
                    } else {
                        stringResource(R.string.start_reading)
                    }
                )
            }
            OutlinedButton(onClick = onPrev, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.back_to_previous))
            }
            OutlinedButton(onClick = onNext, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.skip_to_next))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onOpenOptions, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.open_options))
            }
            OutlinedButton(onClick = onStopAndClose, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.stop_and_close))
            }
        }

        Text(
            text = stringResource(R.string.volume_arg, volumePercent),
            style = MaterialTheme.typography.bodyMedium
        )
        Slider(
            value = safeVolume.toFloat(),
            onValueChange = { onSetVolume(it.roundToInt().coerceIn(0, safeMaxVolume)) },
            valueRange = 0f..safeMaxVolume.toFloat()
        )

        Text(
            text = stringResource(R.string.rate_arg, safeSpeechRate),
            style = MaterialTheme.typography.bodyMedium
        )
        Slider(
            value = safeSpeechRate,
            onValueChange = { onSetSpeechRate(it.coerceIn(0.3f, 3.5f)) },
            valueRange = 0.3f..3.5f
        )
    }
}
