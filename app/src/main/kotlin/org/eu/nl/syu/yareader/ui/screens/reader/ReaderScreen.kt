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

package org.eu.nl.syu.yareader.ui.screens.reader

import android.net.Uri
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import android.app.Activity
import androidx.core.view.WindowCompat
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import androidx.lifecycle.viewmodel.compose.viewModel
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.ui.theme.PaperTheme
import org.eu.nl.syu.yareader.ui.theme.isPageBehindBars
import org.eu.nl.syu.yareader.ui.components.LocalIncognito
import androidx.compose.material.icons.outlined.VisibilityOff
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.reader.SearchResultItem
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.reader.ReaderTtsUiState
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.ui.screens.reader.DefinitionHistoryScreen
import org.eu.nl.syu.yareader.ui.screens.SearchScreen
import org.eu.nl.syu.yareader.reader.ReaderView
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.ui.screens.settings.sync.ArrivalCard
import org.eu.nl.syu.yareader.ui.components.ExtensionActionButton
import org.eu.nl.syu.yareader.ui.components.KeepFullscreen
import org.eu.nl.syu.yareader.reader.StatusBarItem
import org.eu.nl.syu.yareader.reader.StatusBarLayout
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel
import org.eu.nl.syu.yareader.viewmodel.SearchViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private val log = SRLog.create("ReaderScreen")

