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

package org.eu.nl.syu.yareader.viewmodel

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.ReaderView
import org.eu.nl.syu.yareader.ui.screens.reader.ImageViewerControlsState
import org.eu.nl.syu.yareader.ui.screens.reader.ProgressState
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderRoute
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.screens.loading.LoadingUiState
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
        private const val PROGRESS_SHOW_DELAY = 450L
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

    enum class ReaderLoadingPhase {
        Idle,
        ResolvingSource,
        CheckingAccess,
        LoadingMetadata,
        PreparingEngine,
        ApplyingSettings,
        RenderingFirstPage,
        Ready,
        Failed
    }

    data class ReaderLoadingUiState(
        val visible: Boolean = false,
        override val phase: ReaderLoadingPhase = ReaderLoadingPhase.Idle,
        override val message: String = "",
        override val defaultMessage: String = "Opening book",
        override val progress: Int = 0,
        override val indeterminate: Boolean = true,
        val filePath: String = "",
        val title: String? = null,
        val authors: String? = null,
        val format: String? = null,
        override val errorMessage: String? = null,
        override val errorDetails: String? = null,
        /** Why the book can't be opened, if that is the reason. */
        val encryption: BookEncryption? = null
    ) : LoadingUiState<ReaderLoadingPhase>
    {
        override val isComplete: Boolean
            get() = phase == ReaderLoadingPhase.Ready

        override val isFailed: Boolean
            get() = phase == ReaderLoadingPhase.Failed
    }

    private val _bookLoadingState = mutableStateOf(ReaderLoadingUiState())
    val bookLoadingState: State<ReaderLoadingUiState> = _bookLoadingState

    /** The outside of the book that is being opened, if it is known. */
    internal val loadingBookLook = mutableStateOf<BookLook?>(null)

    private var hideBookLoadingJob: Job? = null

    fun beginBookLoading(
        phase: ReaderLoadingPhase = ReaderLoadingPhase.ResolvingSource,
        message: String = "Opening book",
        progress: Int = 0,
        indeterminate: Boolean = true,
        filePath: String = "",
        title: String? = null,
        authors: String? = null,
        format: String? = null
    ) {
        hideBookLoadingJob?.cancel()
        _bookLoadingState.value = ReaderLoadingUiState(
            visible = true,
            phase = phase,
            message = message,
            progress = progress.coerceIn(0, 100),
            indeterminate = indeterminate,
            filePath = filePath,
            title = title,
            authors = authors,
            format = format,
            errorMessage = null,
            errorDetails = null
        )
    }

    fun updateBookLoading(
        phase: ReaderLoadingPhase,
        message: String,
        progress: Int,
        indeterminate: Boolean = progress < 100,
        filePath: String = "",
        title: String? = null,
        authors: String? = null,
        format: String? = null
    ) {
        // Not every step knows what the book is called
        val known = _bookLoadingState.value
        beginBookLoading(
            phase = phase,
            message = message,
            progress = progress,
            indeterminate = indeterminate,
            filePath = filePath,
            title = title ?: known.title,
            authors = authors ?: known.authors,
            format = format ?: known.format
        )
    }

    /** What the library knows about the book, if that wasn't known when it began to load. */
    fun nameBookLoading(title: String?, authors: String?) {
        val current = _bookLoadingState.value
        if (!current.visible) return
        _bookLoadingState.value = current.copy(title = current.title ?: title, authors = current.authors ?: authors)
    }

    fun completeBookLoading() {
        hideBookLoadingJob?.cancel()
        val current = _bookLoadingState.value
        _bookLoadingState.value = current.copy(
            visible = true,
            phase = ReaderLoadingPhase.Ready,
            message = if (current.message.isBlank()) "Ready" else current.message,
            progress = 100,
            indeterminate = false,
            errorMessage = null,
            errorDetails = null
        )
        hideBookLoadingJob = viewModelScope.launch {
            delay(220)
            _bookLoadingState.value = ReaderLoadingUiState()
            hideBookLoadingJob = null
        }
    }

    fun failBookLoading(message: String, errorDetails: String? = null, encryption: BookEncryption? = null) {
        hideBookLoadingJob?.cancel()
        val current = _bookLoadingState.value
        _bookLoadingState.value = current.copy(
            visible = true,
            phase = ReaderLoadingPhase.Failed,
            message = "Unable to open book",
            progress = 0,
            indeterminate = false,
            errorMessage = message,
            errorDetails = errorDetails,
            encryption = encryption
        )
    }

    fun clearBookLoading() {
        hideBookLoadingJob?.cancel()
        hideBookLoadingJob = null
        _bookLoadingState.value = ReaderLoadingUiState()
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

    /** The user reached for the bars of the system: no page is turned and no time counted until the next tap. */
    val paused = mutableStateOf(false)

    /** Title of the open book, null until it is known. */
    val bookTitle = mutableStateOf<String?>(null)
    var fullscreen: Boolean
        get() = fullscreenState.value
        set(value) { fullscreenState.value = value }

    // ── Panel open request tokens ──
    // Each token is incremented to request opening a Compose-owned overlay.

    val menuOpenRequestToken = mutableStateOf(0)
    val tocOpenRequestToken = mutableStateOf(0)
    val goOpenRequestToken = mutableStateOf(0)
    val ttsOpenRequestToken = mutableStateOf(0)
    val isReadingAloud = mutableStateOf(false)
    val styleOpenRequestToken = mutableStateOf(0)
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
    fun requestDefinitionHistoryOpen() { definitionHistoryOpenRequestToken.value += 1 }
    fun requestSearchOpen() { searchOpenRequestToken.value += 1 }
    fun requestBookmarksOpen() { bookmarksOpenRequestToken.value += 1 }
    fun requestBookmarkEditOpen() { bookmarkEditOpenRequestToken.value += 1 }
    fun requestLibraryRefresh() { libraryRefreshRequestToken.value += 1 }

    // ── Progress ──

    val progressVisible = mutableStateOf(false)
    val progressState = mutableStateOf(ProgressState())
    private var hideAnimationJob: Job? = null
    private var showProgressJob: Job? = null

    fun showProgress(taskName: String, progress: Int, isIndeterminate: Boolean, filePath: String = "", title: String? = null, authors: String? = null, format: String? = null) {
        hideAnimationJob?.cancel()
        val loadingState = _bookLoadingState.value
        val loadingActive = loadingState.visible && loadingState.phase != ReaderLoadingPhase.Ready && loadingState.phase != ReaderLoadingPhase.Failed
        if (loadingActive) {
            _bookLoadingState.value = loadingState.copy(
                phase = mapLoadingPhase(taskName, progress, isIndeterminate),
                message = taskName.ifBlank { loadingState.message },
                progress = progress.coerceIn(0, 100),
                indeterminate = isIndeterminate,
                filePath = filePath.ifBlank { loadingState.filePath },
                title = title ?: loadingState.title,
                authors = authors ?: loadingState.authors,
                format = format ?: loadingState.format
            )
            return
        }

        progressState.value = ProgressState(
            taskName = taskName,
            progress = progress,
            isIndeterminate = isIndeterminate,
            filePath = filePath,
            title = title,
            authors = authors,
            format = format
        )
        // Most work is over before anybody could read what it was: only show what takes long
        if (!progressVisible.value && showProgressJob?.isActive != true) {
            showProgressJob = viewModelScope.launch {
                delay(PROGRESS_SHOW_DELAY)
                progressVisible.value = true
            }
        }
    }

    fun hideProgress() {
        hideAnimationJob?.cancel()
        showProgressJob?.cancel()
        showProgressJob = null
        val current = progressState.value
        if (progressVisible.value && !current.isIndeterminate && current.progress < 100) {
            // Let the bar run to its end
            progressState.value = current.copy(progress = 100)
            hideAnimationJob = viewModelScope.launch {
                delay(200)
                progressVisible.value = false
                hideAnimationJob = null
            }
        } else {
            progressVisible.value = false
        }
    }

    private fun mapLoadingPhase(taskName: String, progress: Int, isIndeterminate: Boolean): ReaderLoadingPhase {
        val normalized = taskName.lowercase()
        return when {
            normalized.contains("format") -> ReaderLoadingPhase.ApplyingSettings
            normalized.contains("render") -> ReaderLoadingPhase.RenderingFirstPage
            normalized.contains("load") && progress < 35 -> ReaderLoadingPhase.LoadingMetadata
            normalized.contains("load") -> ReaderLoadingPhase.PreparingEngine
            isIndeterminate && progress <= 0 -> ReaderLoadingPhase.LoadingMetadata
            progress < 30 -> ReaderLoadingPhase.LoadingMetadata
            progress < 70 -> ReaderLoadingPhase.PreparingEngine
            else -> ReaderLoadingPhase.RenderingFirstPage
        }
    }

    // ── Image viewer ──

    val imageViewerControlsState = mutableStateOf<ImageViewerControlsState?>(null)

    /** Closes the picture that covers the page, null while there is none. Its controls hide themselves, the picture stays. */
    val closeImageViewer = mutableStateOf<(() -> Unit)?>(null)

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
        val actionsListener: org.eu.nl.syu.yareader.reader.BookmarkEditActionsListener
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
        val onStickToWordBoundary: (Boolean) -> Unit,
        val getText: () -> String?,
        val onClose: () -> Unit
    )

    enum class SelectionPanel { Closed, Open, Hidden }

    /** The panel for selected text. It follows the selection on the page: without a selection it is closed. */
    val selectionPanel = mutableStateOf(SelectionPanel.Closed)

    /** Where the selected text begins and ends on the screen, 0 is the top edge and 1 the bottom edge. */
    val selectionExtent = mutableStateOf(0f to 0f)

    /** Whether a selection always ends at the end of a word. */
    val selectionWholeWords = mutableStateOf(false)

    /** The accent colour of the reader, for the handles that the page draws itself. */
    var accentColor: Int? = null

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
        clearBookLoading()
        paused.value = false
        menuOpenRequestToken.value = 0
        tocOpenRequestToken.value = 0
        goOpenRequestToken.value = 0
        ttsOpenRequestToken.value = 0
        isReadingAloud.value = false
        styleOpenRequestToken.value = 0
        selectionPanel.value = SelectionPanel.Closed
        definitionHistoryOpenRequestToken.value = 0
        searchOpenRequestToken.value = 0
        bookmarksOpenRequestToken.value = 0
        bookmarkEditOpenRequestToken.value = 0
        showProgressJob?.cancel()
        progressVisible.value = false
        progressState.value = ProgressState()
        imageViewerControlsState.value = null
        closeImageViewer.value = null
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
        showProgressJob?.cancel()
        hideBookLoadingJob?.cancel()
        readerView = null
    }
}
