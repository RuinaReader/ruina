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

package org.eu.nl.syu.yareader.ui.components.book

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.ui.screens.library.bookCoverFallbackBackgroundArgb
import kotlin.coroutines.resume
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** How a book looks from outside: its cover, and the page edges and colours made from it. */
@Immutable
internal class BookLook(val cover: ImageBitmap, val edge: ImageBitmap, val colors: BookColors) {
    val aspectRatio: Float
        get() = (cover.width / cover.height.toFloat()).coerceIn(MIN_RATIO, .82f)

    companion object {
        const val MIN_RATIO = .56f
    }
}

/** Covers come from [BookCoverManager], which keeps the bitmaps; this adds what is made from them. */
internal object BookLooks {
    private class Extras(val isBound: Boolean, val edge: ImageBitmap, val colors: BookColors)

    // A few kilobytes for each book; working them out costs more than keeping them
    private val extras = LruCache<String, Extras>(600)
    private val ready = object : LruCache<String, BookLook>(READY_KILOBYTES) {
        override fun sizeOf(key: String, value: BookLook) = (value.cover.asAndroidBitmap().byteCount / 1024).coerceAtLeast(1)
    }

    // While the shelf is scrolled the other cores are needed for scrolling
    private val worker = Dispatchers.Default.limitedParallelism(1)

    fun clear() {
        extras.evictAll()
        ready.evictAll()
    }

    private fun key(book: BookInfo) =
        "${book.id ?: 0}|${book.fileInfo.pathNameWA ?: book.fileInfo.fileName}|${book.fileInfo.modificationTime}|${book.title}"

    fun cached(book: BookInfo, width: Int): BookLook? = ready.get("${key(book)}|$width")

    suspend fun load(context: Context, book: BookInfo, covers: BookCoverManager, width: Int): BookLook? {
        cached(book, width)?.let { return it }
        if (book.fileInfo.pathNameWA == null) return null
        val height = width * 3 / 2
        val bitmap = suspendCancellableCoroutine { waiting ->
            covers.getBookCoverDrawable(book, width, height, object : BookCoverManager.BookCoverDrawableResultCallback {
                override fun onResult(drawable: Drawable?) {
                    if (waiting.isActive) waiting.resume((drawable as? BitmapDrawable)?.bitmap ?: drawable?.let { draw(it, width, height) })
                }
            })
        }
        return withContext(worker) {
            val known = extras.get(key(book))
            val isBound = known?.isBound
                ?: (bitmap == null || ClothBinding.isPlaceholder(bitmap, bookCoverFallbackBackgroundArgb(book)))
            val cover = if (isBound) binding(context, book, width, height) else bitmap ?: return@withContext null
            val more = known ?: BookColors.of(cover).let { colors ->
                Extras(isBound, MarbledPaper.paint(colors.marble, colors.seed, EDGE_WIDTH, EDGE_HEIGHT).asImageBitmap(), colors)
            }.also { extras.put(key(book), it) }
            BookLook(cover.asImageBitmap(), more.edge, more.colors).also { ready.put("${key(book)}|$width", it) }
        }
    }

    fun cachedPicture(key: String, width: Int): BookLook? = ready.get("$key|$width")

    /** A picture that is no cover of a book, bound like one. [key] has to change with the picture. */
    suspend fun loadPicture(key: String, width: Int, read: suspend () -> ByteArray?): BookLook? {
        cachedPicture(key, width)?.let { return it }
        val data = read() ?: return null
        return withContext(worker) {
            val cover = decode(data, width) ?: return@withContext null
            val colors = BookColors.of(cover)
            val edge = MarbledPaper.paint(colors.marble, colors.seed, EDGE_WIDTH, EDGE_HEIGHT)
            BookLook(cover.asImageBitmap(), edge.asImageBitmap(), colors).also { ready.put("$key|$width", it) }
        }
    }

    private fun decode(data: ByteArray, width: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
        if (options.outWidth <= 0) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (options.outWidth / (options.inSampleSize * 2) >= width) options.inSampleSize *= 2
        val picture = BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: return null
        return Bitmap.createScaledBitmap(picture, width, (width * picture.height / picture.width).coerceAtLeast(1), true)
    }

    /** A plain binding with the title on it, for when there is no time to look for the cover. */
    suspend fun bound(context: Context, book: BookInfo, width: Int): BookLook = withContext(Dispatchers.Default) {
        val cover = binding(context, book, width, width * 3 / 2)
        val colors = BookColors.of(cover)
        val edge = MarbledPaper.paint(colors.marble, colors.seed, EDGE_WIDTH, EDGE_HEIGHT)
        BookLook(cover.asImageBitmap(), edge.asImageBitmap(), colors)
    }

