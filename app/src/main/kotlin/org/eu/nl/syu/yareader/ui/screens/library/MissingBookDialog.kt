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

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.R

@Composable
fun MissingBookDialog(
    book: BookInfo,
    candidateBooks: List<BookInfo>,
    onDismiss: () -> Unit,
    onPortBookData: (BookInfo) -> Unit
) {
    var selectedTargetId by remember(book.id, candidateBooks) {
        mutableStateOf<Long?>(candidateBooks.firstOrNull { it.id != book.id }?.id)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(imageVector = Icons.Default.WarningAmber, contentDescription = null)
        },
        title = { Text(text = stringResource(R.string.file_is_missing_it_may_have_been_deleted)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = stringResource(R.string.missing_book_dialog_message))
                Text(text = stringResource(R.string.missing_book_dialog_port_hint))
                LazyColumn(
                    modifier = Modifier.heightIn(max = 280.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(candidateBooks.filter { it.id != book.id && !it.isGhostBook }, key = { it.id ?: it.fileInfo.pathNameWA.orEmpty() }) { candidate ->
                        val selected = candidate.id == selectedTargetId
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedTargetId = candidate.id }
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = selected, onClick = { selectedTargetId = candidate.id })
                                Column(modifier = Modifier.padding(start = 8.dp)) {
                                    Text(text = candidate.title ?: candidate.fileInfo.fileName ?: "Unknown title")
                                    Text(
                                        text = candidate.authorsToString(", "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (candidate.isGhostBook) {
                                        Text(
                                            text = stringResource(R.string.file_is_missing_it_may_have_been_deleted),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val selected = candidateBooks.firstOrNull { it.id == selectedTargetId }
                    if (selected != null) {
                        onPortBookData(selected)
                    }
                },
                enabled = selectedTargetId != null
            ) {
                Text(text = stringResource(R.string.missing_book_dialog_port_action))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel))
            }
        }
    )
}
