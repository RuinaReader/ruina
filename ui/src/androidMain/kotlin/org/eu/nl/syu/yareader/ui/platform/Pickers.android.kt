/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.ui.platform

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import java.io.IOException
import java.io.InputStream
import org.eu.nl.syu.yareader.extensions.ChosenFile

@Composable
actual fun rememberFolderPicker(onPicked: (String) -> Unit): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) onPicked(uri.toString()) }
    return { picker.launch(null) }
}

@Composable
actual fun rememberPicturePicker(onPicked: (String) -> Unit): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) onPicked(uri.toString()) }
    return { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

@Composable
actual fun rememberBackupPicker(onPicked: (String) -> Unit): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) onPicked(uri.toString()) }
    // Exports are compressed (.json.gz), and every file manager has another name for that type
    return { picker.launch(arrayOf("*/*")) }
}

@Composable
actual fun rememberSavePicker(onPicked: (String) -> Unit): (String) -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> if (uri != null) onPicked(uri.toString()) }
    return { picker.launch(it) }
}

@Composable
actual fun rememberFilePicker(kind: FileKind, onMissing: () -> Unit, onAnswered: (ChosenFile?) -> Unit): () -> Unit {
    val context = LocalContext.current.applicationContext
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> onAnswered(uri?.let { DocumentFile(context, it) }) }
    return {
        try {
            // .yarx has no type of its own
            picker.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            onMissing()
        }
    }
}

/** The app that has the file can throw anything, so whoever reads it has to expect a [RuntimeException] too. */
private class DocumentFile(private val context: Context, private val uri: Uri) : ChosenFile {
    override val name: String?
        get() = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment

    override fun open(): InputStream = context.contentResolver.openInputStream(uri) ?: throw IOException("the file can't be opened")
}

private val OLD_PERMISSIONS = arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)

@Composable
actual fun rememberStorageAccess(onAnswered: () -> Unit): StorageAccess {
    val context = LocalContext.current
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onAnswered() }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onAnswered() }
    return object : StorageAccess {
        override val isGranted: Boolean
            get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
            else OLD_PERMISSIONS.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }

        override fun request() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return permissions.launch(OLD_PERMISSIONS)
            try {
                settings.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, "package:${context.packageName}".toUri()))
            } catch (_: ActivityNotFoundException) {
                settings.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }
}
