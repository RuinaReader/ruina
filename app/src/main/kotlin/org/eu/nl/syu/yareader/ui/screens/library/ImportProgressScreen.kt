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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.library.ImportError
import org.eu.nl.syu.yareader.library.ImportKind
import org.eu.nl.syu.yareader.library.ImportObserver
import org.eu.nl.syu.yareader.library.ItemStatus
import org.eu.nl.syu.yareader.library.LibraryProcessingAccessor
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.ui.components.RuinaBanner
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ChapterActions
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun ImportProgressScreen(
    libraryProcessingAccessor: LibraryProcessingAccessor,
    initialTaskNameResId: StringResource? = null,
    onStartProcessing: (() -> Unit)? = null,
    showIncognitoStrip: Boolean = false,
    onBack: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity

    var errorResId by remember { mutableStateOf<StringResource?>(null) }
    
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
            savedOrientation = AndroidUtils.getScreenOrientation(activity)
            AndroidUtils.applyScreenOrientation(activity, activity.resources.configuration.orientation)
            isLocked = true
        }
        onDispose {
            if (isLocked && activity != null) {
                AndroidUtils.applyScreenOrientation(activity, savedOrientation)
            }
        }
    }

    DisposableEffect(libraryProcessingAccessor) {
        val queue = TaskQueues.currentOrMain()
        
        // Something else was going on already, so that this import is not begun
        var isRefused = false

        val progressCallback = object : ImportObserver {
            // What was copied into the folder of the books is found there by the automatic search, which begins right
            // after the import and would report to this page that there is nothing new
            private var isOver = false


            override fun onItemProcessing(item: String) {
                if (isOver) return
                currentItem = item
            }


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

            override fun onError(error: ImportError) {
                if (isOver) return
                // Busy with this import: it is the automatic search that is told so
                if (error == ImportError.Busy && !isRefused) return
                errorResId = when (error) {
                    ImportError.None -> null
                    ImportError.Busy -> Res.string.import_error_busy
                    ImportError.NoPermissions -> Res.string.import_error_folder
                    ImportError.Canceled -> Res.string.canceled
                    ImportError.ReadDataFailed -> Res.string.failed_to_get_object_contents
                }
            }
        }

        libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
            override fun run(binder: LibraryProcessingBinder) {
                binder.registerProgressCallback(progressCallback, queue)
                val start = currentOnStartProcessing
                isRefused = start != null && binder.isBusy()
                start?.invoke()
                val status = binder.getProcessStatus()
                BackgroundThread.postGUI {
                    val isActive = status.isBusy
                    currentTaskNameResId = currentTaskNameResId ?: when (status.kind) {
                        ImportKind.None -> null
                        ImportKind.FolderCopy,
                        ImportKind.FileCopy -> Res.string.copy_process
                        ImportKind.FolderLink, ImportKind.LibraryFolder -> Res.string.indexing_process
                        ImportKind.ImportFonts -> Res.string.copy_fonts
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
        title = stringResource(if (completed) outcome.title(errorResId) else currentTaskNameResId ?: Res.string.import_running),
        onBack = if (completed) onClose else onBack,
        modifier = modifier,
        showIncognitoStrip = showIncognitoStrip,
        bar = {
            ChapterActions(
                action = stringResource(if (completed) Res.string.done else Res.string.stop),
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
        errorResId?.takeIf { it != Res.string.canceled }?.let { error ->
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
                .then(if (total > 0) Modifier.progressSemantics(share) else Modifier.progressSemantics()),
            progress = { share }
        )
        if (total > 0) {
            Text(
                text = stringResource(Res.string.processed_____files, processed, total),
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
            modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 6.dp),
            style = MaterialTheme.typography.bodyLarge
        )
    }
    if (outcome.encrypted.isNotEmpty()) {
        item { ChapterSection(stringResource(Res.string.import_count_encrypted, outcome.encrypted.size)) }
        items(outcome.encrypted) { book ->
            val state = stringResource(if (book.isAdded) Res.string.import_encrypted_added else Res.string.import_encrypted_skipped)
            ImportedFile(book.name, listOfNotNull(book.encryption.scheme, state).joinToString(" · "))
        }
    }
    if (outcome.failures.isEmpty()) return
    item { ChapterSection(stringResource(Res.string.import_count_failed, outcome.failures.size)) }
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

private fun failureReason(status: ItemStatus): StringResource? = when (status) {
    ItemStatus.Failed -> Res.string.import_reason_damaged
    ItemStatus.ReadFailed -> Res.string.import_reason_read
    ItemStatus.SaveFailed -> Res.string.import_reason_save
    ItemStatus.PdfNotSupported -> Res.string.import_reason_pdf
    ItemStatus.TicketFailed -> Res.string.import_reason_ticket
    else -> null
}

private fun displayFileName(path: String): String = path.substringAfterLast('/')
