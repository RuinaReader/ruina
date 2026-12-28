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

package org.eu.nl.syu.yareader.ui.screens.library

import android.content.pm.ActivityInfo
import android.os.Handler
import android.os.Looper
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.library.LibraryProcessingAccessor
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder.ItemStatus
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.ui.components.RuinaBanner
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ChapterActions

@Composable
fun ImportProgressScreen(
    libraryProcessingAccessor: LibraryProcessingAccessor,
    initialTaskNameResId: Int? = null,
    onStartProcessing: (() -> Unit)? = null,
    showIncognitoStrip: Boolean = false,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity

    var errorResId by remember { mutableStateOf<Int?>(null) }
    
    var progressPercent by remember { mutableIntStateOf(0) }
    var progressAddedCount by remember { mutableIntStateOf(0) }
    var progressSkippedCount by remember { mutableIntStateOf(0) }
    var progressTotalFiles by remember { mutableIntStateOf(0) }
    var currentItem by remember { mutableStateOf("") }
    var completed by remember { mutableStateOf(false) }
    var currentTaskNameResId by remember { mutableStateOf(initialTaskNameResId) }
    var results by remember { mutableStateOf<Map<String, ItemStatus>>(emptyMap()) }
    var encrypted by remember { mutableStateOf<Map<String, BookEncryption>>(emptyMap()) }

    val currentOnStartProcessing by rememberUpdatedState(onStartProcessing)

    // Lock screen orientation while processing
    DisposableEffect(Unit) {
        var savedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        var isLocked = false
        if (activity != null) {
            savedOrientation = Utils.getScreenOrientation(activity)
            Utils.applyScreenOrientation(activity, activity.resources.configuration.orientation)
            isLocked = true
        }
        onDispose {
            if (isLocked && activity != null) {
                Utils.applyScreenOrientation(activity, savedOrientation)
            }
        }
    }

    DisposableEffect(libraryProcessingAccessor) {
        val handler = Handler(Looper.myLooper() ?: Looper.getMainLooper())
        
        // Something else was going on already, so that this import is not begun
        var isRefused = false

        val progressCallback = object : LibraryProcessingBinder.ProcessingProgressCallback {
            // What was copied into the folder of the books is found there by the automatic search, which begins right
            // after the import and would report to this page that there is nothing new
            private var isOver = false

            override fun onStarted() {}

            override fun onItemProcessing(item: String) {
                if (isOver) return
                currentItem = item
            }

            override fun onItemProcessed(item: String, status: LibraryProcessingBinder.ItemStatus) {}

            override fun onProgress(percent: Int, addedCount: Int, skippedCount: Int, totalFiles: Int) {
                if (isOver) return
                progressPercent = percent
                progressAddedCount = addedCount
                progressSkippedCount = skippedCount
                progressTotalFiles = totalFiles
            }

            override fun onDone() {
                if (isOver) return
                isOver = true
                libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                    override fun run(binder: LibraryProcessingBinder) {
                        val status = binder.getProcessStatus()
                        BackgroundThread.postGUI {
                            encrypted = status.encryptedItems
                            results = status.processedItems
                            completed = true
                        }
                    }
                })
            }

            override fun onError(errorStatus: LibraryProcessingBinder.ErrorStatus) {
                if (isOver) return
                // Busy with this import: it is the automatic search that is told so
                if (errorStatus == LibraryProcessingBinder.ErrorStatus.Busy && !isRefused) return
                errorResId = when (errorStatus) {
                    LibraryProcessingBinder.ErrorStatus.None -> null
                    LibraryProcessingBinder.ErrorStatus.Busy -> R.string.import_error_busy
                    LibraryProcessingBinder.ErrorStatus.NoPermissions -> R.string.import_error_folder
                    LibraryProcessingBinder.ErrorStatus.Canceled -> R.string.canceled
                    LibraryProcessingBinder.ErrorStatus.StreamFailed, LibraryProcessingBinder.ErrorStatus.ReadDataFailed -> R.string.failed_to_get_object_contents
                }
            }
        }

        libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
            override fun run(binder: LibraryProcessingBinder) {
                binder.registerProgressCallback(progressCallback, handler)
                val start = currentOnStartProcessing
                isRefused = start != null && binder.isBusy()
                start?.invoke()
                val status = binder.getProcessStatus()
                BackgroundThread.postGUI {
                    val isActive = status.isBusy || (status.started && !status.completed)
                    currentTaskNameResId = currentTaskNameResId ?: when (status.lastOperation) {
                        LibraryProcessingBinder.OperationType.None -> null
                        LibraryProcessingBinder.OperationType.FolderCopy,
                        LibraryProcessingBinder.OperationType.FileCopy -> R.string.copy_process
                        LibraryProcessingBinder.OperationType.FolderLink -> R.string.indexing_process
                        LibraryProcessingBinder.OperationType.ImportFonts -> R.string.copy_fonts
                    }
                    if (isActive) {
                        completed = status.completed
                        progressPercent = status.percent
                        progressAddedCount = status.addedCount
                        progressSkippedCount = status.skippedCount
                        progressTotalFiles = status.totalFiles
                        currentItem = status.currentItem
                        if (status.completed) {
                            encrypted = status.encryptedItems
                            results = status.processedItems
                        }
                    }
                }
            }
        })
        
        onDispose {
             libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                override fun run(binder: LibraryProcessingBinder) {
                    binder.unregisterProgressCallback()
                }
            })
        }
    }

    val outcome = remember(results, encrypted) { ImportOutcome(results, encrypted) }
    ChapterScreen(
        title = stringResource(if (completed) outcome.title(errorResId) else currentTaskNameResId ?: R.string.import_running),
        onBack = if (completed) onClose else onBack,
        modifier = modifier,
        showIncognitoStrip = showIncognitoStrip,
        bar = {
            ChapterActions(
                action = stringResource(if (completed) R.string.done else R.string.stop),
                onAction = {
                    if (completed) {
                        onClose()
                    } else {
                        libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                            override fun run(binder: LibraryProcessingBinder) {
                                binder.requestStop()
                            }
                        })
                    }
                },
                onCancel = null
            )
        }
    ) {
        errorResId?.takeIf { it != R.string.canceled }?.let { error ->
            item {
                Text(
                    text = stringResource(error),
                    modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        if (completed) {
            importOutcome(outcome)
        } else {
            item { ImportProgress(progressAddedCount + progressSkippedCount, progressTotalFiles, progressPercent, displayFileName(currentItem)) }
        }
    }
}

@Composable
private fun ImportProgress(processed: Int, total: Int, percent: Int, name: String) {
    Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val share by rememberUpdatedState(if (total > 0) percent / 100f else 0f)
        // The name on the ribbon is written as far as the import has come
        RuinaBanner(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (total > 0) Modifier.progressSemantics(share) else Modifier.progressSemantics())
                .clip(MaterialTheme.shapes.medium),
            progress = { share }
        )
        if (total > 0) {
            Text(
                text = stringResource(R.string.processed_____files, processed, total),
                modifier = Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.titleMedium
            )
        }
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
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

    @StringRes
    fun title(@StringRes errorResId: Int?): Int = when {
        errorResId == R.string.canceled -> R.string.import_stopped
        added + updated > 0 -> R.string.import_finished
        errorResId == null && known > 0 -> R.string.import_nothing_new
        errorResId != null || failures.isNotEmpty() -> R.string.import_not_finished
        encrypted.isNotEmpty() -> R.string.import_only_encrypted
        else -> R.string.import_nothing_found
    }
}

private fun LazyListScope.importOutcome(outcome: ImportOutcome) {
    val counts = listOf(
        R.string.import_count_added to outcome.added,
        R.string.import_count_updated to outcome.updated,
        R.string.import_count_known to outcome.known
    ).filter { it.second > 0 }
    items(counts) { (label, count) ->
        Text(
            text = stringResource(label, count),
            modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 6.dp),
            style = MaterialTheme.typography.bodyLarge
        )
    }
    if (outcome.encrypted.isNotEmpty()) {
        item { ChapterSection(stringResource(R.string.import_count_encrypted, outcome.encrypted.size)) }
        items(outcome.encrypted) { book ->
            val state = stringResource(if (book.isAdded) R.string.import_encrypted_added else R.string.import_encrypted_skipped)
            ImportedFile(book.name, listOfNotNull(book.encryption.scheme, state).joinToString(" · "))
        }
    }
    if (outcome.failures.isEmpty()) return
    item { ChapterSection(stringResource(R.string.import_count_failed, outcome.failures.size)) }
    items(outcome.failures) { (name, reason) -> ImportedFile(name, stringResource(reason)) }
}

@Composable
private fun ImportedFile(name: String, state: String) {
    Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp)) {
        Text(name, style = MaterialTheme.typography.titleMedium)
        Text(
            text = state,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@StringRes
private fun failureReason(status: ItemStatus): Int? = when (status) {
    ItemStatus.Failed -> R.string.import_reason_damaged
    ItemStatus.ReadFailed -> R.string.import_reason_read
    ItemStatus.SaveFailed -> R.string.import_reason_save
    ItemStatus.PdfNotSupported -> R.string.import_reason_pdf
    ItemStatus.TicketFailed -> R.string.import_reason_ticket
    else -> null
}

private fun displayFileName(path: String): String = path.substringAfterLast('/')
