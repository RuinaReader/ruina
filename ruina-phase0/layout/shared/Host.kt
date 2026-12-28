// Phase 0, throwaway code: what ReaderView does with the engine, without Android.
package phase0

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.Insets
import java.io.File
import java.util.Properties
import kotlin.math.abs
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.engine.CREngineNGBinding
import org.eu.nl.syu.yareader.engine.DocViewCallback
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.engine.activeReaderEngine
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.reader.ReaderCommand

/** Folders come from scripts/run.sh */
object Dirs {
    val data = File(System.getProperty("ruina.data")!!).also { it.mkdirs() }
    val out = File(System.getProperty("ruina.out")!!).also { it.mkdirs() }
    val raw = File(System.getProperty("ruina.raw")!!)
}

fun rssKb(what: String = "VmRSS"): Long =
    File("/proc/self/status").useLines { l -> l.first { it.startsWith("$what:") }.filter { it.isDigit() }.toLong() }

inline fun <T> timed(block: () -> T): Pair<T, Double> {
    val t = System.nanoTime(); val r = block(); return r to (System.nanoTime() - t) / 1e6
}

fun List<Double>.stats(): String = sorted().let { s ->
    fun p(q: Double) = s[((s.size - 1) * q).roundToInt()]
    "median %.2f  p95 %.2f  p99 %.2f  max %.2f ms (n=%d)".format(java.util.Locale.ROOT, p(.5), p(.95), p(.99), s.last(), s.size)
}

/** The engine for the whole process. All functions on the engine thread. */
object Host {
    lateinit var binding: CREngineNGBinding

    /** [context]: files folder with fonts, and an empty cache folder. [systemFonts]: folders that are read before the app's fonts, as /system/fonts is on Android */
    fun start(context: Context, systemFonts: List<File> = emptyList()) {
        binding = activeReaderEngine.createEngine() as CREngineNGBinding
        for (d in systemFonts) binding.initFontsFromDir(d)
        binding.setupEngineData(context, emptyList())
    }
}

/** The defaults of the app on a new device: ReadingDefaults, StatusBarLayout and SettingsManager, see REPORT.md. */
data class Defaults(
    val density: Float = 1f,
    val fontScale: Float = 1f,
    val wide: Boolean = false,
    val font: String = "Literata",
    /** null: the engine decides, as on Android */
    val fontSize: Int? = null,
    val pages: Int = 2
) {
    private val margins = listOf(0, 1, 2, 3, 4, 5, 8, 9, 10, 11, 12, 13, 14, 15, 16, 20, 25, 30, 40, 50, 60, 80, 100, 130, 150, 200)
    private fun nearest(px: Int) = margins.minBy { abs(it - px) }

    fun properties() = Properties().apply {
        val side = nearest(((if (wide) 40 else 20) * density).roundToInt())
        val top = nearest((side * .6f).roundToInt())
        fun set(k: String, v: Any) = setProperty(k, v.toString())
        set("font.face.default", font)
        fontSize?.let { set("crengine.font.size", it) }
        set("crengine.page.header.font.face", "Literata")
        set("crengine.page.header.font.size", (13f * density * fontScale).roundToInt())
        set("crengine.page.margin.left", side); set("crengine.page.margin.right", side)
        set("crengine.page.margin.top", top); set("crengine.page.margin.bottom", top)
        set("crengine.textlang.embedded.langs.enabled", 1)
        set("crengine.style.space.condensing.percent", 75)
        set("crengine.style.max.added.letter.spacing.percent", 3)
        set("window.status.items.left", "clock,battery")
        set("window.status.items.center", "title")
        set("window.status.items.right", "page")
        set("window.landscape.pages", pages)
        set("crengine.page.view.mode", 1)
        set("crengine.footnotes", 1)
        set("crengine.highlight.bookmarks", 1)
        set("crengine.font.fallback.faces", "Noto Color Emoji; Droid Sans Fallback; Noto Sans CJK SC; Noto Sans Arabic UI; Noto Sans Devanagari UI; FreeSans; FreeSerif; Noto Serif; Noto Sans; Arial Unicode MS")
        set("crengine.generic.serif.font.face", font)
        set("window.status.chapter.left.format", "%d left")
    }
}

