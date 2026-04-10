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

package org.eu.nl.syu.yareader.ui.screens.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import org.eu.nl.syu.yareader.viewmodel.StartupPhase
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.viewmodel.StartupViewModel
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden

@Composable
fun StartupDebugScreen(
    startupViewModel: StartupViewModel,
    showIncognitoStrip: Boolean = false,
    onNavigateBack: () -> Unit
) {
    val seqTrigger = remember { mutableStateOf(0) }

    // Drive the real startup state so the activity overlay animates, then clear it.
    LaunchedEffect(seqTrigger.value) {
        if (seqTrigger.value == 0) {
            return@LaunchedEffect
        }

        suspend fun runPhase(phase: StartupPhase, message: String, durationMs: Long) {
            val steps = 20
            val delayPerStep = (durationMs / steps).coerceAtLeast(20L)
            for (i in 0..steps) {
                val progress = (i * 100 / steps).coerceIn(0, 100)
                startupViewModel.update(
                    phase = phase,
                    message = message,
                    progress = progress
                )
                kotlinx.coroutines.delay(delayPerStep)
            }
        }

        try {
            runPhase(StartupPhase.ResolvingIntent, "Resolving launch intent", 360)
            runPhase(StartupPhase.LoadingSettings, "Loading settings", 520)
            runPhase(StartupPhase.BindingDatabase, "Binding database", 720)
            runPhase(StartupPhase.InitializingEngine, "Initializing engine", 840)
            runPhase(StartupPhase.ScanningStorage, "Scanning storage", 1100)
            runPhase(StartupPhase.PreparingUi, "Preparing UI", 400)

            startupViewModel.markReady()
        } catch (_: kotlinx.coroutines.CancellationException) {
            // cancelled when leaving the screen or restarting; ignore
        }
    }

    Surface(modifier = Modifier.fillMaxSize().statusBarPaddingIfHidden(showIncognitoStrip)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(text = "Startup Debug", modifier = Modifier.fillMaxWidth())
            HorizontalDivider()
            Text(text = "The startup overlay is rendered by the activity.")
            Button(
                onClick = {
                    startupViewModel.reset()
                    seqTrigger.value += 1
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Restart sequence")
            }
            OutlinedButton(onClick = onNavigateBack, modifier = Modifier.fillMaxWidth()) {
                Text("Back")
            }
        }
    }
}
