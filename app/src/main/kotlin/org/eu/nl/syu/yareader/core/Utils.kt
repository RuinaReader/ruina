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

package org.eu.nl.syu.yareader.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.ObjectOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlin.math.abs
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor

object Utils {

    private val log = SRLog.create("utils")

    enum class Units {
        PX,
        PT,
        DP
    }

    data class FilePathInfo(
        val parentPath: String, // path to parent directory
        val basename: String,   // file name without path and extension
        val extension: String   // file extension
    ) {
        fun isEmpty(): Boolean {
            return basename.isEmpty()
        }
    }

    var DPI = 160
        private set
    var DPI_SCALE: Float = 1.0f
        private set
    const val DPI_BASE = 160f

    fun useDpi(dpi: Int) {
        DPI = dpi
        DPI_SCALE = dpi / DPI_BASE
    }

    private var mFontFaceList: Array<String>? = null

    private const val READ_BUF_SZ = 4096

    fun parseInt(str: String?, defValue: Int): Int {
        return parseInt(str, defValue, Int.MIN_VALUE, Int.MAX_VALUE)
    }

    fun parseInt(str: String?, defValue: Int, minValue: Int, maxValue: Int): Int {
        var res: Int
        if (null == str)
            return defValue
        res = try {
            str.toInt()
        } catch (e: NumberFormatException) {
            defValue
        }
        if (res < minValue)
            res = minValue
        else if (res > maxValue)
            res = maxValue
        return res
    }

    fun parseFloat(str: String?, defValue: Float): Float {
        return parseFloat(str, defValue, Float.MIN_VALUE, Float.MAX_VALUE)
    }

    fun parseFloat(str: String?, defValue: Float, minValue: Float, maxValue: Float): Float {
        var res: Float
        if (null == str)
            return defValue
        res = try {
            str.toFloat()
        } catch (e: NumberFormatException) {
            defValue
        }
        if (res < minValue)
            res = minValue
        else if (res > maxValue)
            res = maxValue
        return res
    }

    fun parseBool(str: String?, defValue: Boolean = false): Boolean {
        if (null == str)
            return defValue
        return when (str.lowercase()) {
            "1",
            "true",
            "t",
            "on",
            "yes",
            "y" -> true

            "0",
            "false",
            "f",
            "off",
            "no",
            "n" -> false

            else -> defValue
        }
    }

    fun convertUnits(value: Float, from: Units, to: Units): Float {
        // https://developer.android.com/guide/topics/resources/more-resources.html#Dimension
        // 72pt equals 1 inch
        // 160dp (DPI_BASE) equals 1 inch
        when (from) {
            Units.PX -> {
                return when (to) {
                    // px -> px
                    Units.PX -> value
                    // px -> dp
                    Units.DP -> value / DPI_SCALE
                    // px -> pt
                    Units.PT -> 72f * value / (DPI_SCALE * DPI_BASE)
                }
            }

            Units.DP -> {
                return when (to) {
                    // dp -> px
                    Units.PX -> value * DPI_SCALE
                    // dp -> dp
                    Units.DP -> value
                    // dp -> pt
                    Units.PT -> value * 72f / DPI_BASE
                }
            }

            Units.PT -> {
                return when (to) {
                    // pt -> px
                    Units.PX -> DPI_SCALE * value * DPI_BASE / 72
                    // pt -> pt
                    Units.PT -> value
                    // pt -> dp
                    Units.DP -> value * DPI_BASE / 72f
                }
            }
        }
    }

    /**
     * Returns milliseconds since boot, not counting time spent in deep sleep.
     * @return milliseconds since boot
     *
     * On Android the same clock as SystemClock.uptimeMillis().
     */
    fun uptime(): Long {
        return System.nanoTime() / 1_000_000
    }

    /**
     * Returns the current time in milliseconds.
     * @return current time in milliseconds (UTC)
     *
     * @see java.lang.System.currentTimeMillis()
     */
    fun timeStamp(): Long {
        return System.currentTimeMillis()
    }

    /**
     * Return elapsed milliseconds since specified uptime value.
     * @param startTime uptime value from the beginning of which to calculate the elapsed time
     * @return elapsed time in milliseconds
     */
    fun uptimeElapsed(startTime: Long): Long {
        return uptime() - startTime
    }