@Composable
private fun BookmarkOverlay(
    bookmark: Bookmark,
    returnToPage: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onClose: () -> Unit,
    onGoBack: () -> Unit,
    offset: IntOffset,
    onOffsetChange: (IntOffset) -> Unit
) {
    val dragOffset = rememberUpdatedState(offset)
    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        Card(
            modifier = Modifier
                .offset { dragOffset.value }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        onOffsetChange(
                            IntOffset(
                                (dragOffset.value.x + dragAmount.x).roundToInt(),
                                (dragOffset.value.y + dragAmount.y).roundToInt()
                            )
                        )
                    }
                }
                .padding(8.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f))
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = bookmark.titleText ?: stringResource(R.string.action_bookmarks), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(text = bookmark.posText ?: stringResource(R.string.unknown), style = MaterialTheme.typography.bodySmall)
                    }
                    Row {
                        IconButton(onClick = onToggleExpanded) {
                            Icon(
                                if (expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                                contentDescription = stringResource(R.string.action_show_menu)
                            )
                        }
                        IconButton(onClick = onClose) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close))
                        }
                    }
                }
                if (expanded) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(text = bookmark.snippetText ?: bookmark.commentText ?: bookmark.posText ?: "", maxLines = 4, overflow = TextOverflow.Ellipsis)
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = onGoBack) {
                        Text(
                            if (returnToPage) {
                                stringResource(R.string.return_to_page)
                            } else {
                                stringResource(R.string.action_go_back)
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Composable wrapper for Reader destination.
 *
 * Phase 2 Reader route:
 * - Owns the Compose route shell for the reader destination
 * - Handles route lifecycle and back navigation through NavController
 *
 * @param route Reader route arguments (filePath, pageNo, sessionId, returnTarget)
 * @param navController Parent NavController for route-based navigation
 * @param onClose Callback when reader route should close (back button or explicit close)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    route: ReaderRoute,
    navController: NavController,
    readerViewModel: ReaderViewModel,
    isFullscreen: Boolean = false,
    isBackHandlerEnabled: Boolean = true,
    searchDbServiceAccessor: DBServiceAccessor? = null,
    searchDocView: EngineDocument? = null,
    searchBookInfo: BookInfo? = null,
    incognitoMode: Boolean = false,
    onArrivalAnswer: (DeviceSync.Arrival, Boolean) -> Unit = { _, _ -> },
    onSearchResultClick: (SearchResultItem) -> Unit = {},
    onBookmarkOpen: (Bookmark) -> Unit = {},
    onBookmarkEdit: (Bookmark) -> Unit = {},
    onBookmarkDelete: (Bookmark) -> Unit = {},
    onBookmarkEditSave: (Bookmark) -> Unit = {},
    onBookmarkEditDelete: (Bookmark) -> Unit = {},
    onBookmarkEditClose: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenBookInfo: () -> Unit = {},
    onOpenBookmarks: () -> Unit = {},
    onOpenRecentBooks: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenExit: () -> Unit = {},
    onNewBookmark: () -> Unit = {},
    onTtsPlay: () -> Unit = {},
    onTtsPlayPause: () -> Unit = {},
    onShowGoPanel: () -> Unit = {},
    onStyle: () -> Unit = {},
    onStartSelection: () -> Unit = {},
    onToggleFullscreen: () -> Unit = {},
    onOpenBook: () -> Unit = {},
    onBookmarkGoBack: () -> Unit = {},
    pageColor: Color = Color.White,
    inkColor: Color = Color.Black,
    statusBar: StatusBarLayout? = null,
    onRequestTocSnapshot: () -> Pair<List<ReaderTocItemUi>, Int>? = { null },
    onRequestGoState: () -> Pair<Int, Int>? = { null },
    onLoadChapters: suspend () -> List<ReaderTocItemUi> = { emptyList() },
    onLoadPosition: suspend () -> Pair<Int, Int>? = { null },
    onRequestTtsState: () -> ReaderTtsUiState? = { null },
    onRequestStyleSnapshot: () -> Pair<SRProperties, String>? = { null },
    onRequestTapZoneActionNames: () -> List<String> = { emptyList() },
    onSaveAllImages: () -> Unit = {},
    onSelectTocPage: (Int) -> Unit = {},
    onGoPrevChapter: () -> Unit = {},
    onGoNextChapter: () -> Unit = {},
    onGoPrevPage: () -> Unit = {},
    onGoNextPage: () -> Unit = {},
    onGoToPage: (Int) -> Unit = {},
    onTtsPrev: () -> Unit = {},
    onTtsNext: () -> Unit = {},
    onTtsSetVolume: (Int) -> Unit = {},
    onTtsSetSpeechRate: (Float) -> Unit = {},
    onTtsOpenOptions: () -> Unit = {},
    onTtsStopAndClose: () -> Unit = {},
    onSelectionCopyToClipboard: () -> Unit = {},
    onSelectionShare: () -> Unit = {},
    onSelectionNewBookmark: () -> Unit = {},
    onSelectionDefine: () -> Unit = {},
    onSelectionOpenDefinitionHistory: () -> Unit = {},
    onOpenDefinitionQuery: (String) -> Unit = {},
    onSelectionOpenDictionary: () -> Unit = {},
    onSelectionStickToWordBoundary: (Boolean) -> Unit = {},
    onSelectionClose: () -> Unit = {},
    onSelectionExtensionAction: (ExtensionActionButton) -> Unit = {},
    onExtensionAction: (ExtensionActionButton) -> Unit = {},
    onApplyStyleProps: (SRProperties) -> Unit = {},
    onCreateEngineView: ((android.content.Context) -> ReaderView)? = null,
    onAttachNativeHost: (FrameLayout) -> Unit = {},
    onDetachNativeHost: () -> Unit = {},
    onPauseReadingTimer: () -> Unit = {},
    onResumeReadingTimer: () -> Unit = {},
    onClose: () -> Unit = { navController.popBackStack() }
) {
    var showReaderMenu by remember { mutableStateOf(false) }
    var showReaderToc by remember { mutableStateOf(false) }
    var tocEntries by remember { mutableStateOf(emptyList<ReaderTocItemUi>()) }
    var tocCurrentPage by remember { mutableStateOf(-1) }
    var tocPageCount by remember { mutableStateOf(-1) }
    var showReaderGo by remember { mutableStateOf(false) }
    var goCurrentPage by remember { mutableStateOf(-1) }
    var goPageCount by remember { mutableStateOf(-1) }
    var showReaderTts by remember { mutableStateOf(false) }
    var ttsState by remember { mutableStateOf(ReaderTtsUiState()) }
    var showReaderStyle by remember { mutableStateOf(false) }
    var styleSnapshot by remember { mutableStateOf<Pair<SRProperties, String>?>(null) }
    var selectionPanel by readerViewModel.selectionPanel
    val showReaderSelection = selectionPanel != ReaderViewModel.SelectionPanel.Closed
    var showReaderSearch by remember { mutableStateOf(false) }
    var showReaderBookmarks by remember { mutableStateOf(false) }
    var showDefinitionHistory by remember { mutableStateOf(false) }
    var showReaderBookmarkEdit by remember { mutableStateOf(false) }
    var activeBookmarkEditItem by remember { mutableStateOf<Bookmark?>(null) }
    var activeBookmarkEditIsNew by remember { mutableStateOf(false) }
    var bookmarkOverlayExpanded by remember { mutableStateOf(true) }
    var bookmarkOverlayOffset by remember { mutableStateOf(IntOffset(24, 120)) }
    var showExitConfirm by remember { mutableStateOf(false) }
    val definitionHistoryViewModel: SearchViewModel = viewModel()
    val imageViewerControlsState = readerViewModel.imageViewerControlsState.value
    val bookLoadingState = readerViewModel.bookLoadingState.value

    log.debug("ReaderScreen: entered with route=${route.filePath}")

    // Initialize route arguments in ViewModel (persists across config changes)
    LaunchedEffect(route.filePath) {
        readerViewModel.initializeRoute(route)
    }

    // Keep the route lifecycle tied to the composable entry.
    DisposableEffect(route.filePath) {
        log.debug("ReaderScreen: route active for ${route.filePath}")

        onDispose {
            onDetachNativeHost()
            log.debug("ReaderScreen: route disposed")
        }
    }

    // Apply pending page jump (e.g. when returning from BookInfo after editing position)
    val pendingPage = readerViewModel.pendingJumpToPage.value
    LaunchedEffect(pendingPage) {
        if (pendingPage > 0) {
            delay(300)
            onGoToPage(pendingPage)
            readerViewModel.pendingJumpToPage.value = 0
        }
    }

    LaunchedEffect(readerViewModel.menuOpenRequestToken.value) {
        if (readerViewModel.menuOpenRequestToken.value > 0) {
            showReaderMenu = true
        }
    }

    LaunchedEffect(readerViewModel.tocOpenRequestToken.value) {
        if (readerViewModel.tocOpenRequestToken.value > 0) {
            val snapshot = onRequestTocSnapshot() ?: return@LaunchedEffect
            tocEntries = snapshot.first
            tocCurrentPage = snapshot.second
            showReaderToc = true
        }
    }

    LaunchedEffect(readerViewModel.goOpenRequestToken.value) {
        if (readerViewModel.goOpenRequestToken.value > 0) {
            val snapshot = onRequestGoState()?.takeIf { it.second > 0 } ?: onLoadPosition() ?: return@LaunchedEffect
            goCurrentPage = snapshot.first
            goPageCount = snapshot.second
            showReaderGo = true
        }
    }

    LaunchedEffect(readerViewModel.ttsOpenRequestToken.value) {
        if (readerViewModel.ttsOpenRequestToken.value > 0) {
            val snapshot = onRequestTtsState() ?: return@LaunchedEffect
            ttsState = snapshot
            showReaderTts = true
        }
    }

    LaunchedEffect(readerViewModel.styleOpenRequestToken.value) {
        if (readerViewModel.styleOpenRequestToken.value > 0) {
            styleSnapshot = onRequestStyleSnapshot()
            showReaderStyle = styleSnapshot != null
        }
    }

    LaunchedEffect(readerViewModel.searchOpenRequestToken.value) {
        if (readerViewModel.searchOpenRequestToken.value > 0) {
            showReaderSearch = true
        }
    }

    LaunchedEffect(readerViewModel.bookmarksOpenRequestToken.value) {
        if (readerViewModel.bookmarksOpenRequestToken.value > 0) {
            showReaderBookmarks = true
        }
    }

    LaunchedEffect(readerViewModel.definitionHistoryOpenRequestToken.value) {
        if (readerViewModel.definitionHistoryOpenRequestToken.value > 0) {
            showDefinitionHistory = true
        }
    }

    LaunchedEffect(showDefinitionHistory, searchDbServiceAccessor) {
        if (showDefinitionHistory) {
            definitionHistoryViewModel.initDefinitionHistory(searchDbServiceAccessor)
        }
    }

    LaunchedEffect(readerViewModel.bookmarkEditOpenRequestToken.value) {
        val editReq = readerViewModel.bookmarkEditRequest.value
        if (readerViewModel.bookmarkEditOpenRequestToken.value > 0 && editReq?.bookmark != null) {
            activeBookmarkEditItem = Bookmark(editReq.bookmark)
            activeBookmarkEditIsNew = editReq.isNew
            showReaderBookmarkEdit = true
        }
    }

    LaunchedEffect(readerViewModel.bookmarkFocusRequestToken.value) {
        bookmarkOverlayExpanded = true
    }

    // Pause reading timer when overlays/menus are open (but NOT for TTS)
    val tapZoneVisible = readerViewModel.tapZoneOverlayState.value.visible
    val shouldPauseTimer = showReaderMenu || showExitConfirm || showReaderToc || showReaderGo ||
            showReaderStyle || showReaderSelection || showReaderSearch ||
            showReaderBookmarks || showReaderBookmarkEdit || tapZoneVisible || incognitoMode ||
            readerViewModel.paused.value
    LaunchedEffect(shouldPauseTimer) {
        if (shouldPauseTimer) {
            onPauseReadingTimer()
        } else {
            onResumeReadingTimer()
        }
    }

    // Back navigation: close top-most reader overlay first; route pop is handled by NavHost.
    BackHandler(enabled = isBackHandlerEnabled && (
        showExitConfirm ||
            readerViewModel.closeImageViewer.value != null ||
            readerViewModel.focusedBookmark.value != null ||
            showReaderBookmarkEdit ||
            showReaderSearch ||
            showReaderBookmarks ||
            showDefinitionHistory ||
            showReaderMenu ||
            showReaderToc ||
            showReaderGo ||
            showReaderTts ||
            showReaderStyle ||
            showReaderSelection ||
            tapZoneVisible
    )) {
        when {
            showExitConfirm -> showExitConfirm = false
            readerViewModel.closeImageViewer.value != null -> readerViewModel.closeImageViewer.value?.invoke()
            readerViewModel.focusedBookmark.value != null -> {
                bookmarkOverlayExpanded = true
                readerViewModel.clearFocusedBookmark()
            }
            showReaderBookmarkEdit -> {
                showReaderBookmarkEdit = false
                activeBookmarkEditItem = null
                onBookmarkEditClose()
            }
            showReaderSearch -> showReaderSearch = false
            showReaderBookmarks -> showReaderBookmarks = false
            showDefinitionHistory -> showDefinitionHistory = false
            showReaderMenu -> showReaderMenu = false
            showReaderToc -> showReaderToc = false
            showReaderGo -> showReaderGo = false
            showReaderTts -> {
                showReaderTts = false
                onTtsStopAndClose()
            }
            showReaderStyle -> showReaderStyle = false
            showReaderSelection -> onSelectionClose()
            else -> Unit
        }
    }

    val accentColor = MaterialTheme.colorScheme.primary
    SideEffect { readerViewModel.accentColor = accentColor.toArgb() }
    PaperSystemBars(pageColor)
    // The page is still behind the system bars when a sheet is open
    val sheetProperties = remember(pageColor) {
        val isLight = pageColor.luminance() > .5f
        ModalBottomSheetProperties(isAppearanceLightStatusBars = isLight, isAppearanceLightNavigationBars = isLight)
    }

    // For the scrubber of the menu and the go-to panel
    var chapters by remember(route.filePath) { mutableStateOf(emptyList<ReaderTocItemUi>()) }
    LaunchedEffect(showReaderMenu, showReaderGo) {
        if (showReaderMenu || showReaderGo) chapters = onLoadChapters()
    }
    LaunchedEffect(showReaderToc) {
        if (!showReaderToc) return@LaunchedEffect
        val position = onLoadPosition()
        if (tocCurrentPage <= 0) tocCurrentPage = position?.first ?: -1
        tocPageCount = position?.second ?: -1
    }

    PaperScaffold(
        paper = pageColor,
        // On top of the bar of the reader too, not below it
        screens = {
            if (showReaderSearch) {
                val effectiveSearchBookInfo = searchBookInfo ?: BookInfo(route.filePath)
                Surface(modifier = Modifier.fillMaxSize()) {
                    SearchScreen(
                        dbServiceAccessor = searchDbServiceAccessor,
                        docView = searchDocView,
                        bookInfo = effectiveSearchBookInfo,
                        onNavigateBack = { showReaderSearch = false },
                        onSearchResultClick = { item ->
                            showReaderSearch = false
                            onSearchResultClick(item)
                        }
                    )
                }
            }

            if (showReaderBookmarks) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ReaderBookmarksScreen(
                        bookmarks = readerViewModel.readerBookmarks.value,
                        onBack = { showReaderBookmarks = false },
                        onAddBookmark = {
                            onNewBookmark()
                        },
                        onOpenBookmark = { bookmark ->
                            showReaderBookmarks = false
                            readerViewModel.focusBookmark(bookmark)
                            onBookmarkOpen(bookmark)
                        },
                        onEditBookmark = { bookmark ->
                            onBookmarkEdit(bookmark)
                        },
                        onDeleteBookmark = { bookmark ->
                            onBookmarkDelete(bookmark)
                        }
                    )
                }
            }

            if (showDefinitionHistory) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    DefinitionHistoryScreen(
                        history = definitionHistoryViewModel.definitionHistory.collectAsState().value,
                        onBack = { showDefinitionHistory = false },
                        onHistoryClick = { item -> onOpenDefinitionQuery(item.searchQuery) },
                        onRemoveItem = { item -> definitionHistoryViewModel.removeDefinitionLookup(item) },
                        onClearAll = { definitionHistoryViewModel.clearDefinitionHistory() }
                    )
                }
            }

            if (showReaderBookmarkEdit) {
                val activeBookmark = activeBookmarkEditItem
                if (activeBookmark != null) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        BookmarkEditScreen(
                            initialBookmark = activeBookmark,
                            isEditMode = !activeBookmarkEditIsNew,
                            onClose = {
                                showReaderBookmarkEdit = false
                                activeBookmarkEditItem = null
                                onBookmarkEditClose()
                            },
                            onSave = { updatedBookmark ->
                                showReaderBookmarkEdit = false
                                activeBookmarkEditItem = null
                                onBookmarkEditSave(updatedBookmark)
                            },
                            onDelete = { updatedBookmark ->
                                showReaderBookmarkEdit = false
                                activeBookmarkEditItem = null
                                onBookmarkEditDelete(updatedBookmark)
                            }
                        )
                    }
                } else {
                    LaunchedEffect(Unit) {
                        showReaderBookmarkEdit = false
                        onBookmarkEditClose()
                    }
                }
            }
        },
        contentWindowInsets = if (isFullscreen) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (!isFullscreen) {
                val incognito = LocalIncognito.current
                val context = LocalContext.current
                var currentTime by remember { mutableStateOf("") }
                val batteryState = readerViewModel.batteryState.value

                // Update time every minute
                LaunchedEffect(Unit) {
                    val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
                    currentTime = formatter.format(Date())
                    while (true) {
                        kotlinx.coroutines.delay(60_000)
                        currentTime = formatter.format(Date())
                    }
                }

                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = readerViewModel.bookTitle.value?.ifBlank { null }
                                    ?: Uri.decode(route.filePath).substringAfterLast('/'),
                                style = MaterialTheme.typography.titleMedium,
                                fontFamily = Literata,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    },
                    actions = {
                        // Not if the status bar of the page has them too
                        if (statusBar?.contains(StatusBarItem.CLOCK) != true && currentTime.isNotEmpty()) {
                            Text(
                                text = currentTime,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }
                        val pageShowsBattery = statusBar != null &&
                            (StatusBarItem.BATTERY in statusBar || StatusBarItem.BATTERY_PERCENT in statusBar)
                        if (!pageShowsBattery && batteryState.level >= 0) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 4.dp)
                            ) {
                                Icon(
                                    imageVector = if (batteryState.isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryFull,
                                    contentDescription = stringResource(R.string.status_battery),
                                    modifier = Modifier.padding(end = 2.dp)
                                )
                                Text(
                                    text = "${batteryState.level}%",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        if (incognito.hasEye && incognito.isEverywhere) {
                            IconButton(onClick = { incognito.toggle(context) }) {
                                Icon(incognito.icon, contentDescription = stringResource(incognito.action))
                            }
                        }
                        IconButton(onClick = { showReaderMenu = true }) {
                            Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.action_menu))
                        }
                        IconButton(onClick = onOpenSearch) {
                            Icon(Icons.Default.Search, contentDescription = stringResource(R.string.action_search))
                        }
                    },
                    // The bar is a part of the paper
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = pageColor,
                        titleContentColor = inkColor.copy(alpha = .78f),
                        navigationIconContentColor = inkColor.copy(alpha = .78f),
                        actionIconContentColor = inkColor.copy(alpha = .78f)
                    )
                )
            }
        }
    ) { padding ->
        // The page draws its status bar itself, in the colours of its paper
        val ribbonColor = MaterialTheme.colorScheme.primary.toArgb()
        val pageOffset = with(LocalDensity.current) {
            val left = padding.calculateLeftPadding(LocalLayoutDirection.current).roundToPx()
            IntOffset(left, padding.calculateTopPadding().roundToPx())
        }
        SideEffect {
            readerViewModel.readerView?.setPositionInWindow(pageOffset.x, pageOffset.y)
            readerViewModel.readerView?.setStatusAccentColor(ribbonColor)
        }
        Box(Modifier.fillMaxSize()) {
            Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.background),
            color = MaterialTheme.colorScheme.background
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    if (onCreateEngineView != null) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                onCreateEngineView(context)
                            }
                        )
                    } else {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { context ->
                                FrameLayout(context)
                            },
                            update = { host ->
                                onAttachNativeHost(host)
                            }
                        )
                    }
                    // Only a sign: a button would take the taps that turn the page
                    val incognito = LocalIncognito.current
                    if (isFullscreen && incognito.isOn && incognito.isEverywhere) {
                        Icon(
                            Icons.Outlined.VisibilityOff,
                            contentDescription = stringResource(R.string.incognito_mode),
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(16.dp),
                            tint = inkColor.copy(alpha = .5f)
                        )
                    }
                }

                // Brightness indicator overlay
                val brightness = readerViewModel.brightnessState.value
                if (brightness.visible) {
                    BrightnessIndicatorOverlay(
                        level = brightness.level,
                        isLeftEdge = brightness.isLeftEdge
                    )
                }

                // Tap zone overlay
                val tapZoneState = readerViewModel.tapZoneOverlayState.value
                if (tapZoneState.visible && tapZoneState.actionNames.size == 9) {
                    TapZoneHighlightOverlay(
                        actionNames = tapZoneState.actionNames,
                        keepUntilTapped = tapZoneState.keepUntilTapped,
                        onDismiss = { readerViewModel.hideTapZoneOverlay() }
                    )
                }

                if (readerViewModel.paused.value) {
                    PausedOverlay(onResume = { readerViewModel.paused.value = false })
                }

            if (showReaderMenu) {
                ModalBottomSheet(
                    onDismissRequest = { showReaderMenu = false },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    properties = sheetProperties,
                    dragHandle = null
                ) {
                    KeepFullscreen(isFullscreen)
                    // The reader only knows its page while it holds a picture of it. The engine always knows
                    var position by remember { mutableStateOf(onRequestGoState()?.takeIf { it.second > 0 }) }
                    LaunchedEffect(Unit) { if (position == null) position = onLoadPosition() }
                    ReaderMenuScreen(
                        page = position?.first ?: 0,
                        pageCount = position?.second ?: 0,
                        chapters = chapters,
                        onGoToPage = onGoToPage,
                        onNewBookmark = {
                            showReaderMenu = false
                            onNewBookmark()
                        },
                        onBookInfo = {
                            showReaderMenu = false
                            onOpenBookInfo()
                        },
                        onTtsPlay = {
                            showReaderMenu = false
                            onTtsPlay()
                        },
                        onToc = {
                            showReaderMenu = false
                            val snapshot = onRequestTocSnapshot() ?: return@ReaderMenuScreen
                            tocEntries = snapshot.first
                            tocCurrentPage = snapshot.second
                            showReaderToc = true
                        },
                        onBookmarks = {
                            showReaderMenu = false
                            onOpenBookmarks()
                        },
                        onStyle = {
                            showReaderMenu = false
                            styleSnapshot = onRequestStyleSnapshot()
                            showReaderStyle = styleSnapshot != null
                        },
                        onStartSelection = {
                            showReaderMenu = false
                            onStartSelection()
                        },
                        onSearch = {
                            showReaderMenu = false
                            onOpenSearch()
                        },
                        onOptions = {
                            showReaderMenu = false
                            onOpenSettings()
                        },
                        onToggleFullscreen = {
                            showReaderMenu = false
                            onToggleFullscreen()
                        },
                        onOpenBook = {
                            showReaderMenu = false
                            onOpenBook()
                        },
                        onRecentBooks = {
                            showReaderMenu = false
                            onOpenRecentBooks()
                        },
                        onOpenLibrary = {
                            showReaderMenu = false
                            onOpenLibrary()
                        },
                        onShowTapZones = {
                            showReaderMenu = false
                            val actionNames = onRequestTapZoneActionNames()
                            if (actionNames.size == 9) {
                                readerViewModel.showTapZoneOverlay(actionNames, keepUntilTapped = true)
                            }
                        },
                        onSaveAllImages = {
                            showReaderMenu = false
                            onSaveAllImages()
                        },
                        onExit = {
                            showReaderMenu = false
                            showExitConfirm = true
                        },
                        onExtensionAction = { button ->
                            showReaderMenu = false
                            onExtensionAction(button)
                        }
                    )
                }
            }

            if (showExitConfirm) {
                AlertDialog(
                    onDismissRequest = { showExitConfirm = false },
                    title = { Text(stringResource(R.string.confirmation)) },
                    text = { Text(stringResource(R.string.confirm_exit_app)) },
                    confirmButton = {
                        TextButton(onClick = {
                            showExitConfirm = false
                            onOpenExit()
                        }) {
                            Text(stringResource(R.string.action_exit))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showExitConfirm = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                    }
                )
            }

            if (showReaderToc) {
                ModalBottomSheet(onDismissRequest = { showReaderToc = false }, properties = sheetProperties) {
                    KeepFullscreen(isFullscreen)
                    ReaderTocSheet(
                        entries = tocEntries,
                        currentPage = tocCurrentPage,
                        pageCount = tocPageCount,
                        onSelectPage = { page ->
                            showReaderToc = false
                            onSelectTocPage(page)
                        }
                    )
                }
            }

            if (showReaderGo) {
                ModalBottomSheet(onDismissRequest = { showReaderGo = false }, properties = sheetProperties) {
                    KeepFullscreen(isFullscreen)
                    val scope = rememberCoroutineScope()
                    ReaderGoSheet(
                        currentPage = goCurrentPage,
                        pageCount = goPageCount,
                        chapters = chapters,
                        onPrevChapter = {
                            onGoPrevChapter()
                            scope.launch {
                                delay(200)
                                goCurrentPage = onRequestGoState()?.first ?: goCurrentPage
                            }
                        },
                        onNextChapter = {
                            onGoNextChapter()
                            scope.launch {
                                delay(200)
                                goCurrentPage = onRequestGoState()?.first ?: goCurrentPage
                            }
                        },
                        onPrevPage = {
                            onGoPrevPage()
                            goCurrentPage = (goCurrentPage - 1).coerceAtLeast(1)
                        },
                        onNextPage = {
                            onGoNextPage()
                            goCurrentPage = (goCurrentPage + 1).coerceAtMost(goPageCount)
                        },
                        onJumpToPage = { page ->
                            onGoToPage(page)
                            goCurrentPage = page
                        }
                    )
                }
            }

            if (showReaderTts) {
                ModalBottomSheet(
                    onDismissRequest = {
                        showReaderTts = false
                        onTtsStopAndClose()
                    },
                    properties = sheetProperties
                ) {
                    KeepFullscreen(isFullscreen)
                    ReaderTtsSheet(
                        state = ttsState.copy(isSpeaking = readerViewModel.isReadingAloud.value),
                        onPlayPause = onTtsPlayPause,
                        onPrev = onTtsPrev,
                        onNext = onTtsNext,
                        onSetVolume = onTtsSetVolume,
                        onSetSpeechRate = onTtsSetSpeechRate,
                        onOpenOptions = onTtsOpenOptions,
                        onStopAndClose = {
                            showReaderTts = false
                            onTtsStopAndClose()
                        }
                    )
                }
            }

            if (showReaderStyle) {
                // Without a scrim, because the page behind it shows what the settings do
                ModalBottomSheet(
                    onDismissRequest = { showReaderStyle = false },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    properties = sheetProperties,
                    scrimColor = Color.Transparent,
                    dragHandle = null
                ) {
                    KeepFullscreen(isFullscreen)
                    val snapshot = styleSnapshot
                    if (snapshot != null) {
                        // An edge, as the sheet has the colour of the page. It goes on below the sheet, also behind the
                        // navigation bar, so that the round corners at its end are never seen
                        val edge = MaterialTheme.colorScheme.outlineVariant
                        val below = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 56.dp
                        Box(
                            modifier = Modifier.drawBehind {
                                val corner = CornerRadius(28.dp.toPx())
                                drawRoundRect(
                                    color = edge,
                                    size = Size(size.width, size.height + below.toPx()),
                                    cornerRadius = corner,
                                    style = Stroke(2.dp.toPx())
                                )
                            }
                        ) {
                            ReaderStyleSheet(
                                initialProps = snapshot.first,
                                bookLanguage = snapshot.second,
                                onApplyProps = onApplyStyleProps
                            )
                        }
                    }
                }
            }

            if (showReaderSelection) {
                // At the bottom, unless it would lie on the selected text there and not at the top
                var areaHeight by remember { mutableIntStateOf(0) }
                var panelHeight by remember { mutableIntStateOf(0) }
                val panelShare = if (areaHeight > 0 && panelHeight > 0) panelHeight / areaHeight.toFloat() else .28f
                val (selectionStart, selectionEnd) = readerViewModel.selectionExtent.value
                val isAtTop = selectionEnd > .94f - panelShare && selectionStart > panelShare + .1f
                Box(
                    modifier = Modifier.fillMaxSize()
                        .windowInsetsPadding(if (isAtTop) WindowInsets.statusBars else WindowInsets(0))
                        .padding(8.dp)
                        .onSizeChanged { areaHeight = it.height },
                    contentAlignment = if (isAtTop) Alignment.TopCenter else Alignment.BottomCenter
                ) {
                    if (selectionPanel == ReaderViewModel.SelectionPanel.Hidden) {
                        FilledTonalIconButton(
                            onClick = { selectionPanel = ReaderViewModel.SelectionPanel.Open },
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            Icon(Icons.Outlined.ExpandLess, contentDescription = stringResource(R.string.selection_show_panel))
                        }
                    } else {
                        ReaderSelectionPanelScreen(
                            modifier = Modifier.onSizeChanged { panelHeight = it.height },
                            wholeWords = readerViewModel.selectionWholeWords.value,
                            onCopyToClipboard = onSelectionCopyToClipboard,
                            onShare = onSelectionShare,
                            onNewBookmark = onSelectionNewBookmark,
                            onDefine = onSelectionDefine,
                            onDefinitionHistory = onSelectionOpenDefinitionHistory,
                            onOpenDictionary = onSelectionOpenDictionary,
                            onCancel = onSelectionClose,
                            onHide = { selectionPanel = ReaderViewModel.SelectionPanel.Hidden },
                            onStickToWordBoundary = onSelectionStickToWordBoundary,
                            onExtensionAction = onSelectionExtensionAction
                        )
                    }
                }
            }

            val focusedBookmarkState = readerViewModel.focusedBookmark.value
            if (focusedBookmarkState != null) {
                BookmarkOverlay(
                    bookmark = focusedBookmarkState.bookmark,
                    returnToPage = focusedBookmarkState.returnToPage,
                    expanded = bookmarkOverlayExpanded,
                    onToggleExpanded = { bookmarkOverlayExpanded = !bookmarkOverlayExpanded },
                    onClose = {
                        bookmarkOverlayExpanded = true
                        readerViewModel.clearFocusedBookmark()
                    },
                    onGoBack = {
                        onBookmarkGoBack()
                        if (focusedBookmarkState.returnToPage) {
                            readerViewModel.clearFocusedBookmark()
                        }
                    },
                    offset = bookmarkOverlayOffset,
                    onOffsetChange = { bookmarkOverlayOffset = it }
                )
            }

            if (imageViewerControlsState != null) {
                ReaderImageViewerSheet(state = imageViewerControlsState)
            }

            val arrival by DeviceSync.arrival.collectAsState()
            arrival?.takeIf { !bookLoadingState.visible && !incognitoMode }?.let { shown ->
                Box(modifier = Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.BottomCenter) {
                    ArrivalCard(shown, onAnswer = { onArrivalAnswer(shown, it) })
                }
            }

            // Position info snackbar
            val posMessage = readerViewModel.positionInfoMessage.value
            if (posMessage != null) {
                LaunchedEffect(posMessage) {
                    kotlinx.coroutines.delay(3000)
                    readerViewModel.positionInfoMessage.value = null
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 32.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.inverseSurface,
                        shadowElevation = 6.dp
                    ) {
                        Text(
                            text = posMessage,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.inverseOnSurface
                        )
                    }
                }
            }
        }

            // Progress overlay - outside Surface to extend edge-to-edge
            val currentProgressState = readerViewModel.progressState.value
            if (!bookLoadingState.visible && readerViewModel.progressVisible.value && currentProgressState.taskName.isNotEmpty()) {
                Dialog(
                    onDismissRequest = {},
                    properties = DialogProperties(
                        dismissOnBackPress = false,
                        dismissOnClickOutside = false,
                        usePlatformDefaultWidth = false,
                        decorFitsSystemWindows = false
                    )
                ) {
                    ReaderProgressOverlay(state = currentProgressState)
                }
            }

            // Not when it is complete: the page is there, and an empty screen in front of it would flash
            if (bookLoadingState.visible && !bookLoadingState.isComplete) {
                ReaderLoadingScreen(state = bookLoadingState, look = readerViewModel.loadingBookLook.value)
            }
        }
    }
}

