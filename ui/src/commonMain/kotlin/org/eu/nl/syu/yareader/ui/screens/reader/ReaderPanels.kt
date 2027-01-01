/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.viewModelScope
import java.text.NumberFormat
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.image.ImageNames
import org.eu.nl.syu.yareader.image.encodePng
import org.eu.nl.syu.yareader.library.EditedPositions
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.BookmarkEditActionsListener
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.eu.nl.syu.yareader.reader.ReaderSession
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel
import org.jetbrains.compose.resources.StringResource

/** Answers what the panels of [ReaderScreen] want to know about the open book, and does what is chosen there. */
class ReaderPanels(private val model: ReaderViewModel, private val session: ReaderSession) {

    // ---- Pages and chapters

    /** From 1 on, -1 if there is no page yet. */
    val page: Int get() = session.shownPosition?.pageNo?.plus(1) ?: -1
    val pageCount: Int get() = session.shownPosition?.pageCount ?: -1

    /**
     * Which way to turn for a page that is next to what is shown: 1 or -1, or 0 if it can be seen already. A wide screen
     * shows two at once.
     *
     * @param number from 1 on
     * @return null if it is farther away
     */
    fun directionTo(number: Int): Int? {
        val shown = session.shownPosition?.pageMode?.takeIf { it > 0 } ?: return null
        return Math.floorDiv(number - page, shown).takeIf { it in -1..1 }
    }

    /** Also if there is no picture of the page. */
    suspend fun position(): Pair<Int, Int>? = BackgroundThread.await { session.document.getPositionProps(null) }?.let { it.pageNo + 1 to it.pageCount }

    suspend fun chapters(): List<ReaderTocItemUi> = session.contents()?.let(::entriesOf).orEmpty()

    /** The chapters and the page of the user, without waiting. */
    fun contents(): Pair<List<ReaderTocItemUi>, Int>? = session.contentsNow()?.let { entriesOf(it) to page }

    private fun entriesOf(root: DocumentTOCItem): List<ReaderTocItemUi> = buildList {
        fun visit(item: DocumentTOCItem) {
            item.name?.takeIf { it.isNotBlank() }?.let { add(ReaderTocItemUi(page = item.page + 1, title = it, level = item.level)) }
            item.children?.forEach(::visit)
        }
        visit(root)
    }

    /**
     * A book that has just been opened is where it was left. Goes to another page, before anybody gets to see it.
     *
     * @param chapter as in [chapters], below 0 for none
     */
    suspend fun begin(chapter: Int, edited: EditedPositions.Position?) {
        if (chapter < 0 && edited == null) return
        withTimeoutOrNull(MOVE_MILLIS) {
            // Page numbers only mean something now: they depend on the size of the screen and the text
            val here = position()
            val page = if (chapter >= 0) chapters().getOrNull(chapter)?.page else edited?.takeIf { it.pages == here?.second }?.page
            if (page == null || page < 1 || page == here?.first) return@withTimeoutOrNull
            suspendCancellableCoroutine { waiting ->
                session.run(ReaderCommand.DCMD_GO_PAGE, page - 1) { if (waiting.isActive) waiting.resume(Unit) }
            }
        }
    }

    /** Says for a moment where in the book the user is. */
    fun showPosition() {
        model.positionInfoMessage.value = positionText() ?: textOf(Res.string.position_information_unavailable)
    }

    private fun positionText(): String? {
        val position = session.shownPosition ?: return null
        val percent = NumberFormat.getPercentInstance(SettingsManager.activeLang.locale).apply {
            minimumFractionDigits = 0
            maximumFractionDigits = 1
        }.format(position.percent / 10000f)
        val chapter = session.state.value.chapter
        return if (chapter.isNullOrEmpty()) textOf(Res.string.reader_position_info, page, pageCount, percent)
        else textOf(Res.string.reader_position_info_with_chapter, page, pageCount, percent, chapter)
    }

    // ---- Bookmarks

    fun showBookmarks() {
        model.readerBookmarks.value = session.bookmarks()
        model.bookmarksOpenRequestToken.value += 1
    }

    /** Changes one of the list. */
    fun edit(bookmark: Bookmark) = edit(bookmark, isNew = false, object : BookmarkEditActionsListener {
        // Its kind may have been changed, so what is saved can't be found in the list
        private val before = Bookmark(bookmark)

        override fun onAddBookmark(bookmark: Bookmark) =
            setAll(model.readerBookmarks.value.map { if (it.equalUniqueKey(before)) bookmark else it })

        override fun onRemoveBookmark(bookmark: Bookmark) = delete(before)
    })

