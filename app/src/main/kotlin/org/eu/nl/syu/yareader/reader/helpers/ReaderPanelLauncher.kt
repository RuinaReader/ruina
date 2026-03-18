package org.eu.nl.syu.yareader

internal class ReaderPanelLauncher(
    private val activityControlProvider: () -> ActivityControl?,
    private val bookInfoProvider: () -> BookInfo?,
) {
    private val log = SRLog.create("ReaderPanelLauncher")

    fun showDocContents() {
        val handled = activityControlProvider()?.openTOCPanel() ?: false
        if (!handled) {
            log.warn("showDocContents(): compose host did not handle TOC panel request")
        }
    }

    fun showGoPanel() {
        val handled = activityControlProvider()?.openGoPanel() ?: false
        if (!handled) {
            log.warn("showGoPanel(): compose host did not handle Go panel request")
        }
    }

    fun showBookmarks() {
        bookInfoProvider()?.let {
            val handled = activityControlProvider()?.openBookmarks(it) ?: false
            if (!handled) {
                log.warn("showBookmarks(): compose host did not handle bookmarks panel request")
            }
        } ?: run {
            log.error("No opened documents!")
        }
    }

    fun showStylePanel() {
        val handled = activityControlProvider()?.openStylePanel() ?: false
        if (!handled) {
            log.warn("showStylePanel(): compose host did not handle style panel request")
        }
    }

    fun showReaderMenuPanel() {
        val handled = activityControlProvider()?.openReaderMenu() ?: false
        if (!handled) {
            log.warn("showReaderMenuPanel(): compose host did not handle reader menu request")
        }
    }

    fun showTTSPanel(): Boolean {
        val handled = activityControlProvider()?.openTTSPanel() ?: false
        if (!handled) {
            log.warn("showTTSPanel(): compose host did not handle TTS panel request")
        }
        return handled
    }

    fun showSelectionPanel(
        active: Boolean,
        currentSelectionProvider: () -> Selection?,
        readingDurationProvider: () -> Long,
        setStickyWordBoundary: (Boolean) -> Unit,
        onPanelHandled: (Boolean) -> Unit,
        onCopyToClipboard: (BookInfo, String) -> Unit,
        onShare: (BookInfo, String) -> Unit,
        onNewBookmark: (Bookmark, BookInfo) -> Unit,
        onOpenDictionary: (String) -> Unit,
    ) {
        val handled = activityControlProvider()?.openSelectionPanel(
            onCopyToClipboard = {
                currentSelectionProvider()?.let { sel ->
                    bookInfoProvider()?.let { bookInfo ->
                        sel.text?.takeIf { it.isNotEmpty() }?.let { text ->
                            onCopyToClipboard(bookInfo, text)
                        }
                    }
                }
            },
            onShare = {
                currentSelectionProvider()?.let { sel ->
                    bookInfoProvider()?.let { bookInfo ->
                        sel.text?.takeIf { it.isNotEmpty() }?.let { text ->
                            onShare(bookInfo, text)
                        }
                    }
                }
            },
            onNewBookmark = {
                currentSelectionProvider()?.let { sel ->
                    bookInfoProvider()?.let { bookInfo ->
                        sel.text?.takeIf { it.isNotEmpty() }?.let { text ->
                            val bookmark = Bookmark().apply {
                                type = Bookmark.TYPE_COMMENT
                                startPos = sel.startXPtr
                                endPos = sel.endXPtr
                                titleText = sel.chapter
                                posText = text
                                percent = sel.percent
                                readingTime = readingDurationProvider()
                            }
                            onNewBookmark(bookmark, bookInfo)
                        }
                    }
                }
            },
            onOpenDictionary = {
                currentSelectionProvider()?.let { sel ->
                    sel.text?.takeIf { it.isNotEmpty() }?.let(onOpenDictionary)
                }
            },
            onStickToWordBoundary = setStickyWordBoundary
        ) ?: false
        onPanelHandled(handled && active)
    }
}