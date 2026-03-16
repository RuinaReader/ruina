package org.eu.nl.syu.yareader.ui.screens.library

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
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

@Composable
fun LibraryCatalogScreen(
    activity: FragmentActivity,
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    tapAction: LibraryBookTapAction,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onDeleteBooks: (Collection<BookInfo>) -> Unit
) {
    val books by viewModel.catalogBooks.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val sorting by viewModel.sorting.collectAsState()
    val filters by viewModel.filters.collectAsState()
    val keyboardController = LocalSoftwareKeyboardController.current

    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var filterSessionId by rememberSaveable { mutableStateOf(0) }
    var searchDraft by rememberSaveable(searchQuery) { mutableStateOf(searchQuery) }
    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedBookKeys by rememberSaveable { mutableStateOf(setOf<String>()) }
    var showDeleteSelectionDialog by rememberSaveable { mutableStateOf(false) }

    fun clearSelection() {
        selectedBookKeys = emptySet()
        isSelectionMode = false
    }

    fun toggleSelected(book: BookInfo) {
        val key = bookStableKey(book)
        selectedBookKeys = if (selectedBookKeys.contains(key)) {
            selectedBookKeys - key
        } else {
            selectedBookKeys + key
        }
    }

    fun executeItemTap(book: BookInfo) {
        if (isSelectionMode) {
            toggleSelected(book)
            return
        }
        when (tapAction) {
            LibraryBookTapAction.OpenBook -> onOpenBook(book)
            LibraryBookTapAction.OpenBookInfo -> onOpenBookInfo(book)
        }
    }

    val selectedBooks = books.filter { selectedBookKeys.contains(bookStableKey(it)) }

    if (showDeleteSelectionDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteSelectionDialog = false },
            title = { Text(stringResource(R.string.confirmation)) },
            text = { Text(stringResource(R.string.are_you_sure_you_want_to_delete_these_books_)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteSelectionDialog = false
                    onDeleteBooks(selectedBooks)
                    clearSelection()
                }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteSelectionDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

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

    Box(modifier = Modifier.fillMaxSize()) {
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
                            IconButton(onClick = {
                                submitSearch()
                                keyboardController?.hide()
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = stringResource(R.string.action_search)
                                )
                            }
                            IconButton(onClick = {
                                searchDraft = ""
                                if (searchQuery.isNotEmpty()) {
                                    viewModel.updateSearchQuery("")
                                }
                            }) {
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
                keyboardActions = KeyboardActions(onSearch = {
                    submitSearch()
                    keyboardController?.hide()
                })
            )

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
                        Text(
                            stringResource(
                                when (sorting.sortType) {
                                    DBService.BookSortType.SortByAuthor -> if (sorting.sortDesc) R.string.by_author_descending else R.string.by_author_ascending
                                    DBService.BookSortType.SortByTitle -> if (sorting.sortDesc) R.string.by_title_descending else R.string.by_title_ascending
                                    DBService.BookSortType.SortBySeries -> if (sorting.sortDesc) R.string.by_series_descending else R.string.by_series_ascending
                                    DBService.BookSortType.SortByLastReadTime -> if (sorting.sortDesc) R.string.by_reading_date_descending else R.string.by_reading_date_ascending
                                    else -> R.string.by_author_ascending
                                }
                            )
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false }
                    ) {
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
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 16.dp,
                        bottom = if (isSelectionMode) 96.dp else 16.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(books, key = { bookStableKey(it) }) { book ->
                        CatalogBookItem(
                            book = book,
                            bookCoverManager = bookCoverManager,
                            isSelectionMode = isSelectionMode,
                            selected = selectedBookKeys.contains(bookStableKey(book)),
                            onClick = { executeItemTap(book) },
                            onOpenBook = { onOpenBook(book) },
                            onOpenBookInfo = { onOpenBookInfo(book) },
                            onSelectBook = {
                                isSelectionMode = true
                                selectedBookKeys = selectedBookKeys + bookStableKey(book)
                            },
                            onRemoveBook = { onDeleteBooks(listOf(book)) }
                        )
                    }
                }
            }
        }

        if (isSelectionMode) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                tonalElevation = 8.dp,
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { clearSelection() }) {
                        Text(stringResource(R.string.deselect))
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.library_selected_count, selectedBookKeys.size),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(Modifier.weight(1f))
                    FilledTonalButton(
                        onClick = { showDeleteSelectionDialog = true },
                        enabled = selectedBookKeys.isNotEmpty()
                    ) {
                        Text(stringResource(R.string.delete))
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogBookItem(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    isSelectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onOpenBook: () -> Unit,
    onOpenBookInfo: () -> Unit,
    onSelectBook: () -> Unit,
    onRemoveBook: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.confirmation)) },
            text = { Text(stringResource(R.string.are_you_sure_you_want_to_delete_this_book_)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onRemoveBook()
                }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = { menuExpanded = true }),
            shape = MaterialTheme.shapes.medium,
            tonalElevation = 1.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CatalogBookCover(
                    book = book,
                    bookCoverManager = bookCoverManager,
                    coverHeight = LibraryUiDefaults.CATALOG_COVER_HEIGHT,
                    modifier = Modifier
                        .height(LibraryUiDefaults.CATALOG_COVER_HEIGHT)
                        .aspectRatio(LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO)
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
                if (isSelectionMode) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Checkbox(checked = selected, onCheckedChange = { onClick() })
                }
            }
        }

        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_open_book)) },
                onClick = {
                    menuExpanded = false
                    onOpenBook()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.book_info)) },
                onClick = {
                    menuExpanded = false
                    onOpenBookInfo()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.select_book)) },
                onClick = {
                    menuExpanded = false
                    onSelectBook()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remove_book)) },
                onClick = {
                    menuExpanded = false
                    showDeleteDialog = true
                }
            )
        }
    }
}

@Composable
private fun CatalogBookCover(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    coverHeight: androidx.compose.ui.unit.Dp = LibraryUiDefaults.CATALOG_COVER_HEIGHT,
    modifier: Modifier
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    val density = LocalDensity.current
    val (coverWidthPx, coverHeightPx) = remember(density, coverHeight) {
        LibraryUiDefaults.coverRequestSizePx(density, coverHeight)
    }

    LaunchedEffect(book.id, bookCoverManager, coverWidthPx, coverHeightPx) {
        bookCoverManager?.getBookCoverDrawable(
            book,
            coverWidthPx,
            coverHeightPx,
            object : BookCoverManager.BookCoverDrawableResultCallback {
                override fun onResult(drawable: android.graphics.drawable.Drawable?) {
                    if (drawable is BitmapDrawable) {
                        bitmap = drawable.bitmap
                    }
                }
            }
        )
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
        } ?: Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Default.Book,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
    }
}

private fun bookStableKey(book: BookInfo): String {
    return book.id?.toString() ?: (book.fileInfo.pathNameWA ?: book.fileInfo.fileName ?: "")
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
        onDispose { accessor.unbind() }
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
