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

package org.eu.nl.syu.yareader.extensions

import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Calendar
import java.util.zip.CRC32

/**
 * The end of a zip file: the list of its entries, and the record that says where the list is. An entry is added by
 * writing it over the list, with a longer list behind it, so that the entries before it stay as they are.
 */
internal class ExtensionZipEnd private constructor(
    /** Where the list begins. */
    val start: Long,
    private val list: ByteArray,
    private val count: Int,
    private val comment: ByteArray,
    private val names: Set<String>
) {
    fun hasEntry(name: String) = name in names

    /** @return what takes the place of all from [start] on. The arguments have been checked. */
    fun withEntry(name: String, data: ByteArray, isStored: Boolean, time: Long): ByteArray {
        val nameBytes = name.toByteArray()
        val content = if (isStored) data else ExtensionToolkit.deflateRaw(data)
        // What both headers have in common, from the version that is needed to the length of the extra field
        val common = buffer(26)
            .putShort(20)
            // The name is in UTF-8
            .putShort(0x800)
            .putShort(if (isStored) 0 else 8)
            .putInt(dosTimeOf(time))
            .putInt(CRC32().apply { update(data) }.value.toInt())
            .putInt(content.size)
            .putInt(data.size)
            .putShort(nameBytes.size.toShort())
            .putShort(0)
            .array()
        val entry = buffer(4).putInt(ENTRY).array() + common + nameBytes + content
        val listed = buffer(46 + nameBytes.size)
            .putInt(LISTED_ENTRY)
            .putShort(20)
            .put(common)
            // No comment, the first disk, nothing about the content or its permissions
            .putShort(0).putShort(0).putShort(0).putInt(0)
            .putInt(start.toInt())
            .put(nameBytes)
            .array()
        val newCount = (count + 1).toShort()
        val end = buffer(END_LENGTH)
            .putInt(END)
            .putShort(0).putShort(0)
            .putShort(newCount).putShort(newCount)
            .putInt(list.size + listed.size)
            .putInt((start + entry.size).toInt())
            .putShort(comment.size.toShort())
            .array()
        return entry + list + listed + end + comment
    }

    companion object {
        private const val ENTRY = 0x04034b50
        private const val LISTED_ENTRY = 0x02014b50
        private const val END = 0x06054b50
        private const val END_LENGTH = 22
        private const val MAX_LIST_LENGTH = 16 * 1024 * 1024L

        /** @throws IOException if [file] isn't a zip file that can take one more entry. */
        fun read(file: RandomAccessFile, maxEntries: Int): ExtensionZipEnd {
            val length = file.length()
            val last = file.read(maxOf(length - END_LENGTH - 0xFFFF, 0), length)
            val position = (last.capacity() - END_LENGTH downTo 0).firstOrNull {
                last.getInt(it) == END && it + END_LENGTH + last.unsignedShort(it + 20) == last.capacity()
            } ?: throw IOException("there is no end")
            val endStart = length - last.capacity() + position
            val count = last.unsignedShort(position + 10)
            val listLength = last.unsignedInt(position + 12)
            val listStart = last.unsignedInt(position + 16)
            // This also leaves out big ones with 64 bits, whose numbers are all ones here, and those on more disks
            if (last.getInt(position + 4) != 0 || last.unsignedShort(position + 8) != count || listLength > MAX_LIST_LENGTH || listStart + listLength != endStart) {
                throw IOException("the end is not valid")
            }
            if (count >= maxEntries) throw IOException("there are too many entries")

            val list = file.read(listStart, endStart)
            val names = HashSet<String>()
            var at = 0
            repeat(count) {
                if (at + 46 > list.capacity() || list.getInt(at) != LISTED_ENTRY) throw IOException("the list is damaged")
                val nameLength = list.unsignedShort(at + 28)
                if (at + 46 + nameLength > list.capacity()) throw IOException("the list is damaged")
                names += String(list.array(), at + 46, nameLength, Charsets.UTF_8)
                at += 46 + nameLength + list.unsignedShort(at + 30) + list.unsignedShort(at + 32)
            }
            if (at != list.capacity()) throw IOException("the list is damaged")
            val comment = last.array().copyOfRange(position + END_LENGTH, last.capacity())
            return ExtensionZipEnd(listStart, list.array(), count, comment, names)
        }

        private fun RandomAccessFile.read(from: Long, to: Long): ByteBuffer {
            val data = ByteArray((to - from).toInt())
            seek(from)
            readFully(data)
            return ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        }

        private fun buffer(size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        private fun ByteBuffer.unsignedShort(at: Int) = getShort(at).toInt() and 0xFFFF
        private fun ByteBuffer.unsignedInt(at: Int) = getInt(at).toLong() and 0xFFFFFFFFL

        /** The time of day where the user is, as all have it in zip files. */
        private fun dosTimeOf(time: Long): Int = Calendar.getInstance().run {
            timeInMillis = time
            ((get(Calendar.YEAR) - 1980) shl 25) or ((get(Calendar.MONTH) + 1) shl 21) or (get(Calendar.DAY_OF_MONTH) shl 16) or
                (get(Calendar.HOUR_OF_DAY) shl 11) or (get(Calendar.MINUTE) shl 5) or (get(Calendar.SECOND) shr 1)
        }
    }
}
