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

@file:OptIn(ExperimentalFoundationApi::class)

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import org.eu.nl.syu.yareader.ui.components.bookMenu
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.ui.platform.EscapeHandler
import org.eu.nl.syu.yareader.ui.platform.fullWindowDialog
import org.eu.nl.syu.yareader.ui.platform.isWideWindow
import org.eu.nl.syu.yareader.models.normalizeSeriesName
import org.eu.nl.syu.yareader.ui.components.book.LiftIndication
import org.eu.nl.syu.yareader.ui.components.book.SHELF_RATIO
import org.eu.nl.syu.yareader.ui.components.book.ShelfBook
import org.eu.nl.syu.yareader.ui.components.book.rememberLockMark
import org.eu.nl.syu.yareader.ui.components.book.rememberMissingMark
import org.eu.nl.syu.yareader.ui.components.book.rememberSeriesPicture
import org.eu.nl.syu.yareader.ui.components.book.rememberShelfCover
import org.eu.nl.syu.yareader.ui.components.book.bookPlace
import org.eu.nl.syu.yareader.ui.components.book.readFraction
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import org.eu.nl.syu.yareader.ui.icons.Icons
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.viewmodel.compose.viewModel
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.SeriesIcon
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BookSortType
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.sync.BookMode
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.ui.components.LocalSidebar
import org.eu.nl.syu.yareader.ui.components.MenuEntry
import org.eu.nl.syu.yareader.ui.components.WavyHorizontalDivider
import org.eu.nl.syu.yareader.ui.components.WithMenu
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.platform.hasMouse
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.viewmodel.LibraryFilterViewModel
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Scrollable, so that the library can be refreshed by pulling down here too.
 */
@Composable
private fun EmptyCatalogMessage(isLibraryEmpty: Boolean, onOpenImport: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp, vertical = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(
                if (isLibraryEmpty) Res.string.library_empty_title else Res.string.library_no_matches_title
            ),
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = stringResource(
                if (isLibraryEmpty) Res.string.library_empty_message else Res.string.library_no_matches_message
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (isLibraryEmpty) {
            FilledTonalButton(onClick = onOpenImport) {
                Text(stringResource(Res.string.library_empty_action))
            }
        }
    }
}

private data class CatalogListEntry(
    val selectionKey: String,
    val book: BookInfo,
    val seriesBooks: List<BookInfo>? = null
) {
    val selectedBooks: List<BookInfo>
        get() = seriesBooks ?: listOf(book)

    /** The name of the series, if this is a whole one. */
    val seriesName: String?
        get() = if ((seriesBooks?.size ?: 0) > 1) normalizeSeriesName(book.series) else null
}

