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

package org.eu.nl.syu.yareader.desktop.extensions

import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** What the app and the script host say to each other, see `script-host/PROTOCOL.md`. */
internal class HostMessage(val type: Char, val id: Int, vararg val fields: String)

/** The host has sent what it never sends: the script has taken it over, or one of both is broken. */
internal class HostileHostException(message: String) : Exception(message)

/**
 * Reads what the host says. Nothing it sends is trusted: all is checked before there is room made for it.
 *
 * @throws java.io.EOFException when the host has ended
 */
internal class HostReader(input: InputStream) {
    private val input = DataInputStream(input.buffered(64 * 1024))

    fun read(): HostMessage {
        val type = input.readUnsignedByte().toChar()
        val kind = FROM_HOST[type] ?: throw HostileHostException("a message of an unknown type")
        if (input.readUnsignedByte() != kind.fields) throw HostileHostException("a message '$type' with a wrong number of fields")
        val id = input.readInt()
        val sizes = LongArray(kind.fields) { input.readInt().toLong() and 0xFFFFFFFFL }
        if (sizes.sum() > kind.maxSize) throw HostileHostException("a message '$type' that is too long")
        return HostMessage(type, id, *Array(kind.fields) { decode(ByteArray(sizes[it].toInt()).also(input::readFully)) })
    }

    private fun decode(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        throw HostileHostException("a text that isn't UTF-8")
    }

    private class Kind(val fields: Int, val maxSize: Int)

    private companion object {
        val FROM_HOST = mapOf(
            'H' to Kind(2, 1000), 'X' to Kind(1, 8000), 'C' to Kind(4, MAX_MESSAGE_SIZE), 'R' to Kind(2, MAX_MESSAGE_SIZE), 'P' to Kind(1, 8000)
        )
    }
}

/** Can be used by several threads: messages never mix. */
internal class HostWriter(output: OutputStream) {
    private val output = DataOutputStream(BufferedOutputStream(output, 64 * 1024))

    fun fits(message: HostMessage): Boolean = message.fields.sumOf { encode(it).remaining().toLong() } <= MAX_MESSAGE_SIZE

    /** @return false if it is too long for a message. Nothing has been sent then */
    fun write(message: HostMessage): Boolean {
        val fields = message.fields.map(::encode)
        if (fields.sumOf { it.remaining().toLong() } > MAX_MESSAGE_SIZE) return false
        synchronized(output) {
            output.writeByte(message.type.code)
            output.writeByte(fields.size)
            output.writeInt(message.id)
            fields.forEach { output.writeInt(it.remaining()) }
            fields.forEach { output.write(it.array(), it.arrayOffset() + it.position(), it.remaining()) }
            output.flush()
        }
        return true
    }

    /** Halves of characters, which Kotlin allows in texts, become the sign for a character that isn't known. */
    private fun encode(text: String): ByteBuffer =
        Charsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPLACE).replaceWith(byteArrayOf(0xEF.toByte(), 0xBF.toByte(), 0xBD.toByte()))
            .encode(CharBuffer.wrap(text))
}

internal const val MAX_MESSAGE_SIZE = 32 * 1024 * 1024