    fun readFromFile(f: File?): ByteArray? {
        if (f == null || !f.isFile || !f.exists())
            return null
        var data: ByteArray? = null
        try {
            val inputStream = FileInputStream(f)
            data = readFromStream(inputStream, f.length().toInt())
            inputStream.close()
        } catch (e: Exception) {
            log.error("Cannot read file \"$f\": $e")
        }
        return data
    }

    fun readFromStream(inputStream: InputStream, size: Int = -1): ByteArray? {
        var data: ByteArray? = null
        try {
            if (size > 0) {
                // We know the exact size
                val tmp = ByteArray(size)
                var readBytes: Int
                var pos = 0
                while (pos < size) {
                    val sz = if (size - pos >= READ_BUF_SZ) READ_BUF_SZ else size - pos
                    readBytes = inputStream.read(tmp, pos, sz)
                    if (readBytes > 0)
                        pos += readBytes
                    else
                        break
                }
                if (pos == size)
                    data = tmp
            } else {
                // Size unknown in advance
                // Not optimal memory usage
                val buf = ByteArray(READ_BUF_SZ)
                val outputStream = ByteArrayOutputStream()
                var readBytes: Int
                while (true) {
                    readBytes = inputStream.read(buf)
                    if (readBytes > 0)
                        outputStream.write(buf, 0, readBytes)
                    else
                        break
                }
                data = outputStream.toByteArray()
            }
        } catch (e1: IOException) {
            log.error("I/O error while copying content from input stream to buffer. Interrupted.")
        } catch (e2: OutOfMemoryError) {
            log.error("Out of memory while copying content from input stream to buffer. Interrupted.")
            log.error("$e2")
        } catch (e3: Exception) {
            log.error("failed to read data: $e3")
        }
        return data
    }

    fun copyStreamData(inputStream: InputStream, outputStream: OutputStream): Long {
        // There is no and should not be any exception handling here
        // Exception handling must be implemented on the caller side
        var totalBytes = 0L
        val buf = ByteArray(READ_BUF_SZ)
        var readBytes: Int
        while (true) {
            readBytes = inputStream.read(buf)
            if (readBytes > 0) {
                outputStream.write(buf, 0, readBytes)
                totalBytes += readBytes
            } else
                break
        }
        return totalBytes
    }

    fun calcSHA256(file: File): String {
        try {
            val inputStream = FileInputStream(file)
            val hash = calcSHA256(inputStream)
            inputStream.close()
            return hash
        } catch (e: Exception) {
            log.error("calcSHA256() failed: $e")
        }
        return ""
    }

    fun calcSHA256(stream: InputStream): String {
        try {
            val messageDigest = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(READ_BUF_SZ)
            var readBytes: Int
            while (true) {
                readBytes = stream.read(buf)
                if (readBytes > 0)
                    messageDigest.update(buf, 0, readBytes)
                else
                    break
            }
            val hashData = messageDigest.digest()
            val builder = StringBuilder()
            for (b in hashData)
                builder.append("%02x".format(b))
            return builder.toString()
        } catch (e: Exception) {
            log.error("calcSHA256() failed: $e")
        }
        return ""
    }

    fun isFontAvailable(fontFace: String): Boolean {
        if (null == mFontFaceList) {
            val engineAcc = ReaderEngineObjectsAccessor.leaseEngineObjects()
            mFontFaceList = engineAcc.engine?.getFontFaceList()
            ReaderEngineObjectsAccessor.releaseEngineObject(engineAcc)
        }
        if (mFontFaceList?.isEmpty() == false) {
            for (face in mFontFaceList!!) {
                if (fontFace == face)
                    return true
            }
        }
        return false
    }

    fun findNearestIndex(array: FloatArray, value: Float): Int {
        var minDiff = abs(array[0] - value)
        var idx = 0
        for (i in 1 until array.size) {
            val diff = abs(array[i] - value)
            if (diff < minDiff) {
                idx = i
                minDiff = diff
            }
        }
        return idx
    }

    fun findNearestValue(array: FloatArray, value: Float): Float {
        return array[findNearestIndex(array, value)]
    }

    fun findNearestIndex(array: IntArray, value: Int): Int {
        var minDiff = abs(array[0] - value)
        var idx = 0
        for (i in 1 until array.size) {
            val diff = abs(array[i] - value)
            if (diff < minDiff) {
                idx = i
                minDiff = diff
            }
        }
        return idx
    }

    fun findNearestValue(array: IntArray, value: Int): Int {
        return array[findNearestIndex(array, value)]
    }