    private fun draw(drawable: Drawable, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(android.graphics.Canvas(bitmap))
        return bitmap
    }

    private fun binding(context: Context, book: BookInfo, width: Int, height: Int) = ClothBinding.paint(
        context, book.title?.ifBlank { null } ?: book.fileInfo.fileName?.substringBeforeLast('.') ?: "?",
        book.authorsToString(", ").trim(), width, height
    )

    private const val READY_KILOBYTES = 24 * 1024

    // It is drawn a few pixels wide
    private const val EDGE_WIDTH = 12
    private const val EDGE_HEIGHT = 170
}

@Composable
internal fun rememberBookLook(book: BookInfo, covers: BookCoverManager?, widthPx: Int): State<BookLook?> {
    val context = LocalContext.current.applicationContext
    return produceState(BookLooks.cached(book, widthPx), book.id, book.fileInfo.pathNameWA, book.title, covers, widthPx) {
        value = BookLooks.cached(book, widthPx) ?: covers?.let { BookLooks.load(context, book, it, widthPx) }
    }
}

/** Many books only fly past while the shelf is scrolled: their covers don't have to be loaded. */
internal const val COVER_DELAY = 70L

/** The covers that are on screen now, so that a book can be picked up from its place. */
internal object BookPlaces {
    private val places = HashSet<BookPlaceNode>()

    fun add(place: BookPlaceNode) {
        places.add(place)
    }

    fun remove(place: BookPlaceNode) {
        places.remove(place)
    }

    /** The cover of the book and its bounds in the window; null if it isn't on display. */
    fun find(book: BookInfo): Pair<BookLook, Rect>? {
        val place = places.lastOrNull { it.bookId != null && it.bookId == book.id && it.look() != null } ?: return null
        val look = place.look() ?: return null
        val coordinates = place.requireLayoutCoordinates()
        val bounds = coordinates.boundsInWindow()
        if (bounds.width < 8f || bounds.height < 8f) return null
        val shelf = place.shelfRatio ?: return look to bounds
        // The tile of a shelf: the cover stands on a line, with its title below
        val top = coordinates.positionInWindow()
        val width = coordinates.size.width.toFloat()
        val ground = top.y + width / shelf
        return look to Rect(top.x, ground - width / look.aspectRatio, top.x + width, ground)
    }
}

/** Says that the cover of this book is here, for as long as it is. It costs nothing while scrolling. */
internal fun Modifier.bookPlace(book: BookInfo, look: BookLook?): Modifier =
    this then BookPlaceElement(book.id, look, null, null)

/** The same for a tile of the shelf, where the cover may still have to be loaded. */
internal fun Modifier.bookPlace(book: BookInfo, cover: ShelfCover, shelfRatio: Float): Modifier =
    this then BookPlaceElement(book.id, null, cover, shelfRatio)

private data class BookPlaceElement(
    val bookId: Long?,
    val look: BookLook?,
    val cover: ShelfCover?,
    val shelfRatio: Float?
) : ModifierNodeElement<BookPlaceNode>() {
    override fun create() = BookPlaceNode(bookId, look, cover, shelfRatio)

    override fun update(node: BookPlaceNode) {
        node.bookId = bookId
        node.look = look
        node.cover = cover
        node.shelfRatio = shelfRatio
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "bookPlace"
    }
}

internal class BookPlaceNode(
    var bookId: Long?,
    var look: BookLook?,
    var cover: ShelfCover?,
    var shelfRatio: Float?
) : Modifier.Node() {
    fun look(): BookLook? = look ?: cover?.look

    override fun onAttach() = BookPlaces.add(this)
    override fun onDetach() = BookPlaces.remove(this)
}

/** The part of a book that has been read, 0..1; null when it was never opened. */
internal val BookInfo.readFraction: Float?
    get() = lastPosition?.percent?.let { (it / 10000f).coerceIn(0f, 1f) }

/**
 * A book lying with its cover up. The ribbon hangs further down the further it has been read.
 * The room it takes has the proportions of the cover, so books of one width differ in height.
 */
