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

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.ui.components.RuinaBanner

data class ProgressState(
    val taskName: String = "",
    val progress: Int = 0,
    val isIndeterminate: Boolean = false,
    val filePath: String = "",
    val title: String? = null,
    val authors: String? = null,
    val format: String? = null,
)

/**
 * Something that takes long and can't be done next to anything else.
 *
 * @param showBanner only for what takes more than a few seconds: it would hardly be seen.
 */
@Composable
fun ReaderProgressOverlay(state: ProgressState, showBanner: Boolean = false) {
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = .32f)),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 32.dp).widthIn(max = 420.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 8.dp
        ) {
            Column {
                if (showBanner) RuinaBanner(Modifier.padding(start = 28.dp, top = 20.dp, end = 28.dp).fillMaxWidth().progressSemantics())
                Column(modifier = Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(text = state.taskName, style = MaterialTheme.typography.titleLarge)
                    val title = state.title?.ifBlank { null } ?: state.filePath.substringAfterLast('/')
                    if (title.isNotBlank()) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val line = Modifier.padding(top = 16.dp).fillMaxWidth()
                    if (state.isIndeterminate) {
                        // The ribbon moves as long as it goes on
                        if (!showBanner) LinearProgressIndicator(modifier = line)
                    } else {
                        val progress by animateFloatAsState((state.progress / 100f).coerceIn(0f, 1f), tween(400), label = "progress")
                        LinearProgressIndicator(progress = { progress }, modifier = line)
                    }
                }
            }
        }
    }
}