    fun delete(bookmark: Bookmark) = setAll(model.readerBookmarks.value.filterNot { it.equalUniqueKey(bookmark) })

    private fun setAll(bookmarks: List<Bookmark>) {
        val copies = bookmarks.map(::Bookmark)
        model.readerBookmarks.value = copies
        session.setBookmarks(copies)
    }

    /** @param found on the page, a copy of one that the book has */
    fun editFound(found: Bookmark) {
        val book = session.book ?: return
        val edited = (0 until book.bookmarkCount).map(book::getBookmark).lastOrNull(found::equalUniqueKey) ?: found.also(book::addBookmark)
        edit(edited, isNew = false, object : BookmarkEditActionsListener {
            override fun onAddBookmark(bookmark: Bookmark) = session.replaceBookmark(edited, bookmark)
            override fun onRemoveBookmark(bookmark: Bookmark) = session.removeBookmark(edited)
        })
    }

    /** Asks what to write to the selected text. */
    fun editSelection() {
        val bookmark = session.bookmarkOfSelection() ?: return
        edit(bookmark, isNew = true, object : BookmarkEditActionsListener {
            override fun onAddBookmark(bookmark: Bookmark) {
                session.addBookmark(bookmark)
            }

            override fun onRemoveBookmark(bookmark: Bookmark) = Unit
        })
    }

    /** Shows the selected text as others get to see it. Afterwards, nothing is selected any more. */
    fun shareSelection() {
        val book = session.book ?: return
        model.viewModelScope.launch {
            val quote = session.quoteOfSelection()
            session.selection.clear()
            if (quote != null) model.sharedQuote.value = SharedQuote(quote.withoutNotes(), book, session.settingsOfBook())
        }
    }

    private fun edit(bookmark: Bookmark, isNew: Boolean, listener: BookmarkEditActionsListener) {
        model.bookmarkEditRequest.value = ReaderViewModel.BookmarkEditRequest(Bookmark(bookmark), isNew, listener)
        model.bookmarkEditOpenRequestToken.value += 1
    }

    fun saveEdited(bookmark: Bookmark) = endEdit { onAddBookmark(bookmark) }
    fun deleteEdited(bookmark: Bookmark) = endEdit { onRemoveBookmark(bookmark) }
    fun endEdit() = endEdit {}

    private fun endEdit(action: BookmarkEditActionsListener.() -> Unit) {
        model.bookmarkEditRequest.value?.actionsListener?.action()
        model.bookmarkEditRequest.value = null
    }

    // ---- Pictures

    /** Keeps the [picture] that is open. */
    fun savePicture(picture: ImageBitmap) {
        val name = "${ImageNames.sanitizeFileName(titleOfFolder)}_image_${System.currentTimeMillis()}.png"
        save(Res.string.image_save_failed) { listOfNotNull(picture.encodePng()?.let { name to it }) }
    }

    /** Keeps those of the whole book, as they are in its file. */
    fun saveAllPictures() = save(Res.string.failed_to_save_images) {
        // With all of them in memory at once
        val found = BackgroundThread.await { session.document.getDocumentImages() }.orEmpty().withIndex().mapNotNull { (index, image) ->
            image.data?.takeIf { it.isNotEmpty() }?.let { ImageNames.sanitizeFileName(ImageNames.generateFileName(image.refName, index)) to it }
        }
        found.ifEmpty { null }
    }

    private val titleOfFolder get() = session.book?.title ?: "unknown"

    /** @param pictures null if there are none */
    private fun save(failure: StringResource, pictures: suspend () -> List<Pair<String, ByteArray>>?) {
        val folder = ImageNames.bookSubfolderName(titleOfFolder, session.book?.id)
        model.showProgress(textOf(Res.string.saving_images), 0, isIndeterminate = true)
        // It goes on when the book is closed
        model.viewModelScope.launch {
            val message = try {
                withContext(Dispatchers.IO) {
                    val found = pictures() ?: return@withContext textOf(Res.string.no_images_found)
                    when (val count = AppServices.current.savePictures(folder, found)) {
                        null -> textOf(Res.string.sync_dir_not_set)
                        0 -> textOf(failure)
                        else -> if (found.size == 1) textOf(Res.string.image_saved) else textOf(Res.string.images_saved_successfully, count)
                    }
                }
            } catch (e: OutOfMemoryError) {
                log.error("the pictures are too big", e)
                textOf(failure)
            } finally {
                model.hideProgress()
            }
            AppServices.current.showMessage(message)
        }
    }

    private companion object {
        val log = SRLog.create("panels")
        const val MOVE_MILLIS = 1500L
    }
}
