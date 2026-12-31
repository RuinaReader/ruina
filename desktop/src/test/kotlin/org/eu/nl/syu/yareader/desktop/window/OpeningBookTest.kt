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

package org.eu.nl.syu.yareader.desktop.window

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.eu.nl.syu.yareader.library.ImportPlace
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.areTwoPagesShown
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.components.book.BookLooks
import org.eu.nl.syu.yareader.ui.screens.startup.ClosedBook
import org.eu.nl.syu.yareader.ui.screens.startup.LastBookScene
import org.eu.nl.syu.yareader.ui.screens.startup.OpeningPictures
import org.eu.nl.syu.yareader.ui.screens.startup.OpeningSignals
import org.eu.nl.syu.yareader.ui.screens.startup.TappedBook
import org.jetbrains.skia.Image
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The scene of a book that is opened from the shelf. With `RUINA_LOOK=<folder>` its moments are saved there as pictures. */
class OpeningBookTest {
    private val place = ImportPlace()
    private val signals = OpeningSignals()
    private val settings = SRProperties()
    private lateinit var look: BookLook

    @Before
    fun start() {
        AppServices.current = place.services(JsonFileStore.open(File(place.temporary.parentFile, "suggestions.json")))
        look = runBlocking { BookLooks.bound(BookInfo("a.epub").apply { title = "The Island"; authors = setOf("Ann Autumn") }, 330) }
    }

    @After
    fun end() = place.close()

    private fun scene(book: ClosedBook, paper: Int, ink: Int, origin: Rect) = LastBookScene(
        OpeningPictures(read("cover"), read("shadow")) { read("endpaper") }, book, signals,
        TappedBook(look, origin, paper, ink, "The Island", "It has to be prepared once.", .35f, settings)
    ).also { it.prepare() }

    private fun read(name: String): ImageBitmap =
        Image.makeFromEncoded(WindowOpening::class.java.getResourceAsStream("/startup/startup_$name.webp")!!.use { it.readBytes() }).toComposeImageBitmap()

    private fun LastBookScene.at(now: Float, book: ClosedBook, name: String): ImageBitmap {
        val picture = ImageBitmap(book.width, book.height)
        assertTrue(draw(Canvas(picture), now))
        System.getenv("RUINA_LOOK")?.let { folder ->
            File(folder).mkdirs()
            File(folder, "$name-${now.toInt().toString().padStart(5, '0')}.png")
                .writeBytes(Image.makeFromBitmap(picture.asSkiaBitmap()).use { it.encodeToData()!!.bytes })
        }
        return picture
    }

    private val window = ClosedBook(1f, 329f, 470f, 1040, 792)
    private val shelf = Rect(120f, 300f, 270f, 514f)

    @Test
    fun anOpenBookHasTwoEqualHalves() {
        val scene = scene(window, WHITE, BLACK, shelf)
        val moments = listOf(0, 60, 120, 180, 240, 300, 360, 420, 600, 1000, 1500, 2000, 3400, LYING_STILL)
        var picture: ImageBitmap? = null
        for (now in 0..LYING_STILL step 20) {
            val shown = if (now in moments) scene.at(now.toFloat(), window, "wait") else null
            if (now == LYING_STILL) picture = shown
            if (shown == null) scene.draw(Canvas(ImageBitmap(1, 1)), now.toFloat())
        }
        val pixels = picture!!.toPixelMap()
        fun light(x: Int) = (200..500 step 3).map { pixels[x, it].let { c -> (c.red + c.green + c.blue) / 3 } }.max()
        for (away in listOf(2, 6, 12, 25, 40)) assertEquals("$away from the fold", light(519 - away), light(520 + away), .06f)
        val towardsFold = listOf(80, 45, 20, 8, 2).map { light(520 + it) }
        assertEquals("darker, step by step", towardsFold.sortedDescending(), towardsFold)
        val page = light(640)
        for (x in 0..1039) assertTrue("nothing is brighter than the page, but $x is", light(x) <= page + .02f)
    }

    @Test
    fun itLiesInTheMiddleOfALowWindow() {
        val low = ClosedBook(1f, 329f, 470f, 963, 637)
        val scene = scene(low, WHITE, BLACK, shelf)
        for (now in 0 until LYING_STILL step 20) scene.draw(Canvas(ImageBitmap(1, 1)), now.toFloat())
        val pixels = scene.at(LYING_STILL.toFloat(), low, "low").toPixelMap()
        val page = (0 until 637).filter { pixels[low.width / 2 + 230, it].red > .5f }
        assertTrue("it is there", page.size > 300)
        assertEquals("as much above as below", page.first().toFloat(), 636f - page.last(), 6f)
    }

    @Test
    fun aBookThatIsThereQuicklyIsOpenInHalfASecond() {
        val phone = ClosedBook(2.625f, 570f, 814f, 1080, 2340)
        val scene = scene(phone, WHITE, BLACK, Rect(60f, 900f, 360f, 1350f))
        val end = playUntilReady(scene, phone, 300, listOf(16, 64, 112, 160, 208, 256, 304, 352, 400, 448, 480), "phone")
        assertTrue("$end ms", end <= 660)
    }

    @Test
    fun aBookThatWasWaitedForIsOpenAtItsBookmark() {
        val scene = scene(window, WHITE, BLACK, shelf)
        val end = playUntilReady(scene, window, 1800, listOf(1744, 1808, 1840, 1872, 1904, 1936, 1968, 2000), "mark")
        assertTrue("$end ms", end <= 1800 + 360)
    }

    @Test
    fun onlyAWideScreenShowsTwoPages() {
        assertTrue(areTwoPagesShown(settings, 1040, 792))
        assertFalse(areTwoPagesShown(settings, 1080, 2340))
        assertFalse(areTwoPagesShown(settings, 900, 792))
        settings.setProperty(PropNames.Engine.PROP_FONT_SIZE, "60")
        assertFalse(areTwoPagesShown(settings, 1040, 792))
        settings.setProperty(PropNames.Engine.PROP_FONT_SIZE, "30")
        settings.setProperty(PropNames.Engine.PROP_LANDSCAPE_PAGES, "1")
        assertFalse(areTwoPagesShown(settings, 1040, 792))
    }

    /** @return when it was over. */
    private fun playUntilReady(scene: LastBookScene, book: ClosedBook, ready: Int, moments: List<Int>, name: String): Int {
        var now = 0
        while (now < ready + 1000) {
            if (now >= ready) signals.ready = true
            if (now in moments) scene.at(now.toFloat(), book, name) else if (!scene.draw(Canvas(ImageBitmap(1, 1)), now.toFloat())) break
            now += 16
        }
        return now
    }

    @Test
    fun aDarkPageStaysDark() {
        val scene = scene(window, 0xFF121212.toInt(), 0xFFC8C4BC.toInt(), shelf)
        var picture: ImageBitmap? = null
        for (now in 0..2000 step 20) if (now % 1000 == 0 || now == 200) picture = scene.at(now.toFloat(), window, "night") else scene.draw(Canvas(ImageBitmap(1, 1)), now.toFloat())
        val pixels = picture!!.toPixelMap()
        assertFalse((0 until 1040).any { x -> (0 until 100).any { y -> pixels[x, y].let { abs(it.red + it.green + it.blue) > 1.5f } } })
    }

    private companion object {
        /** Between two leaves that turn. */
        const val LYING_STILL = 3780
        const val WHITE = -1
        const val BLACK = 0xFF000000.toInt()
    }
}
