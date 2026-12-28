// Phase 0, throwaway code: one case of cases.txt, the same code on Android and on the desktop.
package phase0

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.PrintStream
import java.util.Properties
import java.util.zip.GZIPOutputStream
import java.security.MessageDigest
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.engine.CREngineNGBinding
import org.eu.nl.syu.yareader.engine.activeReaderEngine

/** Copies the pixels as they are: RGBA, 8 bits each, no gap at the end of a row */
fun interface PixelReader { fun read(b: Bitmap): ByteArray }

/** "name key=value ..." */
fun parseCase(line: String): Pair<String, Map<String, String>> {
    val p = line.trim().split(Regex(" +"))
    return p[0] to p.drop(1).associate { it.substringBefore('=') to it.substringAfter('=') }
}

fun runCase(line: String, books: File, context: Context, systemFonts: List<File>, pixels: PixelReader) = BackgroundThread.call {
    val (name, opt) = parseCase(line)
    Host.start(context, systemFonts)
    val out = PrintStream(File(Dirs.out, "$name.json"), "UTF-8")
    val path = File(books, "test.${opt.getValue("book")}").path
    out.use {
        if (opt["what"] == "strings") strings(path, out)
        else {
            val (w, h) = opt.getValue("size").split('x').map { it.toInt() }
            val d = Defaults(density = opt["density"]?.toFloat() ?: 1f, wide = opt["wide"] == "1", font = opt["font"]?.replace('_', ' ') ?: "Literata",
                fontSize = opt["fontsize"]?.toInt(), pages = opt["pages"]?.toInt() ?: 2)
            // No clock and battery in pictures
            val book = Book(w, h, d) { if ("pixels" in opt) setProperty("window.status.items.left", "") }
            check(book.open(path, styles = opt["styles"]?.toInt() ?: 1, fonts = opt["docfonts"]?.toInt() ?: 1,
                flags = opt["flags"]?.toInt() ?: CREngineNGBinding.BLOCK_RENDERING_FLAGS_WEB,
                dom = opt["dom"]?.toInt() ?: CREngineNGBinding.DOM_VERSION_CURRENT)) { "cannot open $path" }
            opt["pixels"]?.let { pages -> drawPages(name, book, pages.split(',').map { it.toInt() }, out, pixels) }
                ?: layoutDump(path, book, opt - setOf("lib"), out)
        }
    }
    check(!out.checkError())
}

private fun drawPages(name: String, book: Book, pages: List<Int>, out: PrintStream, pixels: PixelReader) {
    val b = Bitmap.createBitmap(book.width, book.height, Bitmap.Config.ARGB_8888)
    for (p in pages) {
        book.goPage(p); check(book.draw(b))
        val px = pixels.read(b)
        out.println("page $p ${MessageDigest.getInstance("SHA-256").digest(px).toHexString()}")
        GZIPOutputStream(File(Dirs.out, "$name-p$p.rgba.gz").outputStream()).use { it.write(px) }
    }
}

private fun String.codes() = codePoints().toArray().joinToString(" ") { "%04X".format(it) }

private fun strings(bookPath: String, out: PrintStream) {
    fun check(what: String, expected: String?, got: String?) =
        out.println((if (expected == got) "ok    " else "WRONG ") + what + if (expected == got) "" else " | expected ${expected?.codes()} | got ${got?.codes()}")
    val samples = linkedMapOf(
        "ASCII" to "abc", "Russian" to "Маяк", "emoji" to "a😀b", "emoji with skin tone" to "👍🏽", "last code point" to "x\uDBFF\uDFFDy",
        "math letters" to "𝔘𝔫𝔦", "U+0000 inside" to "a\u0000b", "U+0000 and emoji" to "a\u0000😀\u0000b", "U+0000 at the end" to "ab\u0000",
        "lone high surrogate" to "a\uD83Db", "lone low surrogate" to "a\uDE00b", "U+FFFF" to "a\uFFFFb"
    )
    val doc = activeReaderEngine.createDocument().also { it.createDocView(); it.createDefaultDocument("", "") }
    for ((name, s) in samples) {
        doc.applySettings(Properties().apply { setProperty("phase0.test", s) })
        check("setting, both directions: $name", s, Properties().also { doc.getSettings(it) }.getProperty("phase0.test"))
    }
    for ((name, s) in samples) check("hyphenate(en), both directions: $name", s, CREngineNGBinding.hyphenate("en", s)?.replace("\u00AD", ""))
    val b = Book(1080, 1920, Defaults())
    for ((name, s) in samples.filterKeys { "lone" !in it }) for (type in listOf("html", "txt")) {
        val f = File(Dirs.data, "sample.$type")
        f.writeText(if (type == "html") "<html><head><meta charset=\"utf-8\"/></head><body><p>Text [$s] end of the text.</p></body></html>" else "\uFEFFText [$s] end of the text.\n")
        val text = if (b.open(f.path)) b.doc.getPageText(1000) else "(does not open)"
        check("text of a page, $type: $name", "Text [$s] end of the text.", text?.trim())
        f.delete()
    }
    val book = Book(1080, 1920, Defaults()); check(book.open(bookPath))
    check("title of the book", "The Lighthouse 😀 Маяк", book.info.title)
    out.println("search for emoji and letters outside of the BMP: ${book.doc.findTextAll("👍🏽 𝔘𝔫𝔦", true, 10)?.size} found")
}