/** One open book. All functions on the engine thread. */
class Book(val width: Int, val height: Int, val defaults: Defaults, private val change: Properties.() -> Unit = {}) {
    val doc: EngineDocument = activeReaderEngine.createDocument()
    var info = BookInfo()
    var cssAsked: String? = null

    private fun props(language: String?) = defaults.properties().apply {
        language?.let { setProperty("crengine.textlang.main.lang", it) }
        change()
    }

    init {
        doc.createDocView()
        doc.createDefaultDocument("", "")
        doc.applySettings(props(null))
        doc.applyPageInsets(Insets.NONE, false)
        doc.setDocViewCallback(callback())
    }

    /** [styles], [fonts], [flags]: what the app keeps for each book */
    fun open(path: String, styles: Int = 1, fonts: Int = 1, flags: Int = CREngineNGBinding.BLOCK_RENDERING_FLAGS_WEB,
             dom: Int = CREngineNGBinding.DOM_VERSION_CURRENT): Boolean {
        doc.processCommand(ReaderCommand.DCMD_CLOSE_BOOK, 0)
        doc.resize(width, height)
        doc.processCommand(ReaderCommand.DCMD_SET_INTERNAL_STYLES, styles)
        doc.processCommand(ReaderCommand.DCMD_SET_DOC_FONTS, fonts)
        doc.processCommand(ReaderCommand.DCMD_SET_TEXT_FORMAT, 1)
        doc.processCommand(ReaderCommand.DCMD_SET_REQUESTED_DOM_VERSION, dom)
        doc.processCommand(ReaderCommand.DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS, flags)
        if (!doc.loadDocument(path)) return false
        info = BookInfo(path)
        doc.updateBookInfo(info, true)
        doc.applySettings(props(info.language))
        doc.requestRender()
        return true
    }

    val pageCount get() = doc.getPositionProps(null)!!.pageCount
    val pageMode get() = doc.getPositionProps(null)!!.pageMode
    fun goPage(n: Int) = doc.processCommand(ReaderCommand.DCMD_GO_PAGE_DONT_SAVE_HISTORY, n)
    fun draw(bitmap: Bitmap) = doc.renderPageBitmap(bitmap, 32)
    fun engineSettings() = Properties().also { doc.getSettings(it) }
    fun toc(): List<DocumentTOCItem> {
        val all = ArrayList<DocumentTOCItem>()
        fun add(i: DocumentTOCItem) { i.children?.forEach { all += it; add(it) } }
        doc.getTOC()?.let(::add)
        return all
    }

    /** A real class as in the app: Android's JNI checks refuse calls to a java.lang.reflect.Proxy */
    private fun callback() = object : DocViewCallback {
        private fun here() = check(BackgroundThread.isCurrent)
        override fun onLoadFileStart(filename: String?) = here()
        override fun onLoadFileFormatDetected(fileFormat: DocumentFormat?): String? {
            here(); cssAsked = fileFormat?.cssName
            return cssAsked?.let { File(Dirs.raw, it).readText() }
        }
        override fun onLoadFileEnd() = here()
        override fun onLoadFileFirstPagesReady() = here()
        override fun onLoadFileProgress(percent: Int) = here()
        override fun onFormatStart() = here()
        override fun onFormatEnd() = here()
        override fun onFormatProgress(percent: Int) = here()
        override fun onExportProgress(percent: Int) = here()
        override fun onLoadFileError(message: String?) = here()
        override fun onExternalLink(url: String?, nodeXPath: String?) = here()
        override fun onImageCacheClear() = here()
        override fun onRequestReload(): Boolean { here(); return false }
    }
}
