/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.eu.nl.syu.yareader.db.BookSortType
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.ui.components.SidebarState
import org.eu.nl.syu.yareader.ui.components.besideWindowButtons
import org.eu.nl.syu.yareader.ui.icons.Icons
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private class ShelfOrder(val type: BookSortType, val isDescending: Boolean, val label: StringResource)

private val ORDERS = listOf(
    ShelfOrder(BookSortType.SortByAuthor, false, Res.string.by_author_ascending),
    ShelfOrder(BookSortType.SortByAuthor, true, Res.string.by_author_descending),
    ShelfOrder(BookSortType.SortByTitle, false, Res.string.by_title_ascending),
    ShelfOrder(BookSortType.SortByTitle, true, Res.string.by_title_descending),
    ShelfOrder(BookSortType.SortBySeries, false, Res.string.by_series_ascending),
    ShelfOrder(BookSortType.SortBySeries, true, Res.string.by_series_descending),
    ShelfOrder(BookSortType.SortByLastReadTime, false, Res.string.by_reading_date_ascending),
    ShelfOrder(BookSortType.SortByLastReadTime, true, Res.string.by_reading_date_descending)
)

/** What is above the shelf on a computer: everything in one line, with names, and nothing floating above the books. */
@Composable
internal fun ShelfToolbar(
    sidebar: SidebarState,
    query: String,
    onSearch: (String) -> Unit,
    onSearchFocused: (Boolean) -> Unit,
    sorting: BooksSorting,
    onSort: (BooksSorting) -> Unit,
    filterCount: Int,
    onShowFilters: () -> Unit,
    onRefresh: () -> Unit,
    onImport: () -> Unit,
    onBrowse: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier) { Row(
        modifier = Modifier.fillMaxWidth().padding(start = 32.dp, top = 8.dp, bottom = 10.dp).besideWindowButtons(32.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The search needs the room more than their names do
        val hasNames = this@BoxWithConstraints.maxWidth >= 960.dp
        // What is about the books that are shown
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SearchField(sidebar, query, onSearch, onSearchFocused, Modifier.weight(1f, fill = false).widthIn(max = 380.dp))
            SortButton(sorting, onSort, hasNames)
            BadgedBox(badge = { if (filterCount > 0) Badge { Text(filterCount.toString()) } }) {
                QuietButton(stringResource(Res.string.filters), Icons.Outlined.Sliders, hasNames, onShowFilters)
            }
            RefreshButton(onRefresh)
        }
        AddButton(onImport, onBrowse)
    } }
}

@Composable
private fun SearchField(sidebar: SidebarState, query: String, onSearch: (String) -> Unit, onFocused: (Boolean) -> Unit, modifier: Modifier) {
    var draft by rememberSaveable { mutableStateOf(query) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(draft) {
        if (draft.trim() == query) return@LaunchedEffect
        delay(200)
        onSearch(draft.trim())
    }
    var answered by remember { mutableStateOf(sidebar.searches) }
    LaunchedEffect(sidebar.searches) {
        if (sidebar.searches != answered) focus.requestFocus()
        answered = sidebar.searches
    }
    val hint = stringResource(Res.string.library_searchbar_hint)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    BasicTextField(
        value = draft,
        onValueChange = { draft = it },
        modifier = modifier.focusRequester(focus).onFocusChanged { onFocused(it.isFocused) }.semantics { contentDescription = hint },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch(draft.trim()) }),
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { field ->
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(modifier = Modifier.fillMaxWidth().height(40.dp).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = quiet, modifier = Modifier.size(20.dp))
                    Box(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        if (draft.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = quiet, maxLines = 1)
                        field()
                    }
                    if (draft.isNotEmpty()) {
                        IconButton(onClick = { draft = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = stringResource(Res.string.clear), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun QuietButton(label: String, icon: ImageVector, hasName: Boolean, onClick: () -> Unit) {
    if (!hasName) return IconWithName(label, label, icon, onClick)
    TextButton(
        onClick = onClick,
        contentPadding = ButtonDefaults.TextButtonWithIconContentPadding,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(label, modifier = Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

@Composable
private fun RefreshButton(onRefresh: () -> Unit) {
    val label = stringResource(Res.string.library_refresh)
    IconWithName(label, "$label (F5)", Icons.Outlined.Refresh, onRefresh)
}

/** @param hint is shown when the mouse is on it */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IconWithName(label: String, hint: String, icon: ImageVector, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(hint) } },
        state = rememberTooltipState()
    ) {
        IconButton(onClick = onClick) {
            Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun SortButton(sorting: BooksSorting, onSort: (BooksSorting) -> Unit, hasName: Boolean) {
    var isOpen by remember { mutableStateOf(false) }
    val current = ORDERS.find { it.type == sorting.sortType && it.isDescending == sorting.sortDesc } ?: ORDERS.first()
    Box {
        QuietButton(stringResource(current.label), Icons.Outlined.Sort, hasName) { isOpen = true }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            for (order in ORDERS) {
                DropdownMenuItem(
                    text = { Text(stringResource(order.label)) },
                    trailingIcon = { if (order == current) Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        isOpen = false
                        onSort(BooksSorting(order.type, order.isDescending))
                    }
                )
            }
        }
    }
}

@Composable
private fun AddButton(onImport: () -> Unit, onBrowse: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        Button(onClick = { isOpen = true }, shape = MaterialTheme.shapes.small, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(Res.string.import_title), modifier = Modifier.padding(start = 8.dp), maxLines = 1)
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            for ((label, icon, action) in listOf(
                Triple(Res.string.action_import, Icons.Outlined.FileUpload, onImport),
                Triple(Res.string.tab_browse, Icons.Outlined.FolderOpen, onBrowse)
            )) {
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = { Icon(icon, contentDescription = null) },
                    onClick = {
                        isOpen = false
                        action()
                    }
                )
            }
        }
    }
}
