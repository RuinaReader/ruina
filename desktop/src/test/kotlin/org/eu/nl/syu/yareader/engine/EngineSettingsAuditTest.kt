package org.eu.nl.syu.yareader.engine

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.eu.nl.syu.yareader.library.loadDocument
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.eu.nl.syu.yareader.settings.PropNames.Engine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Probes every engine setting on the real crengine-ng engine and reports whether pixels or layout change. */
class EngineSettingsAuditTest {

    private val dir: File by lazy {
        Files.createTempDirectory("ruina-settings-audit").toFile().apply { deleteOnExit() }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }.take(12)

    private fun baseProps(override: Map<String, String> = emptyMap()): Properties = Properties().apply {
        setProperty(Engine.PROP_FONT_FACE, "EB Garamond")
        setProperty(Engine.PROP_FONT_SIZE, "32")
        setProperty(Engine.PROP_PAGE_MARGIN_LEFT, "20")
        setProperty(Engine.PROP_PAGE_MARGIN_RIGHT, "20")
        setProperty(Engine.PROP_PAGE_MARGIN_TOP, "12")
        setProperty(Engine.PROP_PAGE_MARGIN_BOTTOM, "12")
        setProperty(Engine.PROP_STATUS_LINE, "1")
        setProperty("window.status.items.left", "percent")
        setProperty("window.status.items.center", "title")
        setProperty("window.status.items.right", "page")
        setProperty(Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED, "1")
        setProperty(Engine.PROP_TEXTLANG_MAIN_LANG, "en")
        setProperty(Engine.PROP_TEXTLANG_HYPHENATION_ENABLED, "1")
        setProperty(Engine.PROP_FONT_KERNING_ENABLED, "1")
        setProperty(Engine.PROP_FONT_SHAPING, "2")
        setProperty(Engine.PROP_FONT_HINTING, "2")
        setProperty(Engine.PROP_FONT_ANTIALIASING, "2")
        setProperty(Engine.PROP_FONT_GAMMA, "1.0")
        setProperty(Engine.PROP_RENDER_DPI, "96")
        setProperty(Engine.PROP_LANDSCAPE_PAGES, "1")
        setProperty(Engine.PROP_PAGE_VIEW_MODE, "1")
        setProperty(Engine.PROP_FOOTNOTES, "1")
        setProperty(Engine.PROP_BACKGROUND_COLOR, "0xFFFFFF")
        setProperty(Engine.PROP_FONT_COLOR, "0x000000")
        setProperty(Engine.PROP_STATUS_FONT_COLOR, "0x000000")
        setProperty(Engine.PROP_STATUS_FONT_FACE, "Literata")
        setProperty(Engine.PROP_STATUS_FONT_SIZE, "16")
        for ((k, v) in override) setProperty(k, v)
    }

    private data class Snapshot(
        val hash: String,
        val pages: Int,
        val fullHeight: Int,
        val pageText: String,
    )

    private fun renderWith(
        file: File,
        width: Int = 600,
        height: Int = 800,
        props: Map<String, String> = emptyMap(),
        commands: Map<ReaderCommand, Int> = emptyMap(),
        liveChange: Map<String, String>? = null,
        liveCommands: Map<ReaderCommand, Int>? = null,
        setup: (EngineDocument) -> Unit = {},
    ): Snapshot = TestEngine.run {
        val doc = ReaderEngines.active.createDocument()
        doc.createDocView()
        try {
            doc.createDefaultDocument("", "")
            doc.setDocViewCallback(TestEngine.Callback())
            doc.resize(width, height)
            doc.applySettings(baseProps(props))
            doc.processCommand(ReaderCommand.DCMD_CLOSE_BOOK, 0)
            doc.processCommand(ReaderCommand.DCMD_SET_INTERNAL_STYLES, 1)
            doc.processCommand(ReaderCommand.DCMD_SET_DOC_FONTS, 1)
            doc.processCommand(ReaderCommand.DCMD_SET_TEXT_FORMAT, 1)
            val mode = ReaderEngines.active.defaultRenderingMode
            doc.processCommand(ReaderCommand.DCMD_SET_REQUESTED_DOM_VERSION, mode.domVersion)
            doc.processCommand(ReaderCommand.DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS, mode.blockRenderingFlags)
            for ((cmd, value) in commands) doc.processCommand(cmd, value)
            check(doc.loadDocument(file.path)) { "Failed to load ${file.path}" }
            doc.applySettings(baseProps(props))
            setup(doc)
            doc.requestRender()
            val pic = TestEngine.allocator.allocate(width, height)!!
            check(doc.renderPage(pic))
            if (liveChange != null || liveCommands != null) {
                if (liveChange != null) doc.applySettings(Properties().apply { liveChange.forEach { (k, v) -> setProperty(k, v) } })
                if (liveCommands != null) liveCommands.forEach { (cmd, v) -> doc.processCommand(cmd, v) }
                check(doc.renderPage(pic))
            }
            val pos = doc.getPositionProps(null)!!
            Snapshot(
                hash = sha256(TestEngine.pixels(pic)),
                pages = pos.pageCount,
                fullHeight = pos.fullHeight,
                pageText = doc.getPageText(2000).orEmpty()
            )
        } finally {
            doc.recycle()
        }
    }

