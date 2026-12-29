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

package org.eu.nl.syu.yareader.models

import android.content.Context
import android.net.Uri
import android.os.Parcel
import android.os.Parcelable
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.util.zip.ZipEntry
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.engine.activeReaderEngine
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.library.Trash
import org.eu.nl.syu.yareader.settings.PropNames

@org.eu.nl.syu.yareader.engine.UsedInJNI
class FileInfo : Parcelable {
    // path to directory where file is located
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var dirPath: String? = null

    // file name w/o path for normal file, with optional path for file inside archive
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var fileName: String? = null

    // full path+filename
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var pathName: String? = null

    // full file size
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var size: Long = 0

    // File modification timestamp
    var modificationTime: Long = 0

    // File last access timestamp
    var lastAccessTime: Long = 0

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var isArchive = false
    var isDirectory = false

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var fingerprint: String? = null

    // archive file name with path
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var archiveName: String? = null

    // file name inside archive, null if this object is not a file inside archive
    val archiveItemName: String?
        get() = if (isArchive && !isDirectory && pathName != null) pathName else null

    // The size of the archive, if the book file is in an archive. 0 otherwise.
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var arcSize: Long = 0

    val isHidden: Boolean
        get() = pathName!!.startsWith(".")

    /**
     * Get absolute path to file.
     * For plain files, returns /abs_path_to_file/filename.ext
     * For archives, returns /abs_path_to_archive/arc_file_name.zip@/filename_inside_archive.ext
     * @return full path + filename
     */
    val pathNameWA: String?
        get() = if (archiveName != null) archiveName + ARC_SEPARATOR + pathName else pathName
    val basePathWA: String?
        get() = if (archiveName != null) archiveName else pathName

    // Compressed size of the file in archive, if the book file is in an archive. 0 otherwise.
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var packSize: Long = 0

    // username for online catalogs
    var userName: String? = null

    // password for online catalogs
    var passWord: String? = null

    // some additional information
    var tag: Any? = null

    var isRestoredPlaceholder = false

    protected constructor(parcel: Parcel) {
        dirPath = parcel.readString()
        fileName = parcel.readString()
        pathName = parcel.readString()
        archiveName = parcel.readString()
        arcSize = parcel.readLong()
        userName = parcel.readString()
        passWord = parcel.readString()
        size = parcel.readLong()
        packSize = parcel.readLong()
        modificationTime = parcel.readLong()
        lastAccessTime = parcel.readLong()
        isArchive = parcel.readByte().toInt() != 0
        isDirectory = parcel.readByte().toInt() != 0
        fingerprint = parcel.readString()
        isRestoredPlaceholder = parcel.readByte().toInt() != 0
    }

    constructor(pathName: String) {
        val parts = splitArcName(pathName)
        if (parts[1] != null) {
            // from archive
            isArchive = true
            archiveName = parts[1]
            this.pathName = parts[0]
            val f = File(this.pathName!!)
            fileName = f.name
            dirPath = f.path
            val arc = File(archiveName!!)
            if (arc.isFile && arc.exists()) {
                isArchive = true
                try {
                    arcSize = arc.length()
                    val entries: List<ZipEntry> =
                        activeReaderEngine.getArchiveItems(archiveName)
                    for (entry in entries) {
                        val name = entry.name
                        if (!entry.isDirectory && this.pathName == name) {
                            val itemf = File(name)
                            fileName = itemf.name
                            dirPath = itemf.path
                            size = entry.size
                            packSize = entry.compressedSize
                            modificationTime = entry.time
                            break
                        }
                    }
                } catch (e: Exception) {
                    log.error("error while reading contents of $archiveName")
                }
            }
        } else {
            fromFile(File(pathName))
        }
    }

    /*
    val fileNameToDisplay: String
        get() {
            val isSingleFileArchive = isArchive && parent != null && !parent!!.isArchive && archiveName != null
            return if (isSingleFileArchive) File(archiveName).name else filename!!
        }
     */

    private fun fromFile(f: File) {
        modificationTime = f.lastModified()
        if (!f.isDirectory) {
            fileName = f.name
            dirPath = f.parent
            pathName = f.absolutePath
            size = f.length()
        } else {
            fileName = f.name
            dirPath = f.parent
            pathName = f.absolutePath
            isDirectory = true
        }
    }

    constructor(f: File) {
        fromFile(f)
    }

    constructor(v: FileInfo) {
        assign(v)
    }

    private fun assign(v: FileInfo) {
        dirPath = v.dirPath
        fileName = v.fileName
        pathName = v.pathName
        archiveName = v.archiveName
        arcSize = v.arcSize
        size = v.size
        packSize = v.packSize
        isArchive = v.isArchive
        isDirectory = v.isDirectory
        modificationTime = v.modificationTime
        lastAccessTime = v.lastAccessTime
        userName = v.userName
        passWord = v.passWord
        fingerprint = v.fingerprint
        isRestoredPlaceholder = v.isRestoredPlaceholder
    }

