// Phase 0, throwaway code: the tests without a window. First argument: what to do.
package phase0

import android.graphics.Bitmap
import java.io.File
import java.io.PrintStream
import java.util.Locale
import java.util.Properties
import kotlin.system.exitProcess
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.engine.CREngineNGBinding
import org.eu.nl.syu.yareader.engine.EngineFontFamily
import org.eu.nl.syu.yareader.engine.activeReaderEngine
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.eu.nl.syu.yareader.reader.Selection
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

fun main(args: Array<String>) {
    val command = args.firstOrNull() ?: error("no command")
    val opt = args.drop(1).filter { "=" in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
    if (System.getenv("PHASE0_DEBUG") != null) allowDebugger()
    val code = try {
        when (command) {
            "window" -> { windowMain(opt); 0 }
            "sharpness" -> { sharpnessMain(opt); 0 }
            "scene" -> { sceneMain(opt); 0 }
            "wrap" -> { wrapMain(opt); 0 }
            else -> BackgroundThread.call { onEngineThread(command, opt) }
        }
    } catch (e: Throwable) { e.printStackTrace(); 1 }
    if (System.getenv("PHASE0_FAST_EXIT") != null) {
        // Leaves without C's exit handlers: libGLX waits there for a lock that a thread of AWT may hold
        System.out.flush()
        val l = java.lang.foreign.Linker.nativeLinker()
        l.downcallHandle(l.defaultLookup().find("_exit").get(), java.lang.foreign.FunctionDescriptor.ofVoid(java.lang.foreign.ValueLayout.JAVA_INT)).invokeWithArguments(code)
    }
    exitProcess(code)
}

fun Bitmap.savePng(file: File) = file.writeBytes(SkiaPage.wrap(this).encodeToData(EncodedImageFormat.PNG)!!.bytes)

private fun size(opt: Map<String, String>, default: String = "1080x1920") =
    (opt["size"] ?: default).split('x').map { it.toInt() }

fun defaults(opt: Map<String, String>) = Defaults(
    density = opt["density"]?.toFloat() ?: 1f, fontScale = opt["fontscale"]?.toFloat() ?: 1f, wide = opt["wide"] == "1",
    font = opt["font"] ?: "Literata", fontSize = opt["fontsize"]?.toInt(), pages = opt["pages"]?.toInt() ?: 2
)

private fun onEngineThread(command: String, opt: Map<String, String>): Int {
    if (command == "fonts") return fonts(opt)
    // A new cache folder, or a book comes out of the cache of an earlier run
    val cache = File(opt["cachein"]?.let(::File) ?: Dirs.data, "phase0-cache-${ProcessHandle.current().pid()}")
    val extra = opt["fontdirs"]?.split(':')?.map(::File).orEmpty()
    Host.start(cache, extra)
    return try {
        when (command) {
            "info" -> info()
            "render" -> render(opt)
            "dump" -> dump(opt)
            "turns" -> turns(opt)
            "faults" -> faults(opt)
            "strings" -> strings(opt)
            "pixels" -> pixels(opt)
            "strspeed" -> stringSpeed(opt)
            "perdoc" -> perDocument(opt)
            "select" -> select(opt)
            "api" -> api(opt)
            "reopen" -> reopen(opt)
            else -> error("unknown command $command")
        }
    } finally { cache.deleteRecursively() }
}

private fun open(opt: Map<String, String>, w: Int, h: Int): Book {
    val book = Book(w, h, defaults(opt))
    check(book.open(opt.getValue("book"))) { "cannot open ${opt["book"]}" }
    return book
}

private fun info(): Int {
    println("java ${System.getProperty("java.vm.name")} ${System.getProperty("java.vm.version")}, locale ${Locale.getDefault()}")
    println("DOM version ${CREngineNGBinding.DOM_VERSION_CURRENT}")
    println("fonts: ${Host.binding.getFontFaceList().joinToString()}")
    println("monospace, en: ${Host.binding.getFontFaceListFiltered(EngineFontFamily.MONOSPACE, "en").joinToString()}")
    println("weights of Literata: ${CREngineNGBinding.getAvailableFontWeight("Literata").joinToString()}")
    return 0
}

private fun render(opt: Map<String, String>): Int {
    val (w, h) = size(opt)
    val (book, ms) = timed { open(opt, w, h) }
    val name = File(opt.getValue("book")).name
    println("$name opened in %.0f ms: %d pages, page mode %d, language %s, format %s, css %s, title %s"
        .format(Locale.ROOT, ms, book.pageCount, book.pageMode, book.info.language, book.info.format, book.cssAsked, book.info.title))
    book.toc().take(3).forEach { println("  toc: $it") }
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    for (p in (opt["show"] ?: "0,1,2").split(',').map { it.toInt() }) {
        book.goPage(p)
        val (ok, t) = timed { book.draw(bitmap) }
        val file = File(Dirs.out, "$name-${w}x$h${opt["tag"]?.let { "-$it" } ?: ""}-p$p.png")
        bitmap.savePng(file)
        println("  page $p drawn=$ok in %.1f ms -> ${file.name}".format(Locale.ROOT, t))
    }
    return 0
}

private fun dump(opt: Map<String, String>): Int {
    val (w, h) = size(opt)
    val book = open(opt, w, h)
    val out = opt["out"]?.let { PrintStream(it) } ?: System.out
    layoutDump(opt.getValue("book"), book, out)
    out.flush()
    return 0
}

/** 1,000 pages there and back, and the memory of the process */
private fun turns(opt: Map<String, String>): Int {
    val (w, h) = size(opt)
    val n = opt["n"]?.toInt() ?: 1000
    val book = open(opt, w, h)
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val count = book.pageCount
    val step = book.pageMode.coerceAtLeast(1)
    var page = 0; var forward = true
    fun turn(times: Int, go: MutableList<Double>, draw: MutableList<Double>) = repeat(times) {
        if (forward && page + step >= count) forward = false
        if (!forward && page - step < 0) forward = true
        page += if (forward) step else -step
        go += timed { check(book.goPage(page)) }.second
        draw += timed { check(book.draw(bitmap)) }.second
        check(book.doc.getPositionProps(null)!!.pageNo == page)
    }
    val warm = ArrayList<Double>()
    println("$count pages at ${w}x$h, page mode ${book.pageMode}, RSS after opening ${rssKb()} kB")
    turn(50, warm, warm)
    System.gc(); val before = rssKb()
    val go = ArrayList<Double>(n); val draw = ArrayList<Double>(n)
    for (part in 1..4) { turn(n / 4, go, draw); System.gc(); println("  after ${part * n / 4} turns: RSS ${rssKb()} kB (${rssKb() - before} more than after 50)") }
    println("  go to page: ${go.stats()}")
    println("  draw page:  ${draw.stats()}")
    println("  peak RSS ${rssKb("VmHWM")} kB")
    return 0
}

/** NullPointerException found by SIGSEGV, and StackOverflowError, with the engine working in between */
private fun faults(opt: Map<String, String>): Int {
    val book = open(opt, 1080, 1920)
    val bitmap = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
    // Rare enough that C2 leaves out the check and relies on the signal
    for (round in 1..5) {
        val (r, ms) = timed { Faults.nullPointers(4_000_000, 1_000_003) }
        println("round $round: ${r[0]} NullPointerExceptions of 3 caught in %.0f ms".format(Locale.ROOT, ms))
        check(r[0] == 3L)
        check(book.goPage(round) && book.draw(bitmap))
    }
    val many = Faults.nullPointers(200_000, 2)
    println("every second one null: ${many[0]} of 100000 caught"); check(many[0] == 100_000L)
    for (round in 1..3) {
        val d = Faults.stackOverflow()
        println("StackOverflowError on the engine thread caught at depth $d")
        check(d > 0); check(book.goPage(round) && book.draw(bitmap))
    }
    var other = -1
    Thread { other = Faults.stackOverflow() }.apply { start(); join() }
    println("StackOverflowError on another thread caught at depth $other"); check(other > 0)
    println("the engine still draws: ${book.goPage(3) && book.draw(bitmap)}")
    return 0
}

private fun String.codes() = codePoints().toArray().joinToString(" ") { "%04X".format(it) }

private fun strings(opt: Map<String, String>): Int {
    var bad = 0
    fun check(what: String, expected: String?, got: String?) {
        val ok = expected == got
        if (!ok) bad++
        println((if (ok) "ok    " else "WRONG ") + what + if (ok) "" else "\n        expected ${expected?.codes()}\n        got      ${got?.codes()}")
    }
    val samples = linkedMapOf(
        "ASCII" to "abc", "Russian" to "Маяк", "emoji" to "a😀b", "emoji with skin tone" to "👍🏽", "last code point" to "x\uDBFF\uDFFDy",
        "math letters" to "𝔘𝔫𝔦", "U+0000 inside" to "a\u0000b", "U+0000 and emoji" to "a\u0000😀\u0000b", "U+0000 at the end" to "ab\u0000",
        "lone high surrogate" to "a\uD83Db", "lone low surrogate" to "a\uDE00b", "U+FFFF" to "a\uFFFFb"
    )
    // Properties go through lString32 in both directions; the engine keeps those it does not know
    val doc = activeReaderEngine.createDocument().also { it.createDocView(); it.createDefaultDocument("", "") }
    for ((name, s) in samples) {
        doc.applySettings(Properties().apply { setProperty("phase0.test", s) })
        val back = Properties().also { doc.getSettings(it) }.getProperty("phase0.test")
        check("setting, both directions: $name", s, back)
    }
    for ((name, s) in samples) check("hyphenate(en), both directions: $name", s, CREngineNGBinding.hyphenate("en", s)?.replace("\u00AD", ""))
    val b = Book(1080, 1920, defaults(opt))
    for ((name, s) in samples.filterKeys { "lone" !in it }) for (type in listOf("html", "txt")) {
        val f = File(Dirs.data, "sample.$type")
        f.writeText(if (type == "html") "<html><head><meta charset=\"utf-8\"/></head><body><p>Text [$s] end of the text.</p></body></html>" else "\uFEFFText [$s] end of the text.\n")
        val text = if (b.open(f.path)) b.doc.getPageText(1000) else "(does not open)"
        check("text of a page, $type: $name", "Text [$s] end of the text.", text?.trim())
        f.delete()
    }
    val book = open(opt, 1080, 1920)
    check("title of the book", "The Lighthouse 😀 Маяк", book.info.title)
    val found = book.doc.findTextAll("👍🏽 𝔘𝔫𝔦", true, 10)
    println("search for emoji and letters outside of the BMP: ${found?.size} found"); if (found?.size != 1) bad++
    // Path with such characters
    val dir = File(Dirs.data, "Маяк 😀").apply { mkdirs() }
    val file = File(dir, "книга 𝔘.fb2").also { File(opt.getValue("book")).copyTo(it, true) }
    println("path with emoji opens: ${book.open(file.path)}, path back: ${file.path.endsWith(book.info.fileInfo.dirPath.orEmpty().substringAfterLast('/') + "/" + book.info.fileInfo.fileName)}  (${book.info.fileInfo.fileName})")
    dir.deleteRecursively()
    println("$bad wrong")
    return 0
}

/** What the app keeps for each book must survive applySettings, see 'ANDROID' in propsUpdateDefaults */
private fun perDocument(opt: Map<String, String>): Int {
    for ((name, styles, flags) in listOf(Triple("styles on, web", 1, 0x7FFFFFFF), Triple("styles off, web", 0, 0x7FFFFFFF), Triple("styles on, legacy", 1, 0))) {
        val book = Book(1080, 1920, defaults(opt))
        check(book.open(opt.getValue("book"), styles = styles, flags = flags))
        val s = book.engineSettings()
        println("$name: ${book.pageCount} pages, engine says styles=${s.getProperty("crengine.doc.embedded.styles.enabled")} flags=${s.getProperty("crengine.render.block.rendering.flags")} dpi=${s.getProperty("crengine.render.dpi")}")
        book.doc.recycle()
    }
    return 0
}

private fun select(opt: Map<String, String>): Int {
    val (w, h) = size(opt)
    val book = open(opt, w, h)
    book.goPage(3)
    val s = Selection()
    val (ok, ms) = timed { book.doc.selectText(w / 4, h / 4, w / 2, h / 3, true, s) }
    println("selected=$ok in %.2f ms: $s".format(Locale.ROOT, ms))
    val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); book.draw(b); b.savePng(File(Dirs.out, "selection.png"))
    return 0
}

