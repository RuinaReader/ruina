package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.fragment.app.FragmentActivity
import org.eu.nl.syu.yareader.BookCoverManager
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.LibraryFilterFragment
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryCatalogScreen(
    activity: FragmentActivity,
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    onBookClick: (BookInfo) -> Unit
) {
    val books by viewModel.catalogBooks.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()

    val sorting by viewModel.sorting.collectAsState()
    val filters by viewModel.filters.collectAsState()
    
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // Top Bar for Search, Sort, Filter
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                TextButton(onClick = { sortMenuExpanded = true }) {
                    Icon(painterResource(R.drawable.ic_action_sort_desc), contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(
                        when (sorting.sortType) {
                            DBService.BookSortType.SortByAuthor -> if (sorting.sortDesc) R.string.by_author_descending else R.string.by_author_ascending
                            DBService.BookSortType.SortByTitle -> if (sorting.sortDesc) R.string.by_title_descending else R.string.by_title_ascending
                            DBService.BookSortType.SortBySeries -> if (sorting.sortDesc) R.string.by_series_descending else R.string.by_series_ascending
                            DBService.BookSortType.SortByLastReadTime -> if (sorting.sortDesc) R.string.by_reading_date_descending else R.string.by_reading_date_ascending
                            else -> R.string.by_author_ascending
                        }
                    ))
                }
                DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                    val sortOptions = listOf(
                        Triple(DBService.BookSortType.SortByAuthor, false, R.string.by_author_ascending),
                        Triple(DBService.BookSortType.SortByAuthor, true, R.string.by_author_descending),
                        Triple(DBService.BookSortType.SortByTitle, false, R.string.by_title_ascending),
                        Triple(DBService.BookSortType.SortByTitle, true, R.string.by_title_descending),
                        Triple(DBService.BookSortType.SortBySeries, false, R.string.by_series_ascending),
                        Triple(DBService.BookSortType.SortBySeries, true, R.string.by_series_descending),
                        Triple(DBService.BookSortType.SortByLastReadTime, false, R.string.by_reading_date_ascending),
                        Triple(DBService.BookSortType.SortByLastReadTime, true, R.string.by_reading_date_descending)
                    )
                    sortOptions.forEach { (type, desc, resId) ->
                        DropdownMenuItem(
                            text = { Text(stringResource(resId)) },
                            onClick = {
                                viewModel.updateSorting(DBService.BooksSorting(type, desc))
                                sortMenuExpanded = false
                            }
                        )
                    }
                }
            }
            
            Spacer(Modifier.weight(1f))
            
            TextButton(onClick = {
                val accessor = DBServiceAccessor(activity)
                accessor.bind()
                val dialogFragment = LibraryFilterFragment(filters.copy(), accessor)
                dialogFragment.onActionsListener = object : LibraryFilterFragment.OnActionsListener {
                    override fun onDismiss() {
                        accessor.unbind()
                    }
                    override fun onAccept(newFilters: DBService.BookFilters) {
                        viewModel.updateFilters(newFilters)
                        accessor.unbind()
                    }
                }
                dialogFragment.show(activity.supportFragmentManager, "libraryFilters")
            }) {
                Text(stringResource(R.string.filters))
                Spacer(Modifier.width(8.dp))
                Icon(painterResource(R.drawable.ic_action_filter), contentDescription = null)
            }
        }

        HorizontalDivider()

        if (isLoading && books.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Reusing RecentBookItem to maintain consistency for now
            items(books) { book ->
                RecentBookItem(
                    book = book,
                    bookCoverManager = bookCoverManager,
                    onClick = { onBookClick(book) }
                )
            }
            }
        }
    }
}
