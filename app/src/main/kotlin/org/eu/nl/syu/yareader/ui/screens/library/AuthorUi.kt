/*
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import java.util.Locale

/**
 * Composable for editing authors with chips
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuthorEditorCard(
    authors: Set<String>,
    availableAuthors: Set<String> = emptySet(),
    onAuthorsChanged: (Set<String>) -> Unit,
    maxVisibleAuthors: Int = 5
) {
    var showAllAuthors by remember { mutableStateOf(false) }
    var newAuthorInput by remember { mutableStateOf("") }
    
    val sortedAuthors = remember(authors) { authors.sortedBy { it.lowercase(Locale.getDefault()) } }
    val displayedAuthors = if (showAllAuthors) sortedAuthors else sortedAuthors.take(maxVisibleAuthors)
    val hasMoreAuthors = sortedAuthors.size > maxVisibleAuthors
    
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                displayedAuthors.forEach { author ->
                    FilterChip(
                        selected = true,
                        onClick = {
                            onAuthorsChanged(authors.filterNot { it == author }.toSet())
                        },
                        label = { Text(author) },
                        trailingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.close),
                                modifier = Modifier.then(Modifier)
                            )
                        }
                    )
                }
                
                if (hasMoreAuthors && !showAllAuthors) {
                    FilterChip(
                        selected = false,
                        onClick = { showAllAuthors = true },
                        label = { Text("+${sortedAuthors.size - maxVisibleAuthors}") }
                    )
                }
                
                if (showAllAuthors && hasMoreAuthors) {
                    FilterChip(
                        selected = false,
                        onClick = { showAllAuthors = false },
                        label = { Text(stringResource(R.string.show_less)) }
                    )
                }
            }
            
            // Input field for new author
            OutlinedTextField(
                value = newAuthorInput,
                onValueChange = { newAuthorInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.add_author)) },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            if (newAuthorInput.trim().isNotEmpty()) {
                                onAuthorsChanged(authors + newAuthorInput.trim())
                                newAuthorInput = ""
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = stringResource(R.string.add)
                        )
                    }
                },
                singleLine = true
            )
            
            // Show available authors from other books if provided
            if (availableAuthors.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.suggested_authors),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableAuthors
                        .filterNot { it in authors }
                        .sortedBy { it.lowercase(Locale.getDefault()) }
                        .take(10)
                        .forEach { author ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onAuthorsChanged(authors + author)
                                },
                                label = { Text(author) }
                            )
                        }
                }
            }
        }
    }
}
