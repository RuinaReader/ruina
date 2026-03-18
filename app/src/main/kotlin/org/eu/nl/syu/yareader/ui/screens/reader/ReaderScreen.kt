package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ElevatedCard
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import org.eu.nl.syu.yareader.Bookmark
import org.eu.nl.syu.yareader.SRLog
import org.eu.nl.syu.yareader.ReaderTtsUiState
import org.eu.nl.syu.yareader.SRProperties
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
    onApplyStyleProps: (SRProperties) -> Unit = {},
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
    var progressState by remember { mutableStateOf<ProgressState?>(null) }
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
            log.debug("ReaderScreen: route disposed")
        }
    }

    // Back navigation: when system back is pressed, pop this route
    BackHandler(enabled = true) {
        log.debug("ReaderScreen: back pressed, closing reader")
        onClose()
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
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    ElevatedCard(
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = route.filePath.substringAfterLast('/'),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = route.returnTarget?.let { "Return target: $it" } ?: "Return target: none",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Session ${route.readerSessionId.ifBlank { "unassigned" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(onClick = { showReaderMenu = true }, label = { Text("Menu") }, leadingIcon = { Icon(Icons.Default.Menu, contentDescription = null) })
                        AssistChip(onClick = {
                            val snapshot = onRequestTocSnapshot() ?: return@AssistChip
                            tocEntries = snapshot.first
                            tocCurrentPage = snapshot.second
                            showReaderToc = true
                        }, label = { Text("TOC") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) })
                        AssistChip(onClick = onOpenBookmarks, label = { Text("Bookmarks") }, leadingIcon = { Icon(Icons.Default.Bookmark, contentDescription = null) })
                        AssistChip(onClick = {
                            val snapshot = onRequestGoState() ?: return@AssistChip
                            goCurrentPage = snapshot.first
                            goPageCount = snapshot.second
                            showReaderGo = true
                        }, label = { Text("Go") }, leadingIcon = { Icon(Icons.Default.CropRotate, contentDescription = null) })
                        AssistChip(onClick = {
                            styleSnapshot = onRequestStyleSnapshot()
                            showReaderStyle = styleSnapshot != null
                        }, label = { Text("Style") }, leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null) })
                        AssistChip(onClick = {
                            val snapshot = onRequestTtsState() ?: return@AssistChip
                            ttsState = snapshot
                            showReaderTts = true
                        }, label = { Text("TTS") }, leadingIcon = { Icon(Icons.Default.Mic, contentDescription = null) })
                        AssistChip(onClick = onStartSelection, label = { Text("Select") }, leadingIcon = { Icon(Icons.Default.SelectAll, contentDescription = null) })
                        AssistChip(onClick = onOpenSearch, label = { Text("Search") }, leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) })
                    }

                    Text(
                        text = "Reader surface migration in progress. The route now owns the chrome and overlay entry points while the document bridge is rebuilt.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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

            val currentProgressState = progressState ?: onRequestProgressState()?.also { progressState = it }
            if (currentProgressState != null) {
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
