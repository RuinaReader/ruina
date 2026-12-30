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

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.components.book.FlatBook
import org.eu.nl.syu.yareader.ui.components.message
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** After how many ms those who wait are told that it takes longer, also in the opening book. */
const val SLOW_AFTER = 5_000L
const val VERY_SLOW_AFTER = 20_000L

/**
 * What lies behind the opening book. It is seen when animations are off, when the book is opened again
 * after a rotation, and when it can't be opened.
 *
 * @param look the outside of the book, if it is known.
 * @param onBack leaves a book that could not be opened.
 */
@Composable
fun ReaderLoadingScreen(
    state: ReaderViewModel.ReaderLoadingUiState,
    look: BookLook?,
    onBack: () -> Unit,
    delayContent: Boolean = true,
) {
    // Usually it is over at once: only say something when it takes long
    var isSlow by remember { mutableStateOf(!delayContent) }
    if (delayContent) {
        LaunchedEffect(Unit) {
            delay(900)
            isSlow = true
        }
    }
    if (!isSlow && !state.isFailed) {
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        Box(
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (look != null && with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() } >= 480.dp) {
                    FlatBook(look, readFraction = null, modifier = Modifier.width(150.dp))
                    Box(modifier = Modifier.height(32.dp))
                }
                val heading = state.title?.ifBlank { null }
                    ?: if (state.isFailed) BookAddress.parse(state.filePath).fileName.ifEmpty { null } else stringResource(Res.string.loading)
                heading?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                state.authors?.ifBlank { null }?.let {
                    Text(
                        text = it,
                        modifier = Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.isFailed) LoadingFailure(state, onBack) else LoadingProgress(state)
            }
        }
    }
}

@Composable
private fun LoadingProgress(state: ReaderViewModel.ReaderLoadingUiState) {
    // The engine reports in jumps
    val progress by animateFloatAsState(state.progress / 100f, tween(400), label = "loading")
    val line = Modifier.padding(top = 28.dp).width(220.dp)
    if (state.indeterminate) LinearProgressIndicator(modifier = line) else LinearProgressIndicator(progress = { progress }, modifier = line)
    // Whoever has to wait wants to know that something is still happening
    var note by remember { mutableStateOf<StringResource?>(null) }
    LaunchedEffect(Unit) {
        delay(SLOW_AFTER)
        note = Res.string.book_opening_slow
        delay(VERY_SLOW_AFTER - SLOW_AFTER)
        note = Res.string.book_opening_very_slow
    }
    // Keeps its place from the start, so that nothing moves when it appears
    Crossfade(note, modifier = Modifier.padding(top = 18.dp).heightIn(min = 44.dp).semantics { liveRegion = LiveRegionMode.Polite }, label = "note") {
        Text(
            text = it?.let { text -> stringResource(text) }.orEmpty(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun LoadingFailure(state: ReaderViewModel.ReaderLoadingUiState, onBack: () -> Unit) {
    val encryption = state.encryption
    Text(
        text = stringResource(if (encryption == null) Res.string.book_opening_failed else Res.string.encrypted_book_title),
        modifier = Modifier.padding(top = 28.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center
    )
    Text(
        text = encryption?.message() ?: stringResource(Res.string.book_opening_failed_hint),
        modifier = Modifier.padding(top = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center
    )
    // For a report; the message above it only repeats the address of the file
    (state.errorDetails ?: state.errorMessage)?.takeIf { encryption == null }?.let {
        Text(
            text = it,
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
    }
    Button(onClick = onBack, modifier = Modifier.padding(top = 24.dp), shape = MaterialTheme.shapes.small) {
        Text(stringResource(Res.string.back))
    }
}
