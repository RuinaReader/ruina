/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

@Composable
fun ImportProgressScreen(
    libraryProcessingAccessor: LibraryProcessingAccessor,
    initialTaskNameResId: Int? = null,
    onStartProcessing: (() -> Unit)? = null,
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
        
        val progressCallback = object : LibraryProcessingBinder.ProcessingProgressCallback {
            override fun onStarted() {
                completed = false
            }

            override fun onItemProcessing(item: String) {
                completed = false
                currentItem = item
            }

            override fun onItemProcessed(item: String, status: LibraryProcessingBinder.ItemStatus) {}

            override fun onProgress(percent: Int, addedCount: Int, skippedCount: Int, totalFiles: Int) {
                completed = false
                progressPercent = percent
                progressAddedCount = addedCount
                progressSkippedCount = skippedCount
                progressTotalFiles = totalFiles
            }

            override fun onDone() {
                libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                    override fun run(binder: LibraryProcessingBinder) {
                        val items = binder.getProcessStatus().processedItems
                        BackgroundThread.postGUI {
                            results = items
                            completed = true
                        }
                    }
                })
            }

            override fun onError(errorStatus: LibraryProcessingBinder.ErrorStatus) {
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
                currentOnStartProcessing?.invoke()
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
                        if (status.completed) results = status.processedItems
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

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (completed) {
                ImportResults(
                    results = results,
                    errorResId = errorResId,
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = onClose, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.done))
                }
            } else {
                Text(
                    text = stringResource(currentTaskNameResId ?: R.string.import_running),
                    style = MaterialTheme.typography.headlineSmall
                )
                if (progressTotalFiles > 0) {
                    LinearProgressIndicator(
                        progress = { progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        stringResource(
                            R.string.processed_____files,
                            progressAddedCount + progressSkippedCount,
                            progressTotalFiles
                        )
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Text(
                    text = displayFileName(currentItem),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                errorResId?.let {
                    Text(stringResource(it), color = MaterialTheme.colorScheme.error)
                }
                OutlinedButton(
                    onClick = {
                        libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                            override fun run(binder: LibraryProcessingBinder) {
                                binder.requestStop()
                            }
                        })
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.stop))
                }
            }
        }
    }
}

@Composable
private fun ImportResults(
    results: Map<String, ItemStatus>,
    @StringRes errorResId: Int?,
    modifier: Modifier = Modifier
) {
    val addedCount = results.values.count { it == ItemStatus.Ok }
    val updatedCount = results.values.count { it == ItemStatus.Updated }
    val knownCount = results.values.count { it == ItemStatus.SkippedCopy }
    val failures = remember(results) {
        results.mapNotNull { (path, status) -> failureReason(status)?.let { displayFileName(path) to it } }
            .sortedBy { it.first }
    }
    val hasChanges = addedCount + updatedCount > 0

    LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(
                text = stringResource(
                    when {
                        errorResId == R.string.canceled -> R.string.import_stopped
                        hasChanges -> R.string.import_finished
                        errorResId == null && knownCount > 0 -> R.string.import_nothing_new
                        errorResId != null || failures.isNotEmpty() -> R.string.import_not_finished
                        else -> R.string.import_nothing_found
                    }
                ),
                style = MaterialTheme.typography.headlineSmall
            )
        }
        if (errorResId != null && errorResId != R.string.canceled) {
            item { Text(stringResource(errorResId), color = MaterialTheme.colorScheme.error) }
        }
        if (addedCount > 0)
            item { Text(stringResource(R.string.import_count_added, addedCount)) }
        if (updatedCount > 0)
            item { Text(stringResource(R.string.import_count_updated, updatedCount)) }
        if (knownCount > 0)
            item { Text(stringResource(R.string.import_count_known, knownCount)) }
        if (failures.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.import_count_failed, failures.size),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(failures) { (name, reasonResId) ->
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text(name, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = stringResource(reasonResId),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@StringRes
private fun failureReason(status: ItemStatus): Int? = when (status) {
    ItemStatus.Failed -> R.string.import_reason_damaged
    ItemStatus.ReadFailed -> R.string.import_reason_read
    ItemStatus.SaveFailed -> R.string.import_reason_save
    ItemStatus.PdfNotSupported -> R.string.import_reason_pdf
    else -> null
}

private fun displayFileName(path: String): String = path.substringAfterLast('/')
