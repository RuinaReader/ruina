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

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.helpers.StorageEnumerator
import org.eu.nl.syu.yareader.library.ImportProgress
import org.eu.nl.syu.yareader.library.LibraryProcessingAccessor
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.components.MessageDialog
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.backup.folderName
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.jetbrains.compose.resources.StringResource

private val log = SRLog.create("library.import")

@Composable
fun ImportScreen(
    activity: FragmentActivity,
    modifier: Modifier = Modifier,
    settingsViewModel: SettingsViewModel = viewModel(),
    showIncognitoStrip: Boolean = false,
    onBack: () -> Unit,
    onLibraryRefresh: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var intBooksFound by remember { mutableIntStateOf(0) }
    var intFontsFound by remember { mutableIntStateOf(0) }
    var permissionsGranted by remember { mutableStateOf(AndroidUtils.checkStoragePermissions(context)) }
    var isImportProgressVisible by remember { mutableStateOf(false) }
    var pendingImportAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingImportTaskNameResId by remember { mutableStateOf<StringResource?>(null) }

    val libraryProcessingAccessor = remember { LibraryProcessingAccessor(context) }
    var progress by remember { mutableStateOf<ImportProgress?>(null) }

    // Handlers to update counts
    val refreshCounts = {
        val queue = TaskQueues.main
        libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
            override fun run(binder: LibraryProcessingBinder) {
                binder.enumAppStorage(LibraryProcessingBinder.AppStorageType.AppLibrary, queue) { intBooksFound = it.size }
                binder.enumAppStorage(LibraryProcessingBinder.AppStorageType.AppFonts, queue) { intFontsFound = it.size }
            }
        })
    }

    DisposableEffect(Unit) {
        libraryProcessingAccessor.bind()
        refreshCounts()
        libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
            override fun run(binder: LibraryProcessingBinder) = BackgroundThread.postGUI { progress = binder.progress }
        })
        onDispose {
            libraryProcessingAccessor.unbind()
        }
    }

    // Launchers
    val storagePermsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms ->
        val haveReadPerm = perms[Manifest.permission.READ_EXTERNAL_STORAGE] ?: (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || PackageManager.PERMISSION_GRANTED == ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE))
        val haveWritePerm = perms[Manifest.permission.WRITE_EXTERNAL_STORAGE] ?: (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || PackageManager.PERMISSION_GRANTED == ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        
        if (haveReadPerm && haveWritePerm) {
            permissionsGranted = true
        } else {
            permissionsGranted = false
            MessageDialog(Res.string.warning, Res.string.cant_read_storage).showDialog()
        }
    }

    val allFilesPermsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val storagePerm = AndroidUtils.checkStoragePermissions(context)
        if (storagePerm) {
            permissionsGranted = true
        } else {
            permissionsGranted = false
            MessageDialog(Res.string.warning, Res.string.cant_read_storage).showDialog()
        }
    }

    fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                allFilesPermsLauncher.launch(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        "package:${activity.packageName}".toUri()
                    )
                )
            } catch (e: ActivityNotFoundException) {
                allFilesPermsLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            storagePermsLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }

    val postNotificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { result ->
        log.info("post notification request permission result: $result")
    }

    val ensurePostNotificationsAllowed = {
        if (!AndroidUtils.checkPostNotificationPermissions(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            postNotificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val startImport = { taskNameResId: StringResource?, action: () -> Unit ->
        ensurePostNotificationsAllowed()
        pendingImportTaskNameResId = taskNameResId
        pendingImportAction = action
        isImportProgressVisible = true
    }

    val fileCopyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri -> startImport(Res.string.copy_process) {
                libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                    override fun run(binder: LibraryProcessingBinder) {
                        binder.copyFile(uri)
                    }
                })
            } }
        }
    }

    val folderCopyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri -> startImport(Res.string.copy_process) {
                libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                    override fun run(binder: LibraryProcessingBinder) {
                        binder.copyFolder(uri)
                    }
                })
            } }
        }
    }

    val folderLinkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { libUri ->
                val absolutePath = convertTreePathToAbsolutePath(libUri.path)
                if (absolutePath != null) {
                    val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    context.contentResolver.takePersistableUriPermission(libUri, takeFlags)
                    startImport(Res.string.indexing_process) {
                        libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                            override fun run(binder: LibraryProcessingBinder) {
                                binder.indexFolder(absolutePath)
                            }
                        })
                    }
                } else {
                    val dialog = MessageDialog(Res.string.error)
                    dialog.setMessage(textOf(Res.string.failed_to_convert_document_tree_path_to_absolute_folder_path_, libUri.path.orEmpty()))
                    dialog.setButton(MessageDialog.StandardButtons.Ok)
                    dialog.showDialog()
                }
            }
        }
    }

    val importFontsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri -> startImport(Res.string.copy_fonts) {
                libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                    override fun run(binder: LibraryProcessingBinder) {
                        binder.importFonts(uri)
                    }
                })
            } }
        }
    }

    val syncFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                if (AndroidUtils.checkStoragePermissions(context)) {
                    val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    context.contentResolver.takePersistableUriPermission(uri, takeFlags)
                    if (settingsViewModel.setupSyncFolder(uri, startSync = false)) {
                        startImport(Res.string.sync_folder) { settingsViewModel.syncNow(forceImport = true) }
                    }
                } else {
                    MessageDialog(Res.string.warning, Res.string.for_this_to_work_you_must_grant_permission_to_access_external_storage).showDialog()
                }
            }
        }
    }

    val settings by settingsViewModel.properties.collectAsState()
    val syncDir = settings.getProperty(PropNames.App.SYNC_DIR, "")
    val openFolderPicker = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
    val closeProgress = {
        isImportProgressVisible = false
        pendingImportAction = null
        pendingImportTaskNameResId = null
        onLibraryRefresh?.invoke()
        refreshCounts()
    }

    if (isImportProgressVisible) {
        KeepOrientation()
        ImportProgressScreen(
            progress = progress,
            task = pendingImportTaskNameResId,
            onStart = {
                val action = pendingImportAction
                pendingImportAction = null
                pendingImportTaskNameResId = null
                if (action != null) BackgroundThread.postBackground(action)
            },
            showIncognitoStrip = showIncognitoStrip,
            onBack = onBack,
            onClose = closeProgress,
            modifier = modifier
        )
        return
    }
    val openFolder: (ManagedActivityResultLauncher<Intent, ActivityResult>) -> Unit = { it.launch(openFolderPicker) }
    ImportChoices(
        folderName = syncDir.ifEmpty { null }?.let(::folderName),
        isPermissionGranted = permissionsGranted,
        isAutoImportEnabled = settings.getBool(PropNames.App.SYNC_AUTO_IMPORT, true),
        onAutoImportChanged = { settingsViewModel.setSetting(PropNames.App.SYNC_AUTO_IMPORT, it.toString()) },
        onRequestPermission = { requestAllFilesAccess() },
        onSelectFolder = { openFolder(syncFolderLauncher) },
        onSync = { startImport(Res.string.sync_folder) { settingsViewModel.syncNow() } },
        onForceImport = { startImport(Res.string.sync_folder) { settingsViewModel.syncNow(forceImport = true) } },
        booksFound = intBooksFound,
        onCopyFolder = { openFolder(folderCopyLauncher) },
        onCopyFiles = {
            fileCopyLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "*/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            })
        },
        onLinkFolder = if (BuildConfig.ENABLE_INT_FM) {
            { if (permissionsGranted) openFolder(folderLinkLauncher) else requestAllFilesAccess() }
        } else null,
        fontsFound = intFontsFound,
        onImportFonts = { openFolder(importFontsLauncher) },
        onBack = onBack,
        modifier = modifier,
        showIncognitoStrip = showIncognitoStrip
    )
}

/** Android would make the activity again, and the page with it. */
@Composable
private fun KeepOrientation() {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity) {
        val saved = AndroidUtils.getScreenOrientation(activity)
        AndroidUtils.applyScreenOrientation(activity, activity.resources.configuration.orientation)
        onDispose { AndroidUtils.applyScreenOrientation(activity, saved) }
    }
}

// Convert SAF tree paths into absolute readable directories when possible
private fun convertTreePathToAbsolutePath(treePath: String?): String? {
    if (treePath?.startsWith("/tree/") == true) {
        val path = treePath.substring(6)
        if (path.isNotEmpty()) {
            val colonPos = path.indexOf(':')
            if (colonPos > 0) {
                val shortcut = path.substring(0..<colonPos)
                val subpath = path.substring(colonPos + 1)
                val shortcutPath = StorageEnumerator.byShortcut(shortcut)
                if (!shortcutPath.isNullOrEmpty()) {
                    val dir = File(shortcutPath, subpath)
                    if (dir.exists() && dir.isDirectory && dir.canRead())
                        return dir.absolutePath
                }
            }
        }
    }
    return null
}
