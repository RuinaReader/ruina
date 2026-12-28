// Phase 0, throwaway code: a page in native memory as an image of Skia.
package phase0

import android.graphics.Bitmap
import java.lang.foreign.MemorySegment
import java.util.Locale
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Pixmap
import org.jetbrains.skia.impl.Managed

/** Skiko asks who owns the memory; the address is not freed by it */
private class Memory(address: Long) : Managed(address, 0, managed = false)

object SkiaPage {
    private fun info(b: Bitmap) = ImageInfo(b.width, b.height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE, ColorSpace.sRGB)

    private fun data(b: Bitmap): Data {
        val segment = MemorySegment.ofBuffer(b.buffer!!)
        // Skia keeps no reference to the buffer: whoever draws must keep [b] as long as the image
        return Data.makeWithoutCopy(segment.address(), b.stride * b.height, Memory(segment.address()))
    }

    /** Skia reads the memory of [b]: it must stay, and must not change, as long as the image is used. */
    fun wrap(b: Bitmap): Image = data(b).use { Image.makeRaster(info(b), it, b.stride) }

    /** By its name and documentation a copy, see the test in [wrapMain] */
    fun pixmap(b: Bitmap): Image = data(b).use { d -> Pixmap.make(info(b), d, b.stride).use { Image.makeFromPixmap(it) } }

    /** Skia gets memory of its own. */
    fun copy(b: Bitmap): Image = org.jetbrains.skia.Bitmap().use { own ->
        check(own.allocPixels(info(b)))
        wrap(b).use { check(it.readPixels(own)) }
        own.setImmutable()
        Image.makeFromBitmap(own)
    }
}

private fun sharesMemory(make: (Bitmap) -> Image): Boolean {
    val b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    fun red(i: Image) = org.jetbrains.skia.Bitmap().use { to ->
        check(to.allocPixels(ImageInfo(64, 64, ColorType.RGBA_8888, ColorAlphaType.OPAQUE, ColorSpace.sRGB)))
        check(i.readPixels(to)); to.readPixels()!![5 * 64 * 4 + 20].toInt()
    }
    b.buffer!!.put(5 * 64 * 4 + 20, 10)
    val image = make(b)
    check(red(image) == 10) { "red is ${red(image)}" }
    b.buffer!!.put(5 * 64 * 4 + 20, 99)
    return red(image) == 99
}

/** Time to draw a page, and to hand it to Skia */
fun wrapMain(opt: Map<String, String>) {
    println("an image still shows later changes of the memory (= no copy): Image.makeRaster(Data) ${sharesMemory(SkiaPage::wrap)}, " +
        "Image.makeFromPixmap ${sharesMemory(SkiaPage::pixmap)}, copy ${sharesMemory(SkiaPage::copy)}")
    for (size in listOf(1920 to 1080, 1080 to 1920, 2560 to 1600)) {
        val (w, h) = size
        val book = BackgroundThread.call {
            if (size.first == 1920) Host.start()
            Book(w, h, defaults(opt)).also { check(it.open(opt.getValue("book"))) }
        }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val go = ArrayList<Double>(); val draw = ArrayList<Double>(); val wrap = ArrayList<Double>(); val copy = ArrayList<Double>()
        BackgroundThread.call {
            val step = book.pageMode.coerceAtLeast(1)
            for (i in 0 until 250) {
                go += timed { book.goPage((i + 1) * step % (book.pageCount - 2)) }.second
                draw += timed { check(book.draw(b)) }.second
                wrap += timed { SkiaPage.wrap(b).close() }.second
                copy += timed { SkiaPage.copy(b).close() }.second
            }
        }
        println("${w}x$h, page mode ${BackgroundThread.call { book.pageMode }}, first 50 left out")
        listOf("go to page" to go, "draw page" to draw, "wrap (no copy)" to wrap, "copy" to copy)
            .forEach { (n, l) -> println("  %-15s ".format(Locale.ROOT, n) + l.drop(50).stats()) }
        BackgroundThread.call { book.doc.recycle() }
    }
}
