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

package org.eu.nl.syu.yareader.ui.screens.startup

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.viewmodel.StartupUiState
import org.jetbrains.compose.resources.stringResource

/**
 * What stands still while the app starts: usually hidden behind the opening book, and seen when
 * animations are off, after a rotation, or when starting failed.
 *
 * @param showBook the closed book of the launch window; without it the screen stays plain.
 */
@Composable
fun StartupLoadingScreen(
    state: StartupUiState,
    showBook: Boolean,
    onRetry: () -> Unit,
    onExitRequested: () -> Unit
) {
    val desk = if (showBook || state.isFailed) colorResource(R.color.startup_desk) else MaterialTheme.colorScheme.background
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(desk)
            // What lies behind it isn't ready to be used
            .pointerInput(Unit) {},
        contentAlignment = Alignment.Center
    ) {
        if (state.isFailed) {
            StartupFailedMessage(state.errorMessage, onRetry, onExitRequested)
        } else if (showBook) {
            Image(
                painter = painterResource(R.drawable.startup_cover),
                contentDescription = stringResource(Res.string.loading),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.size(
                    dimensionResource(R.dimen.startup_book_width), dimensionResource(R.dimen.startup_book_height)
                )
            )
        } else {
            var isSlow by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                delay(700)
                isSlow = true
            }
            if (isSlow) CircularProgressIndicator()
        }
    }
}

@Composable
private fun StartupFailedMessage(details: String?, onRetry: () -> Unit, onExitRequested: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .padding(24.dp)
            .widthIn(max = 460.dp)
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(Res.string.startup_failed_title),
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = Literata
            )
            Text(text = stringResource(Res.string.startup_failed_message), style = MaterialTheme.typography.bodyLarge)
            if (!details.isNullOrBlank()) {
                Text(
                    text = details,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = onRetry) { Text(stringResource(Res.string.startup_retry)) }
                TextButton(onClick = onExitRequested) { Text(stringResource(Res.string.action_exit)) }
            }
        }
    }
}
