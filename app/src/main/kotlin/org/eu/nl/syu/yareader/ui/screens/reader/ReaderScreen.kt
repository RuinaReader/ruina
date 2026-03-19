package org.eu.nl.syu.yareader.ui.screens.reader

import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import org.eu.nl.syu.yareader.Bookmark
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.LVDocViewWrapper
import org.eu.nl.syu.yareader.SearchResultItem
import org.eu.nl.syu.yareader.SRLog
import org.eu.nl.syu.yareader.ReaderTtsUiState
import org.eu.nl.syu.yareader.SRProperties
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.ui.screens.SearchScreen
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel

private val log = SRLog.create("ReaderScreen")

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
    isFullscreen: Boolean = false,
    menuOpenRequestToken: Int = 0,
    tocOpenRequestToken: Int = 0,
    goOpenRequestToken: Int = 0,
    ttsOpenRequestToken: Int = 0,
    styleOpenRequestToken: Int = 0,
    selectionOpenRequestToken: Int = 0,
    searchOpenRequestToken: Int = 0,
    bookmarksOpenRequestToken: Int = 0,
    bookmarkEditOpenRequestToken: Int = 0,
    isBackHandlerEnabled: Boolean = true,
    searchDbServiceAccessor: DBServiceAccessor? = null,
    searchDocView: LVDocViewWrapper? = null,
    searchBookInfo: BookInfo? = null,
    bookmarkItems: List<Bookmark> = emptyList(),
    bookmarkEditItem: Bookmark? = null,
    bookmarkEditIsNew: Boolean = false,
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
    onGoBack: () -> Unit = {},
    onNewBookmark: () -> Unit = {},
    onTtsPlay: () -> Unit = {},
    onShowGoPanel: () -> Unit = {},
    onStyle: () -> Unit = {},
    onStartSelection: () -> Unit = {},
    onToggleFullscreen: () -> Unit = {},
    onOpenBook: () -> Unit = {},
    onRequestTocSnapshot: () -> Pair<List<ReaderTocItemUi>, Int>? = { null },
    onRequestGoState: () -> Pair<Int, Int>? = { null },
    onRequestTtsState: () -> ReaderTtsUiState? = { null },
    onRequestStyleSnapshot: () -> Pair<SRProperties, String>? = { null },
    onIsProgressVisible: () -> Boolean = { false },
    onRequestProgressState: () -> ProgressState? = { null },
    onRequestImageViewerState: () -> ImageViewerControlsState? = { null },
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
    onSelectionOpenDictionary: () -> Unit = {},
    onSelectionStickToWordBoundary: (Boolean) -> Unit = {},
    onApplyStyleProps: (SRProperties) -> Unit = {},
    onAttachNativeHost: (FrameLayout) -> Unit = {},
    onDetachNativeHost: () -> Unit = {},
    onClose: () -> Unit = { navController.popBackStack() }
) {
    val viewModel: ReaderViewModel = viewModel()
    var showReaderMenu by remember { mutableStateOf(false) }
    var showReaderToc by remember { mutableStateOf(false) }
    var tocEntries by remember { mutableStateOf(emptyList<ReaderTocItemUi>()) }
    var tocCurrentPage by remember { mutableStateOf(-1) }
    var showReaderGo by remember { mutableStateOf(false) }
    var goCurrentPage by remember { mutableStateOf(-1) }
    var goPageCount by remember { mutableStateOf(-1) }
    var showReaderTts by remember { mutableStateOf(false) }
    var ttsState by remember { mutableStateOf(ReaderTtsUiState()) }
    var showReaderStyle by remember { mutableStateOf(false) }
    var styleSnapshot by remember { mutableStateOf<Pair<SRProperties, String>?>(null) }
    var showReaderSelection by remember { mutableStateOf(false) }
    var showReaderSearch by remember { mutableStateOf(false) }
    var showReaderBookmarks by remember { mutableStateOf(false) }
    var showReaderBookmarkEdit by remember { mutableStateOf(false) }
    var activeBookmarkEditItem by remember { mutableStateOf<Bookmark?>(null) }
    var activeBookmarkEditIsNew by remember { mutableStateOf(false) }
    var imageViewerControlsState by remember { mutableStateOf<ImageViewerControlsState?>(null) }

    log.debug("ReaderScreen: entered with route=${route.filePath}")

    // Initialize route arguments in ViewModel (persists across config changes)
    LaunchedEffect(route.filePath) {
        viewModel.initializeRoute(route)
    }

    // Keep the route lifecycle tied to the composable entry.
    DisposableEffect(route.filePath) {
        log.debug("ReaderScreen: route active for ${route.filePath}")

        onDispose {
            onDetachNativeHost()
            log.debug("ReaderScreen: route disposed")
        }
    }

    LaunchedEffect(menuOpenRequestToken) {
        if (menuOpenRequestToken > 0) {
            showReaderMenu = true
        }
    }

    LaunchedEffect(tocOpenRequestToken) {
        if (tocOpenRequestToken > 0) {
            val snapshot = onRequestTocSnapshot() ?: return@LaunchedEffect
            tocEntries = snapshot.first
            tocCurrentPage = snapshot.second
            showReaderToc = true
        }
    }

    LaunchedEffect(goOpenRequestToken) {
        if (goOpenRequestToken > 0) {
            val snapshot = onRequestGoState() ?: return@LaunchedEffect
            goCurrentPage = snapshot.first
            goPageCount = snapshot.second
            showReaderGo = true
        }
    }

    LaunchedEffect(ttsOpenRequestToken) {
        if (ttsOpenRequestToken > 0) {
            val snapshot = onRequestTtsState() ?: return@LaunchedEffect
            ttsState = snapshot
            showReaderTts = true
        }
    }

    LaunchedEffect(styleOpenRequestToken) {
        if (styleOpenRequestToken > 0) {
            styleSnapshot = onRequestStyleSnapshot()
            showReaderStyle = styleSnapshot != null
        }
    }

    LaunchedEffect(selectionOpenRequestToken) {
        if (selectionOpenRequestToken > 0) {
            showReaderSelection = true
        }
    }

    LaunchedEffect(searchOpenRequestToken) {
        if (searchOpenRequestToken > 0) {
            showReaderSearch = true
        }
    }

    LaunchedEffect(bookmarksOpenRequestToken) {
        if (bookmarksOpenRequestToken > 0) {
            showReaderBookmarks = true
        }
    }

    LaunchedEffect(bookmarkEditOpenRequestToken) {
        if (bookmarkEditOpenRequestToken > 0 && bookmarkEditItem != null) {
            activeBookmarkEditItem = Bookmark(bookmarkEditItem)
            activeBookmarkEditIsNew = bookmarkEditIsNew
            showReaderBookmarkEdit = true
        }
    }

    // Back navigation: close top-most reader overlay first, then close route.
    BackHandler(enabled = isBackHandlerEnabled) {
        when {
            showReaderBookmarkEdit -> {
                showReaderBookmarkEdit = false
                activeBookmarkEditItem = null
                onBookmarkEditClose()
            }
            showReaderSearch -> showReaderSearch = false
            showReaderBookmarks -> showReaderBookmarks = false
            showReaderMenu -> showReaderMenu = false
            showReaderToc -> showReaderToc = false
            showReaderGo -> showReaderGo = false
            showReaderTts -> {
                showReaderTts = false
                onTtsStopAndClose()
            }
            showReaderStyle -> showReaderStyle = false
            showReaderSelection -> showReaderSelection = false
            else -> {
                log.debug("ReaderScreen: back pressed, closing reader")
                onClose()
            }
        }
    }

    Scaffold(
        contentWindowInsets = if (isFullscreen) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (!isFullscreen) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = route.filePath.substringAfterLast('/'),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(onClick = { showReaderMenu = true }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                        IconButton(onClick = onOpenSearch) {
                            Icon(Icons.Default.Search, contentDescription = "Search")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                    )
                )
            }
        }
    ) { padding ->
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

            if (showReaderMenu) {
                ModalBottomSheet(onDismissRequest = { showReaderMenu = false }) {
                    ReaderMenuScreen(
                        onBack = { showReaderMenu = false },
                        onGoBack = {
                            showReaderMenu = false
                            onGoBack()
                        },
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
                        onShowGoPanel = {
                            showReaderMenu = false
                            val snapshot = onRequestGoState() ?: return@ReaderMenuScreen
                            goCurrentPage = snapshot.first
                            goPageCount = snapshot.second
                            showReaderGo = true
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
                        onAbout = {
                            showReaderMenu = false
                            onOpenAbout()
                        },
                        onExit = {
                            showReaderMenu = false
                            onOpenExit()
                        }
                    )
                }
            }

            if (showReaderToc) {
                ModalBottomSheet(onDismissRequest = { showReaderToc = false }) {
                    ReaderTocSheet(
                        entries = tocEntries,
                        currentPage = tocCurrentPage,
                        onSelectPage = { page ->
                            showReaderToc = false
                            onSelectTocPage(page)
                        }
                    )
                }
            }

            if (showReaderGo) {
                ModalBottomSheet(onDismissRequest = { showReaderGo = false }) {
                    ReaderGoSheet(
                        currentPage = goCurrentPage,
                        pageCount = goPageCount,
                        onPrevChapter = onGoPrevChapter,
                        onNextChapter = onGoNextChapter,
                        onPrevPage = onGoPrevPage,
                        onNextPage = onGoNextPage,
                        onJumpToPage = { page ->
                            onGoToPage(page)
                        }
                    )
                }
            }

            if (showReaderTts) {
                ModalBottomSheet(
                    onDismissRequest = {
                        showReaderTts = false
                        onTtsStopAndClose()
                    }
                ) {
                    ReaderTtsSheet(
                        state = ttsState,
                        onPlayPause = onTtsPlay,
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
                ModalBottomSheet(onDismissRequest = { showReaderStyle = false }) {
                    val snapshot = styleSnapshot
                    if (snapshot != null) {
                        ReaderStyleSheet(
                            initialProps = snapshot.first,
                            bookLanguage = snapshot.second,
                            onApplyProps = onApplyStyleProps
                        )
                    }
                }
            }

            if (showReaderSelection) {
                ModalBottomSheet(onDismissRequest = { showReaderSelection = false }) {
                    ReaderSelectionPanelScreen(
                        onCopyToClipboard = onSelectionCopyToClipboard,
                        onShare = onSelectionShare,
                        onNewBookmark = onSelectionNewBookmark,
                        onOpenDictionary = onSelectionOpenDictionary,
                        onCancel = { showReaderSelection = false },
                        onStickToWordBoundary = onSelectionStickToWordBoundary
                    )
                }
            }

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
                        bookmarks = bookmarkItems,
                        onBack = { showReaderBookmarks = false },
                        onAddBookmark = {
                            onNewBookmark()
                        },
                        onOpenBookmark = { bookmark ->
                            showReaderBookmarks = false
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

            val currentProgressState = onRequestProgressState()
            if (onIsProgressVisible() && currentProgressState != null) {
                Dialog(
                    onDismissRequest = {},
                    properties = DialogProperties(
                        dismissOnBackPress = false,
                        dismissOnClickOutside = false
                    )
                ) {
                    ReaderProgressOverlay(state = currentProgressState)
                }
            }

            val currentImageControls = imageViewerControlsState ?: onRequestImageViewerState()?.also { imageViewerControlsState = it }
            if (currentImageControls != null) {
                ReaderImageViewerSheet(state = currentImageControls)
            }
        }
    }
}
