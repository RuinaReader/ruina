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

import java.io.File

@org.eu.nl.syu.yareader.engine.UsedInJNI
class FileInfo {
    // path to directory where file is located
    var dirPath: String? = null

    // file name w/o path for normal file, with optional path for file inside archive
    var fileName: String? = null

    // full path+filename
    var pathName: String? = null

    // full file size
    var size: Long = 0

    // File modification timestamp
    var modificationTime: Long = 0

    // File last access timestamp
    var lastAccessTime: Long = 0

    var isArchive = false
    var isDirectory = false

    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var fingerprint: String? = null

    // archive file name with path
    var archiveName: String? = null

    // The size of the archive, if the book file is in an archive. 0 otherwise.
    var arcSize: Long = 0

    /**
     * Get absolute path to file.
     * For plain files, returns /abs_path_to_file/filename.ext
     * For archives, returns /abs_path_to_archive/arc_file_name.zip@/filename_inside_archive.ext
     * @return full path + filename
     */
    val pathNameWA: String?
        get() = archiveName?.let { BookAddress.parse(it).withEntry(pathName.orEmpty()).toText() } ?: pathName

    /** What [pathNameWA] means. Setting it changes the paths, but neither the name of the file nor what is known about it. */
    var address: BookAddress?
        get() = pathNameWA?.let(BookAddress::parse)
        set(value) {
            isArchive = value?.entryInArchive != null
            archiveName = if (isArchive) value?.file?.toText() else null
            pathName = if (isArchive) value?.entryInArchive else value?.toText()
        }

    // Compressed size of the file in archive, if the book file is in an archive. 0 otherwise.
    var packSize: Long = 0

    var isRestoredPlaceholder = false

    /** @param pathName as [pathNameWA]. Of a normal file its size and time are read too. */
    constructor(pathName: String) {
        val address = BookAddress.parse(pathName)
        val entry = address.entryInArchive
        when {
            entry != null -> {
                this.address = address
                fileName = entry.substringAfterLast('/')
                dirPath = entry
            }
            address.place is BookAddress.Place.OnDevice -> fromFile(File(pathName))
            else -> {
                this.address = address
                fileName = pathName.substringAfterLast('/')
                dirPath = pathName.substringBeforeLast('/', "")
            }
        }
    }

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
        fingerprint = v.fingerprint
        isRestoredPlaceholder = v.isRestoredPlaceholder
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
}
