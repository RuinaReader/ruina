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

import android.content.Context
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.genrescollection.GenreRecord
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.Handbook
import java.util.Locale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

data class GenreBrowserChipUi(
    val id: Long,
    val label: String
)

data class GenreBrowserSectionUi(
    val title: String,
    val chips: List<GenreBrowserChipUi>
)

fun buildGenreBrowserSections(
    context: Context,
    searchQuery: String = "",
    referencedGenreIds: Set<Long> = emptySet(),
    onlyReferencedGenres: Boolean = false,
    unsupportedGenres: List<Handbook.HandbookItem> = emptyList()
): List<GenreBrowserSectionUi> {
    val query = searchQuery.trim().lowercase(Locale.getDefault())
    val genresCollection = GenresCollection.getInstance(context)
    val sections = ArrayList<GenreBrowserSectionUi>()

    for (group in genresCollection.collection.values) {
        val chips = flattenGenres(group).mapNotNull { genre ->
            if (onlyReferencedGenres && genre.id.toLong() !in referencedGenreIds) {
                return@mapNotNull null
            }
            if (query.isNotEmpty() && !genreMatchesQuery(genre, query, group.name)) {
                return@mapNotNull null
            }
            GenreBrowserChipUi(genre.id.toLong(), genre.name)
        }
        if (chips.isNotEmpty()) {
            sections.add(GenreBrowserSectionUi(group.name, chips))
        }
    }

    val unsupportedBase = DBService.UnsupportedGenreIdBase
    val filteredUnsupported = unsupportedGenres
        .asSequence()
        .sortedBy { it.name.lowercase(Locale.getDefault()) }
        .mapNotNull { item ->
            val id = unsupportedBase + item.id
            if (onlyReferencedGenres && id !in referencedGenreIds) {
                return@mapNotNull null
            }
            if (query.isNotEmpty() && !item.name.lowercase(Locale.getDefault()).contains(query)) {
                return@mapNotNull null
            }
            GenreBrowserChipUi(id, item.name)
        }
        .toList()

    if (filteredUnsupported.isNotEmpty()) {
        sections.add(GenreBrowserSectionUi(context.getString(R.string.unsupported_genres), filteredUnsupported))
    }

    return sections
}

@Composable
fun rememberGenresCollectionAsync(context: Context): State<GenresCollection?> {
    return produceState<GenresCollection?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) {
            GenresCollection.getInstance(context)
        }
    }
}

@Composable
fun rememberGenreBrowserSectionsAsync(
    context: Context,
    searchQuery: String = "",
    referencedGenreIds: Set<Long> = emptySet(),
    onlyReferencedGenres: Boolean = false,
    unsupportedGenres: List<Handbook.HandbookItem> = emptyList()
): State<List<GenreBrowserSectionUi>?> {
    return produceState<List<GenreBrowserSectionUi>?>(
        initialValue = null,
        context,
        searchQuery,
        referencedGenreIds,
        onlyReferencedGenres,
        unsupportedGenres
    ) {
        value = withContext(Dispatchers.IO) {
            buildGenreBrowserSections(
                context = context,
                searchQuery = searchQuery,
                referencedGenreIds = referencedGenreIds,
                onlyReferencedGenres = onlyReferencedGenres,
                unsupportedGenres = unsupportedGenres
            )
        }
    }
}

private fun flattenGenres(root: GenreRecord): List<GenreRecord> {
    val result = ArrayList<GenreRecord>()
    fun walk(node: GenreRecord) {
        result.add(node)
        node.childs.forEach { walk(it) }
    }
    root.childs.forEach { walk(it) }
    return result
}

private fun genreMatchesQuery(genre: GenreRecord, query: String, groupName: String): Boolean {
    val genreName = genre.name.lowercase(Locale.getDefault())
    val genreCode = genre.code.lowercase(Locale.getDefault())
    val group = groupName.lowercase(Locale.getDefault())
    return genreName.contains(query) || genreCode.contains(query) || group.contains(query)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenreSectionCard(
    section: GenreBrowserSectionUi,
    selectedGenreIds: Set<Long>,
    onGenreClick: (GenreBrowserChipUi) -> Unit,
    modifier: Modifier = Modifier,
    chipEnabled: Boolean = true
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = section.title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                section.chips.forEach { chip ->
                    GenreChip(
                        label = chip.label,
                        selected = chip.id in selectedGenreIds,
                        onClick = { onGenreClick(chip) },
                        enabled = chipEnabled
                    )
                }
            }
        }
    }
}

@Composable
fun GenreChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        modifier = modifier,
        enabled = enabled
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun GenrePickerDialog(
    sections: List<GenreBrowserSectionUi>,
    selectedGenreIds: Set<Long>,
    onGenrePicked: (GenreBrowserChipUi) -> Unit,
    onCustomGenreAdded: (String) -> Unit,
    onDismiss: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    edgeToEdge: Boolean = false
) {
    var query by remember { mutableStateOf("") }
    var customGenre by remember { mutableStateOf("") }
    val filteredSections by remember(sections, query) {
        derivedStateOf {
            if (query.isBlank()) {
                sections
            } else {
                sections.mapNotNull { section ->
                    val chips = section.chips.filter { chip ->
                        chip.label.contains(query, ignoreCase = true)
                    }
                    if (chips.isEmpty()) null else section.copy(chips = chips)
                }
            }
        }
    }

    val dialogContent: @Composable () -> Unit = {
        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(text = title, style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.action_search)) }
                )
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (filteredSections.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.no_genres_found),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(filteredSections) { section ->
                            GenreSectionCard(
                                section = section,
                                selectedGenreIds = selectedGenreIds,
                                onGenreClick = onGenrePicked
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = customGenre,
                    onValueChange = { customGenre = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.custom_genre)) }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val text = customGenre.trim()
                            if (text.isNotEmpty()) {
                                onCustomGenreAdded(text)
                                customGenre = ""
                            }
                        },
                        enabled = customGenre.isNotBlank()
                    ) {
                        Text(stringResource(R.string.add_custom_genre))
                    }
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
            }
        }
    }
    if (edgeToEdge) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            dialogContent()
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.action_search)) }
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (filteredSections.isEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.no_genres_found),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(filteredSections) { section ->
                                GenreSectionCard(
                                    section = section,
                                    selectedGenreIds = selectedGenreIds,
                                    onGenreClick = onGenrePicked
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = customGenre,
                        onValueChange = { customGenre = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.custom_genre)) }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val text = customGenre.trim()
                        if (text.isNotEmpty()) onCustomGenreAdded(text)
                    }
                ) {
                    Text(stringResource(R.string.add_custom_genre))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }
}

@Composable
fun AddGenreChip(onClick: () -> Unit, modifier: Modifier = Modifier) {
    androidx.compose.material3.AssistChip(
        onClick = onClick,
        label = { Text(stringResource(R.string.add_genre)) },
        leadingIcon = {
            Icon(imageVector = Icons.Filled.Add, contentDescription = null)
        },
        modifier = modifier
    )
}
