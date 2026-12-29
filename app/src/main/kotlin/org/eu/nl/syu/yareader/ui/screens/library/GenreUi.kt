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

package org.eu.nl.syu.yareader.ui.screens.library

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.genrescollection.GenreRecord
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.db.Handbook
import org.eu.nl.syu.yareader.db.UNSUPPORTED_GENRE_ID_BASE
import org.eu.nl.syu.yareader.ui.components.SearchField
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.textOf
import org.jetbrains.compose.resources.stringResource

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
    val genresCollection = GenresCollection.getInstance()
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

    val unsupportedBase = UNSUPPORTED_GENRE_ID_BASE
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
        sections.add(GenreBrowserSectionUi(textOf(Res.string.unsupported_genres), filteredUnsupported))
    }

    return sections
}

@Composable
fun rememberGenresCollectionAsync(context: Context): State<GenresCollection?> {
    return produceState<GenresCollection?>(initialValue = null, context) {
        value = withContext(Dispatchers.IO) {
            GenresCollection.getInstance()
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

/**
 * All genres there are, to choose those of a book. What is searched for but not found can be added.
 *
 * @param sections null while they are loaded.
 */
@Composable
internal fun GenrePickerScreen(
    sections: List<GenreBrowserSectionUi>?,
    selectedGenreIds: Set<Long>,
    showIncognitoStrip: Boolean,
    marble: IntArray?,
    seed: Float,
    onGenrePicked: (GenreBrowserChipUi) -> Unit,
    onCustomGenreAdded: (String) -> Unit,
    onBack: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val wanted = query.trim()
    val found = remember(sections, wanted) {
        if (wanted.isEmpty()) sections.orEmpty() else sections.orEmpty().mapNotNull { section ->
            section.chips.filter { it.label.contains(wanted, ignoreCase = true) }.takeIf { it.isNotEmpty() }?.let { section.copy(chips = it) }
        }
    }
    ChapterScreen(
        title = stringResource(Res.string.genres), onBack = onBack,
        showIncognitoStrip = showIncognitoStrip, marble = marble, seed = seed
    ) {
        item(key = "search") {
            SearchField(query, stringResource(Res.string.action_search), { query = it }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
        if (sections == null) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 20.dp)) }
            return@ChapterScreen
        }
        if (wanted.isNotEmpty() && found.none { section -> section.chips.any { it.label.equals(wanted, ignoreCase = true) } }) {
            item(key = "own") {
                ClickablePreference(title = stringResource(Res.string.genre_add_own, wanted), onClick = {
                    onCustomGenreAdded(wanted)
                    onBack()
                })
            }
        }
        genreChoices(found, selectedGenreIds, onGenrePicked)
    }
}

@Composable
fun AddGenreChip(onClick: () -> Unit, modifier: Modifier = Modifier) {
    AssistChip(
        onClick = onClick,
        label = { Text(stringResource(Res.string.add_genre)) },
        leadingIcon = { Icon(imageVector = Icons.Filled.Add, contentDescription = null) },
        modifier = modifier
    )
}
