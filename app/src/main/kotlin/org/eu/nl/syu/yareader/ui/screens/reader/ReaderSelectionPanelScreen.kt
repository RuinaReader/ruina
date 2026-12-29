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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.extensions.ExtensionPlace
import org.eu.nl.syu.yareader.ui.components.ExtensionActionButton
import org.eu.nl.syu.yareader.ui.components.rememberExtensionActions
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * What can be done with the words that are selected. It lies on the page like a slip of the same paper.
 *
 * @param onHide makes room for what is below it; the words stay selected.
 */
@Composable
fun ReaderSelectionPanelScreen(
    onCopyToClipboard: () -> Unit,
    onShare: () -> Unit,
    onNewBookmark: () -> Unit,
    onDefine: () -> Unit,
    onOpenDictionary: () -> Unit,
    onDefinitionHistory: () -> Unit,
    onCancel: () -> Unit,
    onHide: () -> Unit,
    wholeWords: Boolean,
    onStickToWordBoundary: (Boolean) -> Unit,
    onExtensionAction: (ExtensionActionButton) -> Unit,
    modifier: Modifier = Modifier
) {
    val tools = listOf(
        Triple(Icons.Outlined.ContentCopy, Res.string.selection_copy, onCopyToClipboard),
        Triple(Icons.Outlined.BookmarkAdd, Res.string.selection_bookmark, onNewBookmark),
        Triple(Icons.Outlined.Share, Res.string.share, onShare),
        Triple(Icons.Outlined.Search, Res.string.define, onDefine),
        Triple(Icons.Outlined.Translate, Res.string.translate, onOpenDictionary),
        Triple(Icons.Outlined.History, Res.string.selection_history, onDefinitionHistory)
    )
    Surface(
        modifier = modifier.widthIn(max = 520.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 8.dp
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            for (row in tools.chunked(3)) {
                Row {
                    for ((icon, label, action) in row) {
                        SelectionTool(icon, stringResource(label), Modifier.weight(1f)) {
                            action()
                            onCancel()
                        }
                    }
                }
            }
            val extensionActions = rememberExtensionActions(ExtensionPlace.SELECTION)
            if (extensionActions.isNotEmpty()) {
                // One row, however many there are: the panel lies on the page
                BoxWithConstraints {
                    // Below the others. If there are more, a part of the next one shows that the row goes on
                    val width = if (extensionActions.size <= 3) maxWidth / 3 else maxWidth / 3.4f
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        for (button in extensionActions) {
                            SelectionTool(Icons.Outlined.Extension, button.title, Modifier.width(width), maxLines = 2) {
                                onExtensionAction(button)
                                onCancel()
                            }
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.small)
                        .toggleable(value = wholeWords, role = Role.Switch, onValueChange = onStickToWordBoundary)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(checked = wholeWords, onCheckedChange = null)
                    Text(stringResource(Res.string.selection_whole_words), style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onClick = onHide) { Icon(Icons.Outlined.ExpandMore, contentDescription = stringResource(Res.string.selection_hide_panel)) }
                IconButton(onClick = onCancel) { Icon(Icons.Outlined.Close, contentDescription = stringResource(Res.string.close)) }
            }
        }
    }
}

@Composable
private fun SelectionTool(icon: ImageVector, label: String, modifier: Modifier, maxLines: Int = 1, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}
