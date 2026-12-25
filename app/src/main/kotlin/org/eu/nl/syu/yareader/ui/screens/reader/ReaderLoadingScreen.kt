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

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingProgressPresentation
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingScreen
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel

@Composable
fun ReaderLoadingScreen(state: ReaderViewModel.ReaderLoadingUiState) {
    // Usually the opening book covers this, or it is over at once: only say something when it takes long
    var isSlow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(900)
        isSlow = true
    }
    if (!isSlow && !state.isFailed) {
        Surface(modifier = Modifier.fillMaxSize()) {}
        return
    }
    LoadingScreen(
        title = stringResource(R.string.app_name),
        state = state,
        steps = emptyList(),
        progressPresentation = if (state.isFailed) {
            LoadingProgressPresentation.Hidden
        } else {
            LoadingProgressPresentation.IndicatorOnly
        }
    ) {
        ReaderLoadingMetadata(
            filePath = state.filePath,
            title = state.title,
            authors = state.authors,
            format = state.format
        )
    }
}