/** Registering fonts, each in a process of its own: the engine's font manager is shared */
private fun fonts(opt: Map<String, String>): Int {
    val cache = File(Dirs.data, "cache-fonts")
    val (_, base) = timed { Host.start(cache) }
    println("engine start with the app's fonts: %.0f ms, faces: %d".format(Locale.ROOT, base, Host.binding.getFontFaceList().size))
    for (d in opt["fontdirs"]?.split(':').orEmpty()) {
        val rss = rssKb()
        val (_, ms) = timed { Host.binding.initFontsFromDir(d) }
        println("$d: %.0f ms, faces now %d, RSS +%d kB".format(Locale.ROOT, ms, Host.binding.getFontFaceList().size, rssKb() - rss))
        println("  a second time: %.0f ms".format(Locale.ROOT, timed { Host.binding.initFontsFromDir(d) }.second))
    }
    cache.deleteRecursively()
    return 0
}

private fun stringSpeed(opt: Map<String, String>): Int {
    val book = open(opt, 1080, 1920); book.goPage(3)
    val text = "Смотритель маяка пересчитывал проходящие корабли. ".repeat(20_000)
    val doc = activeReaderEngine.createDocument().also { it.createDocView(); it.createDefaultDocument("", "") }
    val props = Properties().apply { setProperty("phase0.test", text) }
    repeat(3) {
        val (_, ms) = timed { repeat(20) { doc.applySettings(props); doc.getSettings(Properties()) } }
        println("1,000,000 characters to the engine and back, 20 times: %.0f ms".format(Locale.ROOT, ms))
    }
    return 0
}

