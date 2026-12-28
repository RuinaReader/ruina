/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

package org.eu.nl.syu.yareader.library

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.File
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.settings.PropNames

// What can be done with the file of a book on Android: it is a normal file, or a document of the library folder

private val log = SRLog.create("finfo")
private const val STREAM_PATH_PREFIX = "stream:/"
private const val REMOVED_DIR_NAME = "removed"
private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
private val streamCacheLock = Any()
private val streamRootCache = HashMap<String, DocumentFile?>()

private fun normalizeStreamPath(path: String): String {
    return if (path.startsWith("/stream:/")) path.removePrefix("/") else path
}

fun BookInfo.deleteBookFile(context: Context): BookDeleteResult = fileInfo.deleteFile(context)

/** Without looking into the library folder: for a book in it, what the last look has shown. */
val BookInfo.isBookFileExists: Boolean
    get() = if (isStreamBook) !isFileMissing else fileInfo.isFileExists

fun BookInfo.isBookFileExists(context: Context): Boolean =
    if (isStreamBook) fileInfo.isFileExists(context) else fileInfo.isFileExists

/** As [isBookFileExists], and it can be read. */
val BookInfo.isBookFileAvailable: Boolean
    get() = if (isStreamBook) !isFileMissing else fileInfo.isFileReadable

fun BookInfo.isBookFileAvailable(context: Context): Boolean =
    if (isStreamBook) fileInfo.isFileReadable(context) else fileInfo.isFileReadable

private val BookInfo.isStreamBook: Boolean
    get() = fileInfo.pathNameWA?.startsWith(STREAM_PATH_PREFIX) == true

enum class BookDeleteResult {
    SUCCESS,
    MOVE_FAILED,
    NOT_SYNC_FILE_SKIPPED
}

private fun FileInfo.deleteFile(context: Context): BookDeleteResult {
    log.debug("deleting book file $this")
    if (isRestoredPlaceholder)
        return BookDeleteResult.SUCCESS

    val streamPath = normalizeStreamPath(pathNameWA ?: "")
    if (streamPath.startsWith(STREAM_PATH_PREFIX)) {
        // Without access to the folder nothing can be said about the file: do not report it as deleted
        if (getSyncRoot(context)?.canRead() != true)
            return BookDeleteResult.MOVE_FAILED
        val docFile = findStreamDocFile(context, streamPath) ?: return BookDeleteResult.SUCCESS
        return if (moveToRemovedFolder(context, docFile)) BookDeleteResult.SUCCESS else BookDeleteResult.MOVE_FAILED
    }

    // A copy that only the app can see: nobody else could ever delete it
    val privateFolder = context.getDir("books", Context.MODE_PRIVATE).absolutePath + File.separator
    val file = File((if (isArchive) archiveName else pathName).orEmpty())
    if (file.absolutePath.startsWith(privateFolder))
        return if (!file.exists() || file.delete()) BookDeleteResult.SUCCESS else BookDeleteResult.MOVE_FAILED

    val appPrefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val syncDirUriString = appPrefs.getString(PropNames.App.SYNC_DIR, "") ?: ""

    val isSyncedFile = if (syncDirUriString.isNotEmpty()) {
        val syncDirUri = Uri.parse(syncDirUriString)
        val syncDirFile = AndroidUtils.getNativeFile(syncDirUri, false)
        if (syncDirFile != null) {
            val syncFilesPath = File(syncDirFile, "files").absolutePath
            val absolutePath = File(if (isArchive) archiveName!! else pathName!!).absolutePath
            absolutePath.startsWith(syncFilesPath)
        } else {
            false
        }
    } else {
        false
    }

    if (isSyncedFile) {
        try {
            val root = DocumentFile.fromTreeUri(context, Uri.parse(syncDirUriString))
            val removedDir = root?.findFile("removed")
            if (removedDir != null && removedDir.isDirectory) {
                val sourceFile = File(if (isArchive) archiveName!! else pathName!!)
                if (sourceFile.exists()) {
                    val destFile = removedDir.createFile("application/octet-stream", sourceFile.name)
                    if (destFile != null) {
                        context.contentResolver.openOutputStream(destFile.uri)?.use { os ->
                            sourceFile.inputStream().use { it.copyTo(os) }
                        }
                        if (sourceFile.delete()) {
                            log.debug("Moved to removed folder: true")
                            return BookDeleteResult.SUCCESS
                        }
                    }
                } else {
                    // For archives, if sourceFile doesn't exist, it might be already deleted or just missing
                    return BookDeleteResult.SUCCESS
                }
            }
        } catch (e: Exception) {
            log.error("Failed to move to removed folder: ${e.message}")
        }
        return BookDeleteResult.MOVE_FAILED
    }

    // For non-synced files, we do NOT delete them as requested.
    return BookDeleteResult.NOT_SYNC_FILE_SKIPPED
}

private val FileInfo.isFileExists: Boolean
    get() {
        if (isDirectory)
            return false
        return exists()
    }

/**
 * @return true if item (file, directory, or archive) exists
 */
private fun FileInfo.exists(): Boolean {
    if (isRestoredPlaceholder)
        return false
    if (isArchive) {
        archiveName?.let {
            // TODO: check file presence in archive
            return File(it).exists()
        }
        return false
    } else {
        pathName?.let {
            return File(it).exists()
        }
    }
    return false
}

private val FileInfo.isFileReadable: Boolean
    get() {
        if (isRestoredPlaceholder)
            return false
        if (isDirectory)
            return false
        val file = if (isArchive) {
            File(archiveName ?: "")
        } else {
            File(pathName ?: "")
        }
        return file.canRead()
    }

