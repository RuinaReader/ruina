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

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.ui.components.book.FlatBook
import org.eu.nl.syu.yareader.ui.components.book.bookPlace
import org.eu.nl.syu.yareader.ui.components.book.readFraction
import org.eu.nl.syu.yareader.ui.components.book.rememberBookLook
import org.eu.nl.syu.yareader.ui.theme.Literata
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.ui.components.WavyHorizontalDivider
import org.eu.nl.syu.yareader.viewmodel.LibraryFilterViewModel
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel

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
                if (isLibraryEmpty) R.string.library_empty_title else R.string.library_no_matches_title
            ),
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = stringResource(
                if (isLibraryEmpty) R.string.library_empty_message else R.string.library_no_matches_message
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (isLibraryEmpty) {
            FilledTonalButton(onClick = onOpenImport) {
                Text(stringResource(R.string.library_empty_action))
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
}

@Composable
fun LibraryCatalogScreen(
    activity: FragmentActivity,
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    tapAction: LibraryBookTapAction,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onOpenSeries: (BookInfo) -> Unit,
    onDeleteBooks: (Collection<BookInfo>) -> Unit,
    onSelectionModeChanged: (Boolean) -> Unit,
    onOpenImport: () -> Unit
) {
    val books by viewModel.catalogBooks.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val sorting by viewModel.sorting.collectAsState()
    val filters by viewModel.filters.collectAsState()
    val allBooks by viewModel.allBooks.collectAsState()
    val focusManager = LocalFocusManager.current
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
    val moveFailures by viewModel.moveFailures.collectAsState()
    val isSearchExpanded = searchFocused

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

    fun clearSelection() {
        selectedBookKeys = emptySet()
        isSelectionMode = false
    }

    fun selectEntry(entry: CatalogListEntry) {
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

    val selectedBooks = catalogEntries
        .filter { selectedBookKeys.contains(it.selectionKey) }
        .flatMap { it.selectedBooks }

    LaunchedEffect(isSelectionMode) {
        onSelectionModeChanged(isSelectionMode)
    }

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
                                    DBService.BookSortType.SortByAuthor -> if (sorting.sortDesc) R.string.by_author_descending else R.string.by_author_ascending
                                    DBService.BookSortType.SortByTitle -> if (sorting.sortDesc) R.string.by_title_descending else R.string.by_title_ascending
                                    DBService.BookSortType.SortBySeries -> if (sorting.sortDesc) R.string.by_series_descending else R.string.by_series_ascending
                                    DBService.BookSortType.SortByLastReadTime -> if (sorting.sortDesc) R.string.by_reading_date_descending else R.string.by_reading_date_ascending
                                    else -> R.string.by_author_ascending
                                }
                            ),
                            painter = painterResource(R.drawable.ic_action_sort_desc)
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
                                text = stringResource(R.string.library_searchbar_hint),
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
                                        contentDescription = stringResource(R.string.clear)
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
                                contentDescription = stringResource(R.string.filters),
                                painter = painterResource(R.drawable.ic_action_filter)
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
                val wide = LocalConfiguration.current.screenWidthDp >= 600
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (wide) 132.dp else 100.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = if (wide) 32.dp else 18.dp,
                        end = if (wide) 32.dp else 18.dp,
                        top = 20.dp,
                        // The last row must be able to leave the button (or the bar) behind it
                        bottom = 104.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(if (wide) 28.dp else 18.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(catalogEntries, key = { it.selectionKey }, contentType = { it.seriesBooks != null }) { entry ->
                        CatalogBook(
                            entry = entry,
                            bookCoverManager = bookCoverManager,
                            coverWidth = LibraryUiDefaults.shelfCoverWidth(wide),
                            isSelectionMode = isSelectionMode,
                            selected = selectedBookKeys.contains(entry.selectionKey),
                            onClick = {
                                val isSeries = (entry.seriesBooks?.size ?: 0) > 1
                                if (isSeries && !isSelectionMode) onOpenSeries(entry.book) else executeItemTap(entry)
                            },
                            onLongClick = { selectEntry(entry) }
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
                        text = stringResource(R.string.library_selected_count, selectedBooks.size),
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

/** A book on the shelf, or a whole series as a pile of books. */
@Composable
private fun CatalogBook(
    entry: CatalogListEntry,
    bookCoverManager: BookCoverManager?,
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
    val pressed = remember { MutableInteractionSource() }
    val isPressed by pressed.collectIsPressedAsState()
    // The book is lifted towards you
    val lift by animateFloatAsState(if (isPressed || isSelected) 1f else 0f, label = "lift")
    Column(
        modifier = Modifier
            .alpha(if (book.isGhostBook) 0.5f else 1f)
            .combinedClickable(interactionSource = pressed, indication = null, onClick = onClick, onLongClick = onLongClick)
            .semantics(mergeDescendants = true) { this.selected = isSelected }
    ) {
        // Books stand on one line, however high they are
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(.64f)
                .graphicsLayer {
                    translationY = -6.dp.toPx() * lift
                    scaleX = 1f + .03f * lift
                    scaleY = 1f + .03f * lift
                },
            contentAlignment = Alignment.BottomCenter
        ) {
            series?.drop(1)?.take(2)?.reversed()?.forEachIndexed { index, other ->
                val look by rememberBookLook(other, bookCoverManager, widthPx)
                val behind = minOf(series.size - 1, 2) - index
                FlatBook(
                    look = look,
                    readFraction = null,
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .graphicsLayer {
                            rotationZ = behind * 4.5f
                            translationX = behind * 5.dp.toPx()
                            transformOrigin = TransformOrigin(0f, 1f)
                        }
                )
            }
            val look by rememberBookLook(book, bookCoverManager, widthPx)
            FlatBook(
                look = look,
                readFraction = if (series == null) book.readFraction else null,
                modifier = if (series == null) Modifier.bookPlace(book, look) else Modifier.padding(horizontal = 6.dp),
                selected = isSelected
            )
        }
        if (series == null) {
            BookCaption(book, Modifier.padding(top = 14.dp))
        } else {
            SeriesCaption(book.series.orEmpty(), series.size, Modifier.padding(top = 14.dp))
        }
        if (book.isGhostBook) {
            Text(
                text = stringResource(R.string.file_is_missing_it_may_have_been_deleted),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun SeriesCaption(name: String, count: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier.heightIn(min = 62.dp)) {
        Text(
            text = name.ifEmpty { stringResource(R.string.series) },
            style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = pluralStringResource(R.plurals.library_series_books, count, count),
            modifier = Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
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
    val visibleGroups = books.groupBy { normalizeSeriesName(it.series) }

    for (book in books) {
        val seriesName = normalizeSeriesName(book.series)
        val visibleSeriesBooks = if (seriesName.isEmpty()) null else visibleGroups[seriesName].orEmpty()
        if (visibleSeriesBooks != null && visibleSeriesBooks.size > 1) {
            val seriesBooks = booksBySeries[seriesName].orEmpty()
            val representative = seriesBooks.firstOrNull { !it.isGhostBook } ?: seriesBooks.firstOrNull() ?: book
            if (entries.none { it.selectionKey == "series:$seriesName" }) {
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
