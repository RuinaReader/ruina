package org.eu.nl.syu.yareader.viewmodel

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import org.eu.nl.syu.yareader.Bookmark
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.ReaderView
import org.eu.nl.syu.yareader.ui.screens.reader.ImageViewerControlsState
import org.eu.nl.syu.yareader.ui.screens.reader.ProgressState
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderRoute
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope

/**
 * Manages reader state across Compose routes and process recreation.
 *
 * Phase 2+: Reader is owned by Compose navigation, not by ReaderActivity fields.
 * This ViewModel:
 * - Backs reader route arguments with SavedStateHandle for persistence
 * - Owns all reader overlay/panel open tokens and progress state
 * - Holds engine (ReaderView) reference and provides engine-facing adapter methods
 * - Stores selection callbacks and bookmark/search state for Compose observation
 */
class ReaderViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    companion object {
        private const val KEY_READER_ROUTE = "readerRoute"
    }

    // ── Route ──

    val readerRoute: State<ReaderRoute?> = mutableStateOf(
        savedStateHandle.get<ReaderRoute>(KEY_READER_ROUTE)
    )

    fun initializeRoute(route: ReaderRoute) {
        savedStateHandle[KEY_READER_ROUTE] = route
        (readerRoute as androidx.compose.runtime.MutableState).value = route
    }

    fun getOrGenerateSessionId(): String {
        val route = readerRoute.value ?: return UUID.randomUUID().toString()
        return if (route.readerSessionId.isEmpty()) {
            UUID.randomUUID().toString()
        } else {
            route.readerSessionId
        }
    }

    fun updatePageNumber(pageNo: Int) {
        val current = readerRoute.value ?: return
        initializeRoute(current.copy(pageNo = pageNo))
    }

    // ── Fullscreen ──

    val fullscreenState = mutableStateOf(false)
    var fullscreen: Boolean
        get() = fullscreenState.value
        set(value) { fullscreenState.value = value }

    // ── Panel open request tokens ──
    // Each token is incremented to request opening a Compose-owned overlay.

    val menuOpenRequestToken = mutableStateOf(0)
    val tocOpenRequestToken = mutableStateOf(0)
    val goOpenRequestToken = mutableStateOf(0)
    val ttsOpenRequestToken = mutableStateOf(0)
    val styleOpenRequestToken = mutableStateOf(0)
    val selectionOpenRequestToken = mutableStateOf(0)
    val definitionHistoryOpenRequestToken = mutableStateOf(0)
    val searchOpenRequestToken = mutableStateOf(0)
    val bookmarksOpenRequestToken = mutableStateOf(0)
    val bookmarkEditOpenRequestToken = mutableStateOf(0)
    val libraryRefreshRequestToken = mutableStateOf(0)

    fun requestMenuOpen() { menuOpenRequestToken.value += 1 }
    fun requestTocOpen() { tocOpenRequestToken.value += 1 }
    fun requestGoOpen() { goOpenRequestToken.value += 1 }
    fun requestTtsOpen() { ttsOpenRequestToken.value += 1 }
    fun requestStyleOpen() { styleOpenRequestToken.value += 1 }
    fun requestSelectionOpen() { selectionOpenRequestToken.value += 1 }
    fun requestDefinitionHistoryOpen() { definitionHistoryOpenRequestToken.value += 1 }
    fun requestSearchOpen() { searchOpenRequestToken.value += 1 }
    fun requestBookmarksOpen() { bookmarksOpenRequestToken.value += 1 }
    fun requestBookmarkEditOpen() { bookmarkEditOpenRequestToken.value += 1 }
    fun requestLibraryRefresh() { libraryRefreshRequestToken.value += 1 }

    // ── Progress ──

    val progressVisible = mutableStateOf(false)
    val progressState = mutableStateOf(ProgressState())
    private var hideAnimationJob: Job? = null

    fun showProgress(taskName: String, progress: Int, isIndeterminate: Boolean, filePath: String = "", title: String? = null, authors: String? = null, format: String? = null) {
        hideAnimationJob?.cancel()
        progressState.value = ProgressState(
            taskName = taskName,
            progress = progress,
            isIndeterminate = isIndeterminate,
            filePath = filePath,
            title = title,
            authors = authors,
            format = format
        )
        progressVisible.value = true
    }

    fun hideProgress() {
        hideAnimationJob?.cancel()
        val currentProgress = progressState.value.progress
        val isIndeterminate = progressState.value.isIndeterminate
        if (!isIndeterminate && currentProgress < 100) {
            // Animate to 100 then hide
            progressState.value = progressState.value.copy(progress = 100)
            hideAnimationJob = viewModelScope.launch {
                delay(500) // slightly longer than animation duration
                progressVisible.value = false
                hideAnimationJob = null
            }
        } else if (isIndeterminate) {
            // Indeterminate progress: short delay before hiding
            hideAnimationJob = viewModelScope.launch {
                delay(300)
                progressVisible.value = false
                hideAnimationJob = null
            }
        } else {
            // Already at 100, hide immediately
            progressVisible.value = false
        }
    }

    // ── Image viewer ──

    val imageViewerControlsState = mutableStateOf<ImageViewerControlsState?>(null)

    fun showImageViewerControls(
        onZoomIn: () -> Unit,
        onZoom100: () -> Unit,
        onZoomFit: () -> Unit,
        onZoomOut: () -> Unit,
        onSave: () -> Unit,
        onClose: () -> Unit
    ) {
        imageViewerControlsState.value = ImageViewerControlsState(
            onZoomIn = onZoomIn,
            onZoom100 = onZoom100,
            onZoomFit = onZoomFit,
            onZoomOut = onZoomOut,
            onSave = onSave,
            onClose = onClose
        )
    }

    fun hideImageViewerControls() {
        imageViewerControlsState.value = null
    }

    // ── Bookmarks state ──

    val readerBookmarks = mutableStateOf<List<Bookmark>>(emptyList())

    data class FocusedBookmarkState(
        val bookmark: Bookmark,
        val returnToPage: Boolean = false
    )

    val focusedBookmark = mutableStateOf<FocusedBookmarkState?>(null)
    val bookmarkFocusRequestToken = mutableStateOf(0)

    fun focusBookmark(bookmark: Bookmark?, returnToPage: Boolean = false) {
        focusedBookmark.value = bookmark?.let { FocusedBookmarkState(Bookmark(it), returnToPage) }
        bookmarkFocusRequestToken.value += 1
    }

    fun clearFocusedBookmark() {
        focusedBookmark.value = null
    }

    data class BookmarkEditRequest(
        val bookmark: Bookmark,
        val isNew: Boolean,
        val actionsListener: org.eu.nl.syu.yareader.BookmarkEditActionsListener
    )

    val bookmarkEditRequest = mutableStateOf<BookmarkEditRequest?>(null)

    // ── Selection callbacks ──

    data class SelectionCallbacks(
        val onCopyToClipboard: () -> Unit,
        val onShare: () -> Unit,
        val onNewBookmark: () -> Unit,
        val onDefine: () -> Unit,
        val onOpenDefinitionHistory: () -> Unit,
        val onOpenDictionary: () -> Unit,
        val onStickToWordBoundary: (Boolean) -> Unit
    )

    val selectionCallbacks = mutableStateOf<SelectionCallbacks?>(null)

    // ── Search state ──

    val searchBookInfo = mutableStateOf<BookInfo?>(null)

    // ── Battery state (for Compose-owned header/footer) ──

    data class BatteryUiState(
        val level: Int = -1,
        val isCharging: Boolean = false
    )

    val batteryState = mutableStateOf(BatteryUiState())

    fun updateBatteryUiState(level: Int, isCharging: Boolean) {
        batteryState.value = BatteryUiState(
            level = level.coerceIn(-1, 100),
            isCharging = isCharging
        )
    }

    // ── Brightness indicator (for Compose overlay) ──

    data class BrightnessUiState(
        val level: Int = -1,
        val visible: Boolean = false,
        val isLeftEdge: Boolean = false
    )

    val brightnessState = mutableStateOf(BrightnessUiState())

    // ── Position info (for Compose snackbar) ──

    val positionInfoMessage = mutableStateOf<String?>(null)

    // ── Tap zone overlay (for Compose overlay) ──

    data class TapZoneOverlayState(
        val visible: Boolean = false,
        val actionNames: List<String> = emptyList(),
        val keepUntilTapped: Boolean = false
    )

    val tapZoneOverlayState = mutableStateOf(TapZoneOverlayState())

    fun showTapZoneOverlay(actionNames: List<String>, keepUntilTapped: Boolean = false) {
        tapZoneOverlayState.value = TapZoneOverlayState(visible = true, actionNames = actionNames, keepUntilTapped = keepUntilTapped)
    }

    fun hideTapZoneOverlay() {
        tapZoneOverlayState.value = tapZoneOverlayState.value.copy(visible = false)
    }

    // ── Engine reference ──
    // Set by LibraryActivity when the engine surface is attached.

    var readerView: ReaderView? = null
        internal set

    // ── Pending page to jump to after navigation (e.g. from BookInfo) ──

    val pendingJumpToPage = mutableStateOf(0)

    // ── Resolving last book (for startup) ──

    val resolvingLastBook = mutableStateOf(false)

    // ── Reset all panel tokens on detach ──

    fun resetPanelTokens() {
        hideAnimationJob?.cancel()
        menuOpenRequestToken.value = 0
        tocOpenRequestToken.value = 0
        goOpenRequestToken.value = 0
        ttsOpenRequestToken.value = 0
        styleOpenRequestToken.value = 0
        selectionOpenRequestToken.value = 0
        definitionHistoryOpenRequestToken.value = 0
        searchOpenRequestToken.value = 0
        bookmarksOpenRequestToken.value = 0
        bookmarkEditOpenRequestToken.value = 0
        progressVisible.value = false
        progressState.value = ProgressState()
        imageViewerControlsState.value = null
        selectionCallbacks.value = null
        readerBookmarks.value = emptyList()
        bookmarkEditRequest.value = null
        searchBookInfo.value = null
        brightnessState.value = BrightnessUiState()
        positionInfoMessage.value = null
        tapZoneOverlayState.value = TapZoneOverlayState()
        pendingJumpToPage.value = 0
    }

    override fun onCleared() {
        super.onCleared()
        hideAnimationJob?.cancel()
        readerView = null
    }
}
