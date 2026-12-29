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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource

/** The authors of a book. While a name is typed, those of the other books are offered. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AuthorEditor(authors: Set<String>, availableAuthors: Set<String>, onAuthorsChanged: (Set<String>) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    fun add(author: String) {
        if (author.isNotBlank()) onAuthorsChanged(authors + author.trim())
        name = ""
    }
    val offered = remember(name, availableAuthors, authors) {
        if (name.isBlank()) {
            emptyList()
        } else {
            availableAuthors.filter { it !in authors && it.contains(name.trim(), ignoreCase = true) }.sortedBy { it.lowercase() }.take(5)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        EditField(
            label = stringResource(Res.string.add_author),
            value = name,
            onValueChange = { name = it },
            trailing = if (name.isBlank()) null else {
                { IconButton(onClick = { add(name) }) { Icon(Icons.Filled.Add, contentDescription = stringResource(Res.string.add)) } }
            }
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            offered.forEach { author -> SuggestionChip(onClick = { add(author) }, label = { Text(author) }) }
            authors.sortedBy { it.lowercase() }.forEach { author ->
                InputChip(
                    selected = true,
                    onClick = { onAuthorsChanged(authors - author) },
                    label = { Text(author) },
                    trailingIcon = {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.delete), modifier = Modifier.size(18.dp))
                    }
                )
            }
        }
    }
}
