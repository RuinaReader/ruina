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

package org.eu.nl.syu.yareader.engine

import java.io.File
import java.nio.ByteBuffer
import java.util.Properties
import kotlin.math.abs
import kotlin.random.Random
import org.eu.nl.syu.yareader.image.decodePicture
import org.eu.nl.syu.yareader.library.loadDocument
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Emoji of fonts that describe them with outlines and gradients (COLR version 1), as those of newer phones do.
 *
 * `assets/emoji/emoji.ttf` is a small part of Noto Color Emoji under another name, its licence is beside it. The pictures
 * there show the same letters in the same size as Firefox draws them, which has its own code for this format.
 *
 * Only single characters: the engine never joins several of them to one emoji, such as a hand and the colour of its skin.
 *
 * This file is a part of the tests of both `:app` and `:desktop`.
 */
class EmojiTest {
    private class Picture(val width: Int, val height: Int, private val at: (x: Int, y: Int) -> Int) {
        /** Red, green and blue, white around the picture. */
        fun colour(x: Int, y: Int): Int = if (x in 0 until width && y in 0 until height) at(x, y) and 0xFFFFFF else WHITE

        fun columns(): List<Int> = (0 until width).filter { x -> (0 until height).any { colour(x, it) != WHITE } }
        fun rows(): List<Int> = (0 until height).filter { y -> (0 until width).any { colour(it, y) != WHITE } }

        fun withoutEdges(): Picture {
            val (columns, rows) = columns() to rows()
            if (columns.isEmpty()) return Picture(0, 0) { _, _ -> WHITE }
            return Picture(columns.last() - columns[0] + 1, rows.last() - rows[0] + 1) { x, y -> colour(x + columns[0], y + rows[0]) }
        }
    }

    /** How different they are in the best of a few places, 0 to 255 for each colour of each pixel. */
    private fun difference(a: Picture, b: Picture): Float = (-1..1).flatMap { x -> (-1..1).map { x to it } }.minOf { (dx, dy) ->
        var sum = 0L
        for (y in 0 until b.height) for (x in 0 until b.width) {
            val (one, two) = a.colour(x + dx, y + dy) to b.colour(x, y)
            for (shift in listOf(0, 8, 16)) sum += abs((one shr shift and 255) - (two shr shift and 255))
        }
        sum / (3f * b.width * b.height)
    }

    /** Draws the only page of a book with this [text]. On the thread of the engine. */
    private fun draw(text: String, font: String, size: Int = SIZE): Picture {
        val file = File.createTempFile("emoji", ".fb2")
        val document = ReaderEngines.active.createDocument()
        try {
            file.writeText(
                """<?xml version="1.0" encoding="utf-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description><title-info>
                <book-title>Emoji</book-title><lang>en</lang></title-info></description><body><section><p>$text</p></section></body></FictionBook>"""
            )
            document.createDocView()
            document.setDocViewCallback(TestEngine.Callback())
            document.resize(WIDTH, HEIGHT)
            document.applySettings(Properties().apply {
                setProperty("font.face.default", font)
                setProperty("crengine.font.size", "$size")
                setProperty("font.color.default", "0x000000")
                setProperty("background.color.default", "0xFFFFFF")
                setProperty("window.status.line", "0")
            })
            assertTrue(document.loadDocument(file.path))
            document.requestRender()
            document.processCommand(ReaderCommand.DCMD_BEGIN, 0)
            val page = TestEngine.allocator.allocate(WIDTH, HEIGHT)!!
            assertTrue(document.renderPage(page))
            val pixels = ByteBuffer.wrap(TestEngine.pixels(page))
            return Picture(WIDTH, HEIGHT) { x, y -> pixels.getInt((y * WIDTH + x) * 4) ushr 8 }
        } finally {
            document.recycle()
            file.delete()
        }
    }

    /** @return its name for the engine */
    private fun install(font: ByteArray, number: Int): String {
        val name = "Ruina Test %05d".format(number)
        val renamed = font.copyOf()
        for (letters in listOf(Charsets.ISO_8859_1, Charsets.UTF_16BE)) renamed.replace(FONT.toByteArray(letters), name.toByteArray(letters))
        val folder = File.createTempFile("fonts", "").apply { delete(); mkdirs() }
        try {
            File(folder, "$number.ttf").writeBytes(renamed)
            TestEngine.engine.initFontsFromDir(folder)
            assertTrue(name in TestEngine.engine.getFontFaceList())
        } finally {
            // It is read again when it is used
            folder.deleteOnExit()
            File(folder, "$number.ttf").deleteOnExit()
        }
        return name
    }

    private fun ByteArray.replace(old: ByteArray, new: ByteArray) {
        for (i in 0..size - old.size) if (old.indices.all { this[i + it] == old[it] }) new.copyInto(this, i)
    }