internal fun FileInfo.isFileExists(context: Context): Boolean {
    if (isRestoredPlaceholder)
        return false
    if (isDirectory)
        return false
    val fullPath = normalizeStreamPath(pathNameWA ?: return false)
    if (!fullPath.startsWith(STREAM_PATH_PREFIX))
        return isFileExists
    val docFile = findStreamDocFile(context, fullPath)
    return docFile?.isFile == true && docFile.exists()
}

internal fun FileInfo.isFileReadable(context: Context): Boolean {
    if (isRestoredPlaceholder)
        return false
    if (isDirectory)
        return false
    val fullPath = normalizeStreamPath(pathNameWA ?: return false)
    if (!fullPath.startsWith(STREAM_PATH_PREFIX))
        return isFileReadable
    val docFile = findStreamDocFile(context, fullPath) ?: return false
    if (!docFile.isFile)
        return false
    return try {
        context.contentResolver.openInputStream(docFile.uri)?.use { true } ?: false
    } catch (_: Exception) {
        false
    }
}

fun FileInfo.getReadableUri(context: Context): Uri? {
    if (isRestoredPlaceholder)
        return null
    val fullPath = normalizeStreamPath(pathNameWA ?: return null)
    if (fullPath.startsWith("restored://"))
        return null
    if (!fullPath.startsWith(STREAM_PATH_PREFIX))
        return Uri.Builder().scheme("file").path(fullPath).build()
    val docFile = findStreamDocFile(context, fullPath)
    if (docFile == null) {
        log.warn("getReadableUri(): stream path could not be resolved: $fullPath")
        return null
    }
    return docFile.uri
}

/**
 * Move a file from the sync folder to its "removed" subfolder, where it is not a part of the library.
 * The original is deleted only after the whole file has been copied.
 */
private fun moveToRemovedFolder(context: Context, docFile: DocumentFile): Boolean {
    val root = getSyncRoot(context) ?: return false
    var copy: DocumentFile? = null
    try {
        val name = docFile.name ?: return false
        val size = docFile.length() // 0 if it is not known
        val removedDir = root.findFile(REMOVED_DIR_NAME)
            ?: root.createDirectory(REMOVED_DIR_NAME)
            ?: return false
        copy = removedDir.createFile("application/octet-stream", name) ?: return false
        val copiedSize = context.contentResolver.openInputStream(docFile.uri)?.use { input ->
            context.contentResolver.openOutputStream(copy.uri)?.use { input.copyTo(it) }
        }
        val isCopied = null != copiedSize && copiedSize > 0 && (size <= 0 || copiedSize == size)
        if (isCopied && docFile.delete()) {
            log.info("'$name' is moved to the removed folder")
            return true
        }
        log.error("cannot move '$name' to the removed folder: copied $copiedSize of $size bytes")
    } catch (e: Exception) {
        log.error("cannot move a file to the removed folder", e)
    }
    copy?.delete()
    return false
}

private fun getSyncRoot(context: Context): DocumentFile? {
    val appPrefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val syncDirUriString = appPrefs.getString(PropNames.App.SYNC_DIR, "") ?: ""
    if (syncDirUriString.isEmpty())
        return null
    synchronized(streamCacheLock) { streamRootCache[syncDirUriString] }?.let { return it }
    return try {
        DocumentFile.fromTreeUri(context, Uri.parse(syncDirUriString))?.also { root ->
            synchronized(streamCacheLock) {
                streamRootCache[syncDirUriString] = root
            }
        }
    } catch (_: Exception) {
        null
    }
}

/**
 * On device storage the document id is the path of the file, so the document can be addressed
 * directly. Otherwise each folder on the way must be listed, one query per file in it.
 */
private fun findByDocumentId(context: Context, root: DocumentFile, relPath: String): DocumentFile? {
    if (EXTERNAL_STORAGE_AUTHORITY != root.uri.authority)
        return null
    return try {
        val rootId = DocumentsContract.getTreeDocumentId(root.uri)
        val separator = if (rootId.endsWith(":")) "" else "/"
        val uri = DocumentsContract.buildDocumentUriUsingTree(root.uri, "$rootId$separator$relPath")
        DocumentFile.fromSingleUri(context, uri)?.takeIf { it.isFile }
    } catch (_: Exception) {
        null
    }
}

private fun findStreamDocFile(context: Context, streamPath: String): DocumentFile? {
    val normalizedPath = normalizeStreamPath(streamPath)
    val relPath = normalizedPath.removePrefix(STREAM_PATH_PREFIX).trimStart('/')
        .substringBefore(FileInfo.ARC_SEPARATOR)
    if (relPath.isEmpty())
        return null
    val root = getSyncRoot(context) ?: return null
    findByDocumentId(context, root, relPath)?.let { return it }
    fun resolve(relativePath: String): DocumentFile? {
        var current: DocumentFile? = root
        for (segment in relativePath.split('/')) {
            if (segment.isEmpty())
                continue
            current = current?.findFile(segment)
            if (current == null)
                return null
        }
        return current
    }

    resolve(relPath)?.let { return it }
    if (relPath.startsWith("files/")) {
        val trimmed = relPath.removePrefix("files/")
        resolve(trimmed)?.let {
            log.verbose("findStreamDocFile(): resolved fallback path for $normalizedPath via $trimmed")
            return it
        }
    }
    log.warn("findStreamDocFile(): could not resolve stream path $normalizedPath in the sync folder")
    return null
}