/** Hash of the pixels of many pages, and which decimal point C uses in this process */
private fun pixels(opt: Map<String, String>): Int {
    val (w, h) = size(opt)
    val linker = java.lang.foreign.Linker.nativeLinker()
    val p = java.lang.foreign.ValueLayout.ADDRESS
    val conv = linker.downcallHandle(linker.defaultLookup().find("localeconv").get(), java.lang.foreign.FunctionDescriptor.of(p)).invokeWithArguments() as java.lang.foreign.MemorySegment
    val point = conv.reinterpret(8).get(p, 0).reinterpret(8).getString(0)
    // No clock: it would change the picture
    val book = Book(w, h, defaults(opt)) {
        setProperty("window.status.items.left", "")
        setProperty("font.gamma", opt["gamma"] ?: "1.35")
    }
    check(book.open(opt.getValue("book")))
    val hash = java.security.MessageDigest.getInstance("SHA-256")
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val n = minOf(60, book.pageCount)
    for (i in 0 until n) { book.goPage(i); book.draw(bitmap); hash.update(bitmap.buffer!!.duplicate().clear()) }
    println("Java ${Locale.getDefault()}, C decimal point '$point', gamma ${book.engineSettings().getProperty("font.gamma")}, $n of ${book.pageCount} pages: ${hash.digest().toHexString().take(24)}")
    return 0
}