@Composable
internal fun FlatBook(
    look: BookLook?,
    readFraction: Float?,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    missing: MissingMark? = null,
    lock: LockMark? = null
) {
    val shown = remember { Animatable(if (look == null) 0f else 1f) }
    LaunchedEffect(look != null) { if (look != null) shown.animateTo(1f, tween(220)) }
    val blank = MaterialTheme.colorScheme.surfaceContainerHigh
    val mark = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(look?.aspectRatio ?: (2f / 3f))
            .then(if (lock == null) Modifier else Modifier.semantics { stateDescription = lock.description })
            .drawWithCache {
                val edge = 4.dp.toPx()
                val cover = Size(size.width - edge, size.height - edge)
                val hinge = hingeBrush(cover.width)
                val shade = Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = .34f), Color.Transparent), startY = size.height, endY = size.height + 12.dp.toPx()
                )
                val ribbon = Path()
                onDrawBehind {
                    drawRect(shade, Offset(3.dp.toPx(), size.height), Size(size.width - 5.dp.toPx(), 12.dp.toPx()))
                    if (shown.value < 1f) drawRect(blank, size = cover)
                    if (look == null) return@onDrawBehind
                    val alpha = shown.value * if (missing == null) 1f else MISSING_COVER_ALPHA
                    if (missing != null) drawRect(blank, size = cover)
                    drawBoards(look, cover, edge, alpha)
                    drawImage(
                        look.cover, dstOffset = IntOffset.Zero,
                        dstSize = IntSize(cover.width.roundToInt(), cover.height.roundToInt()), alpha = alpha
                    )
                    drawRect(hinge, size = cover, alpha = alpha)
                    if (readFraction != null) drawRibbon(ribbon, cover, readFraction, Color(look.colors.accent), alpha)
                    missing?.draw(this, Offset(cover.width / 2, cover.height / 2), cover.width * .24f)
                    lock?.draw(this, Offset.Zero, cover.width)
                    if (selected) drawRect(mark.copy(alpha = .42f), size = cover)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
    }
}

/** The back cover and the sprayed edges of the pages, seen past the front cover. */
internal fun DrawScope.drawBoards(look: BookLook, cover: Size, edge: Float, alpha: Float) {
    val board = Color(look.colors.board)
    drawRect(board, Offset(edge, edge), cover, alpha = alpha)
    val pages = (edge * .8f).roundToInt().coerceAtLeast(1)
    drawImage(
        look.edge, dstOffset = IntOffset(cover.width.roundToInt(), (edge * .9f).roundToInt()),
        dstSize = IntSize(pages, (cover.height - edge * .4f).roundToInt()), alpha = alpha
    )
    drawImage(
        look.edge, srcSize = IntSize(look.edge.width, look.edge.height / 2),
        dstOffset = IntOffset((edge * .9f).roundToInt(), cover.height.roundToInt()),
        dstSize = IntSize((cover.width - edge * .4f).roundToInt(), pages), alpha = alpha
    )
}

/** How wide the user wants the bookmarks, compared to what they are normally. */
internal var ribbonScale by mutableFloatStateOf(1f)

internal fun DrawScope.drawRibbon(path: Path, cover: Size, read: Float, color: Color, alpha: Float) {
    val width = (cover.width * .075f).coerceIn(6.dp.toPx(), 16.dp.toPx()) * ribbonScale
    val left = cover.width - width * 1.9f
    val top = -4.dp.toPx()
    val length = top + 4.dp.toPx() + width * .9f + (cover.height - width * 1.6f) * read
    path.rewind()
    path.moveTo(left, top)
    path.lineTo(left + width, top)
    path.lineTo(left + width, length + width * .55f)
    path.lineTo(left + width / 2, length)
    path.lineTo(left, length + width * .55f)
    path.close()
    // Its shadow on the cover, then the ribbon, brighter along one side
    drawRect(Color.Black, Offset(left + width, 0f), Size(2.dp.toPx(), length + width * .3f), alpha = .22f * alpha)
    drawPath(path, color, alpha = alpha)
    drawRect(Color.White, Offset(left, top), Size(width * .22f, length - top), alpha = .16f * alpha)
}

/** The groove along the spine: it makes a picture into a cover. */
internal fun hingeBrush(width: Float) = Brush.horizontalGradient(
    0f to Color.Black.copy(alpha = .3f), .018f to Color.White.copy(alpha = .16f), .045f to Color.White.copy(alpha = .03f),
    .06f to Color.Black.copy(alpha = .3f), .078f to Color.White.copy(alpha = .13f), .11f to Color.Transparent,
    .97f to Color.Transparent, 1f to Color.Black.copy(alpha = .18f), startX = 0f, endX = width
)