@Composable
private fun PaperScaffold(
    paper: Color,
    contentWindowInsets: WindowInsets,
    topBar: @Composable () -> Unit,
    screens: @Composable () -> Unit,
    content: @Composable (PaddingValues) -> Unit
) {
    PaperTheme(paper) {
        Scaffold(
            containerColor = paper,
            contentWindowInsets = contentWindowInsets,
            topBar = topBar,
            content = content
        )
        screens()
    }
}

/** The paper goes on behind the system bars. They get the colours of the app back when the book is left. */
@Suppress("DEPRECATION")
@Composable
private fun PaperSystemBars(pageColor: Color) {
    val view = LocalView.current
    val appColor = MaterialTheme.colorScheme.surface
    DisposableEffect(view, pageColor, appColor) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        fun paint(color: Color) {
            window?.statusBarColor = color.toArgb()
            window?.navigationBarColor = color.toArgb()
            controller?.isAppearanceLightStatusBars = color.luminance() > .5f
            controller?.isAppearanceLightNavigationBars = color.luminance() > .5f
        }
        isPageBehindBars = true
        paint(pageColor)
        onDispose {
            isPageBehindBars = false
            paint(appColor)
        }
    }
}

@Composable
private fun BrightnessIndicatorOverlay(
    level: Int,
    isLeftEdge: Boolean
) {
    var visible by remember { mutableStateOf(true) }
    
    // Trigger fade-out after 1 second
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1000)
        visible = false
    }
    
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 500),
        label = "brightness_fade"
    )
    
    if (alpha > 0.01f) {
        val containerColor = MaterialTheme.colorScheme.surface
        val primaryColor = MaterialTheme.colorScheme.primary
        val primaryContainerColor = MaterialTheme.colorScheme.primaryContainer
        
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = if (isLeftEdge) Alignment.CenterStart else Alignment.CenterEnd
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .width(48.dp)
                    .height(192.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(containerColor.copy(alpha = 0.8f * alpha))
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                // Brightness value text
                val displayText = if (level >= 0) {
                    "${level}%"
                } else {
                    "Auto"
                }
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = primaryColor.copy(alpha = alpha),
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                
                // Progress bar
                Box(
                    modifier = Modifier
                        .width(8.dp)
                        .weight(1f)
                        .clip(RoundedCornerShape(4.dp))
                        .background(primaryContainerColor.copy(alpha = alpha))
                ) {
                    if (level > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(level / 100f)
                                .clip(RoundedCornerShape(4.dp))
                                .background(primaryColor.copy(alpha = alpha))
                                .align(Alignment.BottomCenter)
                        )
                    }
                }
            }
        }
    }
}

