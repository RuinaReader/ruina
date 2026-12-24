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

@file:OptIn(androidx.compose.material.ExperimentalMaterialApi::class)

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.NotInterested
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.components.statusBarScaffoldContentWindowInsets
import org.eu.nl.syu.yareader.ui.components.WavyHorizontalDivider
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobooksScreen

private data class BottomDestination(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

@Composable
fun LibraryScreen(
    onShowSettings: () -> Unit,
    onShowAbout: () -> Unit,
    onShowHistory: () -> Unit,
    onShowBookmarks: () -> Unit,
    onShowDebug: () -> Unit,
    incognitoMode: Boolean,
    showIncognitoStrip: Boolean = false,
    onToggleIncognito: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenBrowse: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onOpenAudiobookOverview: (Long) -> Unit,
    initialPage: Int,
    activity: FragmentActivity,
    libraryViewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    bookTapAction: LibraryBookTapAction,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onOpenSeries: (BookInfo) -> Unit,
    onRemoveBookFromRecent: (BookInfo) -> Unit,
    onDeleteBooks: (Collection<BookInfo>) -> Unit
) {
    val appPrefs = activity.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
    val rememberLastTab = appPrefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_LAST_TAB, "0") == "1"
    val audiobooksEnabled = appPrefs.getString(PropNames.App.AUDIOBOOKS_ENABLED, "1") != "0"
    var selectedTab by rememberSaveable {
        mutableIntStateOf(
            (if (rememberLastTab) {
                appPrefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_LAST_TAB, initialPage.toString())?.toIntOrNull()
            } else {
                initialPage
            })?.coerceIn(0, 3) ?: initialPage.coerceIn(0, 3)
        )
    }
    var isLibrarySelectionMode by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val catalogBooks by libraryViewModel.catalogBooks.collectAsState()
    val isLoading by libraryViewModel.isLoading.collectAsState()
    val destinations = listOf(
        BottomDestination(stringResource(R.string.tab_home), Icons.Outlined.Home),
        BottomDestination(stringResource(R.string.tab_ebooks), Icons.AutoMirrored.Outlined.MenuBook),
        BottomDestination(stringResource(R.string.tab_audiobooks), Icons.Outlined.Headphones),
        BottomDestination(stringResource(R.string.tab_more), Icons.Outlined.MoreHoriz)
    )

    LaunchedEffect(selectedTab) {
        if (rememberLastTab) {
            appPrefs.edit().putString(SettingsPrefs.PREF_KEY_LIBRARY_LAST_TAB, selectedTab.toString()).apply()
        }
        if (selectedTab == 0) {
            libraryViewModel.loadHomeDashboard()
        }
    }

    LaunchedEffect(selectedTab, density, bookCoverManager, catalogBooks) {
        if (selectedTab != 1) return@LaunchedEffect
        val manager = bookCoverManager ?: return@LaunchedEffect
        val (coverWidthPx, coverHeightPx) = LibraryUiDefaults.coverRequestSizePx(
            density,
            LibraryUiDefaults.CATALOG_COVER_HEIGHT
        )
        manager.warmUpBookCoverDrawables(
            catalogBooks,
            coverWidthPx,
            coverHeightPx,
            maxCount = LibraryUiDefaults.COVER_WARMUP_MAX_ITEMS
        )
    }

    Scaffold(
        contentWindowInsets = statusBarScaffoldContentWindowInsets(showIncognitoStrip),
        bottomBar = {
            NavigationBar {
                destinations.forEachIndexed { index, destination ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(destination.icon, contentDescription = destination.label) },
                        label = { Text(destination.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (selectedTab) {
                0 -> HomeDashboardScreen(
                    viewModel = libraryViewModel,
                    bookCoverManager = bookCoverManager,
                    onOpenBook = onOpenBook,
                    onOpenBookInfo = onOpenBookInfo,
                    onShowHistory = onShowHistory
                )
                1 -> LibraryTabScreen(
                    activity = activity,
                    viewModel = libraryViewModel,
                    bookCoverManager = bookCoverManager,
                    tapAction = bookTapAction,
                    onOpenBook = onOpenBook,
                    onOpenBookInfo = onOpenBookInfo,
                    onOpenSeries = onOpenSeries,
                    onRemoveBookFromRecent = onRemoveBookFromRecent,
                    onDeleteBooks = onDeleteBooks,
                    isSelectionMode = isLibrarySelectionMode,
                    onSelectionModeChanged = { isLibrarySelectionMode = it },
                    onOpenImport = onOpenImport,
                    onOpenBrowse = onOpenBrowse,
                    onRefreshLibrary = onRefreshLibrary
                )
                2 -> {
                    if (audiobooksEnabled) {
                        AudiobooksScreen(onOpenAudiobook = onOpenAudiobookOverview)
                    } else {
                        DisabledAudiobooksTab()
                    }
                }
                3 -> MoreScreen(
                    incognitoMode = incognitoMode,
                    onToggleIncognito = onToggleIncognito,
                    onShowBookmarks = onShowBookmarks,
                    onShowHistory = onShowHistory,
                    onShowSettings = onShowSettings,
                    onShowAbout = onShowAbout,
                    onShowDebug = onShowDebug
                )
            }
        }
    }
}

@Composable
private fun DisabledAudiobooksTab() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.NotInterested,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(text = stringResource(R.string.audiobooks_disabled_title), style = MaterialTheme.typography.titleLarge)
        Text(
            text = stringResource(R.string.audiobooks_disabled_message),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun HomeDashboardScreen(
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onShowHistory: () -> Unit
) {
    val currentBook by viewModel.currentBook.collectAsState()
    val historyEntries by viewModel.homeHistoryEntries.collectAsState()
    val isLoading by viewModel.homeLoading.collectAsState()
    val density = LocalDensity.current

    LaunchedEffect(currentBook, historyEntries, bookCoverManager, density) {
        val manager = bookCoverManager ?: return@LaunchedEffect
        val books = buildList {
            currentBook?.let(::add)
            historyEntries.take(LibraryUiDefaults.COVER_WARMUP_MAX_ITEMS).forEach { add(it.bookInfo) }
        }
        if (books.isEmpty()) return@LaunchedEffect
        val (coverWidthPx, coverHeightPx) = LibraryUiDefaults.coverRequestSizePx(
            density,
            LibraryUiDefaults.RECENT_COVER_HEIGHT
        )
        manager.warmUpBookCoverDrawables(
            books,
            coverWidthPx,
            coverHeightPx,
            maxCount = LibraryUiDefaults.COVER_WARMUP_MAX_ITEMS
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.last_opened_book),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
        item {
            if (currentBook != null) {
                currentBook?.let { book ->
                    LibraryBookItem(
                        book = book,
                        bookCoverManager = bookCoverManager,
                        coverHeight = 132.dp,
                        isSelectionMode = false,
                        selected = false,
                        onClick = { onOpenBook(book) },
                        onLongClick = { onOpenBookInfo(book) },
                        seriesBooks = null
                    )
                }
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.home_no_active_book_title), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.home_no_active_book_message), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.reading_history),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.show),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onShowHistory)
                )
            }
        }

        if (isLoading && historyEntries.isEmpty()) {
            item {
                Text(text = stringResource(R.string.progress_task_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(historyEntries) { entry ->
                HistoryFeedCard(entry = entry, onClick = { onOpenBook(entry.bookInfo) })
            }
        }
    }
}

@Composable
private fun HistoryFeedCard(
    entry: LibraryViewModel.HomeHistoryEntry,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = entry.bookInfo.title ?: stringResource(R.string.untitled),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatDuration(entry.duration),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                text = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(entry.lastStartTime)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun LibraryTabScreen(
    activity: FragmentActivity,
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    tapAction: LibraryBookTapAction,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onOpenSeries: (BookInfo) -> Unit,
    onRemoveBookFromRecent: (BookInfo) -> Unit,
    onDeleteBooks: (Collection<BookInfo>) -> Unit,
    isSelectionMode: Boolean,
    onSelectionModeChanged: (Boolean) -> Unit,
    onOpenImport: () -> Unit,
    onOpenBrowse: () -> Unit,
    onRefreshLibrary: () -> Unit
) {
    var isFabExpanded by remember { mutableStateOf(false) }
    val isLoading by viewModel.isLoading.collectAsState()
    val refreshState = rememberPullRefreshState(isLoading, onRefresh = onRefreshLibrary)
    LaunchedEffect(isSelectionMode) {
        if (isSelectionMode) {
            isFabExpanded = false
        }
    }
    Box(modifier = Modifier.fillMaxSize().pullRefresh(refreshState)) {
        LibraryCatalogScreen(
            activity = activity,
            viewModel = viewModel,
            bookCoverManager = bookCoverManager,
            tapAction = tapAction,
            onOpenBook = onOpenBook,
            onOpenBookInfo = onOpenBookInfo,
            onOpenSeries = onOpenSeries,
            onDeleteBooks = onDeleteBooks,
            onSelectionModeChanged = onSelectionModeChanged,
            onOpenImport = onOpenImport
        )

        PullRefreshIndicator(
            refreshing = isLoading,
            state = refreshState,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        if (isFabExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.40f))
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) { isFabExpanded = false }
            )
        }

        ExpandableLibraryFabMenu(
            modifier = Modifier.align(Alignment.BottomEnd),
            visible = !isSelectionMode,
            expanded = isFabExpanded,
            onExpandedChanged = { isFabExpanded = it },
            onOpenImport = onOpenImport,
            onOpenBrowse = onOpenBrowse
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpandableLibraryFabMenu(
    modifier: Modifier = Modifier,
    visible: Boolean,
    expanded: Boolean,
    onExpandedChanged: (Boolean) -> Unit,
    onOpenImport: () -> Unit,
    onOpenBrowse: () -> Unit
) {
    if (!visible) return

    val fabCollapsedContainerColor = MaterialTheme.colorScheme.primaryContainer
    val fabExpandedContainerColor = MaterialTheme.colorScheme.primary
    val fabCollapsedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
    val fabExpandedContentColor = MaterialTheme.colorScheme.onPrimary

    FloatingActionButtonMenu(
        expanded = expanded,
        modifier = modifier.padding(16.dp),
        button = {
            ToggleFloatingActionButton(
                checked = expanded,
                onCheckedChange = onExpandedChanged,
                containerColor = { progress ->
                    if (progress < 0.5f) fabCollapsedContainerColor else fabExpandedContainerColor
                }
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Filled.Close else Icons.Filled.Add,
                    contentDescription = stringResource(R.string.import_or_browse),
                    tint = if (expanded) fabExpandedContentColor else fabCollapsedContentColor
                )
            }
        }
    ) {
        FloatingActionButtonMenuItem(
            onClick = {
                onExpandedChanged(false)
                onOpenImport()
            },
            text = { Text(text = stringResource(R.string.action_import)) },
            icon = { Icon(imageVector = Icons.Outlined.FileUpload, contentDescription = null) }
        )
        FloatingActionButtonMenuItem(
            onClick = {
                onExpandedChanged(false)
                onOpenBrowse()
            },
            text = { Text(text = stringResource(R.string.tab_browse)) },
            icon = { Icon(imageVector = Icons.Outlined.FolderOpen, contentDescription = null) }
        )
    }
}

@Composable
private fun MoreScreen(
    incognitoMode: Boolean,
    onToggleIncognito: () -> Unit,
    onShowBookmarks: () -> Unit,
    onShowHistory: () -> Unit,
    onShowSettings: () -> Unit,
    onShowAbout: () -> Unit,
    onShowDebug: () -> Unit
) {
    val items = listOfNotNull(
        MoreItem(stringResource(R.string.incognito_mode), Icons.Outlined.VisibilityOff, onToggleIncognito, trailingSwitch = true, switchChecked = incognitoMode),
        MoreItem(stringResource(R.string.action_bookmarks), Icons.Outlined.Bookmark, onShowBookmarks),
        MoreItem(stringResource(R.string.reading_history), Icons.Outlined.History, onShowHistory),
        MoreItem(stringResource(R.string.action_settings), Icons.Outlined.Settings, onShowSettings),
        MoreItem(stringResource(R.string.title_activity_about), Icons.Outlined.Info, onShowAbout),
        if (BuildConfig.DEBUG) MoreItem(stringResource(R.string.title_debug), Icons.Outlined.BugReport, onShowDebug) else null
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(0.dp, 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier.size(108.dp),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_logo),
                        contentDescription = stringResource(R.string.app_name),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        WavyHorizontalDivider(
            modifier = Modifier.fillMaxWidth().height(10.dp)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
        ) {
            items(items) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = item.onClick),
                   colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background)
                ) {
                    ListItem(
                        modifier = Modifier.padding(8.dp, 0.dp),
                        headlineContent = { Text(item.label) },
                        leadingContent = {
                            Icon(imageVector = item.icon, contentDescription = item.label, tint = MaterialTheme.colorScheme.primary)
                        },
                        trailingContent = {
                            if (item.trailingSwitch) {
                                Switch(
                                    checked = item.switchChecked,
                                    onCheckedChange = { item.onClick() }
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

private data class MoreItem(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val onClick: () -> Unit,
    val trailingSwitch: Boolean = false,
    val switchChecked: Boolean = false
)

private fun formatDuration(millis: Long): String {
    val seconds = millis / 1000
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}
