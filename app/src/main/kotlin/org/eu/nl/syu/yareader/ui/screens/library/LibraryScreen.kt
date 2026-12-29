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

@file:OptIn(androidx.compose.material.ExperimentalMaterialApi::class)

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.NotInterested
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import org.eu.nl.syu.yareader.ui.components.IncognitoButton
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.components.RibbonDestination
import org.eu.nl.syu.yareader.ui.components.RibbonNavigationBar
import org.eu.nl.syu.yareader.ui.components.statusBarScaffoldContentWindowInsets
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobooksScreen
import org.eu.nl.syu.yareader.ui.screens.audiobooks.ListeningBar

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
    onShowSyncQuestions: () -> Unit,
    homeLayout: String?,
    onCustomizeHome: () -> Unit,
    onShowDevices: () -> Unit,
    onOpenBrowse: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onOpenAudiobookOverview: (Long) -> Unit,
    onOpenAudioPlayer: (Long) -> Unit,
    initialPage: Int,
    activity: FragmentActivity,
    libraryViewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    bookTapAction: LibraryBookTapAction,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onOpenSeries: (BookInfo) -> Unit,
    onRemoveBookFromRecent: (BookInfo) -> Unit,
    onDeleteBooks: (Collection<BookInfo>, isEverywhere: Boolean) -> Unit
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
        RibbonDestination(stringResource(R.string.tab_home), Icons.Outlined.Home),
        RibbonDestination(stringResource(R.string.tab_ebooks), Icons.AutoMirrored.Outlined.MenuBook),
        RibbonDestination(stringResource(R.string.tab_audiobooks), Icons.Outlined.Headphones),
        RibbonDestination(stringResource(R.string.tab_more), Icons.Outlined.MoreHoriz)
    )

    LaunchedEffect(selectedTab) {
        if (rememberLastTab) {
            appPrefs.edit().putString(SettingsPrefs.PREF_KEY_LIBRARY_LAST_TAB, selectedTab.toString()).apply()
        }
        if (selectedTab == 0) {
            libraryViewModel.loadHomeDashboard()
        }
    }

    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    LaunchedEffect(selectedTab, density, isWide, bookCoverManager, catalogBooks) {
        if (selectedTab != 1) return@LaunchedEffect
        val manager = bookCoverManager ?: return@LaunchedEffect
        // The size that the shelf asks for: any other would be thrown away
        val coverWidthPx = with(density) { LibraryUiDefaults.shelfCoverWidth(isWide).roundToPx() }
        val coverHeightPx = coverWidthPx * 3 / 2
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
            Column {
                ListeningBar(onOpenAudioPlayer)
                RibbonNavigationBar(destinations, selectedTab, onSelect = { selectedTab = it })
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (selectedTab) {
                0 -> HomeScreen(
                    viewModel = libraryViewModel,
                    bookCoverManager = bookCoverManager,
                    onOpenBook = onOpenBook,
                    onOpenBookInfo = onOpenBookInfo,
                    onShowHistory = onShowHistory,
                    onShowBooks = { selectedTab = 1 },
                    onOpenImport = onOpenImport,
                    onShowSyncQuestions = onShowSyncQuestions,
                    layout = remember(homeLayout) { HomeLayout.of(homeLayout) },
                    onCustomize = onCustomizeHome,
                    onShowDevices = onShowDevices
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
                        AudiobooksScreen(onOpenAudiobook = onOpenAudiobookOverview, onOpenPlayer = onOpenAudioPlayer)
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
            // Home has its own place for it, and the last tab the switch
            if (selectedTab in 1..2) {
                IncognitoButton(
                    Modifier.align(Alignment.BottomStart).padding(16.dp).shadow(6.dp, CircleShape).background(MaterialTheme.colorScheme.background, CircleShape)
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
private fun LibraryTabScreen(
    activity: FragmentActivity,
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    tapAction: LibraryBookTapAction,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onOpenSeries: (BookInfo) -> Unit,
    onRemoveBookFromRecent: (BookInfo) -> Unit,
    onDeleteBooks: (Collection<BookInfo>, isEverywhere: Boolean) -> Unit,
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
            icon = { Icon(imageVector = Icons.Outlined.FileUpload, contentDescription = null) },
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
        FloatingActionButtonMenuItem(
            onClick = {
                onExpandedChanged(false)
                onOpenBrowse()
            },
            text = { Text(text = stringResource(R.string.tab_browse)) },
            icon = { Icon(imageVector = Icons.Outlined.FolderOpen, contentDescription = null) },
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    }
}