    private fun writeHtml(name: String, body: String, css: String = "", lang: String = "en"): File =
        File(dir, name).apply {
            writeText(
                """
                <?xml version="1.0" encoding="utf-8"?>
                <!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.1//EN" "http://www.w3.org/TR/xhtml11/DTD/xhtml11.dtd">
                <html xmlns="http://www.w3.org/1999/xhtml" xml:lang="$lang" lang="$lang">
                <head><title>Audit</title><style type="text/css">$css</style></head>
                <body>$body</body>
                </html>
                """.trimIndent()
            )
        }

    private fun writeEpub(name: String, body: String, css: String = ""): File =
        File(dir, name).apply {
            ZipOutputStream(outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("mimetype"))
                zip.write("application/epub+zip".toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("META-INF/container.xml"))
                zip.write(
                    """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""".toByteArray()
                )
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("OEBPS/style.css"))
                zip.write(css.toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
                zip.write(
                    """<?xml version="1.0" encoding="utf-8"?><package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Audit</dc:title><dc:language>en</dc:language><dc:identifier id="id">audit-1</dc:identifier></metadata><manifest><item id="c1" href="c1.xhtml" media-type="application/xhtml+xml"/><item id="c2" href="c2.xhtml" media-type="application/xhtml+xml"/><item id="css" href="style.css" media-type="text/css"/><item id="img" href="dot.png" media-type="image/png"/></manifest><spine><itemref idref="c1"/><itemref idref="c2" linear="no"/></spine></package>""".toByteArray()
                )
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("OEBPS/dot.png"))
                zip.write(TestEngine.asset("books/dot.png"))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("OEBPS/c1.xhtml"))
                zip.write(
                    """<?xml version="1.0" encoding="utf-8"?><html xmlns="http://www.w3.org/1999/xhtml" xml:lang="en"><head><link rel="stylesheet" type="text/css" href="style.css"/></head><body>$body</body></html>""".toByteArray()
                )
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("OEBPS/c2.xhtml"))
                zip.write(
                    """<?xml version="1.0" encoding="utf-8"?><html xmlns="http://www.w3.org/1999/xhtml" xml:lang="en"><head></head><body><p>Nonlinear chapter text here.</p></body></html>""".toByteArray()
                )
                zip.closeEntry()
            }
        }

    private fun writeFb2WithFootnote(name: String): File = File(dir, name).apply {
        writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
              <description><title-info><genre>sf</genre><author><first-name>A</first-name><last-name>B</last-name></author><book-title>Footnotes</book-title><lang>en</lang></title-info></description>
              <body><section><title><p>Ch</p></title><p>Hello world with a note<a l:href="#n1" type="note">[1]</a> and some extra text after it to fill the line.</p></section></body>
              <body name="notes"><section id="n1"><title><p>1</p></title><p>This is the footnote text at the bottom of the page.</p></section></body>
            </FictionBook>
            """.trimIndent()
        )
    }

    @Test
    fun auditAllEngineSettings() {
        val knownExceptions = mapOf(
            "font.shaping.mode RTL (1 vs 2)" to
                "Test engine only bundles EB Garamond and Literata, which have no Arabic glyphs",
            "crengine.render.scale.font.with.dpi (0 vs 1)" to
                "LVDocView::scaleFontSizeForDPI only runs inside setFontSize() when oldSize != newSize; not exposed in UI",
            "crengine.doc.nonlinear.pagebreak (0 vs 1)" to
                "Synthetic non-linear EPUB lays out identically in both modes; not exposed in UI",
        )
        val failures = mutableListOf<String>()
        val checked = mutableSetOf<String>()
        fun checkSetting(name: String, a: Snapshot, b: Snapshot) {
            val changed = a.hash != b.hash || a.pages != b.pages || a.fullHeight != b.fullHeight || a.pageText != b.pageText
            checked += name
            if (!changed && name !in knownExceptions) {
                failures += name
            }
        }

        val richPara = """
            <p>AVAWAY To Ta Va We office difficult waffle efficient fi fl ff ffi! “Quoted,” ‘single,’ hyphenation-ready extraordinary telecommunications incomprehensible.</p>
            <p>The extraordinary internationalist contemplated incomprehensibility, constitutionalism, and electroencephalography in the morning light, “Wait,” she said.</p>
            <p>Another long paragraph with extra words to make wrapping, spacing, widow/orphan rules, and line breaking clearly visible across multiple lines and pages.</p>
            <p>Final paragraph line one. Final paragraph line two. Final paragraph line three. Final paragraph line four.</p>
        """.trimIndent()
        val richHtml = writeHtml("rich.xhtml", richPara.repeat(3))
        val softHyphenHtml = writeHtml(
            "softhyph.xhtml",
            "<p>" + "extra\u00ADordi\u00ADnary ".repeat(20) + "telecommunications ".repeat(15) + "</p>"
        )
        val ruHtml = writeHtml(
            "ru.xhtml",
            "<p>" + "Перепрограммирование электрификации железнодорожного транспорта. ".repeat(12) + "</p>",
            lang = "ru"
        )
        val styledHtml = writeHtml(
            "styled.xhtml",
            "<p class='x'>Styled text with custom color and font family.</p>",
            css = ".x { font-family: monospace; font-size: 24pt; color: #cc0000; }"
        )
        val imgHtml = writeEpub(
            "img.epub",
            "<p>Before <img src='dot.png' alt='dot'/> after.</p><div><img src='dot.png' alt='block'/></div>"
        )
        val cssMarginHtml = writeHtml(
            "dpi.xhtml",
            "<p style='font-size:12pt; margin-left:1cm; border:2px solid black;'>DPI test paragraph with absolute units.</p>"
        )
        val rtlHtml = writeHtml(
            "rtl.xhtml",
            "<p dir='rtl'>مرحبا بكم في عالم الكتب والقراءة العربية الجميلة</p>",
            lang = "ar"
        )
        val fb2Note = writeFb2WithFootnote("note.fb2")
        val txtFile = File(dir, "pre.txt").apply {
            writeText("Line one   with   spaces\nshort\nnext line here\n   indented line\n")
        }
        val genericHtml = writeHtml(
            "generic.xhtml",
            "<p style='font-family:serif'>Serif sample</p><p style='font-family:sans-serif'>Sans sample</p><p style='font-family:monospace'>Mono sample</p><p style='font-family:cursive'>Cursive sample</p><p style='font-family:fantasy'>Fantasy sample</p>"
        )
        val fallbackHtml = writeHtml("fallback.xhtml", "<p>Fallback: 你好世界 مرحبا 😀</p>")
        val bookmarkHtml = writeHtml("bm.xhtml", "<p>Bookmark highlight sample sentence one two three four five six.</p>")
        val orphanHtml = writeHtml(
            "orphan.xhtml",
            (1..20).joinToString("") { "<p>Paragraph $it line alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu nu xi omicron pi.</p>" }
        )

        // 1. Font face
        checkSetting("font.face.default (Literata vs EBGaramond)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_FACE to "Literata")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_FACE to "EB Garamond")))

        // 2. Font size
        checkSetting("crengine.font.size (24 vs 36)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_SIZE to "24")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_SIZE to "36")))

        // 3. Base weight
        checkSetting("font.face.base.weight (400 vs 700)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_BASE_WEIGHT to "400")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_BASE_WEIGHT to "700")))

        // 4. Kerning (init & live)
        checkSetting("font.kerning.enabled (0 vs 1, init)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_KERNING_ENABLED to "0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_KERNING_ENABLED to "1")))
        checkSetting("font.kerning.enabled (0->1, live)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_KERNING_ENABLED to "0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_KERNING_ENABLED to "0"), liveChange = baseProps(mapOf(Engine.PROP_FONT_KERNING_ENABLED to "1")).entries.associate { it.key.toString() to it.value.toString() }))

        // 5. Shaping & ligatures
        checkSetting("font.shaping.mode (0 vs 1)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_SHAPING to "0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_SHAPING to "1")))
        checkSetting("font.shaping.mode (1 vs 2)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_SHAPING to "1")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_SHAPING to "2")))
        checkSetting("font.shaping.mode RTL (1 vs 2)",
            renderWith(rtlHtml, props = mapOf(Engine.PROP_FONT_SHAPING to "1")),
            renderWith(rtlHtml, props = mapOf(Engine.PROP_FONT_SHAPING to "2")))

        // 6. Hinting
        checkSetting("font.hinting.mode (0 vs 1)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_HINTING to "0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_HINTING to "1")))
        checkSetting("font.hinting.mode (0 vs 2)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_HINTING to "0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_HINTING to "2")))
        checkSetting("font.hinting.mode (2 vs 3)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_HINTING to "2")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_HINTING to "3")))

        // 7. Antialiasing
        checkSetting("font.antialiasing.mode (0 vs 2)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_ANTIALIASING to "0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_ANTIALIASING to "2")))
        checkSetting("font.antialiasing.mode (2 vs 4 LCD RGB)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_ANTIALIASING to "2")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_ANTIALIASING to "4")))
        checkSetting("font.antialiasing.mode (4 vs 5 LCD BGR)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_ANTIALIASING to "4")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_ANTIALIASING to "5")))

        // 8. Gamma (init & live)
        checkSetting("font.gamma (0.5 vs 2.5, init)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_GAMMA to "0.5")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_GAMMA to "2.5")))
        checkSetting("font.gamma (1.0->2.5, live)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_GAMMA to "1.0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_GAMMA to "1.0"), liveChange = baseProps(mapOf(Engine.PROP_FONT_GAMMA to "2.5")).entries.associate { it.key.toString() to it.value.toString() }))

        // 9. Hyphenation
        val noLangRuHtml = File(dir, "ru_nolang.xhtml").apply {
            writeText(
                """<?xml version="1.0" encoding="utf-8"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>NoLang</title></head><body><p>""" +
                    "Перепрограммирование электрификации железнодорожного транспорта. ".repeat(12) +
                    "</p></body></html>"
            )
        }
        checkSetting("textlang.hyphenation.enabled (0 vs 1)",
            renderWith(richHtml, width = 360, props = mapOf(Engine.PROP_TEXTLANG_HYPHENATION_ENABLED to "0")),
            renderWith(richHtml, width = 360, props = mapOf(Engine.PROP_TEXTLANG_HYPHENATION_ENABLED to "1")))
        checkSetting("textlang.main.lang (en vs ru)",
            renderWith(noLangRuHtml, width = 360, props = mapOf(Engine.PROP_TEXTLANG_MAIN_LANG to "en", Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED to "1")),
            renderWith(noLangRuHtml, width = 360, props = mapOf(Engine.PROP_TEXTLANG_MAIN_LANG to "ru", Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED to "1")))
        checkSetting("textlang.embedded.langs.enabled (0 vs 1)",
            renderWith(ruHtml, width = 360, props = mapOf(Engine.PROP_TEXTLANG_MAIN_LANG to "en", Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED to "0")),
            renderWith(ruHtml, width = 360, props = mapOf(Engine.PROP_TEXTLANG_MAIN_LANG to "en", Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED to "1")))
        checkSetting("textlang.soft_hyphens_only (0 vs 1)",
            renderWith(softHyphenHtml, width = 360, props = mapOf(Engine.PROP_TEXTLANG_HYPH_SOFT_HYPHENS_ONLY to "0")),
            renderWith(softHyphenHtml, width = 360, props = mapOf(Engine.PROP_TEXTLANG_HYPH_SOFT_HYPHENS_ONLY to "1")))
        checkSetting("textlang.force_algorithmic (0 vs 1)",
            renderWith(richHtml, width = 360, props = mapOf(Engine.PROP_TEXTLANG_HYPH_FORCE_ALGORITHMIC to "0")),
            renderWith(richHtml, width = 360, props = mapOf(Engine.PROP_TEXTLANG_HYPH_FORCE_ALGORITHMIC to "1")))
        checkSetting("hyphenation.directory (legacy none vs en)",
            renderWith(richHtml, width = 360,
                props = mapOf(Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED to "0", Engine.PROP_HYPHENATION_DICT to "@none"),
                commands = mapOf(ReaderCommand.DCMD_SET_REQUESTED_DOM_VERSION to 0, ReaderCommand.DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS to 0)),
            renderWith(richHtml, width = 360,
                props = mapOf(Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED to "0", Engine.PROP_HYPHENATION_DICT to "English_US.pattern"),
                commands = mapOf(ReaderCommand.DCMD_SET_REQUESTED_DOM_VERSION to 0, ReaderCommand.DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS to 0)))
        checkSetting("hyphenation.directory (modern emb=0)",
            renderWith(richHtml, width = 360,
                props = mapOf(Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED to "0", Engine.PROP_HYPHENATION_DICT to "@none")),
            renderWith(richHtml, width = 360,
                props = mapOf(Engine.PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED to "0", Engine.PROP_HYPHENATION_DICT to "English_US.pattern")))

        // 10. Word & letter spacing
        checkSetting("style.space.width.scale.percent (50 vs 200)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FORMAT_SPACE_WIDTH_SCALE_PERCENT to "50")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FORMAT_SPACE_WIDTH_SCALE_PERCENT to "200")))
        checkSetting("style.space.condensing.percent (25 vs 100)",
            renderWith(richHtml, width = 420, props = mapOf(Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT to "25")),
            renderWith(richHtml, width = 420, props = mapOf(Engine.PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT to "100")))
        checkSetting("style.unused.space.threshold (0 vs 20)",
            renderWith(richHtml, width = 420, props = mapOf(Engine.PROP_FORMAT_UNUSED_SPACE_THRESHOLD_PERCENT to "0", Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT to "5")),
            renderWith(richHtml, width = 420, props = mapOf(Engine.PROP_FORMAT_UNUSED_SPACE_THRESHOLD_PERCENT to "20", Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT to "5")))
        checkSetting("style.max.added.letter.spacing (0 vs 10)",
            renderWith(richHtml, width = 420, props = mapOf(Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT to "0")),
            renderWith(richHtml, width = 420, props = mapOf(Engine.PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT to "10")))

        // 11. Line spacing & margins
        checkSetting("crengine.interline.space (90 vs 140)",
            renderWith(richHtml, props = mapOf(Engine.PROP_INTERLINE_SPACE to "90")),
            renderWith(richHtml, props = mapOf(Engine.PROP_INTERLINE_SPACE to "140")))
        checkSetting("crengine.page.margin.* (0 vs 60)",
            renderWith(richHtml, props = mapOf(Engine.PROP_PAGE_MARGIN_LEFT to "0", Engine.PROP_PAGE_MARGIN_RIGHT to "0", Engine.PROP_PAGE_MARGIN_TOP to "0", Engine.PROP_PAGE_MARGIN_BOTTOM to "0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_PAGE_MARGIN_LEFT to "60", Engine.PROP_PAGE_MARGIN_RIGHT to "60", Engine.PROP_PAGE_MARGIN_TOP to "60", Engine.PROP_PAGE_MARGIN_BOTTOM to "60")))

        // 12. Hanging punctuation & avoid single lines
        checkSetting("style.floating.punctuation (0 vs 1)",
            renderWith(richHtml, width = 400, props = mapOf(Engine.PROP_FLOATING_PUNCTUATION to "0")),
            renderWith(richHtml, width = 400, props = mapOf(Engine.PROP_FLOATING_PUNCTUATION to "1")))
        checkSetting("style.avoid.single.lines (0 vs 1)",
            renderWith(orphanHtml, height = 430, props = mapOf(Engine.PROP_AVOID_SINGLE_LINES to "0")),
            renderWith(orphanHtml, height = 430, props = mapOf(Engine.PROP_AVOID_SINGLE_LINES to "1")))

        // 13. Embedded styles & fonts (commands)
        checkSetting("DCMD_SET_INTERNAL_STYLES (0 vs 1)",
            renderWith(styledHtml, commands = mapOf(ReaderCommand.DCMD_SET_INTERNAL_STYLES to 0)),
            renderWith(styledHtml, commands = mapOf(ReaderCommand.DCMD_SET_INTERNAL_STYLES to 1)))
        checkSetting("DCMD_SET_INTERNAL_STYLES (live 1->0)",
            renderWith(styledHtml, commands = mapOf(ReaderCommand.DCMD_SET_INTERNAL_STYLES to 1)),
            renderWith(styledHtml, commands = mapOf(ReaderCommand.DCMD_SET_INTERNAL_STYLES to 1), liveCommands = mapOf(ReaderCommand.DCMD_SET_INTERNAL_STYLES to 0)))
        checkSetting("PROP_EMBEDDED_STYLES via applySettings",
            renderWith(styledHtml, props = mapOf(Engine.PROP_EMBEDDED_STYLES to "0")),
            renderWith(styledHtml, props = mapOf(Engine.PROP_EMBEDDED_STYLES to "1")))

        // 14. Rendering modes
        val mode = ReaderEngines.active.defaultRenderingMode
        checkSetting("DOM version (legacy 0 vs current)",
            renderWith(richHtml, commands = mapOf(ReaderCommand.DCMD_SET_REQUESTED_DOM_VERSION to 0, ReaderCommand.DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS to 0)),
            renderWith(richHtml, commands = mapOf(ReaderCommand.DCMD_SET_REQUESTED_DOM_VERSION to mode.domVersion, ReaderCommand.DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS to mode.blockRenderingFlags)))

        // 15. DPI and scaling
        checkSetting("crengine.render.dpi (96 vs 192)",
            renderWith(cssMarginHtml, props = mapOf(Engine.PROP_RENDER_DPI to "96")),
            renderWith(cssMarginHtml, props = mapOf(Engine.PROP_RENDER_DPI to "192")))
        checkSetting("crengine.render.scale.font.with.dpi (0 vs 1)",
            renderWith(cssMarginHtml, props = mapOf(Engine.PROP_RENDER_DPI to "192", Engine.PROP_RENDER_SCALE_FONT_WITH_DPI to "0")),
            renderWith(cssMarginHtml, props = mapOf(Engine.PROP_RENDER_DPI to "192", Engine.PROP_RENDER_SCALE_FONT_WITH_DPI to "1")))

        // 16. Image scaling
        checkSetting("image.scaling.zoomin.block (0 vs 2/3)",
            renderWith(imgHtml, props = mapOf(Engine.PROP_IMG_SCALING_ZOOMIN_BLOCK_MODE to "0", Engine.PROP_IMG_SCALING_ZOOMIN_BLOCK_SCALE to "1")),
            renderWith(imgHtml, props = mapOf(Engine.PROP_IMG_SCALING_ZOOMIN_BLOCK_MODE to "2", Engine.PROP_IMG_SCALING_ZOOMIN_BLOCK_SCALE to "3")))

        // 17. Footnotes
        checkSetting("crengine.footnotes (0 vs 1)",
            renderWith(fb2Note, props = mapOf(Engine.PROP_FOOTNOTES to "0")),
            renderWith(fb2Note, props = mapOf(Engine.PROP_FOOTNOTES to "1")))

        // 18. Colors
        checkSetting("font.color.default (black vs red)",
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_COLOR to "0x000000")),
            renderWith(richHtml, props = mapOf(Engine.PROP_FONT_COLOR to "0xCC0000")))
        checkSetting("background.color.default (white vs cream)",
            renderWith(richHtml, props = mapOf(Engine.PROP_BACKGROUND_COLOR to "0xFFFFFF")),
            renderWith(richHtml, props = mapOf(Engine.PROP_BACKGROUND_COLOR to "0xF8F1E1")))
        checkSetting("status.font.color (black vs blue)",
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_FONT_COLOR to "0x000000")),
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_FONT_COLOR to "0x0000FF")))

        // 19. Status bar
        checkSetting("window.status.line (0 vs 1 vs 2)",
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_LINE to "0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_LINE to "1")))
        checkSetting("window.status.line (1 vs 2)",
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_LINE to "1")),
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_LINE to "2")))
        checkSetting("window.status.progress.line (0 vs 1)",
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_PROGRESS_LINE to "0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_PROGRESS_LINE to "1")))
        checkSetting("window.status.progress.ribbon (0 vs 1)",
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_PROGRESS_RIBBON to "0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_PROGRESS_RIBBON to "1")))
        checkSetting("window.status.thickness (50 vs 200)",
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_HEIGHT to "50")),
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_HEIGHT to "200")))
        checkSetting("window.status.text.width (50 vs 100)",
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_TEXT_WIDTH to "50")),
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_TEXT_WIDTH to "100")))
        checkSetting("window.status.progress.width (50 vs 100)",
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_LINE_WIDTH to "50")),
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_LINE_WIDTH to "100")))
        checkSetting("window.status.progress.thickness (50 vs 200)",
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_LINE_THICKNESS to "50")),
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_LINE_THICKNESS to "200")))
        checkSetting("crengine.page.header.font.size (12 vs 24)",
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_FONT_SIZE to "12")),
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_FONT_SIZE to "24")))
        checkSetting("crengine.page.header.font.face",
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_FONT_FACE to "Literata")),
            renderWith(richHtml, props = mapOf(Engine.PROP_STATUS_FONT_FACE to "EB Garamond")))
        checkSetting("crengine.page.header.chapter.marks (0 vs 1)",
            renderWith(TestEngine.book("test.epub"), props = mapOf(Engine.PROP_STATUS_CHAPTER_MARKS to "0", Engine.PROP_STATUS_PROGRESS_LINE to "1")),
            renderWith(TestEngine.book("test.epub"), props = mapOf(Engine.PROP_STATUS_CHAPTER_MARKS to "1", Engine.PROP_STATUS_PROGRESS_LINE to "1")))

        // 20. Two pages & view mode
        checkSetting("window.landscape.pages (1 vs 2, w=1000)",
            renderWith(richHtml, width = 1000, height = 600, props = mapOf(Engine.PROP_LANDSCAPE_PAGES to "1")),
            renderWith(richHtml, width = 1000, height = 600, props = mapOf(Engine.PROP_LANDSCAPE_PAGES to "2")))
        checkSetting("crengine.page.view.mode (0 scroll vs 1 page)",
            renderWith(richHtml, props = mapOf(Engine.PROP_PAGE_VIEW_MODE to "0")),
            renderWith(richHtml, props = mapOf(Engine.PROP_PAGE_VIEW_MODE to "1")))

        // 21. Generic font families & fallback fonts
        checkSetting("generic.serif.font.face",
            renderWith(genericHtml, props = mapOf(Engine.PROP_GENERIC_SERIF_FONT_FACE to "Literata")),
            renderWith(genericHtml, props = mapOf(Engine.PROP_GENERIC_SERIF_FONT_FACE to "EB Garamond")))
        checkSetting("font.fallback.faces (empty vs Noto)",
            renderWith(fallbackHtml, props = mapOf(Engine.PROP_FALLBACK_FONT_FACES to "")),
            renderWith(fallbackHtml, props = mapOf(Engine.PROP_FALLBACK_FONT_FACES to "Noto Color Emoji; Literata")))

        // 22. Bookmark highlight
        val realBmSetup: (EngineDocument) -> Unit = { doc ->
            doc.requestRender()
            check(doc.processCommand(ReaderCommand.DCMD_SELECT_FIRST_SENTENCE, ReaderCommand.DCMD_SELECT_FLAG_DONT_CHANGE_POS)) { "select sentence failed" }
            val sel = doc.getSelection()!!
            val info = org.eu.nl.syu.yareader.models.BookInfo(bookmarkHtml.path)
            info.addBookmark(Bookmark().apply {
                type = Bookmark.TYPE_COMMENT
                startPos = sel.startXPtr
                endPos = sel.endXPtr
                posText = sel.text
            })
            doc.clearSelection()
            doc.setBookmarks(info)
        }
        checkSetting("crengine.highlight.bookmarks (0 vs 1)",
            renderWith(bookmarkHtml, props = mapOf(Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS to "0"), setup = realBmSetup),
            renderWith(bookmarkHtml, props = mapOf(Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS to "1"), setup = realBmSetup))
        checkSetting("crengine.highlight.bookmarks (1 vs 2)",
            renderWith(bookmarkHtml, props = mapOf(Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS to "1"), setup = realBmSetup),
            renderWith(bookmarkHtml, props = mapOf(Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS to "2"), setup = realBmSetup))
        checkSetting("highlight.bookmark.color.comment",
            renderWith(bookmarkHtml, props = mapOf(Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS to "1", Engine.PROP_HIGHLIGHT_BOOKMARK_COLOR_COMMENT to "0xFF0000"), setup = realBmSetup),
            renderWith(bookmarkHtml, props = mapOf(Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS to "1", Engine.PROP_HIGHLIGHT_BOOKMARK_COLOR_COMMENT to "0x00FF00"), setup = realBmSetup))
        checkSetting("highlight.bookmarks on test.epub",
            renderWith(TestEngine.book("test.epub"), props = mapOf(Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS to "0", Engine.PROP_STATUS_LINE to "0"), setup = realBmSetup),
            renderWith(TestEngine.book("test.epub"), props = mapOf(Engine.PROP_HIGHLIGHT_COMMENT_BOOKMARKS to "1", Engine.PROP_STATUS_LINE to "0"), setup = realBmSetup))

        // 23. TXT preformatted
        checkSetting("DCMD_SET_TEXT_FORMAT (0 pre vs 1 auto)",
            renderWith(txtFile, commands = mapOf(ReaderCommand.DCMD_SET_TEXT_FORMAT to 0)),
            renderWith(txtFile, commands = mapOf(ReaderCommand.DCMD_SET_TEXT_FORMAT to 1)))

        // 24. Nonlinear pagebreak
        checkSetting("crengine.doc.nonlinear.pagebreak (0 vs 1)",
            renderWith(imgHtml, props = mapOf(Engine.PROP_NONLINEAR_PAGEBREAK to "0")),
            renderWith(imgHtml, props = mapOf(Engine.PROP_NONLINEAR_PAGEBREAK to "1")))

        assertTrue(
            "Known exceptions missing from checks: ${(knownExceptions.keys - checked).joinToString()}",
            knownExceptions.keys.all { it in checked }
        )
        assertTrue(
            "Engine settings that no longer change rendering: ${failures.joinToString()}",
            failures.isEmpty()
        )
    }

    /** What a book says about fonts counts only with its own fonts, also if it has no files of fonts. */
    @Test
    fun withoutTheFontsOfTheBookOnlyTheChosenOneIsUsed() {
        val text = "<h1>One Week</h1><p><span class='first'>THE FLIGHT</span> was <b style='font-family: Missing, sans-serif'>long</b>.</p>"
        val sans = "h1, .first { font-family: 'Missing', sans-serif; }"
        val faces = mapOf(Engine.PROP_GENERIC_SANS_SERIF_FONT_FACE to "Literata", Engine.PROP_GENERIC_MONOSPACE_FONT_FACE to "Literata")
        val off = mapOf(ReaderCommand.DCMD_SET_DOC_FONTS to 0)
        val on = mapOf(ReaderCommand.DCMD_SET_DOC_FONTS to 1)

        val plain = renderWith(writeEpub("plain.epub", text.replace(Regex(" style='[^']*'"), "")), props = faces).hash
        val book = writeEpub("fonts.epub", text, sans)
        val own = renderWith(book, props = faces).hash
        assertNotEquals(plain, own)
        assertEquals("off when it is opened", plain, renderWith(book, props = faces, commands = off).hash)
        assertEquals("switched off", plain, renderWith(book, props = faces, liveCommands = off).hash)
        assertEquals("switched on", own, renderWith(book, props = faces, commands = off, liveCommands = on).hash)

        val code = writeEpub("code.epub", "<p class='x'>if (a) return</p>", ".x { font-family: 'Missing', monospace; }")
        val noCode = writeEpub("nocode.epub", "<p class='x'>if (a) return</p>")
        assertNotEquals("text of fixed width stays", renderWith(noCode, props = faces).hash, renderWith(code, props = faces, commands = off).hash)
    }

    /** The space between paragraphs is a minimum: a book with more of it keeps its own. */
    @Test
    fun paragraphsHaveTheSpaceThatIsWanted() {
        val paragraphs = (1..5).joinToString("") { "<p>Paragraph $it</p>" }
        val line = mapOf(Engine.PROP_PARAGRAPH_SPACE to "100")
        val none = mapOf(Engine.PROP_PARAGRAPH_SPACE to "0")
        // As the app does, which always sends all settings
        fun all(change: Map<String, String>) = baseProps(change).entries.associate { it.key.toString() to it.value.toString() }
        val legacy = ReaderEngines.active.legacyRenderingMode!!.let {
            mapOf(ReaderCommand.DCMD_SET_REQUESTED_DOM_VERSION to it.domVersion, ReaderCommand.DCMD_SET_RENDER_BLOCK_RENDERING_FLAGS to it.blockRenderingFlags)
        }

        val tight = writeEpub("tight.epub", paragraphs, "p { margin: 0; }")
        for ((name, mode) in mapOf("normal" to emptyMap(), "legacy" to legacy)) {
            val before = renderWith(tight, commands = mode)
            val after = renderWith(tight, props = line, commands = mode)
            assertTrue("$name: 4 lines more, not ${after.fullHeight - before.fullHeight}", after.fullHeight - before.fullHeight in 4 * 30..4 * 60)
            assertEquals("$name: changed in the open book", after, renderWith(tight, commands = mode, liveChange = all(line)))
            assertEquals("$name: and back", before, renderWith(tight, props = line, commands = mode, liveChange = all(none)))
        }

        val unchanged = mapOf(
            "more space" to writeEpub("wide.epub", paragraphs, "p { margin: 3em 0; }"),
            "blank paragraphs" to writeEpub("blank.epub", paragraphs.replace("</p>", "</p><p><span>&#160;</span></p>"), "p { margin: 0; }"),
            "headings" to writeEpub("heading.epub", "<h2>One</h2><p>Text</p><h2>Two</h2><p>Text</p>", "h2, p { margin: 0; }"),
        )
        for ((name, book) in unchanged) assertEquals(name, renderWith(book), renderWith(book, props = line))

        val divs = writeEpub("divs.epub", paragraphs.replace("p>", "div>"), "div { margin: 0; }")
        assertTrue("paragraphs that are div", renderWith(divs, props = line).fullHeight > renderWith(divs).fullHeight)
    }
}
