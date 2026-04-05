package org.eu.nl.syu.yareader.ui.screens.library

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
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalDensity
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
    val density = LocalDensity.current
    val activeFilterCount = filters.size

    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var filterSessionId by rememberSaveable { mutableStateOf(0) }
    var searchDraft by rememberSaveable(searchQuery) { mutableStateOf(searchQuery) }
    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedBookKeys by rememberSaveable { mutableStateOf(setOf<String>()) }
    var showDeleteSelectionDialog by rememberSaveable { mutableStateOf(false) }
    val moveFailures by viewModel.moveFailures.collectAsState()

    if (moveFailures.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissMoveFailures() },
            title = { Text(stringResource(R.string.move_failed_title)) },
            text = { Text(stringResource(R.string.move_failed_message)) },
            confirmButton = {
                TextButton(onClick = { viewModel.removeBooksFromAppOnly(moveFailures) }) {
                    Text(stringResource(R.string.action_remove_from_app_only))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissMoveFailures() }) {
                    Text(stringResource(R.string.action_keep_in_library))
                }
            }
        )
    }

    LaunchedEffect(books, bookCoverManager, density) {
        val manager = bookCoverManager ?: return@LaunchedEffect
        val (coverWidthPx, coverHeightPx) = LibraryUiDefaults.coverRequestSizePx(
            density,
            LibraryUiDefaults.CATALOG_COVER_HEIGHT
        )
        manager.warmUpBookCoverDrawables(
            books,
            coverWidthPx,
            coverHeightPx,
            maxCount = LibraryUiDefaults.COVER_WARMUP_MAX_ITEMS
        )
    }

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
                placeholder = {
                    MarqueeText(
                        text = stringResource(R.string.library_searchbar_hint),
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = TextUnit.Unspecified),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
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
                        if (activeFilterCount > 0) {
                            BadgedBox(
                                badge = {
                                    Badge {
                                        Text(text = if (activeFilterCount > 9) "9+" else activeFilterCount.toString())
                                    }
                                }
                            ) {
                                Icon(painterResource(R.drawable.ic_action_filter), contentDescription = null)
                            }
                        } else {
                            Icon(painterResource(R.drawable.ic_action_filter), contentDescription = null)
                        }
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
        LibraryBookItem(
            book = book,
            bookCoverManager = bookCoverManager,
            coverHeight = LibraryUiDefaults.CATALOG_COVER_HEIGHT,
            isSelectionMode = isSelectionMode,
            selected = selected,
            onClick = onClick,
            onLongClick = { menuExpanded = true }
        )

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

@Composable
private fun MarqueeText(
    text: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = androidx.compose.ui.text.TextStyle(),
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines: Int = 1,
    overflow: androidx.compose.ui.text.style.TextOverflow = androidx.compose.ui.text.style.TextOverflow.Clip
) {
    val infiniteTransition = rememberInfiniteTransition(label = "marquee")
    var containerWidth by remember { mutableStateOf(0) }
    var textWidth by remember { mutableStateOf(0) }
    val shouldScroll = textWidth > containerWidth && containerWidth > 0
    val animValue = if (shouldScroll) {
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "marqueeAnim"
        ).value
    } else {
        0f
    }
    val offset = if (shouldScroll) {
        animValue * (containerWidth - textWidth)
    } else {
        0f
    }

    Box(
        modifier = modifier
            .onSizeChanged { containerWidth = it.width }
    ) {
        androidx.compose.foundation.text.BasicText(
            text = text,
            style = style.copy(color = color),
            maxLines = maxLines,
            overflow = overflow,
            modifier = Modifier
                .onGloballyPositioned { coordinates ->
                    textWidth = coordinates.size.width
                }
                .graphicsLayer {
                    translationX = offset
                }
        )
    }
}