    fun pathNameEquals(item: FileInfo): Boolean {
        return isDirectory == item.isDirectory && eq(archiveName, item.archiveName) && eq(
            pathName,
            item.pathName
        )
    }

    enum class DeleteResult {
        SUCCESS,
        MOVE_FAILED,
        NOT_SYNC_FILE_SKIPPED
    }

    /** @param title of the book, for the list of deleted ones. */
    fun deleteFile(context: Context? = null, title: String? = null): DeleteResult {
        log.debug("deleting book file $this")
        if (isRestoredPlaceholder)
            return DeleteResult.SUCCESS
        
        if (context == null) return DeleteResult.NOT_SYNC_FILE_SKIPPED

        val streamPath = normalizeStreamPath(pathNameWA ?: "")
        if (streamPath.startsWith(STREAM_PATH_PREFIX)) {
            // Without access to the folder nothing can be said about the file: do not report it as deleted
            if (getSyncRoot(context)?.canRead() != true)
                return DeleteResult.MOVE_FAILED
            val docFile = findStreamDocFile(context, streamPath) ?: return DeleteResult.SUCCESS
            return if (moveToRemovedFolder(context, docFile, streamPath, title)) DeleteResult.SUCCESS else DeleteResult.MOVE_FAILED
        }

        // A copy that only the app can see: nobody else could ever delete it
        val privateFolder = context.getDir("books", Context.MODE_PRIVATE).absolutePath + File.separator
        val file = File((if (isArchive) archiveName else pathName).orEmpty())
        if (file.absolutePath.startsWith(privateFolder))
            return if (!file.exists() || file.delete()) DeleteResult.SUCCESS else DeleteResult.MOVE_FAILED

        val appPrefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val syncDirUriString = appPrefs.getString(PropNames.App.SYNC_DIR, "") ?: ""
        
        val isSyncedFile = if (syncDirUriString.isNotEmpty()) {
            val syncDirUri = Uri.parse(syncDirUriString)
            val syncDirFile = Utils.getNativeFile(syncDirUri, false)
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
                                return DeleteResult.SUCCESS
                            }
                        }
                    } else {
                        // For archives, if sourceFile doesn't exist, it might be already deleted or just missing
                        return DeleteResult.SUCCESS
                    }
                }
            } catch (e: Exception) {
                log.error("Failed to move to removed folder: ${e.message}")
            }
            return DeleteResult.MOVE_FAILED
        }

        // For non-synced files, we do NOT delete them as requested.
        return DeleteResult.NOT_SYNC_FILE_SKIPPED
    }

    val isFileExists: Boolean
        get() {
            if (isDirectory)
                return false
            return exists()
        }

    /**
     * @return true if item (file, directory, or archive) exists
     */
    fun exists(): Boolean {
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

    val isFileReadable: Boolean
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

    fun isFileExists(context: Context): Boolean {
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

    fun isFileReadable(context: Context): Boolean {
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

    fun getReadableUri(context: Context): Uri? {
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
     * @return true if item is a directory, which exists and can be written to
     */
    val isWritableDirectory: Boolean
        get() {
            if (isRestoredPlaceholder)
                return false
            if (!isDirectory || isArchive)
                return false
            val path = pathName ?: return false
            val f = File(path)
            val isDir = f.isDirectory
            val canWr = f.canWrite()
            /*
            if (!canWr) {
                val testFile = File(f, "cr3test.tmp")
                try {
                    val os = FileOutputStream(testFile, false)
                    os.close()
                    testFile.delete()
                    canWr = true
                } catch (e: FileNotFoundException) {
                    Log.e(TAG, "cannot write $testFile, $e")
                } catch (e: IOException) {
                    Log.e(TAG, "cannot write $testFile, $e")
                }
            }
             */
            return isDir && canWr
        }

    /**
     * @return true if item is a directory, which exists and can be written to
     */
    val isReadableDirectory: Boolean
        get() {
            if (isRestoredPlaceholder)
                return false
            if (!isDirectory || isArchive)
                return false
            val path = pathName ?: return false
            val f = File(path)
            val isDir = f.isDirectory
            val canRd = f.canRead()
            return isDir && canRd
        }

    override fun describeContents(): Int {
        return 0
    }

    override fun writeToParcel(dest: Parcel, flags: Int) {
        dest.writeString(dirPath)
        dest.writeString(fileName)
        dest.writeString(pathName)
        dest.writeString(archiveName)
        dest.writeLong(arcSize)
        dest.writeString(userName)
        dest.writeString(passWord)
        dest.writeLong(size)
        dest.writeLong(packSize)
        dest.writeLong(modificationTime)
        dest.writeLong(lastAccessTime)
        dest.writeByte((if (isArchive) 1 else 0).toByte())
        dest.writeByte((if (isDirectory) 1 else 0).toByte())
        dest.writeString(fingerprint)
        dest.writeByte((if (isRestoredPlaceholder) 1 else 0).toByte())
    }

    override fun hashCode(): Int {
        val prime = 31
        var result = archiveName?.hashCode() ?: 0
        result = prime * result + arcSize.hashCode()
        result = prime * result + packSize.hashCode()
        result = prime * result + modificationTime.hashCode()
        result = prime * result + (fileName?.hashCode() ?: 0)
        result = prime * result + isArchive.hashCode()
        result = prime * result + isDirectory.hashCode()
        result = prime * result + lastAccessTime.hashCode()
        result = prime * result + (dirPath?.hashCode() ?: 0)
        result = prime * result + (pathName?.hashCode() ?: 0)
        result = prime * result + size.hashCode()
        return result
    }

    override fun equals(other: Any?): Boolean {
        if (this === other)
            return true
        if (other == null)
            return false
        if (javaClass != other.javaClass)
            return false
        val obj = other as FileInfo
        if (archiveName != obj.archiveName)
            return false
        if (arcSize != obj.arcSize)
            return false
        if (packSize != obj.packSize)
            return false
        if (modificationTime != obj.modificationTime)
            return false
        if (fileName != obj.fileName)
            return false
        if (isArchive != obj.isArchive)
            return false
        if (isDirectory != obj.isDirectory)
            return false
        if (lastAccessTime != obj.lastAccessTime)
            return false
        if (dirPath != obj.dirPath)
            return false
        if (pathName != obj.pathName)
            return false
        if (size != obj.size)
            return false
        // Key test: fingerprint
        if (fingerprint != obj.fingerprint)
            return false
        return true
    }

    override fun toString(): String {
        return pathName ?: "(none)"
    }

    companion object {
        private val log = SRLog.create("finfo")
        private const val STREAM_PATH_PREFIX = "stream:/"
        private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
        private val streamCacheLock = Any()
        private val streamRootCache = HashMap<String, DocumentFile?>()

        private fun normalizeStreamPath(path: String): String {
            return if (path.startsWith("/stream:/")) path.removePrefix("/") else path
        }

        @JvmField
        val CREATOR: Parcelable.Creator<FileInfo?> = object : Parcelable.Creator<FileInfo?> {
            override fun createFromParcel(parcel: Parcel): FileInfo {
                return FileInfo(parcel)
            }

            override fun newArray(size: Int): Array<FileInfo?> {
                return arrayOfNulls(size)
            }
        }

        /**
         * To separate archive name from file name inside archive.
         */
        const val ARC_SEPARATOR = "@/"

        /**
         * Split archive + file path name by ARC_SEPARATOR
         * @param pathName is pathname like /arc_file_path@/filepath_inside_arc or /file_path
         * @return item[0] is pathname, item[1] is archive name (null if no archive)
         */
        fun splitArcName(pathName: String): Array<String?> {
            val res = arrayOfNulls<String>(2)
            val arcSeparatorPos = pathName.indexOf(ARC_SEPARATOR)
            if (arcSeparatorPos >= 0) {
                // from archive
                res[1] = pathName.substring(0, arcSeparatorPos)
                res[0] = pathName.substring(arcSeparatorPos + ARC_SEPARATOR.length)
            } else {
                res[0] = pathName
            }
            return res
        }

        fun eq(s1: String?, s2: String?): Boolean {
            return if (s1 == null) s2 == null else s1 == s2
        }

        fun clearStreamFileCache() {
            synchronized(streamCacheLock) {
                streamRootCache.clear()
            }
        }

        /**
         * Move a file from the sync folder to its "removed" subfolder, where it is not a part of the library.
         * The original is deleted only after the whole file has been copied.
         */
        private fun moveToRemovedFolder(context: Context, docFile: DocumentFile, streamPath: String, title: String?): Boolean {
            val root = getSyncRoot(context) ?: return false
            var copy: DocumentFile? = null
            try {
                val name = docFile.name ?: return false
                val size = docFile.length() // 0 if it is not known
                val removedDir = root.findFile(Trash.FOLDER)
                    ?: root.createDirectory(Trash.FOLDER)
                    ?: return false
                copy = removedDir.createFile("application/octet-stream", name) ?: return false
                val copiedSize = context.contentResolver.openInputStream(docFile.uri)?.use { input ->
                    context.contentResolver.openOutputStream(copy.uri)?.use { input.copyTo(it) }
                }
                val isCopied = null != copiedSize && copiedSize > 0 && (size <= 0 || copiedSize == size)
                if (isCopied && docFile.delete()) {
                    log.info("'$name' is moved to the removed folder")
                    val path = streamPath.removePrefix(STREAM_PATH_PREFIX).trimStart('/').substringBefore(ARC_SEPARATOR).removePrefix("${SyncFolder.BOOKS}/")
                    Trash.add(context, copy.name ?: name, path, title, copiedSize)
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
                .substringBefore(ARC_SEPARATOR)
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
    }
}
