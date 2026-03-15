package org.eu.nl.syu.yareader.ui.screens.library

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import org.eu.nl.syu.yareader.BookCoverManager
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.viewmodel.LibraryFilterViewModel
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
    val searchQuery by viewModel.searchQuery.collectAsState()

    val sorting by viewModel.sorting.collectAsState()
    val filters by viewModel.filters.collectAsState()
    val keyboardController = LocalSoftwareKeyboardController.current
    
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var filterSessionId by rememberSaveable { mutableIntStateOf(0) }
    var searchDraft by rememberSaveable(searchQuery) { mutableStateOf(searchQuery) }

    fun submitSearch() {
        val normalized = searchDraft.trim()
        if (normalized != searchQuery) {
            viewModel.updateSearchQuery(normalized)
        }
    }

    if (showFilters) {
        LibraryFiltersDialog(
            activity = activity,
            sessionId = filterSessionId,
            initialFilters = filters.copy(),
            onDismiss = { showFilters = false },
            onAccept = {
                viewModel.updateFilters(it)
                showFilters = false
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = searchDraft,
            onValueChange = { searchDraft = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text(stringResource(R.string.library_searchbar_hint)) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (searchDraft.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                submitSearch()
                                keyboardController?.hide()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = stringResource(R.string.action_search)
                            )
                        }
                        IconButton(
                            onClick = {
                                searchDraft = ""
                                if (searchQuery.isNotEmpty()) {
                                    viewModel.updateSearchQuery("")
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Clear,
                                contentDescription = stringResource(R.string.clear)
                            )
                        }
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    submitSearch()
                    keyboardController?.hide()
                }
            )
        )

        // Top bar for sorting and filters.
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
            
            if (searchQuery.isEmpty()) {
                TextButton(onClick = {
                    filterSessionId += 1
                    showFilters = true
                }) {
                    Text(stringResource(R.string.filters))
                    Spacer(Modifier.width(8.dp))
                    Icon(painterResource(R.drawable.ic_action_filter), contentDescription = null)
                }
            } else {
                Text(
                    text = stringResource(R.string.searching_results),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
            items(books) { book ->
                CatalogBookItem(
                    book = book,
                    bookCoverManager = bookCoverManager,
                    onClick = { onBookClick(book) }
                )
            }
            }
        }
    }
}

@Composable
private fun CatalogBookItem(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CatalogBookCover(
                    book = book,
                    bookCoverManager = bookCoverManager,
                    modifier = Modifier.size(54.dp, 80.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = book.title ?: book.fileInfo.fileName ?: "Unknown Title",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2
                    )
                    Text(
                        text = book.authorsToString(", ") ?: "Unknown Author",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun CatalogBookCover(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    modifier: Modifier
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(book.id, bookCoverManager) {
        if (bookCoverManager != null) {
            bookCoverManager.getBookCoverDrawable(
                book,
                108,
                160,
                object : BookCoverManager.BookCoverDrawableResultCallback {
                    override fun onResult(drawable: android.graphics.drawable.Drawable?) {
                        if (drawable is BitmapDrawable) {
                            bitmap = drawable.bitmap
                        }
                    }
                }
            )
        }
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 1.dp
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } ?: Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Book,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
private fun LibraryFiltersDialog(
    activity: FragmentActivity,
    sessionId: Int,
    initialFilters: DBService.BookFilters,
    onDismiss: () -> Unit,
    onAccept: (DBService.BookFilters) -> Unit
) {
    val accessor = remember(sessionId) { DBServiceAccessor(activity) }
    val filterViewModel: LibraryFilterViewModel = viewModel(key = "libraryFilters_$sessionId")

    DisposableEffect(accessor) {
        accessor.bind()
        onDispose {
            accessor.unbind()
        }
    }

    LaunchedEffect(filterViewModel, initialFilters, accessor) {
        filterViewModel.init(initialFilters, accessor)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            decorFitsSystemWindows = false
        )
    ) {
        LibraryFilterScreen(
            viewModel = filterViewModel,
            onDismiss = onDismiss,
            onAccept = onAccept
        )
    }
}