/** Lies on the page and takes every touch, so that none of them turns it. Only a tap goes on, and not a swipe. */
@Composable
private fun PausedOverlay(onResume: () -> Unit) {
    val resume by rememberUpdatedState(onResume)
    val resumeLabel = stringResource(R.string.reading_paused_summary)
    BackHandler { resume() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = .4f))
            // Anything that ends on the same element is a click for clickable(), also a swipe for the system bars
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var isTap = true
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed || event.changes.size > 1 ||
                            (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        ) isTap = false
                        event.changes.forEach { it.consume() }
                        if (!change.pressed) {
                            if (isTap) resume()
                            break
                        }
                    }
                }
            }
            .semantics(mergeDescendants = true) {
                onClick(resumeLabel) {
                    resume()
                    true
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(text = stringResource(R.string.reading_paused), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = stringResource(R.string.reading_paused_summary),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TapZoneHighlightOverlay(
    actionNames: List<String>,
    keepUntilTapped: Boolean = false,
    onDismiss: () -> Unit
) {
    var visible by remember { mutableStateOf(true) }

    if (!keepUntilTapped) {
        LaunchedEffect(Unit) {
            delay(3000)
            visible = false
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = 600),
        label = "tap_zone_fade"
    )

    LaunchedEffect(visible) {
        if (!visible) {
            delay(600)
            onDismiss()
        }
    }

    if (alpha > 0.01f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f * alpha))
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) {
                    visible = false
                },
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .fillMaxHeight(0.85f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.tap_zone_overlay_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f * alpha)
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    ) {
                        for (row in 0..2) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                for (col in 0..2) {
                                    val zone = row * 3 + col
                                    val actionName = actionNames.getOrElse(zone) { "" }

                                    Card(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                        shape = MaterialTheme.shapes.small,
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(
                                                alpha = 0.6f * alpha
                                            )
                                        )
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = "${zone + 1}",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(
                                                    alpha = alpha
                                                )
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = actionName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(
                                                    alpha = 0.8f * alpha
                                                ),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            if (row < 2) {
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.tap_zone_overlay_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f * alpha)
                )
            }
        }
    }
}
