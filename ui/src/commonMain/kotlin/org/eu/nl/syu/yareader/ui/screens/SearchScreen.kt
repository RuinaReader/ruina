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

package org.eu.nl.syu.yareader.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import org.eu.nl.syu.yareader.ui.components.besideWindowButtons
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.NumberFormat
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.SearchHistoryItem
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.SearchResultItem
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.viewmodel.SearchViewModel
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    library: LibraryAccess?,
    docView: EngineDocument?,
    bookInfo: BookInfo?,
    onNavigateBack: () -> Unit,
    onSearchResultClick: (SearchResultItem) -> Unit,
    searchViewModel: SearchViewModel = viewModel { SearchViewModel() }
) {
    var query by remember { mutableStateOf("") }
    var caseSensitive by remember { mutableStateOf(false) }
    val history by searchViewModel.searchHistory.collectAsState()
    val results by searchViewModel.searchResults.collectAsState()
    val isSearching by searchViewModel.isSearching.collectAsState()
    val notFound by searchViewModel.searchNotFound.collectAsState()
    
    val focusManager = LocalFocusManager.current
    val queryField = remember { FocusRequester() }
    // What the results on the screen are about, whatever is being typed now
    var searched by remember { mutableStateOf("") }
    fun search() {
        searched = query
        searchViewModel.performSearch(query, caseSensitive)
    }

    LaunchedEffect(Unit) {
        searchViewModel.init(library, docView)
        queryField.requestFocus()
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
                        placeholder = { Text(stringResource(Res.string.search_phrase)) },
                        modifier = Modifier.fillMaxWidth().padding(end = 8.dp).focusRequester(queryField),
                        textStyle = TextStyle(fontFamily = Literata, fontSize = 19.sp),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            search()
                            focusManager.clearFocus()
                        }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
                        ),
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.clear))
                                }
                            }
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
                    }
                },
                actions = { Spacer(Modifier.besideWindowButtons()) }
            )
        }
    ) { paddingValues ->
        Column(modifier = Modifier.padding(paddingValues).fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 28.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = caseSensitive,
                    onClick = {
                        caseSensitive = !caseSensitive
                        if (query.isNotEmpty()) search()
                    },
                    label = { Text(stringResource(Res.string.case_sensitivity)) }
                )

                Spacer(modifier = Modifier.weight(1f))
                
                if (query.isEmpty() && history.isNotEmpty()) {
                    TextButton(onClick = { searchViewModel.clearHistory() }) {
                        Text(stringResource(Res.string.clear))
                    }
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                if (isSearching) {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                } else if (query.isEmpty()) {
                    // Show History
                    SearchHistoryList(history = history, onHistoryClick = { hi ->
                        query = hi.searchQuery
                        caseSensitive = hi.caseSensitivity
                        search()
                        focusManager.clearFocus()
                    })
                } else if (notFound) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(Res.string.nothing_found),
                            style = MaterialTheme.typography.headlineSmall,
                            fontFamily = Literata
                        )
                    }
                } else {
                    // Show Results
                    SearchResultsList(results, searched, caseSensitive, onResultClick = onSearchResultClick)
                }
            }
        }
    }
}

@Composable
fun SearchHistoryList(
    history: List<SearchHistoryItem>,
    onHistoryClick: (SearchHistoryItem) -> Unit
) {
    Box {
        val list = rememberLazyListState()
        LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
            items(history) { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onHistoryClick(item) }
                        .padding(horizontal = 28.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 18.dp)
                    )
                    Text(
                        text = item.searchQuery,
                        style = TextStyle(fontFamily = Literata, fontSize = 17.sp),
                        modifier = Modifier.weight(1f)
                    )
                    if (item.caseSensitivity) Text("Aa", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        PageScrollbar(list)
    }
}

@Composable
fun SearchResultsList(
    results: List<SearchResultItem>,
    query: String,
    caseSensitive: Boolean,
    onResultClick: (SearchResultItem) -> Unit
) {
    val numberFormat = remember { 
        NumberFormat.getPercentInstance(SettingsManager.activeLang.locale).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 2
        }
    }

    // As if somebody went over the words with a marker
    val marker = SpanStyle(background = MaterialTheme.colorScheme.primary.copy(alpha = .28f))
    Box {
        val list = rememberLazyListState()
        LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
            items(results) { item ->
                HorizontalDivider(modifier = Modifier.padding(horizontal = 28.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onResultClick(item) }
                        .padding(horizontal = 28.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = remember(item, query, caseSensitive, marker) { mark(item.textFragment, query, caseSensitive, marker) },
                        style = TextStyle(fontFamily = Literata, fontSize = 17.sp, lineHeight = 25.sp)
                    )
                    val place = numberFormat.format(item.percent.toFloat() / 10000f)
                    Text(
                        text = if (item.title.isBlank()) place else "${item.title.trim()} · $place",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        PageScrollbar(list)
    }
}

private fun mark(text: String, query: String, caseSensitive: Boolean, marker: SpanStyle): AnnotatedString = buildAnnotatedString {
    append(text)
    if (query.isBlank()) return@buildAnnotatedString
    var at = text.indexOf(query, ignoreCase = !caseSensitive)
    while (at >= 0) {
        addStyle(marker, at, at + query.length)
        at = text.indexOf(query, at + query.length, ignoreCase = !caseSensitive)
    }
}