/** So that gdb can look at a process that hangs (kernel.yama.ptrace_scope = 1) */
private fun allowDebugger() {
    val l = java.lang.foreign.Linker.nativeLinker(); val n = java.lang.foreign.ValueLayout.JAVA_LONG; val i = java.lang.foreign.ValueLayout.JAVA_INT
    l.downcallHandle(l.defaultLookup().find("prctl").get(), java.lang.foreign.FunctionDescriptor.of(i, i, n, n, n, n), java.lang.foreign.Linker.Option.firstVariadicArg(1))
        .invokeWithArguments(0x59616d61, -1L, 0L, 0L, 0L)
}

/** The other calls where C++ makes Java objects or bitmaps */
private fun api(opt: Map<String, String>): Int {
    val path = opt.getValue("book"); val e = Host.binding
    e.getBookInfo(path)!!.let { println("getBookInfo: ${it.title} / ${it.authors} / ${it.language} / ${it.format} / ${it.fileInfo.size} bytes / ${it.fileInfo.fingerprint?.take(20)}") }
    val cover = e.getBookCoverData(path); println("cover data: ${cover?.size} bytes")
    for ((n, c) in listOf("picture" to cover, "drawn" to null)) e.drawBookCover(c, 300, 400, true, "Literata", "The Lighthouse \uD83D\uDE00", "Test Author", null, 0, 32)!!.let {
        it.savePng(File(Dirs.out, "cover-$n.png")); println("cover $n: ${it.width}x${it.height}") }
    if (path.endsWith("epub")) println("archive items: ${CREngineNGBinding.getArchiveItems(path).size}")
    val book = open(opt, 1080, 1920); val d = book.doc
    println("images in the book: ${d.getDocumentImages()?.joinToString { "${it.width}x${it.height}" }}")
    // The first page with a picture
    val page = (0 until book.pageCount).first { book.goPage(it); d.getPositionProps(null, true)!!.imageCount > 0 }
    val b = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888); book.draw(b)
    val cache = org.eu.nl.syu.yareader.image.PageImageCache()
    var hit: Pair<Int, Int>? = null
    for (y in 100 until 1900 step 50) if (hit == null && d.getEmbeddedImage(540, y, cache, 32)) hit = 540 to y
    println("embedded image on page $page at $hit: ${cache.bitmap?.width}x${cache.bitmap?.height}"); cache.bitmap?.savePng(File(Dirs.out, "embedded.png"))
    book.goPage(3)
    val s = Selection()
    d.processCommand(ReaderCommand.DCMD_SELECT_FIRST_SENTENCE, 0)
    repeat(3) { d.getSelection(s); println("sentence: ${s.text}"); d.processCommand(ReaderCommand.DCMD_SELECT_NEXT_SENTENCE, 0) }
    d.getSelection(s)
    book.info.also { println("bookmarks: ${it.bookmarkCount}"); d.setBookmarks(it) }
    d.goToPosition(s.startXPtr!!, false); println("go to ${s.startXPtr}: page ${d.getPositionProps(null)!!.pageNo}, bookmark ${d.getCurrentPageBookmark()!!.startPos}")
    val found = d.findTextAll("geographers", false, 5000)!!; println("found ${found.size}, select the last: ${d.selectSearchResult(found.last())}, page ${d.getPositionProps(null)!!.pageNo}")
    println("save to cache: ${timed { d.updateCache(10_000) }}")
    println("DPI of the system: ${try { ProcessBuilder("xrdb", "-query").start().inputReader().readLines().filter { "dpi" in it } } catch (x: Exception) { x.message }}")
    d.recycle(); return 0
}

/** Opens the same book again and again while the first one stays open: where does the time go? */
private fun reopen(opt: Map<String, String>): Int {
    val (w, h) = size(opt, "1920x1080")
    val (first, ms) = timed { open(opt, w, h) }
    println("first: %.0f ms, %d pages".format(Locale.ROOT, ms, first.pageCount))
    repeat(4) {
        val b = Book(w, h, defaults(opt))
        val (_, load) = timed { check(b.open(opt.getValue("book"))) }
        val (r, save) = timed { b.doc.updateCache(30_000) }
        val (_, close) = timed { b.doc.recycle() }
        println("again: open %.0f ms, save to cache %.0f ms ($r), close %.0f ms".format(Locale.ROOT, load, save, close))
    }
    return 0
}
