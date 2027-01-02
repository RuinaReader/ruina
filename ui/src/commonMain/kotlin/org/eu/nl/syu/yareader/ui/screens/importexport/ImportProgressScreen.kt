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

package org.eu.nl.syu.yareader.ui.screens.importexport

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.library.ImportError
import org.eu.nl.syu.yareader.library.ImportKind
import org.eu.nl.syu.yareader.library.ImportObserver
import org.eu.nl.syu.yareader.library.ImportStatus
import org.eu.nl.syu.yareader.library.ItemStatus
import org.eu.nl.syu.yareader.library.ImportProgress
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.ui.components.RuinaBanner
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.components.ChapterActions
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * How far an import has got, and then what it has done. It shows that at a pace that can be followed, see [ImportPlayback],
 * but can be closed as soon as the import is over.
 *
 * @param progress null while the import isn't ready to begin
 * @param task what is being done; found out if it is null
 * @param onStart begins the import. Without it, this only shows the one that is running
 */
@Composable
fun ImportProgressScreen(
    progress: ImportProgress?,
    task: StringResource? = null,
    onStart: (() -> Unit)? = null,
    showIncognitoStrip: Boolean = false,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var error by remember { mutableStateOf<StringResource?>(null) }
    var status by remember { mutableStateOf(ImportStatus()) }
    var completed by remember { mutableStateOf(false) }
    var playback by remember { mutableStateOf(ImportPlayback()) }
    // The end was not only reached, but shown too
    var isResultShown by remember { mutableStateOf(false) }
    val start by rememberUpdatedState(onStart)

    DisposableEffect(progress) {
        if (progress == null) return@DisposableEffect onDispose { }
        // Something else was going on already, so that this import is not begun
        var isRefused = false
        progress.observe(object : ImportObserver {
            // What was copied into the folder of the books is found there by the automatic search, which begins right
            // after the import and would report to this page that there is nothing new
            private var isOver = false

            override fun onItemProcessing(item: String) {
                if (!isOver) status = status.copy(currentItem = item)
            }

            override fun onItemProcessed(item: String, status: ItemStatus) {
                if (!isOver) playback.add(displayFileName(item))
            }

            override fun onProgress(percent: Int, addedCount: Int, skippedCount: Int, totalFiles: Int) {
                if (!isOver) status = status.copy(percent = percent, addedCount = addedCount, skippedCount = skippedCount, totalFiles = totalFiles)
            }

            override fun onDone() {
                if (isOver) return
                isOver = true
                status = progress.status
                completed = true
            }

            override fun onError(error: ImportError) {
                // Busy with this import: it is the automatic search that is told so
                if (isOver || error == ImportError.Busy && !isRefused) return
                setError(error)
            }

            private fun setError(value: ImportError) {
                error = when (value) {
                    ImportError.None -> null
                    ImportError.Busy -> Res.string.import_error_busy
                    ImportError.NoPermissions -> Res.string.import_error_folder
                    ImportError.Canceled -> Res.string.canceled
                    ImportError.ReadDataFailed -> Res.string.failed_to_get_object_contents
                }
            }
        }, TaskQueues.main)
        isRefused = start != null && progress.isBusy
        start?.invoke()
        progress.status.let {
            if (it.isBusy) {
                status = it
                playback = ImportPlayback(it.processedCount)
            }
        }
        onDispose { progress.stopObserving() }
    }

    LaunchedEffect(playback) {
        val moves = AppServices.current.areAnimationsOn
        var last = 0L
        while (!isResultShown) {
            val seen = status
            withFrameNanos { now ->
                // After a frame that took long, or a rest, it goes on from where it was, and does not jump
                val seconds = ((now - last) / 1e9f).coerceIn(0f, .05f)
                last = now
                // If nothing was added, there is nothing to look at on the way to the result
                val isVain = completed && (status.canceled || status.addedCount == 0)
                if (!moves || isVain) playback.finish(status.processedCount, status.totalFiles)
                isResultShown = playback.advance(seconds, status.processedCount, status.totalFiles, displayFileName(status.currentItem)) && completed
            }
            // No frames without need: a big file can take long
            if (playback.isResting) snapshotFlow { status != seen || completed }.first { it }
        }
    }

    val outcome = remember(isResultShown) { ImportOutcome(status.processedItems, status.encryptedItems) }
    ChapterScreen(
        title = stringResource(if (isResultShown) outcome.title(error) else task ?: status.kind.title),
        fadesTitle = true,
        onBack = if (completed) onClose else onBack,
        modifier = modifier,
        showIncognitoStrip = showIncognitoStrip,
        bar = {
            ChapterActions(
                action = stringResource(if (completed) Res.string.done else Res.string.stop),
                onAction = { if (completed) onClose() else progress?.requestStop() },
                onCancel = null
            )
        }
    ) {
        // It stays, and the name on its ribbon is written to the end below the result
        item(key = "banner") {
            val semantics = when {
                isResultShown -> Modifier
                status.totalFiles > 0 -> Modifier.progressSemantics(playback.percent / 100f)
                else -> Modifier.progressSemantics()
            }
            // The name is written as far as the page has come
            RuinaBanner(
                modifier = Modifier.padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN, top = 16.dp, bottom = 12.dp).fillMaxWidth().then(semantics),
                progress = { if (isResultShown) 1f else playback.share },
                comesToRest = { isResultShown }
            )
        }
        error?.takeIf { it != Res.string.canceled }?.let { error ->
            item(key = "error") {
                Text(
                    text = stringResource(error),
                    modifier = Modifier.takingTurns(this).padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        if (isResultShown) {
            importOutcome(outcome)
        } else {
            item(key = "progress") { Progress(playback, status.totalFiles, Modifier.takingTurns(this)) }
        }
    }
}

private val ImportStatus.processedCount get() = addedCount + skippedCount

/** What was there fades away before the next appears in its place. */
private fun Modifier.takingTurns(scope: LazyItemScope): Modifier = with(scope) {
    animateItem(fadeInSpec = tween(260, delayMillis = 140), placementSpec = null, fadeOutSpec = tween(140))
}

@Composable
private fun Progress(playback: ImportPlayback, total: Int, modifier: Modifier) {
    Column(modifier = modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Its place is kept until the files are counted, so that nothing below it jumps
        val shown by animateFloatAsState(if (total > 0) 1f else 0f, label = "count")
        Text(
            text = if (total > 0) stringResource(Res.string.processed_____files, playback.count, total) else "",
            modifier = Modifier.graphicsLayer { alpha = shown },
            // Digits of one width, or the line would tremble
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum")
        )
        Crossfade(playback.name, animationSpec = tween(180), label = "file") { name ->
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private class EncryptedItem(val name: String, val encryption: BookEncryption, val isAdded: Boolean)

private class ImportOutcome(results: Map<String, ItemStatus>, encryptedItems: Map<String, BookEncryption>) {
    val added = results.values.count { it == ItemStatus.Ok }
    val updated = results.values.count { it == ItemStatus.Updated }
    val known = results.values.count { it == ItemStatus.SkippedCopy }

    /** The names of the files that could not be added, and why. */
    val failures = results.mapNotNull { (path, status) -> failureReason(status)?.let { displayFileName(path) to it } }.sortedBy { it.first }

    /** Those of them that were in the library before are not told of again. */
    val encrypted = encryptedItems.mapNotNull { (path, encryption) ->
        when (results[path]) {
            ItemStatus.Ok, ItemStatus.Updated -> EncryptedItem(displayFileName(path), encryption, isAdded = true)
            ItemStatus.Encrypted -> EncryptedItem(displayFileName(path), encryption, isAdded = false)
            else -> null
        }
    }.sortedBy { it.name }

    fun title(errorResId: StringResource?): StringResource = when {
        errorResId == Res.string.canceled -> Res.string.import_stopped
        added + updated > 0 -> Res.string.import_finished
        errorResId == null && known > 0 -> Res.string.import_nothing_new
        errorResId != null || failures.isNotEmpty() -> Res.string.import_not_finished
        encrypted.isNotEmpty() -> Res.string.import_only_encrypted
        else -> Res.string.import_nothing_found
    }
}

private fun LazyListScope.importOutcome(outcome: ImportOutcome) {
    val counts = listOf(
        Res.string.import_count_added to outcome.added,
        Res.string.import_count_updated to outcome.updated,
        Res.string.import_count_known to outcome.known
    ).filter { it.second > 0 }
    items(counts) { (label, count) ->
        Text(
            text = stringResource(label, count),
            modifier = Modifier.takingTurns(this).padding(horizontal = CHAPTER_MARGIN, vertical = 6.dp),
            style = MaterialTheme.typography.bodyLarge
        )
    }
    if (outcome.encrypted.isNotEmpty()) {
        item { ChapterSection(stringResource(Res.string.import_count_encrypted, outcome.encrypted.size), Modifier.takingTurns(this)) }
        items(outcome.encrypted) { book ->
            val state = stringResource(if (book.isAdded) Res.string.import_encrypted_added else Res.string.import_encrypted_skipped)
            ImportedFile(book.name, listOfNotNull(book.encryption.scheme, state).joinToString(" · "), Modifier.takingTurns(this))
        }
    }
    if (outcome.failures.isEmpty()) return
    item { ChapterSection(stringResource(Res.string.import_count_failed, outcome.failures.size), Modifier.takingTurns(this)) }
    items(outcome.failures) { (name, reason) -> ImportedFile(name, stringResource(reason), Modifier.takingTurns(this)) }
}

@Composable
private fun ImportedFile(name: String, state: String, modifier: Modifier) {
    Column(modifier = modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp)) {
        Text(name, style = MaterialTheme.typography.titleMedium)
        Text(
            text = state,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private val ImportKind.title: StringResource
    get() = when (this) {
        ImportKind.None -> Res.string.import_running
        ImportKind.FolderCopy, ImportKind.FileCopy -> Res.string.copy_process
        ImportKind.FolderLink, ImportKind.LibraryFolder -> Res.string.indexing_process
        ImportKind.ImportFonts -> Res.string.copy_fonts
    }

private fun failureReason(status: ItemStatus): StringResource? = when (status) {
    ItemStatus.Failed -> Res.string.import_reason_damaged
    ItemStatus.ReadFailed -> Res.string.import_reason_read
    ItemStatus.SaveFailed -> Res.string.import_reason_save
    ItemStatus.PdfNotSupported -> Res.string.import_reason_pdf
    ItemStatus.TicketFailed -> Res.string.import_reason_ticket
    else -> null
}

private fun displayFileName(path: String): String = path.substringAfterLast('/')