    fun saveBookDataToFile(destDir: File, bookInfo: BookInfo, data: ByteArray): BookInfo? {
        val basePath: String
        if (destDir.isDirectory || destDir.mkdirs()) {
            basePath = destDir.absolutePath
        } else {
            log.error("Failed to obtain private books directory!")
            return null
        }
        var codebase = ""
        bookInfo.fileInfo.fingerprint?.let {
            var fp = it
            // "sha256:0820651b35febd5fe8fd5addaebcf7745fac6fb0c41c05327cfe0963b497e712" -> "0820651"
            // "0820651b35febd5fe8fd5addaebcf7745fac6fb0c41c05327cfe0963b497e712" -> "0820651"
            val pos = fp.indexOf(':')
            if (pos > 0)
                fp = fp.substring(pos + 1)
            if (fp.length > 7)
                codebase = fp.substring(0, 7)
        }
        if (codebase.isEmpty())
            codebase = "ts-${timeStamp()}"
        var extension = ""
        bookInfo.format.let {
            if (it.extensions.isNotEmpty())
                extension = it.extensions[0]
        }
        if (bookInfo.fileInfo.isArchive) {
            // No info about archive type
            // TODO: use real archive type extension
            extension += ".zip"
        }
        var filename = codebase + extension
        // Checking that such a file does not exist
        var checkFile = File(basePath, filename)
        var idx = 1
        while (checkFile.exists() && idx < 100) {
            filename = "${codebase}-${idx}${extension}"
            checkFile = File(basePath, filename)
            idx++
        }
        if (checkFile.exists()) {
            log.error("Failed to select a unique file name")
            return null
        }
        val file = checkFile
        try {
            val inputStream = ByteArrayInputStream(data)
            val outputStream = FileOutputStream(file)
            var totalSize: Long = 0
            val buf = ByteArray(4096)
            while (true) {
                val bytesRead = inputStream.read(buf)
                if (bytesRead <= 0)
                    break
                totalSize += bytesRead.toLong()
                outputStream.write(buf, 0, bytesRead)
            }
            outputStream.close()
            if (totalSize > 0) {
                val newBookInfo = BookInfo(bookInfo)
                // Set new path & name
                if (bookInfo.fileInfo.isArchive) {
                    newBookInfo.fileInfo.archiveName = file.absolutePath
                    newBookInfo.fileInfo.arcSize = totalSize
                } else {
                    newBookInfo.fileInfo.fileName = file.name
                    newBookInfo.fileInfo.dirPath = file.parent
                    newBookInfo.fileInfo.pathName = file.absolutePath
                    newBookInfo.fileInfo.modificationTime = file.lastModified()
                    newBookInfo.fileInfo.size = totalSize
                }
                // Save original file name to `extraData`
                bookInfo.fileInfo.fileName?.let { fileName ->
                    try {
                        val map = HashMap<String, String>(1)
                        map[BookInfo.EXTRA_ORIGINAL_FILENAME] = fileName
                        val byteStream = ByteArrayOutputStream()
                        val objectStream = ObjectOutputStream(byteStream)
                        objectStream.writeObject(map)
                        objectStream.close()
                        newBookInfo.extraData = byteStream.toByteArray().copyOf()
                        byteStream.close()
                    } catch (e: Exception) {
                        log.error(e.toString())
                    }
                }
                // Set maximum supported DOM version & block rendering flags
                val defaultMode = ReaderEngines.active.defaultRenderingMode
                newBookInfo.domVersion = defaultMode.domVersion
                newBookInfo.blockRenderingFlags = defaultMode.blockRenderingFlags
                if (newBookInfo.fileInfo.fingerprint.isNullOrBlank()) {
                    val fingerprint = calcSHA256(file)
                    if (fingerprint.isNotBlank()) {
                        newBookInfo.fileInfo.fingerprint = fingerprint
                    }
                }
                // TODO: calc sha256 for new file (if omitted in source book info)
                return newBookInfo
            }
        } catch (e: Exception) {
            log.error("Exception while saving stream data", e)
            file.delete()
        }
        return null
    }

