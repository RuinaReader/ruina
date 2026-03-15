package org.eu.nl.syu.yareader.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.CREngineNGBinding
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.viewmodel.LibraryFilterViewModel
import org.eu.nl.syu.yareader.viewmodel.LibraryFilterViewModel.SelectionMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryFilterScreen(
    viewModel: LibraryFilterViewModel,
    onDismiss: () -> Unit,
    onAccept: (DBService.BookFilters) -> Unit
) {
    val filters by viewModel.filters.collectAsState()
    val selectionMode by viewModel.selectionMode.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val context = LocalContext.current

    BackHandler(enabled = selectionMode != null) {
        viewModel.setSelectionMode(null)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (selectionMode == null) stringResource(R.string.filters)
                        else selectionMode!!.name
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (selectionMode == null) onDismiss()
                        else viewModel.setSelectionMode(null)
                    }) {
                        Icon(
                            imageVector = if (selectionMode == null) Icons.Default.Close else Icons.Default.ArrowBack,
                            contentDescription = null
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (selectionMode == null) {
                Surface(tonalElevation = 2.dp) {
                    Button(
                        onClick = { filters?.let { onAccept(it) } ?: onDismiss() },
                        modifier = Modifier.fillMaxWidth().padding(16.dp)
                    ) {
                        Text(stringResource(R.string.show))
                    }
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (selectionMode == null) {
                FilterCategoriesList(
                    filters = filters,
                    onCategoryClick = { viewModel.setSelectionMode(it) },
                    onToggleFilter = { mode, checked -> viewModel.toggleFilter(mode, checked) }
                )
            } else {
                val items by viewModel.handbookItems.collectAsState()
                val onlyReferenced by viewModel.onlyReferencedGenres.collectAsState()

                Column {
                    if (selectionMode == SelectionMode.Genre) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Checkbox(
                                checked = onlyReferenced,
                                onCheckedChange = { viewModel.setOnlyReferencedGenres(it) }
                            )
                            Text(stringResource(R.string.only_involved))
                        }
                        HorizontalDivider()
                    }

                    if (isLoading) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else {
                        LazyColumn {
                            items(items) { item ->
                                val displayName = if (selectionMode == SelectionMode.Language) {
                                    CREngineNGBinding.getHumanReadableLocaleName(item.name).ifEmpty { item.name }
                                } else item.name

                                ListItem(
                                    headlineContent = { Text(displayName) },
                                    modifier = Modifier.clickable { viewModel.selectItem(item) }
                                )
                                HorizontalDivider()
                            }
                        }
                    }
                }
                
                // Trigger loading with context for genres if needed
                LaunchedEffect(selectionMode) {
                    if (selectionMode == SelectionMode.Genre) {
                        viewModel.loadGenreHandbookWithContext(context)
                    }
                }
            }
        }
    }
}

@Composable
fun FilterCategoriesList(
    filters: DBService.BookFilters?,
    onCategoryClick: (SelectionMode) -> Unit,
    onToggleFilter: (SelectionMode, Boolean) -> Unit
) {
    val context = LocalContext.current

    val categories = listOf(
        SelectionMode.Author to R.string.author_arg,
        SelectionMode.Series to R.string.series_arg,
        SelectionMode.Genre to R.string.genre_arg,
        SelectionMode.Keyword to R.string.keyword_arg,
        SelectionMode.Language to R.string.language_arg,
        SelectionMode.Status to R.string.status_arg,
        SelectionMode.Rating to R.string.rating_arg
    )

    LazyColumn {
        items(categories) { (mode, stringRes) ->
            val filter = findFilterForMode(filters, mode)
            val isChecked = filter != null
            val valueText = if (isChecked) {
                // Formatting matches Fragment logic
                context.getString(stringRes, filter?.filterValue ?: "")
            } else {
                mode.name
            }

            ListItem(
                headlineContent = { Text(valueText) },
                supportingContent = { Text(stringResource(R.string.tap_to_customize)) },
                leadingContent = {
                    Checkbox(
                        checked = isChecked,
                        onCheckedChange = { onToggleFilter(mode, it) }
                    )
                },
                modifier = Modifier.clickable { onCategoryClick(mode) }
            )
            HorizontalDivider()
        }
    }
}

private fun findFilterForMode(filters: DBService.BookFilters?, mode: SelectionMode): DBService.BookFilter? {
    if (filters == null) return null
    val types = when (mode) {
        SelectionMode.Author -> listOf(DBService.BookFilterType.FilterAuthor, DBService.BookFilterType.FilterAuthorId)
        SelectionMode.Series -> listOf(DBService.BookFilterType.FilterSeries, DBService.BookFilterType.FilterSeriesId)
        SelectionMode.Genre -> listOf(DBService.BookFilterType.FilterGenreId)
        SelectionMode.Keyword -> listOf(DBService.BookFilterType.FilterKeyword, DBService.BookFilterType.FilterKeywordId)
        SelectionMode.Language -> listOf(DBService.BookFilterType.FilterLanguage)
        SelectionMode.Status -> listOf(DBService.BookFilterType.FilterStatus)
        SelectionMode.Rating -> listOf(DBService.BookFilterType.FilterRating)
    }
    return filters.find { it.filterField in types }
}
