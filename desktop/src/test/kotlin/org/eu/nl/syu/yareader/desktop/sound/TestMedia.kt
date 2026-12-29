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

package org.eu.nl.syu.yareader.desktop.sound

import org.junit.Assume.assumeTrue
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.sin

/** Skips the test, and says why, if the computer doesn't have [program]. */
internal fun assumeProgram(program: String) {
    val isThere = System.getenv("PATH").orEmpty().split(':').any { it.isNotEmpty() && Files.isExecutable(Path.of(it, program)) }
    skipUnless(isThere, "$program is not installed")
}

internal fun skipUnless(condition: Boolean, reason: String) {
    if (!condition) System.err.println("SKIPPED: $reason")
    assumeTrue(reason, condition)
}

internal fun assumeMpv(): LibMpv = LibMpv.load().also { skipUnless(it != null, "libmpv is not installed") }!!

internal fun run(vararg command: String): String {
    val process = ProcessBuilder(*command).redirectErrorStream(true).start()
    process.outputStream.close()
    val out = process.inputStream.bufferedReader().readText()
    check(process.waitFor(20, TimeUnit.SECONDS) && process.exitValue() == 0) { "${command.toList()} -> $out" }
    return out
}

/** A tone, 16 bit, one channel. @param loudness 0 for silence */
internal fun wav(seconds: Int, loudness: Int = 8000): ByteArray {
    val rate = 8_000
    val buffer = ByteBuffer.allocate(44 + seconds * rate * 2).order(ByteOrder.LITTLE_ENDIAN)
    val size = seconds * rate * 2
    buffer.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
    buffer.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
    buffer.put("data".toByteArray()).putInt(size)
    repeat(seconds * rate) { buffer.putShort((sin(2 * PI * 440 * it / rate) * loudness).toInt().toShort()) }
    return buffer.array()
}

internal fun picture(width: Int, height: Int): ByteArray {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    for (x in 0 until width) for (y in 0 until height) image.setRGB(x, y, if (x < width / 2) 0xCC2200 else 0x0033CC)
    return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
}