    @Test
    fun theyLookAsInABrowser() = TestEngine.run {
        val font = install(TestEngine.asset("emoji/emoji.ttf"), 0)
        val differences = EMOJI.mapValues { (name, text) ->
            val data = TestEngine.asset("emoji/$name.png")
            // The width is at this place in each PNG
            val image = decodePicture(data, ByteBuffer.wrap(data).getInt(16))!!
            val pixels = IntArray(image.width * image.height).also(image::readPixels)
            val wanted = Picture(image.width, image.height) { x, y -> pixels[y * image.width + x] }
            val drawn = draw(text, font).withoutEdges()
            assertTrue("$name: ${drawn.width} x ${drawn.height}", abs(drawn.width - wanted.width) <= 2 && abs(drawn.height - wanted.height) <= 2)
            difference(drawn, wanted)
        }
        println("emoji: $differences")
        assertTrue("$differences", differences.values.all { it < ALIKE })
        // The measure knows the difference
        assertTrue(difference(draw(EMOJI.getValue("fox"), font).withoutEdges(), draw(EMOJI.getValue("face"), font).withoutEdges()) > 3 * ALIKE)
    }

    @Test
    fun theyAreAsWideAsTheFontSays() = TestEngine.run {
        val font = install(TestEngine.asset("emoji/emoji.ttf"), 1)
        val face = EMOJI.getValue("face")
        val one = draw(face, font).columns()
        val three = draw(face + face + face, font).columns()
        // 1275 of 1024 parts, twice
        assertEquals(2 * 1275 * SIZE / 1024f, (three.last() - one.last()).toFloat(), 1.5f)
    }

    @Test
    fun damagedFontsOnlyLookWrong() = TestEngine.run {
        val whole = TestEngine.asset("emoji/emoji.ttf")
        val text = EMOJI.values.joinToString(" ")
        val random = Random(7)
        var slowest = 0L
        fun check(number: Int, change: (Font) -> Unit) {
            val font = whole.copyOf().also { change(Font(it)) }
            val start = System.nanoTime()
            draw(text, install(font, number))
            slowest = maxOf(slowest, (System.nanoTime() - start) / 1_000_000)
        }
        for (i in 0 until 60) check(100 + i) { font ->
            val (start, length) = font.table(listOf("COLR", "COLR", "CPAL", "glyf")[i % 4])
            repeat(1 shl i % 7) { font.bytes.put(start + random.nextInt(length), random.nextInt().toByte()) }
        }
        check(200, Font::makeThemDrawThemselves)
        check(201, Font::makeAllLayersAllLayers)
        println("emoji: the slowest damaged font took $slowest ms")
        assertTrue("$slowest ms", slowest < SLOWEST_MILLIS)
        // The engine still works
        assertTrue(draw(EMOJI.getValue("face"), "Ruina Test 00000".takeIf { it in TestEngine.engine.getFontFaceList() } ?: install(whole, 0)).columns().size > SIZE / 2)
    }

    /** Knows its way in the file of a font. */
    private class Font(array: ByteArray) {
        val bytes: ByteBuffer = ByteBuffer.wrap(array)

        /** @return where it starts, and how long it is */
        fun table(name: String): Pair<Int, Int> {
            val at = (0 until bytes.getShort(4)).map { 12 + 16 * it }.first { at -> name.indices.all { bytes[at + it].toInt() == name[it].code } }
            return bytes.getInt(at + 8) to bytes.getInt(at + 12)
        }

        private val colours = table("COLR").first
        private val glyphs = colours + bytes.getInt(colours + 14)
        private val layers = colours + bytes.getInt(colours + 18)

        /** Number of the glyph, and where its description starts. */
        private fun descriptions() = (0 until bytes.getInt(glyphs)).map { glyphs + 4 + 6 * it }.map { bytes.getShort(it) to glyphs + bytes.getInt(it + 2) }

        fun makeThemDrawThemselves() = descriptions().forEach { (glyph, at) ->
            bytes.put(at, 11)
            bytes.putShort(at + 1, glyph)
        }

        /** 255 layers, each of them made of 255 layers, and so on. */
        fun makeAllLayersAllLayers() {
            val at = descriptions().first().second
            bytes.put(at, 1)
            bytes.put(at + 1, -1)
            bytes.putInt(at + 2, 0)
            for ((_, other) in descriptions()) for (i in 0..5) bytes.put(other + i, bytes[at + i])
            for (i in 0 until bytes.getInt(layers)) bytes.putInt(layers + 4 + 4 * i, at - layers)
        }
    }

    private companion object {
        const val WHITE = 0xFFFFFF
        const val FONT = "Ruina Test Emoji"
        const val SIZE = 64
        const val WIDTH = 700
        const val HEIGHT = 500
        const val ALIKE = 3f
        const val SLOWEST_MILLIS = 5000

        /** By the names of their pictures. */
        val EMOJI = mapOf(
            "face" to "😀", "rainbow" to "🌈", "fox" to "🦊", "melting" to "🫠", "crystal" to "🔮",
            "melon" to "🍉", "gem" to "💎", "earth" to "🌍", "palette" to "🎨", "whirl" to "🌀"
        )
    }
}
