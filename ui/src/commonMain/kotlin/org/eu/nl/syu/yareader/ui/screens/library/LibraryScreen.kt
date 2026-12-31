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
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.ui.platform.hasMouse
import org.eu.nl.syu.yareader.ui.platform.isWideWindow
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.ui.components.IncognitoButton
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.StatsSpan
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.components.LocalSidebar
import org.eu.nl.syu.yareader.ui.components.RibbonDestination
import org.eu.nl.syu.yareader.ui.components.RibbonNavigationBar
import org.eu.nl.syu.yareader.ui.components.LocalTabTop
import org.eu.nl.syu.yareader.ui.components.statusBarScaffoldContentWindowInsets
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobooksScreen
import org.eu.nl.syu.yareader.ui.screens.audiobooks.ListeningBar
import org.jetbrains.compose.resources.stringResource

@Composable
fun LibraryScreen(
    onShowSettings: () -> Unit,
    onShowAbout: () -> Unit,
    onShowHistory: (StatsSpan.Period) -> Unit,
    onShowRewind: (year: Int) -> Unit,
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
    libraryViewModel: LibraryViewModel,
    bookCoverManager: BookCovers?,
    bookTapAction: LibraryBookTapAction,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onOpenSeries: (BookInfo) -> Unit,
    onRemoveBookFromRecent: (BookInfo) -> Unit,
    onDeleteBooks: (Collection<BookInfo>, isEverywhere: Boolean) -> Unit
) {
    val appPrefs = AppServices.current.settings
    val rememberLastTab = appPrefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_LAST_TAB) == "1"
    val audiobooksEnabled = appPrefs.getString(PropNames.App.AUDIOBOOKS_ENABLED) != "0"
    val sidebar = LocalSidebar.current
    val hasSidebar = sidebar?.isShown == true
    val chosenTab = rememberSaveable {
        mutableIntStateOf(
            (if (rememberLastTab) {
                appPrefs.getString(SettingsPrefs.PREF_KEY_LIBRARY_LAST_TAB)?.toIntOrNull()
            } else {
                initialPage
            })?.coerceIn(0, 3) ?: initialPage.coerceIn(0, 3)
        )
    }
    // The last one is what the sidebar has too
    val selectedTab = if (sidebar == null) chosenTab.intValue else if (hasSidebar && sidebar.tab == 3) 0 else sidebar.tab
    val showTab = { tab: Int -> if (sidebar == null) chosenTab.intValue = tab else sidebar.tab = tab }
    var isLibrarySelectionMode by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val catalogBooks by libraryViewModel.catalogBooks.collectAsState()
    val isLoading by libraryViewModel.isLoading.collectAsState()
    val destinations = listOf(
        RibbonDestination(stringResource(Res.string.tab_home), Icons.Outlined.Home),
        RibbonDestination(stringResource(Res.string.tab_ebooks), Icons.AutoMirrored.Outlined.MenuBook),
        RibbonDestination(stringResource(Res.string.tab_audiobooks), Icons.Outlined.Headphones),
        RibbonDestination(stringResource(Res.string.tab_more), Icons.Outlined.MoreHoriz)
    )

    LaunchedEffect(selectedTab) {
        if (rememberLastTab) {
            appPrefs.change(SettingsPrefs.PREF_KEY_LIBRARY_LAST_TAB to selectedTab.toString())
        }
        if (selectedTab == 0) {
            libraryViewModel.loadHomeDashboard()
        }
    }

    val isWide = isWideWindow
    LaunchedEffect(selectedTab, density, isWide, bookCoverManager, catalogBooks) {
        if (selectedTab != 1) return@LaunchedEffect
        val manager = bookCoverManager ?: return@LaunchedEffect
        // The size that the shelf asks for: any other would be thrown away
        val coverWidthPx = with(density) { LibraryUiDefaults.shelfCoverWidth(isWide).roundToPx() }
        val coverHeightPx = coverWidthPx * 3 / 2
        manager.warmUp(
            catalogBooks,
            coverWidthPx,
            coverHeightPx,
            LibraryUiDefaults.COVER_WARMUP_MAX_ITEMS
        )
    }

    Scaffold(
        contentWindowInsets = statusBarScaffoldContentWindowInsets(showIncognitoStrip),
        bottomBar = {
            Column {
                ListeningBar(onOpenAudioPlayer)
                if (!hasSidebar) RibbonNavigationBar(destinations, selectedTab, onSelect = showTab)
            }
        }
    ) { paddingValues ->
        // Their paper goes on behind the status bar
        val hasPaper = selectedTab == 0 || (selectedTab == 2 && audiobooksEnabled)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues.withoutTop(hasPaper))
        ) {
            CompositionLocalProvider(LocalTabTop provides if (hasPaper) paddingValues.calculateTopPadding() else 0.dp) { when (selectedTab) {
                0 -> HomeScreen(
                    viewModel = libraryViewModel,
                    bookCoverManager = bookCoverManager,
                    onOpenBook = onOpenBook,
                    onOpenBookInfo = onOpenBookInfo,
                    onShowHistory = { onShowHistory(StatsSpan.Period.WEEK) },
                    onShowRewind = onShowRewind,
                    onShowBooks = { showTab(1) },
                    onOpenImport = onOpenImport,
                    onShowSyncQuestions = onShowSyncQuestions,
                    layout = remember(homeLayout) { HomeLayout.of(homeLayout) },
                    onCustomize = onCustomizeHome,
                    onShowDevices = onShowDevices
                )
                1 -> LibraryTabScreen(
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
                        AudiobooksScreen(onOpenAudiobookOverview, onOpenAudioPlayer)
                    } else {
                        DisabledAudiobooksTab()
                    }
                }
                3 -> MoreScreen(
                    incognitoMode = incognitoMode,
                    onToggleIncognito = onToggleIncognito,
                    onShowBookmarks = onShowBookmarks,
                    onShowHistory = { onShowHistory(StatsSpan.Period.YEAR) },
                    onShowSettings = onShowSettings,
                    onShowAbout = onShowAbout,
                    onShowDebug = onShowDebug
                )
            } }
            // Home has its own place for it, and the last tab the switch, like the sidebar
            if (selectedTab in 1..2 && !hasSidebar) {
                IncognitoButton(
                    Modifier.align(Alignment.BottomStart).padding(16.dp).shadow(6.dp, CircleShape).background(MaterialTheme.colorScheme.background, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun PaddingValues.withoutTop(isWithout: Boolean): PaddingValues {
    val direction = LocalLayoutDirection.current
    return if (isWithout) PaddingValues(start = calculateStartPadding(direction), end = calculateEndPadding(direction), bottom = calculateBottomPadding()) else this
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
        Text(text = stringResource(Res.string.audiobooks_disabled_title), style = MaterialTheme.typography.titleLarge)
        Text(
            text = stringResource(Res.string.audiobooks_disabled_message),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun LibraryTabScreen(
    viewModel: LibraryViewModel,
    bookCoverManager: BookCovers?,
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
    Box(modifier = Modifier.fillMaxSize().pullRefresh(refreshState, enabled = !hasMouse)) {
        LibraryCatalogScreen(
            viewModel = viewModel,
            bookCoverManager = bookCoverManager,
            tapAction = tapAction,
            onOpenBook = onOpenBook,
            onOpenBookInfo = onOpenBookInfo,
            onOpenSeries = onOpenSeries,
            onDeleteBooks = onDeleteBooks,
            onSelectionModeChanged = onSelectionModeChanged,
            onOpenImport = onOpenImport,
            onOpenBrowse = onOpenBrowse,
            onRefresh = onRefreshLibrary
        )

        // A wheel pulls it down but never lets go of it. There is a button instead
        if (!hasMouse) {
            PullRefreshIndicator(
                refreshing = isLoading,
                state = refreshState,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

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
            visible = !isSelectionMode && LocalSidebar.current?.isShown != true,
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
                    contentDescription = stringResource(Res.string.import_or_browse),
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
            text = { Text(text = stringResource(Res.string.action_import)) },
            icon = { Icon(imageVector = Icons.Outlined.FileUpload, contentDescription = null) },
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
        FloatingActionButtonMenuItem(
            onClick = {
                onExpandedChanged(false)
                onOpenBrowse()
            },
            text = { Text(text = stringResource(Res.string.tab_browse)) },
            icon = { Icon(imageVector = Icons.Outlined.FolderOpen, contentDescription = null) },
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    }
}
