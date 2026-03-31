/*
 * book reader based on crengine-ng
 * Copyright (C) 2025 by Aleksey Chernov <valexlin@gmail.com>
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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R

@Composable
fun ReaderSelectionPanelScreen(
    onCopyToClipboard: () -> Unit,
    onShare: () -> Unit,
    onNewBookmark: () -> Unit,
    onDefine: () -> Unit,
    onOpenDictionary: () -> Unit,
    onDefinitionHistory: () -> Unit,
    onCancel: () -> Unit,
    onStickToWordBoundary: (Boolean) -> Unit,
    alpha: Float = 1.0f
) {
    val stickToWordBoundary = remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = alpha)),
        color = MaterialTheme.colorScheme.surface.copy(alpha = alpha),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 16.dp),
        tonalElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Action buttons grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    SelectionActionButton(
                        icon = Icons.Default.ContentCopy,
                        label = stringResource(R.string.copy_to_clipboard),
                        onClick = {
                            onCopyToClipboard()
                            onCancel()
                        }
                    )
                }
                item {
                    SelectionActionButton(
                        icon = Icons.Default.Share,
                        label = stringResource(R.string.share),
                        onClick = {
                            onShare()
                            onCancel()
                        }
                    )
                }
                item {
                    SelectionActionButton(
                        icon = Icons.Default.BookmarkAdd,
                        label = stringResource(R.string.add_bookmark_to_page),
                        onClick = {
                            onNewBookmark()
                            onCancel()
                        }
                    )
                }
                item {
                    SelectionActionButton(
                        icon = Icons.Default.Search,
                        label = stringResource(R.string.define),
                        onClick = {
                            onDefine()
                            onCancel()
                        }
                    )
                }
                item {
                    SelectionActionButton(
                        icon = Icons.AutoMirrored.Filled.LibraryBooks,
                        label = stringResource(R.string.translate),
                        onClick = {
                            onOpenDictionary()
                            onCancel()
                        }
                    )
                }
                item {
                    SelectionActionButton(
                        icon = Icons.Default.History,
                        label = stringResource(R.string.definition_history),
                        onClick = {
                            onDefinitionHistory()
                            onCancel()
                        }
                    )
                }
                item {
                    SelectionActionButton(
                        icon = Icons.Default.Close,
                        label = stringResource(R.string.close),
                        onClick = onCancel
                    )
                }
            }

            // Stick to word boundary toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.stick_to_word_boundaries),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Switch(
                    checked = stickToWordBoundary.value,
                    onCheckedChange = { checked ->
                        stickToWordBoundary.value = checked
                        onStickToWordBoundary(checked)
                    }
                )
            }
        }
    }
}

@Composable
private fun SelectionActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.elevatedButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 4.dp),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
