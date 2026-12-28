// Phase 0, throwaway code: the layout of a book as text, one JSON object per line.
package phase0

import java.io.File
import java.io.PrintStream
import java.security.MessageDigest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.eu.nl.syu.yareader.engine.CREngineNGBinding

private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).toHexString()

private fun obj(vararg p: Pair<String, Any?>) = JsonObject(p.associate { (k, v) ->
    k to when (v) {
        null -> JsonNull
        is JsonElement -> v
        is Number -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        else -> JsonPrimitive(v.toString())
    }
}).toString()

/** Not a surrogate pair cut in two */
private fun String.first40() = codePoints().limit(40).toArray().let { String(it, 0, it.size) }
private fun String.last40() = codePoints().toArray().let { val n = minOf(40, it.size); String(it, it.size - n, n) }

fun layoutDump(path: String, book: Book, asked: Map<String, String>, out: PrintStream) {
    val all = MessageDigest.getInstance("SHA-256")
    val positions = MessageDigest.getInstance("SHA-256")
    val count = book.pageCount
    val step = book.pageMode.coerceAtLeast(1)
    val lines = ArrayList<String>()
    for (page in 0 until count step step) {
        book.goPage(page)
        val text = book.doc.getPageText(1_000_000).orEmpty()
        val start = book.doc.getCurrentPageBookmark()?.startPos
        val ext = book.doc.getPositionProps(null, true)!!
        check(ext.pageNo == page) { "asked for page $page, got ${ext.pageNo}" }
        val bytes = text.toByteArray()
        all.update(bytes); all.update(0)
        positions.update("$start\n".toByteArray())
        lines += obj(
            "page" to page, "start" to start, "y" to ext.y, "chars" to ext.charCount, "images" to ext.imageCount,
            "first" to text.first40(), "last" to text.last40(), "sha256" to sha(bytes), "text" to text
        )
    }
    val p = book.doc.getPositionProps(null)!!
    val settings = book.engineSettings()
    out.println(obj(
        "document" to File(path).name, "fileSha256" to sha(File(path).readBytes()),
        "width" to book.width, "height" to book.height, "density" to book.defaults.density, "fontScale" to book.defaults.fontScale,
        "pageCount" to count, "pagesAtOnce" to step, "fullHeight" to p.fullHeight,
        "language" to book.info.language, "format" to book.info.format.name, "css" to book.cssAsked,
        "domVersionCurrent" to CREngineNGBinding.DOM_VERSION_CURRENT, "asked" to JsonObject(asked.toSortedMap().mapValues { JsonPrimitive(it.value) }),
        "toc" to JsonPrimitive(book.toc().joinToString("\n") { "${it.level}|${it.page}|${it.percent}|${it.path}|${it.name}" }),
        "tocItems" to book.toc().size, "textSha256" to all.digest().toHexString(), "positionsSha256" to positions.digest().toHexString(),
        "fonts" to Host.binding.getFontFaceList().sorted().joinToString("; "),
        "settings" to JsonObject(settings.stringPropertyNames().sorted().associateWith { JsonPrimitive(settings.getProperty(it)) })
    ))
    lines.forEach(out::println)
}