/**
 * A book standing at an angle, with the edges of its pages in view.
 *
 * @param angle how far it is turned away, in degrees; 0 shows only the cover. Only read for drawing.
 */
@Composable
internal fun StandingBook(look: BookLook?, readFraction: Float?, angle: () -> Float, modifier: Modifier = Modifier) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(look != null) { if (look != null) appear.animateTo(1f, tween(480)) }
    Box(
        modifier = modifier
            .aspectRatio((look?.aspectRatio ?: (2f / 3f)) * 1.06f)
            .graphicsLayer {
                transformOrigin = TransformOrigin(.5f, 1f)
                alpha = appear.value
            }
            .drawWithCache {
                val matrix = Matrix()
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                val sidePaint = Paint().apply { color = 0x38000000 }
                val hinge = hingeBrush(1000f)
                val ribbon = Path()
                onDrawBehind {
                    if (look == null) return@onDrawBehind
                    val shown = appear.value
                    val box = StandingBox(size, angle() * shown)
                    val cover = Size(1000f, 1000f / look.aspectRatio)
                    drawIntoCanvas { canvas ->
                        val native = canvas.nativeCanvas
                        // The side
                        native.save()
                        matrix.setPolyToPoly(rectangle(look.edge.width.toFloat(), look.edge.height.toFloat()), 0, box.side, 0, 4)
                        native.concat(matrix)
                        native.drawBitmap(look.edge.asAndroidBitmap(), 0f, 0f, paint)
                        native.drawRect(0f, 0f, look.edge.width.toFloat(), look.edge.height.toFloat(), sidePaint)
                        native.restore()
                    }
                    drawIntoCanvas { canvas ->
                        canvas.save()
                        matrix.setPolyToPoly(rectangle(cover.width, cover.height), 0, box.front, 0, 4)
                        canvas.nativeCanvas.concat(matrix)
                    }
                    drawImage(look.cover, dstSize = IntSize(cover.width.roundToInt(), cover.height.roundToInt()))
                    drawRect(hinge, size = cover)
                    drawRect(Color.White, size = cover, alpha = .05f * shown)
                    if (readFraction != null) drawWideRibbon(ribbon, cover, readFraction, Color(look.colors.accent))
                    drawIntoCanvas { it.restore() }
                }
            }
    )
}

private fun DrawScope.drawWideRibbon(path: Path, cover: Size, read: Float, color: Color) {
    val width = 74f * ribbonScale
    val left = cover.width - width * 1.9f
    val length = width + (cover.height - width * 1.7f) * read
    path.rewind()
    path.moveTo(left, -24f)
    path.lineTo(left + width, -24f)
    path.lineTo(left + width, length + width * .5f)
    path.lineTo(left + width / 2, length)
    path.lineTo(left, length + width * .5f)
    path.close()
    drawRect(Color.Black, Offset(left + width, 0f), Size(12f, length + 20f), alpha = .22f)
    drawPath(path, color)
    drawRect(Color.White, Offset(left, -24f), Size(width * .2f, length + 24f), alpha = .16f)
}

private fun rectangle(width: Float, height: Float) = floatArrayOf(0f, 0f, width, 0f, width, height, 0f, height)

/** Where the corners of a standing book are on screen: x and y, clockwise from the top left. */
private class StandingBox(size: Size, degrees: Float) {
    val front: FloatArray
    val side: FloatArray

    init {
        val angle = Math.toRadians(degrees.toDouble()).toFloat()
        val thickness = size.width * .15f
        val width = size.width / 1.06f
        val height = size.height * .96f
        val eye = size.height * 3.4f
        val near = width * cos(angle)
        val far = near + thickness * sin(angle)
        fun corner(x: Float, depth: Float, y: Float): Pair<Float, Float> {
            val scale = eye / (eye + depth)
            return size.width / 2 + (x - far / 2) * scale to size.height / 2 + (y - height / 2) * scale
        }
        val left = width * sin(angle)
        val back = thickness * cos(angle)
        front = flat(corner(0f, left, 0f), corner(near, 0f, 0f), corner(near, 0f, height), corner(0f, left, height))
        side = flat(corner(near, 0f, 0f), corner(far, back, 0f), corner(far, back, height), corner(near, 0f, height))
    }

    private fun flat(vararg corners: Pair<Float, Float>) =
        FloatArray(8) { i -> if (i % 2 == 0) corners[i / 2].first else corners[i / 2].second }
}
