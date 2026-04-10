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

package org.eu.nl.syu.yareader.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.collect
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.reader.SearchResultItem
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.engine.LVDocViewWrapper
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.viewmodel.SearchViewModel
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    dbServiceAccessor: DBServiceAccessor?,
    docView: LVDocViewWrapper?,
    bookInfo: BookInfo?,
    onNavigateBack: () -> Unit,
    onSearchResultClick: (SearchResultItem) -> Unit,
    searchViewModel: SearchViewModel = viewModel()
) {
    var query by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    val history by searchViewModel.searchHistory.collectAsState()
    val results by searchViewModel.searchResults.collectAsState()
    val isSearching by searchViewModel.isSearching.collectAsState()
    val notFound by searchViewModel.searchNotFound.collectAsState()
    
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        searchViewModel.init(dbServiceAccessor, docView)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    TextField(
                        value = query,
                        onValueChange = { 
                            query = it
                            if (it.isEmpty()) {
                                // Clear results and show history if query is cleared
                                searchViewModel.performSearch("", caseSensitive) // This will clear results in VM logic if handled
                            }
                        },
                        placeholder = { Text(stringResource(R.string.search_phrase)) },
                        modifier = Modifier.fillMaxWidth().padding(end = 8.dp),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            searchViewModel.performSearch(query, caseSensitive)
                            focusManager.clearFocus()
                        }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent
                        ),
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = null)
                                }
                            }
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(modifier = Modifier.padding(paddingValues).fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = caseSensitive,
                    onCheckedChange = { 
                        caseSensitive = it
                        if (query.isNotEmpty()) searchViewModel.performSearch(query, it)
                    }
                )
                Text(
                    text = stringResource(R.string.case_sensitivity),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.clickable { 
                        caseSensitive = !caseSensitive
                        if (query.isNotEmpty()) searchViewModel.performSearch(query, caseSensitive)
                    }
                )
                
                Spacer(modifier = Modifier.weight(1f))
                
                if (query.isEmpty() && history.isNotEmpty()) {
                    TextButton(onClick = { searchViewModel.clearHistory() }) {
                        Text(stringResource(R.string.clear))
                    }
                }
            }

            HorizontalDivider()

            Box(modifier = Modifier.fillMaxSize()) {
                if (isSearching) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                } else if (query.isEmpty()) {
                    // Show History
                    SearchHistoryList(history = history, onHistoryClick = { hi ->
                        query = hi.searchQuery
                        caseSensitive = hi.caseSensitivity
                        searchViewModel.performSearch(hi.searchQuery, hi.caseSensitivity)
                        focusManager.clearFocus()
                    })
                } else if (notFound) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.nothing_found))
                    }
                } else {
                    // Show Results
                    SearchResultsList(results = results, onResultClick = onSearchResultClick)
                }
            }
        }
    }
}

@Composable
fun SearchHistoryList(
    history: List<DBService.SearchHistoryItem>,
    onHistoryClick: (DBService.SearchHistoryItem) -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(history) { item ->
            ListItem(
                headlineContent = { Text(item.searchQuery) },
                supportingContent = {
                    if (item.caseSensitivity) {
                        Text(stringResource(R.string.case_sensitivity), style = MaterialTheme.typography.labelSmall)
                    }
                },
                modifier = Modifier.clickable { onHistoryClick(item) }
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Composable
fun SearchResultsList(
    results: List<SearchResultItem>,
    onResultClick: (SearchResultItem) -> Unit
) {
    val numberFormat = remember { 
        NumberFormat.getPercentInstance(SettingsManager.activeLang.locale).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 2
        }
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(results) { item ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onResultClick(item) }
                    .padding(16.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = numberFormat.format(item.percent.toFloat() / 10000f),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.textFragment,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}
