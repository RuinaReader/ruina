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
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.library.LibraryProcessingAccessor
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder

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
                BackgroundThread.postGUI {
                    completed = true
                    if (progressPercent < 100) {
                        progressPercent = 100
                    }
                }
            }

            override fun onError(errorStatus: LibraryProcessingBinder.ErrorStatus) {
                errorResId = when (errorStatus) {
                    LibraryProcessingBinder.ErrorStatus.None -> null
                    LibraryProcessingBinder.ErrorStatus.Busy -> R.string.busy
                    LibraryProcessingBinder.ErrorStatus.NoPermissions -> R.string.no_read_permissions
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
                    currentTaskNameResId = when (status.lastOperation) {
                        LibraryProcessingBinder.OperationType.None -> currentTaskNameResId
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (currentTaskNameResId != null) {
            Text(stringResource(currentTaskNameResId!!), style = MaterialTheme.typography.titleLarge)
        }

        Spacer(modifier = Modifier.height(32.dp))

        if (completed) {
            Text("Completed", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(modifier = Modifier.height(16.dp))

        LinearProgressIndicator(
            progress = { progressPercent / 100f },
            modifier = Modifier.fillMaxWidth().height(8.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))
        Text(stringResource(R.string.progress_, progressPercent))
        Spacer(modifier = Modifier.height(8.dp))
        Text(stringResource(R.string.processed_____files, progressAddedCount + progressSkippedCount, progressTotalFiles))
        Text(stringResource(R.string.of_these___files_are_skipped, progressSkippedCount))

        Spacer(modifier = Modifier.height(16.dp))
        Text(currentItem, style = MaterialTheme.typography.bodySmall, maxLines = 1)

        errorResId?.let {
            Spacer(modifier = Modifier.height(16.dp))
            Text(stringResource(it), color = MaterialTheme.colorScheme.error)
        }

        Spacer(modifier = Modifier.height(32.dp))

        Button(onClick = {
            if (completed) {
                onClose()
            } else {
                libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                    override fun run(binder: LibraryProcessingBinder) {
                        binder.requestStop()
                    }
                })
            }
        }) {
            Text(stringResource(if (completed) R.string.action_exit else R.string.stop))
        }
    }
}
