/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.ui.screens.startup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.annotation.WorkerThread
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.components.book.MarbledPaper
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.json.JSONObject
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.eu.nl.syu.yareader.reader.areTwoPagesShown
import org.eu.nl.syu.yareader.reader.quoteFrom
import org.eu.nl.syu.yareader.settings.SRProperties

/**
 * What the book looked like when it was closed: its cover and a picture of the page that was
 * open. With it the app can open that book on screen before anything has been loaded.
 *
 * It is kept out of backups, because it shows what somebody is reading.
 */
internal class LastBookSnapshot private constructor(
    private val folder: File,
    private val facts: JSONObject
) : OpeningBook {
    val path: String = facts.optString(PATH)
    override val paperColor = facts.optInt(PAPER, 0xFFF4F0E6.toInt())
    override val inkColor = facts.optInt(INK, Color.BLACK)
    override val deskColor = facts.optInt(DESK, 0xFF0A1127.toInt())
    override val glowColor = facts.optInt(GLOW, 0xFF2A4384.toInt())
    override val clothColor = facts.optInt(CLOTH, 0xFF14234A.toInt())
    override val ribbonColor = facts.optInt(RIBBON, 0xFFC9483E.toInt())
    override val origin: Rect? = null
    override val isLaunch = true
    val quote: String = facts.optString(QUOTE)

    /** To know whether it has two pages; to be set before it opens. */
    var settings: SRProperties? = null
    override fun showsTwoPages(screenWidth: Int, screenHeight: Int) = settings?.let { areTwoPagesShown(it, screenWidth, screenHeight) } ?: false

    @WorkerThread
    override fun loadCover(): ImageBitmap? = if (facts.optString(COVER_OF) == path) decode(COVER_FILE)?.asImageBitmap() else null

    @WorkerThread
    override fun loadEndpaper(): ImageBitmap? = if (facts.optString(COVER_OF) == path) decode(ENDPAPER_FILE)?.asImageBitmap() else null

    /** @return null if the screen has another size now: the text would sit elsewhere. */
    @WorkerThread
    override fun loadPage(screenWidth: Int, screenHeight: Int): Pair<ImageBitmap, Rect>? {
        if (facts.optInt(SCREEN_WIDTH) != screenWidth || facts.optInt(SCREEN_HEIGHT) != screenHeight) return null
        val page = decode(PAGE_FILE) ?: return null
        val place = Rect(Offset(facts.optInt(LEFT).toFloat(), facts.optInt(TOP).toFloat()), Size(page.width.toFloat(), page.height.toFloat()))
        return page.asImageBitmap() to place
    }

    private fun decode(name: String): Bitmap? {
        val file = File(folder, name)
        if (!file.exists()) return null
        return try {
            BitmapFactory.decodeFile(file.path)
        } catch (e: Exception) {
            log.error("can't read $name", e)
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    /** The same file may be known by its path, as a document or by its place in the sync folder. */
    fun isOf(book: BookInfo): Boolean {
        val file = book.fileInfo
        val name = nameOf(path)
        return name.isNotEmpty() && listOf(file.pathNameWA, file.pathName, file.fileName).any { it != null && nameOf(it) == name }
    }

    private fun nameOf(path: String) = Uri.decode(path).trimEnd('/').substringAfterLast('/').substringAfterLast(':')

    /** What can only be asked while the app is still up. All answers may come from any thread. */
    interface Source {
        /** The path under which the app will look for the last book. */
        fun findPath(found: (String) -> Unit)

        /** The first words on the open page; null if the document has no text. */
        fun findQuote(found: (String?) -> Unit)

        fun loadLook(path: String, widthPx: Int, loaded: (BookLook?) -> Unit)
    }

    companion object {
        private val log = SRLog.create("lastbook")
        private const val FACTS_FILE = "book.json"
        private const val COVER_FILE = "cover.jpg"
        private const val ENDPAPER_FILE = "endpaper.png"
        private const val PAGE_FILE = "page.png"
        private const val PATH = "path"
        private const val COVER_OF = "coverOf"
        private const val SCREEN_WIDTH = "screenWidth"
        private const val SCREEN_HEIGHT = "screenHeight"
        private const val LEFT = "left"
        private const val TOP = "top"
        private const val PAPER = "paper"
        private const val INK = "ink"
        private const val DESK = "desk"
        private const val GLOW = "glow"
        private const val CLOTH = "cloth"
        private const val RIBBON = "ribbon"
        private const val COVER_WIDTH = 462
        private const val COVER_HEIGHT = 660

        private const val GROUND = "ground"
        private const val ACCENT = "accent"
        private const val QUOTE = "quote"

        @Volatile
        private var lastCapture: String? = null

        private val _tint = MutableStateFlow<BookTint?>(null)

        /** The colours of the last book, for the theme of the app; null until [read] or without a cover. */
        val tint: StateFlow<BookTint?> = _tint.asStateFlow()

        private val _quoteVersion = MutableStateFlow(0)

        /** Changes when there is a new answer from [readQuote]. */
        val quoteVersion: StateFlow<Int> = _quoteVersion.asStateFlow()

        private val writer by lazy { Handler(HandlerThread("lastbook").apply { start() }.looper) }

        private fun folder(context: Context) = File(context.noBackupFilesDir, "lastbook")

        /** For the start of the app: it takes its colours from here. */
        fun read(context: Context): LastBookSnapshot? {
            val folder = folder(context)
            val facts = readFacts(folder) ?: return null
            val isDressed = facts.has(GROUND) && facts.optString(COVER_OF) == facts.optString(PATH)
            _tint.value = if (isDressed) BookTint(facts.optInt(GROUND), facts.optInt(ACCENT)) else null
            return LastBookSnapshot(folder, facts).takeIf { it.path.isNotEmpty() }
        }

        /** @return the first words of the page on which [book] was left, or nothing if another one was read last. */
        @WorkerThread
        fun readQuote(context: Context, book: BookInfo): String {
            val folder = folder(context)
            return readFacts(folder)?.let { LastBookSnapshot(folder, it) }?.takeIf { it.isOf(book) }?.quote.orEmpty()
        }

        private fun readFacts(folder: File): JSONObject? = try {
            File(folder, FACTS_FILE).takeIf { it.exists() }?.let { JSONObject(it.readText()) }
        } catch (e: Exception) {
            log.error("can't read the facts of the last book", e)
            null
        }

        /**
         * Gives the app the colours of [book], the one that is read now. Usually it has them already, but not
         * if the cover could not be loaded when the book was left, or if the last book was removed.
         */
        fun dress(context: Context, book: BookInfo, look: BookLook) {
            val tint = BookTint(look.colors.ground, look.colors.accent)
            if (_tint.value == tint) return
            _tint.value = tint
            val folder = folder(context.applicationContext)
            writer.post {
                val facts = readFacts(folder) ?: return@post
                if (LastBookSnapshot(folder, facts).isOf(book)) saveCover(folder, facts.optString(PATH), look)
            }
        }

        /** Forget the last book. */
        fun clear(context: Context) {
            val folder = folder(context.applicationContext)
            _tint.value = null
            lastCapture = null
            writer.post { folder.deleteRecursively() }
        }

        /** Forget the last book if it is one of these, because they were deleted. */
        @WorkerThread
        fun forget(context: Context, books: Collection<BookInfo>) {
            val facts = readFacts(folder(context.applicationContext)) ?: return
            val snapshot = LastBookSnapshot(folder(context.applicationContext), facts)
            if (books.any { snapshot.isOf(it) }) clear(context)
        }

        /**
         * Takes a picture of the page that is on [reader] now. Call it on the main thread while
         * the reader is still on display. Nothing happens if there is no page to see.
         *
         * @param state says what is on the page. For the same state again there is nothing to do.
         */
        fun capture(context: Context, reader: SurfaceView, state: String, source: Source) {
            if (reader.width <= 0 || reader.height <= 0 || !reader.holder.surface.isValid) return
            if (state == lastCapture) return
            lastCapture = state
            val folder = folder(context.applicationContext)
            val root = reader.rootView
            val screenWidth = root.width
            val screenHeight = root.height
            val at = IntArray(2)
            reader.getLocationInWindow(at)
            // Asked for right away: when the reader is being left, the book is about to be closed
            val quotes = LinkedBlockingQueue<String>(1)
            source.findQuote { quotes.offer(it.orEmpty()) }
            photograph(reader) { page ->
                source.findPath { path ->
                    writer.post {
                        if (path.isEmpty()) return@post
                        // Another book: nothing of the one before may stay
                        if (readFacts(folder)?.optString(PATH) != path) folder.deleteRecursively()
                        if (page != null) {
                            save(folder, path, page, at[0], at[1], screenWidth, screenHeight)
                            page.recycle()
                        } else {
                            lastCapture = null
                            File(folder, PAGE_FILE).delete()
                            update(folder) { put(PATH, path) }
                        }
                        val quote = quotes.poll(1, TimeUnit.SECONDS).orEmpty()
                        update(folder) { put(QUOTE, quoteFrom(quote)) }
                        _quoteVersion.value++
                        if (readFacts(folder)?.let { it.optString(COVER_OF) == path && it.has(GROUND) } == true) return@post
                        source.loadLook(path, COVER_WIDTH) { look ->
                            writer.post { saveCover(folder, path, look) }
                        }
                    }
                }
            }
        }

        /** Answers with null if there is no picture. */
        private fun photograph(reader: SurfaceView, result: (Bitmap?) -> Unit) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return result(null)
            try {
                val page = createBitmap(reader.width, reader.height)
                PixelCopy.request(reader, page, { answer ->
                    if (answer != PixelCopy.SUCCESS) log.debug("no picture of the page: $answer")
                    result(page.takeIf { answer == PixelCopy.SUCCESS })
                }, writer)
            } catch (e: IllegalArgumentException) {
                log.error("the reader has no surface to copy", e)
                result(null)
            } catch (_: OutOfMemoryError) {
                log.error("no memory for a picture of the page")
                result(null)
            }
        }

        @WorkerThread
        private fun save(folder: File, path: String, page: Bitmap, left: Int, top: Int, width: Int, height: Int) {
            val paper = paperOf(page)
            if (!write(folder, PAGE_FILE, page, Bitmap.CompressFormat.PNG)) return
            update(folder) {
                put(PATH, path)
                put(SCREEN_WIDTH, width)
                put(SCREEN_HEIGHT, height)
                put(LEFT, left)
                put(TOP, top)
                put(PAPER, paper)
                put(INK, if (ColorUtils.calculateLuminance(paper) > .4) Color.BLACK else Color.WHITE)
            }
        }

        /** The colour that most of the margins have. */
        private fun paperOf(page: Bitmap): Int {
            val seen = HashMap<Int, Int>()
            for (i in 1..20) {
                val y = page.height * i / 21
                for (x in intArrayOf(2, page.width - 3)) {
                    val color = page.getPixel(x.coerceIn(0, page.width - 1), y) or 0xFF000000.toInt()
                    seen[color] = (seen[color] ?: 0) + 1
                }
            }
            return seen.maxByOrNull { it.value }?.key ?: Color.WHITE
        }

        @WorkerThread
        private fun saveCover(folder: File, path: String, look: BookLook?) {
            // Forgotten, or another book has been opened, in the meantime
            if (readFacts(folder)?.optString(PATH) != path) return
            if (look == null) {
                log.error("no cover for the last book")
                lastCapture = null
                File(folder, COVER_FILE).delete()
                File(folder, ENDPAPER_FILE).delete()
                update(folder) {
                    listOf(DESK, GLOW, CLOTH, RIBBON, GROUND, ACCENT).forEach { remove(it) }
                    put(COVER_OF, path)
                }
                _tint.value = null
                return
            }
            val colors = look.colors
            val cover = createBitmap(COVER_WIDTH, COVER_HEIGHT)
            val canvas = Canvas(cover)
            canvas.drawBitmap(
                look.cover.asAndroidBitmap(), null, android.graphics.Rect(0, 0, COVER_WIDTH, COVER_HEIGHT), Paint(Paint.FILTER_BITMAP_FLAG)
            )
            drawHinge(canvas)
            write(folder, COVER_FILE, cover, Bitmap.CompressFormat.JPEG)
            write(folder, ENDPAPER_FILE, MarbledPaper.paint(colors.marble, colors.seed, 480, 682).asAndroidBitmap(), Bitmap.CompressFormat.PNG)
            update(folder) {
                put(COVER_OF, path)
                put(DESK, colors.ground(.5f, .085f))
                put(GLOW, colors.ground(.55f, .3f))
                put(CLOTH, colors.ground(.55f, .2f))
                put(RIBBON, colors.accent)
                put(GROUND, colors.ground)
                put(ACCENT, colors.accent)
            }
            _tint.value = BookTint(colors.ground, colors.accent)
        }

        /** The groove along the spine, so that a flat picture reads as a book. */
        private fun drawHinge(canvas: Canvas) {
            val width = COVER_WIDTH.toFloat()
            val paint = Paint()
            paint.shader = LinearGradient(
                0f, 0f, width, 0f,
                intArrayOf(0x57000000, 0x26FFFFFF, 0x05FFFFFF, 0x52000000, 0x1FFFFFFF, 0x00FFFFFF, 0x00000000, 0x30000000),
                floatArrayOf(0f, .018f, .045f, .058f, .072f, .1f, .97f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, width, COVER_HEIGHT.toFloat(), paint)
        }

        private fun update(folder: File, change: JSONObject.() -> Unit) {
            try {
                folder.mkdirs()
                val facts = (readFacts(folder) ?: JSONObject()).apply(change)
                val next = File(folder, "$FACTS_FILE.new")
                next.writeText(facts.toString())
                next.renameTo(File(folder, FACTS_FILE))
            } catch (e: Exception) {
                log.error("can't save the facts of the last book", e)
            }
        }

        private fun write(folder: File, name: String, bitmap: Bitmap, format: Bitmap.CompressFormat): Boolean = try {
            folder.mkdirs()
            val next = File(folder, "$name.new")
            next.outputStream().use { bitmap.compress(format, 88, it) }
            next.renameTo(File(folder, name))
        } catch (e: Exception) {
            log.error("can't save $name", e)
            false
        }
    }
}
