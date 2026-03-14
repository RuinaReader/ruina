package org.eu.nl.syu.yareader.ui.screens.library

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import org.eu.nl.syu.yareader.*
import org.eu.nl.syu.yareader.R
import java.io.File
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderViewScreen(
    activity: FragmentActivity,
    bookCoverManager: BookCoverManager?,
) {
    val context = LocalContext.current
    
    // Check baseline permissions on mount
    var hasStoragePermission by remember { mutableStateOf(Utils.checkStoragePermissions(context)) }
    
    val requestPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        hasStoragePermission = Utils.checkStoragePermissions(context)
    }

    val requestAllFilesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        hasStoragePermission = Utils.checkStoragePermissions(context)
    }

    // Initialize root path
    var currentPath by remember { 
        mutableStateOf(
            if (StorageEnumerator.storageEntries.isNotEmpty()) 
                StorageEnumerator.storageEntries.first().path 
            else ""
        )
    }
    
    var fileList by remember { mutableStateOf<List<FileInfo>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var sortType by remember { mutableStateOf(LibraryFragmentFolderView.FileSortType.SortByName) }
    var sortDesc by remember { mutableStateOf(false) }

    // Load files when path or sort changes
    LaunchedEffect(currentPath, sortType, sortDesc, hasStoragePermission) {
        if (!hasStoragePermission || currentPath.isEmpty()) return@LaunchedEffect
        
        isLoading = true
        BackgroundThread.postBackground {
            val f = File(currentPath)
            val cre = bookCoverManager?.crEngineNGBinding
            val list = cre?.listFiles(f)
            val mapped = list?.mapNotNull { it?.let { fileInfoFile -> FileInfo(fileInfoFile) } } ?: emptyList()
            
            val sorting = LibraryFragmentFolderView.FileSorting(sortType, sortDesc)
            val sortedList = mapped.sortedWith { f1, f2 -> 
                // Simple comparator reimplementation or reuse existing if accessible
                if (f1.isDirectory && !f2.isDirectory) return@sortedWith 1
                if (!f1.isDirectory && f2.isDirectory) return@sortedWith -1
                
                val f1Name = if (f1.isArchive) File(f1.archiveName.toString()).name else f1.fileName.toString()
                val f2Name = if (f2.isArchive) File(f2.archiveName.toString()).name else f2.fileName.toString()
                
                var res = when (sortType) {
                    LibraryFragmentFolderView.FileSortType.SortByName -> f1Name.compareTo(f2Name)
                    LibraryFragmentFolderView.FileSortType.SortByExt -> {
                        val ext1 = f1Name.substringAfterLast('.', "")
                        val ext2 = f2Name.substringAfterLast('.', "")
                        val extCmp = ext1.compareTo(ext2)
                        if (extCmp == 0) f1Name.compareTo(f2Name) else extCmp
                    }
                    LibraryFragmentFolderView.FileSortType.SortBySize -> {
                        val szCmp = f1.size.compareTo(f2.size)
                        if (szCmp == 0) f1Name.compareTo(f2Name) else szCmp
                    }
                    LibraryFragmentFolderView.FileSortType.SortByDate -> {
                        val dtCmp = f1.modificationTime.compareTo(f2.modificationTime)
                        if (dtCmp == 0) f1Name.compareTo(f2Name) else dtCmp
                    }
                    else -> 0
                }
                if (sortDesc) res = -res
                res
            }
            
            BackgroundThread.postGUI {
                fileList = sortedList
                isLoading = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { 
                    var title = File(currentPath).name
                    StorageEnumerator.storageEntries.find { it.path == currentPath }?.let {
                        title = it.label
                    }
                    Text(title)
                },
                navigationIcon = {
                    val parentUrl = File(currentPath).parentFile?.absolutePath
                    if (parentUrl != null && File(parentUrl).isDirectory && File(parentUrl).canRead()) {
                        IconButton(onClick = { currentPath = parentUrl }) {
                            Icon(painterResource(R.drawable.ic_action_back), contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    var showSortMenu by remember { mutableStateOf(false) }
                    var showStorageMenu by remember { mutableStateOf(false) }

                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(painterResource(R.drawable.ic_action_sort_desc), contentDescription = "Sort")
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.sort_by_name_asc)) }, onClick = { sortType = LibraryFragmentFolderView.FileSortType.SortByName; sortDesc = false; showSortMenu = false })
                            DropdownMenuItem(text = { Text(stringResource(R.string.sort_by_name_desc)) }, onClick = { sortType = LibraryFragmentFolderView.FileSortType.SortByName; sortDesc = true; showSortMenu = false })
                            DropdownMenuItem(text = { Text(stringResource(R.string.sort_by_type_asc)) }, onClick = { sortType = LibraryFragmentFolderView.FileSortType.SortByExt; sortDesc = false; showSortMenu = false })
                            DropdownMenuItem(text = { Text(stringResource(R.string.sort_by_type_desc)) }, onClick = { sortType = LibraryFragmentFolderView.FileSortType.SortByExt; sortDesc = true; showSortMenu = false })
                        }
                    }

                    Box {
                        IconButton(onClick = { showStorageMenu = true }) {
                            Icon(painterResource(R.drawable.ic_action_select_storage_device), contentDescription = "Storage")
                        }
                        DropdownMenu(expanded = showStorageMenu, onDismissRequest = { showStorageMenu = false }) {
                            StorageEnumerator.storageEntries.forEach { entry ->
                                DropdownMenuItem(
                                    text = { Text(entry.label) },
                                    leadingIcon = {
                                         if (currentPath.startsWith(entry.path)) {
                                             Icon(painterResource(R.drawable.ic_emblem_check), contentDescription = null)
                                         }
                                    },
                                    onClick = {
                                        currentPath = entry.path
                                        showStorageMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (!hasStoragePermission) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(stringResource(R.string.unfortunately_you_have_not_granted_storage_permissions), modifier = Modifier.padding(16.dp))
                    Button(onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            try {
                                requestAllFilesLauncher.launch(
                                    Intent(
                                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            } catch (e: ActivityNotFoundException) {
                                // fallback
                            }
                        } else {
                            requestPermissionLauncher.launch(
                                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            )
                        }
                    }) {
                        Text(stringResource(R.string.request_permissions))
                    }
                }
            } else if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(fileList) { item ->
                        FolderItemView(item = item, onClick = {
                            if (item.isDirectory) {
                                currentPath += File.separator + item.fileName
                            } else {
                                val intent = Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.Builder().scheme("file").path(item.pathNameWA).build(),
                                    context,
                                    ReaderActivity::class.java
                                ).apply {
                                    setPackage(context.packageName)
                                }
                                context.startActivity(intent)
                            }
                        })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
fun FolderItemView(item: FileInfo, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val iconRes = if (item.isDirectory) {
            R.mipmap.mime_folder
        } else {
            val format = item.fileName?.let { DocumentFormat.byExtension(it) }
            format?.iconResourceId ?: R.mipmap.mime_text_x_generic_template
        }
        
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(40.dp)
        )
        
        Spacer(modifier = Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            val context = LocalContext.current
            val name = if (item.isArchive && !item.isDirectory) File(item.archiveName.toString()).name else item.fileName.toString()
            Text(text = name, style = MaterialTheme.typography.bodyLarge)
            
            val sizeStr = if (item.isDirectory) {
                stringResource(R.string._dir_)
            } else {
                val s = if (item.isArchive) item.arcSize else item.size
                Utils.getHumanReadableFileSize(s, context, SettingsManager.activeLang.locale)
            }
            Text(text = sizeStr, style = MaterialTheme.typography.bodyMedium)
        }
        
        val dateFormat = DateFormat.getDateTimeInstance(
            DateFormat.SHORT,
            DateFormat.DEFAULT,
            SettingsManager.activeLang.locale
        )
        Text(
            text = dateFormat.format(Date(item.modificationTime)),
            style = MaterialTheme.typography.bodySmall
        )
    }
}
