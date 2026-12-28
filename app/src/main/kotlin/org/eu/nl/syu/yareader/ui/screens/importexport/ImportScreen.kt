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
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.helpers.StorageEnumerator
import org.eu.nl.syu.yareader.library.LibraryProcessingAccessor
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.components.MessageDialog
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.screens.library.ImportProgressScreen
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.SwitchPreference
import org.eu.nl.syu.yareader.ui.screens.settings.backup.folderName
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel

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
    var pendingImportTaskNameResId by remember { mutableStateOf<Int?>(null) }

    val libraryProcessingAccessor = remember { LibraryProcessingAccessor(context) }

    // Handlers to update counts
    val refreshCounts = {
        val handler = Handler(Looper.getMainLooper())
        libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
            override fun run(binder: LibraryProcessingBinder) {
                binder.enumAppStorage(
                    LibraryProcessingBinder.AppStorageType.AppLibrary,
                    object : LibraryProcessingBinder.EnumStorageResultListener {
                        override fun onResult(data: Collection<String>) {
                            intBooksFound = data.size
                        }
                    }, handler
                )
                binder.enumAppStorage(
                    LibraryProcessingBinder.AppStorageType.AppFonts,
                    object : LibraryProcessingBinder.EnumStorageResultListener {
                        override fun onResult(data: Collection<String>) {
                            intFontsFound = data.size
                        }
                    }, handler
                )
            }
        })
    }

    DisposableEffect(Unit) {
        libraryProcessingAccessor.bind()
        refreshCounts()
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
            MessageDialog(R.string.warning, R.string.cant_read_storage).showDialog(context)
        }
    }

    val allFilesPermsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val storagePerm = AndroidUtils.checkStoragePermissions(context)
        if (storagePerm) {
            permissionsGranted = true
        } else {
            permissionsGranted = false
            MessageDialog(R.string.warning, R.string.cant_read_storage).showDialog(context)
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

    val startImport = { taskNameResId: Int?, action: () -> Unit ->
        ensurePostNotificationsAllowed()
        pendingImportTaskNameResId = taskNameResId
        pendingImportAction = action
        isImportProgressVisible = true
    }

    val fileCopyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri -> startImport(R.string.copy_process) {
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
            result.data?.data?.let { uri -> startImport(R.string.copy_process) {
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
                    startImport(R.string.indexing_process) {
                        libraryProcessingAccessor.runWithService(object : LibraryProcessingAccessor.Callback {
                            override fun run(binder: LibraryProcessingBinder) {
                                binder.indexFolder(absolutePath)
                            }
                        })
                    }
                } else {
                    val dialog = MessageDialog(R.string.error)
                    dialog.setMessage(context.getString(R.string.failed_to_convert_document_tree_path_to_absolute_folder_path_, libUri.path))
                    dialog.setButton(MessageDialog.StandardButtons.Ok)
                    dialog.showDialog(context)
                }
            }
        }
    }

    val importFontsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri -> startImport(R.string.copy_fonts) {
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
                        startImport(R.string.sync_folder) { settingsViewModel.syncNow(forceImport = true) }
                    }
                } else {
                    MessageDialog(R.string.warning, R.string.for_this_to_work_you_must_grant_permission_to_access_external_storage).showDialog(context)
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
        ImportProgressScreen(
            modifier = modifier,
            showIncognitoStrip = showIncognitoStrip,
            libraryProcessingAccessor = libraryProcessingAccessor,
            initialTaskNameResId = pendingImportTaskNameResId,
            onStartProcessing = {
                val action = pendingImportAction
                pendingImportAction = null
                pendingImportTaskNameResId = null
                if (action != null) {
                    BackgroundThread.postBackground { action.invoke() }
                }
            },
            onBack = onBack,
            onClose = closeProgress
        )
        return
    }
    ChapterScreen(
        title = stringResource(R.string.import_title),
        onBack = onBack,
        modifier = modifier,
        showIncognitoStrip = showIncognitoStrip
    ) {
        item {
            SyncFolder(
                folderName = syncDir.ifEmpty { null }?.let(::folderName),
                isPermissionGranted = permissionsGranted,
                isAutoImportEnabled = settings.getBool(PropNames.App.SYNC_AUTO_IMPORT, true),
                onAutoImportChanged = { settingsViewModel.setSetting(PropNames.App.SYNC_AUTO_IMPORT, it.toString()) },
                onRequestPermission = { requestAllFilesAccess() },
                onSelectFolder = { syncFolderLauncher.launch(openFolderPicker) },
                onSync = { startImport(R.string.sync_folder) { settingsViewModel.syncNow() } },
                onForceImport = { startImport(R.string.sync_folder) { settingsViewModel.syncNow(forceImport = true) } }
            )
        }
        item {
            ChapterSection(stringResource(R.string.import_other_ways))
            ClickablePreference(
                title = stringResource(R.string.import_copy_folder_title),
                summary = stringResource(R.string.import_copy_folder_description, intBooksFound),
                onClick = { folderCopyLauncher.launch(openFolderPicker) }
            )
            ClickablePreference(
                title = stringResource(R.string.import_copy_file_title),
                summary = stringResource(R.string.import_copy_file_description),
                onClick = {
                    fileCopyLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        type = "*/*"
                        addCategory(Intent.CATEGORY_OPENABLE)
                    })
                }
            )
            if (BuildConfig.ENABLE_INT_FM) {
                ClickablePreference(
                    title = stringResource(R.string.import_link_folder_title),
                    summary = stringResource(
                        if (permissionsGranted) R.string.import_link_folder_description else R.string.import_permission_needed
                    ),
                    onClick = { if (permissionsGranted) folderLinkLauncher.launch(openFolderPicker) else requestAllFilesAccess() }
                )
            }
        }
        item {
            ChapterSection(stringResource(R.string.import_fonts_title))
            ClickablePreference(
                title = stringResource(R.string.import_fonts_action_title),
                summary = stringResource(R.string.import_fonts_action_description, intFontsFound),
                onClick = { importFontsLauncher.launch(openFolderPicker) }
            )
        }
    }
}

/** The folder whose books are the library: most people never need anything else on this screen. */
@Composable
private fun SyncFolder(
    folderName: String?,
    isPermissionGranted: Boolean,
    isAutoImportEnabled: Boolean,
    onAutoImportChanged: (Boolean) -> Unit,
    onRequestPermission: () -> Unit,
    onSelectFolder: () -> Unit,
    onSync: () -> Unit,
    onForceImport: () -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = stringResource(
                if (isPermissionGranted) R.string.import_sync_folder_description
                else R.string.for_this_to_work_you_must_grant_permission_to_access_external_storage
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (isPermissionGranted && folderName != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClickLabel = stringResource(R.string.change_folder), onClick = onSelectFolder)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = folderName,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = Literata,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.import_change),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        val (label, action) = when {
            !isPermissionGranted -> R.string.request_permissions to onRequestPermission
            folderName == null -> R.string.select_sync_folder to onSelectFolder
            else -> R.string.import_look_for_books to onSync
        }
        Button(onClick = action, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = MaterialTheme.shapes.small) {
            Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
        }
    }
    if (isPermissionGranted && folderName != null) {
        SwitchPreference(
            title = stringResource(R.string.auto_import_on_start),
            summary = stringResource(R.string.import_auto_summary),
            checked = isAutoImportEnabled,
            onCheckedChange = onAutoImportChanged
        )
        ClickablePreference(
            title = stringResource(R.string.import_read_again),
            summary = stringResource(R.string.import_read_again_summary),
            onClick = onForceImport
        )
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