    fun saveBookStreamToFile(
        destDir: File,
        bookInfo: BookInfo,
        inputStream: InputStream
    ): BookInfo? {
        val basePath: String
        if (destDir.isDirectory || destDir.mkdirs()) {
            basePath = destDir.absolutePath
        } else {
            log.error("Failed to obtain private books directory!")
            return null
        }
        var codebase = ""
        bookInfo.fileInfo.fingerprint?.let {
            var fp = it
            // "sha256:0820651b35febd5fe8fd5addaebcf7745fac6fb0c41c05327cfe0963b497e712" -> "0820651"
            // "0820651b35febd5fe8fd5addaebcf7745fac6fb0c41c05327cfe0963b497e712" -> "0820651"
            val pos = fp.indexOf(':')
            if (pos > 0)
                fp = fp.substring(pos + 1)
            if (fp.length > 7)
                codebase = fp.substring(0, 7)
        }
        if (codebase.isEmpty())
            codebase = "ts-${timeStamp()}"
        var extension = ""
        bookInfo.format.let {
            if (it.extensions.isNotEmpty())
                extension = it.extensions[0]
        }
        if (bookInfo.fileInfo.isArchive) {
            // TODO: use real archive type extension
            extension += ".zip"
        }
        var filename = codebase + extension
        // Checking that such a file does not exist
        var checkFile = File(basePath, filename)
        var idx = 1
        while (checkFile.exists() && idx < 100) {
            filename = "${codebase}-${idx}${extension}"
            checkFile = File(basePath, filename)
            idx++
        }
        if (checkFile.exists()) {
            log.error("Failed to select a unique file name")
            return null
        }
        val file = checkFile
        try {
            val outputStream = FileOutputStream(file)
            var totalSize: Long = 0
            val buf = ByteArray(4096)
            while (true) {
                val bytesRead = inputStream.read(buf)
                if (bytesRead <= 0)
                    break
                totalSize += bytesRead.toLong()
                outputStream.write(buf, 0, bytesRead)
            }
            outputStream.close()
            if (totalSize > 0) {
                val newBookInfo = BookInfo(bookInfo)
                // Set new path & name
                if (bookInfo.fileInfo.isArchive) {
                    newBookInfo.fileInfo.archiveName = file.absolutePath
                    newBookInfo.fileInfo.arcSize = totalSize
                } else {
                    newBookInfo.fileInfo.fileName = file.name
                    newBookInfo.fileInfo.dirPath = file.parent
                    newBookInfo.fileInfo.pathName = file.absolutePath
                    newBookInfo.fileInfo.modificationTime = file.lastModified()
                    newBookInfo.fileInfo.size = totalSize
                }
                // Save original file name to `extraData`
                bookInfo.fileInfo.fileName?.let { fileName ->
                    try {
                        val map = HashMap<String, String>(1)
                        map[BookInfo.EXTRA_ORIGINAL_FILENAME] = fileName
                        val byteStream = ByteArrayOutputStream()
                        val objectStream = ObjectOutputStream(byteStream)
                        objectStream.writeObject(map)
                        objectStream.close()
                        newBookInfo.extraData = byteStream.toByteArray().copyOf()
                        byteStream.close()
                    } catch (e: Exception) {
                        log.error(e.toString())
                    }
                }
                // Set maximum supported DOM version & block rendering flags
                val defaultMode = ReaderEngines.active.defaultRenderingMode
                newBookInfo.domVersion = defaultMode.domVersion
                newBookInfo.blockRenderingFlags = defaultMode.blockRenderingFlags
                if (newBookInfo.fileInfo.fingerprint.isNullOrBlank()) {
                    val fingerprint = calcSHA256(file)
                    if (fingerprint.isNotBlank()) {
                        newBookInfo.fileInfo.fingerprint = fingerprint
                    }
                }
                // TODO: calc sha256 for new file (if omitted in source book info)
                return BookInfo(newBookInfo)
            }
        } catch (e: Exception) {
            log.error("Exception while saving stream data", e)
            file.delete()
        }
        return null
    }

    fun parseFilePath(filepath: String): FilePathInfo {
        val dotPos = filepath.lastIndexOf('.')
        val separatorPos = filepath.lastIndexOf(File.separator)
        var parentPath = ""
        var basename = ""
        var extension = ""
        if (dotPos > 0) {
            basename = filepath.substring(0, dotPos)
            extension = filepath.substring(dotPos + 1)
        }
        if (separatorPos > 0) {
            parentPath = filepath.substring(0, separatorPos)
            basename = basename.substring(separatorPos + 1)
        }
        return FilePathInfo(parentPath, basename, extension)
    }

    fun byteArrayIsEquals(a1: ByteArray?, a2: ByteArray?): Boolean {
        if (null != a1)
            return a1.contentEquals(a2)
        else if (null == a2)
            return true
        return false
    }

}