@Composable
fun LibraryCatalogScreen(
    viewModel: LibraryViewModel,
    bookCoverManager: BookCovers?,
    tapAction: LibraryBookTapAction,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onOpenSeries: (BookInfo) -> Unit,
    onDeleteBooks: (Collection<BookInfo>, isEverywhere: Boolean) -> Unit,
    onSelectionModeChanged: (Boolean) -> Unit,
    onOpenImport: () -> Unit,
    onOpenBrowse: () -> Unit,
    onRefresh: () -> Unit
) {
    val books by viewModel.catalogBooks.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val sorting by viewModel.sorting.collectAsState()
    val filters by viewModel.filters.collectAsState()
    val allBooks by viewModel.allBooks.collectAsState()
    val seriesIcons by viewModel.seriesIcons.collectAsState()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val activeFilterCount = filters.size
    val catalogEntries = remember(books, allBooks) { buildCatalogEntries(books, allBooks) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var filterSessionId by rememberSaveable { mutableStateOf(0) }
    var searchDraft by rememberSaveable(searchQuery) { mutableStateOf(searchQuery) }
    var searchFocused by remember { mutableStateOf(false) }
    var isSelectionMode by rememberSaveable { mutableStateOf(false) }
    var selectedBookKeys by rememberSaveable { mutableStateOf(setOf<String>()) }
    var showDeleteSelectionDialog by rememberSaveable { mutableStateOf(false) }
    // From the menu of a single one, without selecting it
    var booksToDelete by remember { mutableStateOf<List<BookInfo>?>(null) }
    var seriesAction by rememberSaveable { mutableStateOf<SeriesAction?>(null) }
    val suggestions by viewModel.seriesSuggestions.collectAsState()
    var showSuggestions by rememberSaveable { mutableStateOf(false) }
    var showAddToSeries by rememberSaveable { mutableStateOf(false) }
    var showNewSeries by rememberSaveable { mutableStateOf(false) }
    var seriesOfAction by rememberSaveable { mutableStateOf("") }
    val moveFailures by viewModel.moveFailures.collectAsState()
    val isSearchExpanded = searchFocused
    val syncState by DeviceSync.current.state.collectAsState()
    // Otherwise all books go to the other devices by themselves
    val isPickingForSync = remember(isSelectionMode, syncState) { DeviceSync.current.hasOthers && BookMode.of(AppServices.current.settings.getString(PropNames.App.SYNC_BOOKS)) == BookMode.Chosen }

    if (moveFailures.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissMoveFailures() },
            title = { Text(stringResource(Res.string.move_failed_title)) },
            text = { Text(stringResource(Res.string.move_failed_message)) },
            confirmButton = {
                TextButton(onClick = { viewModel.removeBooksFromAppOnly(moveFailures) }) {
                    Text(stringResource(Res.string.action_remove_from_app_only))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissMoveFailures() }) {
                    Text(stringResource(Res.string.action_keep_in_library))
                }
            }
        )
    }

    fun clearSelection() {
        selectedBookKeys = emptySet()
        isSelectionMode = false
    }

    fun selectEntry(entry: CatalogListEntry) {
        // After a search it would cover the bar with the actions
        keyboard?.hide()
        isSelectionMode = true
        selectedBookKeys = selectedBookKeys + entry.selectionKey
    }

    fun toggleSelected(entry: CatalogListEntry) {
        selectedBookKeys = if (selectedBookKeys.contains(entry.selectionKey)) {
            selectedBookKeys - entry.selectionKey
        } else {
            selectedBookKeys + entry.selectionKey
        }
    }

    fun executeItemTap(entry: CatalogListEntry) {
        if (isSelectionMode) {
            toggleSelected(entry)
            return
        }
        when (tapAction) {
            LibraryBookTapAction.OpenBook -> onOpenBook(entry.book)
            LibraryBookTapAction.OpenBookInfo -> onOpenBookInfo(entry.book)
        }
    }

    fun menuOf(entry: CatalogListEntry) = buildList {
        if (entry.seriesName != null) {
            add(MenuEntry(Res.string.series_open, Icons.Outlined.CollectionsBookmark) { onOpenSeries(entry.book) })
        } else {
            addAll(bookMenu({ onOpenBook(entry.book) }, { onOpenBookInfo(entry.book) }))
        }
        add(MenuEntry(Res.string.library_select, Icons.Filled.Check) { selectEntry(entry) })
        if (entry.seriesName == null) add(MenuEntry(Res.string.delete, Icons.Outlined.Delete, isDangerous = true) { booksToDelete = entry.selectedBooks })
    }

    val selectedEntries = catalogEntries.filter { selectedBookKeys.contains(it.selectionKey) }
    val selectedBooks = selectedEntries.flatMap { it.selectedBooks }
    // One series on its own can be changed as a whole
    val selectedSeries = selectedEntries.singleOrNull()?.seriesName

    val hasSeriesToAddTo = remember(allBooks, selectedBooks) {
        // Without a selection nobody asks, and this has to look at the whole library
        selectedBooks.isNotEmpty() && seriesToAddTo(allBooks, selectedBooks).isNotEmpty()
    }

    SeriesActionDialogs(
        action = seriesAction,
        seriesName = seriesOfAction,
        viewModel = viewModel,
        bookCoverManager = bookCoverManager,
        onDeleteBooks = onDeleteBooks,
        onDismiss = { seriesAction = null },
        onDone = {
            seriesAction = null
            clearSelection()
        }
    )

    if (showSuggestions) {
        SeriesSuggestionsSheet(viewModel = viewModel, bookCoverManager = bookCoverManager, onDismiss = { showSuggestions = false })
    }

    if (showAddToSeries) {
        AddToSeriesSheet(
            books = selectedBooks,
            viewModel = viewModel,
            bookCoverManager = bookCoverManager,
            onDismiss = { showAddToSeries = false },
            onDone = {
                showAddToSeries = false
                clearSelection()
            }
        )
    }

    if (showNewSeries) {
        NewSeriesDialog(
            books = selectedBooks,
            viewModel = viewModel,
            onDismiss = { showNewSeries = false },
            onDone = {
                showNewSeries = false
                clearSelection()
            }
        )
    }

    EscapeHandler(isSelectionMode) { clearSelection() }
    EscapeHandler(searchFocused) { focusManager.clearFocus() }

    LaunchedEffect(isSelectionMode) {
        onSelectionModeChanged(isSelectionMode)
    }

    booksToDelete?.let { chosen ->
        DeleteBooksDialog(chosen, onDismiss = { booksToDelete = null }) { isEverywhere ->
            booksToDelete = null
            onDeleteBooks(chosen, isEverywhere)
        }
    }

    if (showDeleteSelectionDialog) {
        DeleteBooksDialog(selectedBooks, onDismiss = { showDeleteSelectionDialog = false }) { isEverywhere ->
            showDeleteSelectionDialog = false
            onDeleteBooks(selectedBooks, isEverywhere)
            clearSelection()
        }
    }

    fun submitSearch() {
        val normalized = searchDraft.trim()
        if (normalized != searchQuery) {
            viewModel.updateSearchQuery(normalized)
        }
    }

    if (showFilters) {
        LibraryFiltersDialog(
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
            val sidebar = LocalSidebar.current
            if (sidebar?.isShown == true) ShelfToolbar(
                sidebar = sidebar,
                query = searchQuery,
                onSearch = viewModel::updateSearchQuery,
                onSearchFocused = { searchFocused = it },
                sorting = sorting,
                onSort = viewModel::updateSorting,
                filterCount = activeFilterCount,
                onShowFilters = {
                    filterSessionId += 1
                    showFilters = true
                },
                onRefresh = onRefresh,
                onImport = onOpenImport,
                onBrowse = onOpenBrowse
            ) else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .height(56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isSearchExpanded,
                    enter = androidx.compose.animation.expandHorizontally() + androidx.compose.animation.fadeIn(),
                    exit = androidx.compose.animation.shrinkHorizontally() + androidx.compose.animation.fadeOut()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ToolbarCircleButton(
                            onClick = { sortMenuExpanded = true },
                            contentDescription = stringResource(
                                when (sorting.sortType) {
                                    BookSortType.SortByAuthor -> if (sorting.sortDesc) Res.string.by_author_descending else Res.string.by_author_ascending
                                    BookSortType.SortByTitle -> if (sorting.sortDesc) Res.string.by_title_descending else Res.string.by_title_ascending
                                    BookSortType.SortBySeries -> if (sorting.sortDesc) Res.string.by_series_descending else Res.string.by_series_ascending
                                    BookSortType.SortByLastReadTime -> if (sorting.sortDesc) Res.string.by_reading_date_descending else Res.string.by_reading_date_ascending
                                    else -> Res.string.by_author_ascending
                                }
                            ),
                            painter = rememberVectorPainter(Icons.Outlined.Sort)
                        )

                        Spacer(modifier = Modifier.width(12.dp))
                    }
                }

                TextField(
                    value = searchDraft,
                        onValueChange = { searchDraft = it },
                        modifier = Modifier
                            .weight(1f)
                            .height(56.dp)
                            .onFocusChanged { state ->
                                searchFocused = state.isFocused
                                if (!state.isFocused) {
                                    submitSearch()
                                }
                            },
                        placeholder = {
                            MarqueeText(
                                text = stringResource(Res.string.library_searchbar_hint),
                                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = TextUnit.Unspecified),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = null
                            )
                        },
                        trailingIcon = {
                            if (searchDraft.isNotEmpty()) {
                                IconButton(onClick = {
                                    searchDraft = ""
                                    if (searchQuery.isNotEmpty()) {
                                        viewModel.updateSearchQuery("")
                                    }
                                }) {
                                    Icon(
                                        imageVector = Icons.Filled.Clear,
                                        contentDescription = stringResource(Res.string.clear)
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            submitSearch()
                            focusManager.clearFocus()
                        })
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isSearchExpanded,
                        enter = androidx.compose.animation.expandHorizontally() + androidx.compose.animation.fadeIn(),
                        exit = androidx.compose.animation.shrinkHorizontally() + androidx.compose.animation.fadeOut()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(modifier = Modifier.width(12.dp))

                        BadgedBox(
                            badge = {
                                if (activeFilterCount > 0) {
                                    Badge {
                                        Text(text = if (activeFilterCount > 9) "9+" else activeFilterCount.toString())
                                    }
                                }
                            }
                        ) {
                            ToolbarCircleButton(
                                onClick = {
                                    filterSessionId += 1
                                    showFilters = true
                                },
                                contentDescription = stringResource(Res.string.filters),
                                painter = rememberVectorPainter(Icons.Outlined.Sliders)
                            )
                        }
                        }
                    }
                }

            Box {
                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false }
                ) {
                    val sortOptions = listOf(
                        Triple(BookSortType.SortByAuthor, false, Res.string.by_author_ascending),
                        Triple(BookSortType.SortByAuthor, true, Res.string.by_author_descending),
                        Triple(BookSortType.SortByTitle, false, Res.string.by_title_ascending),
                        Triple(BookSortType.SortByTitle, true, Res.string.by_title_descending),
                        Triple(BookSortType.SortBySeries, false, Res.string.by_series_ascending),
                        Triple(BookSortType.SortBySeries, true, Res.string.by_series_descending),
                        Triple(BookSortType.SortByLastReadTime, false, Res.string.by_reading_date_ascending),
                        Triple(BookSortType.SortByLastReadTime, true, Res.string.by_reading_date_descending)
                    )
                    sortOptions.forEach { (type, desc, resId) ->
                        DropdownMenuItem(
                            text = { Text(stringResource(resId)) },
                            onClick = {
                                viewModel.updateSorting(BooksSorting(type, desc))
                                sortMenuExpanded = false
                            }
                        )
                    }
                }
            }
            }

            if (isLoading && books.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (books.isEmpty()) {
                EmptyCatalogMessage(
                    isLibraryEmpty = allBooks.isEmpty(),
                    onOpenImport = onOpenImport
                )
            } else {
                // Three covers next to each other on a phone, five on a tablet held upright
                val wide = isWideWindow
                // The rows above and below stay ready, so that a flick doesn't have to wait for them
                val gridState = rememberLazyGridState(cacheWindow = LazyLayoutCacheWindow(aheadFraction = .6f, behindFraction = .4f))
                // Not while the user is looking for something, or doing something else with the books
                val hasNotice = suggestions.isNotEmpty() && !isSelectionMode && searchQuery.isEmpty() && filters.isEmpty()
                LaunchedEffect(hasNotice) {
                    // The grid stays with the book that was the first one, and what comes before it would not be seen
                    if (hasNotice && gridState.firstVisibleItemIndex <= 1 && gridState.firstVisibleItemScrollOffset == 0) gridState.scrollToItem(0)
                }
                val window = LocalWindowInfo.current
                Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(if (wide) 132.dp else 100.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = if (wide) 32.dp else 18.dp,
                        end = if (wide) 32.dp else 18.dp,
                        top = 20.dp,
                        // The last row must be able to leave the button (or the bar) behind it
                        bottom = if (isSelectionMode && selectedBooks.isNotEmpty()) 160.dp else 104.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(if (wide) 28.dp else 18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    if (hasNotice) {
                        item(key = "seriesSuggestions", span = { GridItemSpan(maxLineSpan) }, contentType = "notice") {
                            SeriesSuggestionsNotice(suggestions, onOpen = { showSuggestions = true })
                        }
                    }
                    items(catalogEntries, key = { it.selectionKey }, contentType = { it.seriesBooks != null }) { entry ->
                        WithMenu(entries = { menuOf(entry) }) { CatalogBook(
                            entry = entry,
                            icon = entry.seriesName?.let { seriesIcons[it] },
                            bookCoverManager = bookCoverManager,
                            coverWidth = LibraryUiDefaults.shelfCoverWidth(wide),
                            isSelectionMode = isSelectionMode,
                            selected = selectedBookKeys.contains(entry.selectionKey),
                            onClick = {
                                when {
                                    hasMouse && window.keyboardModifiers.isCtrlPressed -> if (isSelectionMode) toggleSelected(entry) else selectEntry(entry)
                                    entry.seriesName != null && !isSelectionMode -> onOpenSeries(entry.book)
                                    else -> executeItemTap(entry)
                                }
                            },
                            onLongClick = { selectEntry(entry) }
                        ) }
                    }
                }
                PageScrollbar(gridState)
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { clearSelection() }) {
                            Text(stringResource(Res.string.deselect))
                        }
                        Text(
                            text = selectedSeries ?: stringResource(Res.string.library_selected_count, selectedBooks.size),
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            style = MaterialTheme.typography.titleSmall,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (selectedSeries != null) {
                        SeriesTools(onAction = {
                            seriesOfAction = selectedSeries
                            seriesAction = it
                        })
                    } else if (selectedBooks.isNotEmpty()) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            BookTool(
                                Icons.Outlined.CollectionsBookmark, stringResource(Res.string.series_new),
                                { showNewSeries = true }, Modifier.weight(1f)
                            )
                            if (hasSeriesToAddTo) {
                                BookTool(
                                    Icons.Outlined.LibraryAdd, stringResource(Res.string.series_add_books),
                                    { showAddToSeries = true }, Modifier.weight(1f)
                                )
                            }
                            if (isPickingForSync) {
                                val areAllChosen = selectedBooks.all { it.fileInfo.fingerprint in syncState.chosen }
                                BookTool(
                                    if (areAllChosen) Icons.Outlined.SyncDisabled else Icons.Outlined.Sync,
                                    stringResource(if (areAllChosen) Res.string.book_sync_stop else Res.string.book_sync),
                                    {
                                        DeviceSync.current.choose(selectedBooks, !areAllChosen)
                                        clearSelection()
                                    }, Modifier.weight(1f)
                                )
                            }
                            BookTool(
                                Icons.Outlined.Delete, stringResource(Res.string.delete),
                                { showDeleteSelectionDialog = true }, Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A book on the shelf, or a whole series as a pile of books. */
@Composable
private fun CatalogBook(
    entry: CatalogListEntry,
    icon: SeriesIcon?,
    bookCoverManager: BookCovers?,
    coverWidth: Dp,
    isSelectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val book = entry.book
    val series = entry.seriesBooks?.takeIf { it.size > 1 }
    val widthPx = with(LocalDensity.current) { coverWidth.roundToPx() }
    val isSelected = isSelectionMode && selected
    val front = series?.chosenFor(icon) ?: book
    val picture = icon?.takeIf { it.isPicture && series != null }
    val cover = if (picture != null) {
        rememberSeriesPicture(entry.seriesName.orEmpty(), picture, book, bookCoverManager, widthPx)
    } else {
        rememberShelfCover(front, bookCoverManager, widthPx)
    }
    // All of them can be seen behind a picture, which is none of the books
    val behind = series?.filter { picture != null || it !== front }?.take(3)?.map { key(it.id) { rememberShelfCover(it, bookCoverManager, widthPx) } }
    val title = if (series == null) {
        book.title?.ifBlank { null } ?: book.fileInfo.fileName ?: stringResource(Res.string.untitled)
    } else {
        book.series.orEmpty().ifEmpty { stringResource(Res.string.series) }
    }
    val subtitle = when {
        series == null && book.isGhostBook -> stringResource(Res.string.book_file_missing)
        series != null -> pluralStringResource(Res.plurals.library_series_books, series.size, series.size)
        else -> remember(book) { book.authorsToString(", ").trim() }
    }
    ShelfBook(
        cover = cover,
        behind = behind.orEmpty(),
        title = title,
        subtitle = subtitle,
        readFraction = if (series == null) book.readFraction else null,
        selected = isSelected,
        missing = rememberMissingMark(picture == null && front.isGhostBook),
        // On a series only if none of its books can be read
        lock = rememberLockMark(series?.all { it.isEncrypted } ?: book.isEncrypted),
        modifier = Modifier
            .then(if (series == null) Modifier.bookPlace(book, cover, SHELF_RATIO) else Modifier)
            .combinedClickable(interactionSource = null, indication = LiftIndication, onClick = onClick, onLongClick = onLongClick)
            .semantics(mergeDescendants = true) { this.selected = isSelected }
    )
}

@Composable
private fun ToolbarCircleButton(
    onClick: () -> Unit,
    contentDescription: String,
    painter: Painter
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
        shadowElevation = 0.dp,
        modifier = Modifier.size(56.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(painter = painter, contentDescription = contentDescription)
        }
    }
}

private fun buildCatalogEntries(
    books: List<BookInfo>,
    allBooks: List<BookInfo>
): List<CatalogListEntry> {
    val booksBySeries = groupBooksBySeries(allBooks)
    val entries = ArrayList<CatalogListEntry>(books.size)
    val listedSeries = HashSet<String>()
    val visibleGroups = books.groupBy { normalizeSeriesName(it.series) }

    for (book in books) {
        val seriesName = normalizeSeriesName(book.series)
        val visibleSeriesBooks = if (seriesName.isEmpty()) null else visibleGroups[seriesName].orEmpty()
        if (visibleSeriesBooks != null && visibleSeriesBooks.size > 1) {
            val seriesBooks = booksBySeries[seriesName].orEmpty()
            val representative = seriesBooks.representative() ?: book
            if (listedSeries.add(seriesName)) {
                entries.add(CatalogListEntry("series:$seriesName", representative, seriesBooks))
            }
        } else {
            entries.add(CatalogListEntry(bookItemStableKey(book), book))
        }
    }

    return entries
}


@Composable
private fun LibraryFiltersDialog(
    sessionId: Int,
    initialFilters: BookFilters,
    onDismiss: () -> Unit,
    onAccept: (BookFilters) -> Unit
) {
    val accessor = remember(sessionId) { AppServices.current.connectToLibrary() }
    val filterViewModel: LibraryFilterViewModel = viewModel(key = "libraryFilters_$sessionId") { LibraryFilterViewModel() }

    DisposableEffect(accessor) {
        onDispose { accessor.close() }
    }

    LaunchedEffect(filterViewModel, initialFilters, accessor) {
        filterViewModel.init(initialFilters, accessor)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = fullWindowDialog(dismissOnClickOutside = false)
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
