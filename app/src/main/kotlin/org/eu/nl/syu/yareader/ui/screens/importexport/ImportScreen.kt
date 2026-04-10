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

package org.eu.nl.syu.yareader.ui.screens.importexport

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.viewmodel.compose.viewModel
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.eu.nl.syu.yareader.settings.PropNames
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.helpers.StorageEnumerator
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.ui.components.MessageDialog
import org.eu.nl.syu.yareader.ui.screens.library.ImportProgressScreen
import org.eu.nl.syu.yareader.library.LibraryProcessingAccessor
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder
import java.io.File

private val log = SRLog.create("library.import")

@Composable
fun ImportScreen(
    activity: FragmentActivity,
    modifier: Modifier = Modifier,
    settingsViewModel: SettingsViewModel = viewModel(),
    onLibraryRefresh: (() -> Unit)? = null
) {
    val context = LocalContext.current
    var intBooksFound by remember { mutableIntStateOf(0) }
    var intFontsFound by remember { mutableIntStateOf(0) }
    var permissionsGranted by remember { mutableStateOf(Utils.checkStoragePermissions(context)) }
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
        BackgroundThread.postBackground {
            Thread.sleep(500)
            BackgroundThread.postGUI { refreshCounts() }
        }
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
        val storagePerm = Utils.checkStoragePermissions(context)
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
        if (!Utils.checkPostNotificationPermissions(context) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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
                if (Utils.checkStoragePermissions(context)) {
                    val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    context.contentResolver.takePersistableUriPermission(uri, takeFlags)
                    settingsViewModel.setupSyncFolder(uri)
                } else {
                    MessageDialog(R.string.warning, R.string.for_this_to_work_you_must_grant_permission_to_access_external_storage).showDialog(context)
                }
            }
        }
    }

    if (isImportProgressVisible) {
        ImportProgressScreen(
            modifier = modifier,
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
            onClose = {
                isImportProgressVisible = false
                pendingImportAction = null
                pendingImportTaskNameResId = null
                onLibraryRefresh?.invoke()
                refreshCounts()
            }
        )
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Copy Folder
            Text(
                text = stringResource(R.string.copy_folder_to_application_library),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.___files_installed_, intBooksFound),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
            )
            OutlinedButton(onClick = { folderCopyLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)) }) {
                Text(stringResource(R.string.select_folder))
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Copy File
            Text(
                text = stringResource(R.string.copy_file_to_application_library),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = {
                fileCopyLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "*/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                })
            }) {
                Text(stringResource(R.string.select_file))
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Link Folder (if ENABLE_INT_FM)
            if (BuildConfig.ENABLE_INT_FM) {
                Text(
                    text = stringResource(R.string.link_external_storage_folder_to_application_library),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = { folderLinkLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)) }) {
                    Text(stringResource(R.string.select_folder))
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.for_this_to_work_you_must_grant_permission_to_access_external_storage),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium
                )
                TextButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            try {
                                allFilesPermsLauncher.launch(
                                    Intent(
                                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        "package:${activity.packageName}".toUri()
                                    )
                                )
                            } catch (e: ActivityNotFoundException) {
                                MessageDialog(R.string.warning, R.string.cant_read_storage).showDialog(context)
                            }
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            storagePermsLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                        }
                    },
                    enabled = !permissionsGranted
                ) {
                    Text(stringResource(R.string.request_permissions))
                }
                Text(
                    text = stringResource(if (permissionsGranted) R.string.permissions_granted else R.string.permissions_not_granted),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (permissionsGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
            }

            // Import Fonts
            Text(
                text = stringResource(R.string.import_fonts_into_the_application),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.___files_installed_, intFontsFound),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
            )
            OutlinedButton(onClick = { importFontsLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)) }) {
                Text(stringResource(R.string.select_folder))
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Sync Folder
            val settings by settingsViewModel.properties.collectAsState()
            val syncDir = settings.getProperty(PropNames.App.SYNC_DIR, "")
            val autoImport = settings.getBool(PropNames.App.SYNC_AUTO_IMPORT, false)
            
            Text(
                text = stringResource(R.string.sync_folder),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            
            if (syncDir.isEmpty()) {
                Text(
                    text = stringResource(R.string.no_sync_folder_selected),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
                if (!permissionsGranted) {
                    Text(
                        text = stringResource(R.string.for_this_to_work_you_must_grant_permission_to_access_external_storage),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                    )
                    Button(onClick = { requestAllFilesAccess() }) {
                        Text(stringResource(R.string.request_permissions))
                    }
                }
                OutlinedButton(onClick = {
                    if (permissionsGranted) syncFolderLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)) else requestAllFilesAccess()
                }) {
                    Text(stringResource(R.string.select_sync_folder))
                }
            } else {
                val folderUri = Uri.parse(syncDir)
                val folderName = folderUri.lastPathSegment ?: syncDir
                Text(
                    text = stringResource(R.string.sync_folder_selected__, folderName),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                )
                
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    Text(stringResource(R.string.auto_import_on_start))
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = autoImport,
                        onCheckedChange = { settingsViewModel.setSetting(PropNames.App.SYNC_AUTO_IMPORT, it.toString()) }
                    )
                }
                
                Row {
                    Button(onClick = { startImport(R.string.indexing_process) { settingsViewModel.syncNow() } }) {
                        Text(stringResource(R.string.sync_now))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(onClick = { startImport(R.string.indexing_process) { settingsViewModel.syncNow(forceImport = true) } }) {
                        Text(stringResource(R.string.force_import))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(onClick = { syncFolderLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)) }) {
                        Text(stringResource(R.string.change_folder))
                    }
                }
            }
        }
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
