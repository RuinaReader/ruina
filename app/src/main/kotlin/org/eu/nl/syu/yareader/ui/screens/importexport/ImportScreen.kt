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
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.viewmodel.compose.viewModel
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.eu.nl.syu.yareader.settings.PropNames
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import org.eu.nl.syu.yareader.ui.components.statusBarScaffoldContentWindowInsets
import org.eu.nl.syu.yareader.ui.components.statusBarTopAppBarWindowInsets
import org.eu.nl.syu.yareader.ui.screens.library.ImportProgressScreen
import org.eu.nl.syu.yareader.library.LibraryProcessingAccessor
import org.eu.nl.syu.yareader.library.LibraryProcessingBinder
import java.io.File

private val log = SRLog.create("library.import")

@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        modifier = modifier,
        contentWindowInsets = statusBarScaffoldContentWindowInsets(showIncognitoStrip),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.import_title)) },
                windowInsets = statusBarTopAppBarWindowInsets(showIncognitoStrip),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.close)
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        if (isImportProgressVisible) {
            ImportProgressScreen(
                modifier = Modifier.padding(paddingValues),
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
                onClose = closeProgress
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SyncFolderCard(
                        folderName = if (syncDir.isEmpty()) null
                        else syncDir.toUri().lastPathSegment?.substringAfterLast(':')?.ifEmpty { null } ?: syncDir,
                        isPermissionGranted = permissionsGranted,
                        isAutoImportEnabled = settings.getBool(PropNames.App.SYNC_AUTO_IMPORT, false),
                        onAutoImportChanged = {
                            settingsViewModel.setSetting(PropNames.App.SYNC_AUTO_IMPORT, it.toString())
                        },
                        onRequestPermission = { requestAllFilesAccess() },
                        onSelectFolder = { syncFolderLauncher.launch(openFolderPicker) },
                        onSync = { startImport(R.string.sync_folder) { settingsViewModel.syncNow() } },
                        onForceImport = {
                            startImport(R.string.sync_folder) { settingsViewModel.syncNow(forceImport = true) }
                        }
                    )

                    SectionTitle(stringResource(R.string.import_other_ways))
                    ImportOption(
                        icon = Icons.Outlined.FolderCopy,
                        title = stringResource(R.string.import_copy_folder_title),
                        description = stringResource(R.string.import_copy_folder_description, intBooksFound),
                        onClick = { folderCopyLauncher.launch(openFolderPicker) }
                    )
                    ImportOption(
                        icon = Icons.Outlined.FileCopy,
                        title = stringResource(R.string.import_copy_file_title),
                        description = stringResource(R.string.import_copy_file_description),
                        onClick = {
                            fileCopyLauncher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                type = "*/*"
                                addCategory(Intent.CATEGORY_OPENABLE)
                            })
                        }
                    )
                    if (BuildConfig.ENABLE_INT_FM) {
                        ImportOption(
                            icon = Icons.Outlined.Link,
                            title = stringResource(R.string.import_link_folder_title),
                            description = stringResource(
                                if (permissionsGranted) R.string.import_link_folder_description
                                else R.string.import_permission_needed
                            ),
                            onClick = {
                                if (permissionsGranted) folderLinkLauncher.launch(openFolderPicker)
                                else requestAllFilesAccess()
                            }
                        )
                    }

                    SectionTitle(stringResource(R.string.import_fonts_title))
                    ImportOption(
                        icon = Icons.Outlined.TextFields,
                        title = stringResource(R.string.import_fonts_action_title),
                        description = stringResource(R.string.import_fonts_action_description, intFontsFound),
                        onClick = { importFontsLauncher.launch(openFolderPicker) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp)
    )
}

@Composable
private fun ImportOption(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    ListItem(
        modifier = Modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(description) }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncFolderCard(
    folderName: String?,
    isPermissionGranted: Boolean,
    isAutoImportEnabled: Boolean,
    onAutoImportChanged: (Boolean) -> Unit,
    onRequestPermission: () -> Unit,
    onSelectFolder: () -> Unit,
    onSync: () -> Unit,
    onForceImport: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.sync_folder), style = MaterialTheme.typography.titleMedium)
            Text(
                text = folderName ?: stringResource(R.string.no_sync_folder_selected),
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = stringResource(
                    if (isPermissionGranted) R.string.import_sync_folder_description
                    else R.string.for_this_to_work_you_must_grant_permission_to_access_external_storage
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!isPermissionGranted) {
                Button(onClick = onRequestPermission) {
                    Text(stringResource(R.string.request_permissions))
                }
            } else if (folderName == null) {
                Button(onClick = onSelectFolder) {
                    Text(stringResource(R.string.select_sync_folder))
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.auto_import_on_start),
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = isAutoImportEnabled, onCheckedChange = onAutoImportChanged)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onSync) { Text(stringResource(R.string.sync_now)) }
                    TextButton(onClick = onForceImport) { Text(stringResource(R.string.force_import)) }
                    TextButton(onClick = onSelectFolder) { Text(stringResource(R.string.change_folder)) }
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
