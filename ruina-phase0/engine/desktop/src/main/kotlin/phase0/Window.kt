// Phase 0, throwaway code: a window that shows pages, turns them with an animation and selects text.
@file:OptIn(ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)

package phase0

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.reader.Selection
import org.jetbrains.skia.Image

/** An image and the memory it reads from */
class Page(val bitmap: Bitmap, val image: Image, val number: Int)

/** The state of the window. The engine is only touched inside of [engine]. */
class Reader(private val path: String, private val defaults: Defaults) {
    private val dispatcher = BackgroundThread.queue.asCoroutineDispatcher()
    private var book: Book? = null
    private var number = 0
    private val turning = Mutex()

    var current by mutableStateOf<Page?>(null)
    var next by mutableStateOf<Page?>(null)
    var direction = 1
    val slide = Animatable(0f)
    var selected by mutableStateOf<String?>(null)
    val renderTimes = ArrayList<Double>()
    val waits = ArrayList<Double>()

    private suspend fun <T> engine(block: () -> T): T = withContext(dispatcher) { check(BackgroundThread.isCurrent); block() }

    /** Every page has memory of its own, so nothing changes under an image that is still shown */
    private fun draw(b: Book): Page {
        val bitmap = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        renderTimes += timed { check(b.draw(bitmap)) }.second
        return Page(bitmap, SkiaPage.wrap(bitmap), number)
    }

    suspend fun resize(w: Int, h: Int, d: Float) {
        current = engine {
            if (book?.width == w && book?.height == h) return@engine current
            book?.doc?.recycle()
            val b = Book(w, h, defaults.copy(density = d)); check(b.open(path)); b.goPage(number); book = b
            draw(b)
        }
    }

    /** Opens the book once more, as a second one would be. Wall time and processor time of each step. */
    suspend fun openAgain() = engine {
        val old = book!!
        val cpu = java.lang.management.ManagementFactory.getThreadMXBean()
        fun <T> step(name: String, block: () -> T): T {
            val c = cpu.currentThreadCpuTime; val (r, ms) = timed(block)
            println("    %-8s %6.0f ms, of the processor %6.0f ms".format(Locale.ROOT, name, ms, (cpu.currentThreadCpuTime - c) / 1e6)); return r
        }
        timed {
            val b = step("create") { Book(old.width, old.height, old.defaults) }
            step("open") { check(b.open(path)) }
            step("recycle") { b.doc.recycle() }
        }.second
    }

    val pageNumber get() = current?.number ?: -1

    suspend fun turn(by: Int) {
        if (!turning.tryLock()) return
        try {
            val t = System.nanoTime()
            val page = engine {
                val b = book ?: return@engine null
                val to = number + by * b.pageMode.coerceAtLeast(1)
                if (to < 0 || to >= b.pageCount) return@engine null
                b.doc.clearSelection()
                number = to; b.goPage(to); draw(b)
            } ?: return
            waits += (System.nanoTime() - t) / 1e6
            selected = null; direction = by; slide.snapTo(0f); next = page
            slide.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
            current = page; next = null; slide.snapTo(0f)
        } finally { turning.unlock() }
    }

    suspend fun select(from: Offset, to: Offset, done: Boolean) {
        val page = engine {
            val b = book ?: return@engine null
            val s = Selection()
            if (!b.doc.selectText(from.x.roundToInt(), from.y.roundToInt(), to.x.roundToInt(), to.y.roundToInt(), true, s)) return@engine null
            if (done) println("selected: ${s.text}  [${s.startXPtr} .. ${s.endXPtr}]")
            selected = s.text
            draw(b)
        } ?: return
        current = page
    }
}

@Composable
fun PageView(reader: Reader, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val density = LocalDensity.current.density
    var from by remember { mutableStateOf(Offset.Zero) }
    var to by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Canvas(
        modifier.fillMaxSize()
            .onSizeChanged { scope.launch { reader.resize(it.width, it.height, density) } }
            .onPreviewKeyEvent {
                if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (it.key) {
                    Key.DirectionRight, Key.PageDown, Key.Spacebar -> scope.launch { reader.turn(1) }
                    Key.DirectionLeft, Key.PageUp -> scope.launch { reader.turn(-1) }
                    else -> return@onPreviewKeyEvent false
                }
                true
            }
            .focusRequester(focus).focusable()
            .pointerInput(Unit) { detectTapGestures { scope.launch { reader.turn(if (it.x < size.width / 3) -1 else 1) } } }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { from = it; to = it },
                    onDragEnd = { scope.launch { reader.select(from, to, true) } }
                ) { change, _ -> to = change.position; scope.launch { reader.select(from, to, false) } }
            }
    ) {
        val x = (reader.slide.value * size.width).roundToInt() * reader.direction
        drawIntoCanvas { c ->
            // Whole pixels, no scaling
            reader.current?.let { c.nativeCanvas.drawImage(it.image, -x.toFloat(), 0f) }
            reader.next?.let { c.nativeCanvas.drawImage(it.image, reader.direction * size.width - x, 0f) }
        }
    }
}

private class Frames { val at = ArrayList<Long>(); val gaps get() = at.zipWithNext { a, b -> (b - a) / 1e6 } }

/** window [auto=<turns>] [w=<dp> h=<dp>]: with auto it turns pages, prints times and closes */
fun windowMain(opt: Map<String, String>) {
    val auto = opt["auto"]?.toInt()
    val w = opt["w"]?.toInt() ?: 900; val h = opt["h"]?.toInt() ?: 600
    BackgroundThread.call { Host.start() }
    val reader = Reader(opt.getValue("book"), defaults(opt))
    val frames = Frames()
    var last = 0L; var worst = 0L
    application(exitProcessOnExit = false) {
        Window(
            onCloseRequest = ::exitApplication, title = "Ruina, phase 0", focusable = auto == null,
            state = rememberWindowState(size = DpSize(w.dp, h.dp)), undecorated = auto != null
        ) {
            val density = LocalDensity.current.density
            PageView(reader)
            if (auto != null) LaunchedEffect(Unit) {
                launch { while (true) withFrameNanos { val n = System.nanoTime(); if (last != 0L) worst = maxOf(worst, n - last); last = n } }
                while (reader.current == null) delay(20)
                println("renderer ${window.renderApi} (uses the graphics chip: ${File("/proc/self/fd").listFiles().orEmpty().any { runCatching { "/dev/dri" in it.canonicalPath }.getOrDefault(false) }}), density $density, page ${reader.current!!.image.width}x${reader.current!!.image.height}, java ${System.getProperty("java.vendor")}")
                println("  longest gap between frames while the book was opened: ${worst / 1_000_000} ms")
                delay(500)
                repeat(auto) {
                    val job = launch { while (true) withFrameNanos { frames.at += System.nanoTime() } }
                    reader.turn(if (it % 10 < 7) 1 else -1)
                    job.cancel()
                    all += frames.gaps; frames.at.clear()
                }
                println("  frames during the slide: ${all.stats()}")
                println("    longer than 20 ms: ${all.count { it > 20 }} of ${all.size}")
                println("  draw a page on the engine thread: ${reader.renderTimes.drop(1).stats()}")
                println("  key until the page is ready in the UI thread: ${reader.waits.stats()}")
                worst = 0
                val opening = reader.openAgain()
                println("  another book opened in %.0f ms while the window was drawing; longest gap between frames %d ms".format(Locale.ROOT, opening, worst / 1_000_000))
                // Real events of AWT, given to our own window only
                val c = javax.swing.SwingUtilities.getDeepestComponentAt(window.contentPane, 300, 100)
                suspend fun mouse(id: Int, x: Int, y: Int, down: Boolean) {
                    c.dispatchEvent(java.awt.event.MouseEvent(c, id, System.currentTimeMillis(), if (down) java.awt.event.InputEvent.BUTTON1_DOWN_MASK else 0, x, y, 1, false,
                        if (id == java.awt.event.MouseEvent.MOUSE_DRAGGED) 0 else java.awt.event.MouseEvent.BUTTON1)); delay(30)
                }
                val before = reader.pageNumber
                mouse(java.awt.event.MouseEvent.MOUSE_PRESSED, 500, 200, true); mouse(java.awt.event.MouseEvent.MOUSE_RELEASED, 500, 200, false)
                delay(700)
                println("  click on ${c.javaClass.simpleName}: page $before -> ${reader.pageNumber}")
                mouse(java.awt.event.MouseEvent.MOUSE_PRESSED, 80, 80, true)
                for (i in 1..8) mouse(java.awt.event.MouseEvent.MOUSE_DRAGGED, 80 + i * 40, 80 + i * 10, true)
                mouse(java.awt.event.MouseEvent.MOUSE_RELEASED, 400, 160, false); delay(300)
                println("  text selected by dragging: ${reader.selected?.replace('\n', ' ')?.take(80)}")
                println("  calls of the engine from other threads: ${BackgroundThread.violations}")
                exitApplication()
            }
        }
    }
}
private val all = ArrayList<Double>()

/** The page must be in the window pixel by pixel as the engine drew it. [half]: drawn half a pixel off, to see that the test notices. */
fun sharpnessMain(opt: Map<String, String>) {
    val w = opt["w"]?.toInt() ?: 640; val h = opt["h"]?.toInt() ?: 480
    val engine = opt["engine"] != "0"
    if (engine) BackgroundThread.call { Host.start() }
    // On Linux Java knows whole scales only. [scale]: what the app would read from the system and use by itself
    val own = opt["scale"]?.toFloat()
    val off = if (opt["half"] == "1") .5f else 0f
    application(exitProcessOnExit = false) {
        Window(onCloseRequest = ::exitApplication, title = "Ruina, phase 0", focusable = false, undecorated = true, state = rememberWindowState(size = DpSize((w * (own ?: 1f)).dp, (h * (own ?: 1f)).dp))) {
            val real = LocalDensity.current.density
            androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides Density(own ?: real)) {
            val d = LocalDensity.current.density
            var page by remember { mutableStateOf<Page?>(null) }
            var where by remember { mutableStateOf(Offset.Zero) }
            Canvas(Modifier.fillMaxSize()) {
                drawIntoCanvas { c -> page?.let { c.nativeCanvas.drawImage(it.image, off, off) } }
            }
            LaunchedEffect(Unit) {
                val pw = window.contentPane.width * real; val ph = window.contentPane.height * real
                val b = if (!engine) Bitmap.createBitmap(pw.roundToInt(), ph.roundToInt(), Bitmap.Config.ARGB_8888) else BackgroundThread.call {
                    val book = Book(pw.roundToInt(), ph.roundToInt(), defaults(opt).copy(density = d)); check(book.open(opt.getValue("book"))); book.goPage(2)
                    Bitmap.createBitmap(book.width, book.height, Bitmap.Config.ARGB_8888).also { check(book.draw(it)) }
                }
                page = Page(b, SkiaPage.wrap(b), 2)
                delay(700)
                b.savePng(File(Dirs.out, "sharpness-page.tmp")); File(Dirs.out, "sharpness-page.tmp").renameTo(File(Dirs.out, "sharpness-page.png"))
                opt["stay"]?.let { delay(it.toLong()) }
                if (opt["x11"] == "0") { exitApplication(); return@LaunchedEffect }
                println("scale of the screen as Java sees it: ${window.graphicsConfiguration.defaultTransform.scaleX}, Xft/DPI ${java.awt.Toolkit.getDefaultToolkit().getDesktopProperty("gnome.Xft/DPI")}, toolkit ${java.awt.Toolkit.getDefaultToolkit().javaClass.simpleName}, ${System.getProperty("java.vendor")} ${System.getProperty("java.version")}")
                val shot = X11.read(window.windowHandle)
                val px = IntArray(b.width * b.height) { val i = it * 4; (b.buffer!!.get(i).toInt() and 255 shl 16) or (b.buffer!!.get(i + 1).toInt() and 255 shl 8) or (b.buffer!!.get(i + 2).toInt() and 255) }
                val same = shot.width == b.width && shot.height == b.height
                val diff = if (same) px.indices.count { px[it] != shot.rgb[it] } else -1
                val inked = px.count { it != px[0] }
                println("uiScale ${System.getProperty("sun.java2d.uiScale")}, density $d, renderer ${window.renderApi}, window ${window.width}x${window.height} dp, X window ${shot.width}x${shot.height} px, page ${b.width}x${b.height} px${if (off > 0) ", HALF A PIXEL OFF" else ""}: " +
                    if (diff < 0) "other size" else "$diff of ${px.size} pixels differ ($inked are not background)")
                val img = java.awt.image.BufferedImage(shot.width, shot.height, java.awt.image.BufferedImage.TYPE_INT_RGB).also { it.setRGB(0, 0, shot.width, shot.height, shot.rgb, 0, shot.width) }
                javax.imageio.ImageIO.write(img, "png", File(Dirs.out, "window-${System.getProperty("sun.java2d.uiScale")}${if (off > 0) "-half" else ""}.png"))
                exitApplication()
            }
            }
        }
    }
}

/** The same view without a window: input events, sharpness at every density, and frames drawn by the processor. */
fun sceneMain(opt: Map<String, String>) = runBlocking {
    BackgroundThread.call { Host.start() }
    suspend fun ImageComposeScene.frames(from: Long, count: Int, each: (Int, Image) -> Unit = { _, _ -> }): Long {
        var t = from
        repeat(count) { val i = render(t); each(it, i); i.close(); t += 16_666_667; delay(4) }
        return t
    }
    fun pixels(i: Image) = org.jetbrains.skia.Bitmap().use { b -> b.allocPixels(org.jetbrains.skia.ImageInfo(i.width, i.height, org.jetbrains.skia.ColorType.RGBA_8888, org.jetbrains.skia.ColorAlphaType.OPAQUE)); check(i.readPixels(b)); b.readPixels()!! }
    for (d in listOf(1f, 1.25f, 1.5f, 1.75f, 2f)) {
        val reader = Reader(opt.getValue("book"), defaults(opt))
        val w = (701 * d).toInt(); val h = (503 * d).toInt()
        val scene = ImageComposeScene(w, h, Density(d), coroutineContext) { PageView(reader) }
        var t = 0L
        while (reader.current == null) t = scene.frames(t, 1)
        t = scene.frames(t, 3)
        fun differing() = scene.render(t).use { i -> val a = pixels(i); val b = pixels(reader.current!!.image); if (a.size != b.size) -1 else a.indices.count { a[it] != b[it] } }
        val first = differing()
        scene.sendKeyEvent(KeyEvent(Key.DirectionRight, KeyEventType.KeyDown))
        t = scene.frames(t, 40) { n, i -> if (d == 1.5f && reader.slide.value in .3f..(.6f)) File(Dirs.out, "slide.png").writeBytes(i.encodeToData()!!.bytes) }
        val afterKey = reader.pageNumber; val second = differing()
        val at = Offset(w * .8f, h * .5f)
        scene.sendPointerEvent(PointerEventType.Press, at); scene.sendPointerEvent(PointerEventType.Release, at)
        t = scene.frames(t, 40)
        println("density $d, page ${reader.current!!.image.width}x${reader.current!!.image.height}: bytes that differ from the engine's page $first; after key: page $afterKey, $second differ; after click: page ${reader.pageNumber}")
        scene.close()
    }
    for ((w, h) in listOf(1920 to 1080, 2560 to 1600)) {
        val reader = Reader(opt.getValue("book"), defaults(opt))
        val scene = ImageComposeScene(w, h, Density(1f), coroutineContext) { PageView(reader) }
        var t = 0L
        while (reader.current == null) t = scene.frames(t, 1)
        val times = ArrayList<Double>()
        repeat(6) {
            scene.sendKeyEvent(KeyEvent(Key.DirectionRight, KeyEventType.KeyDown))
            repeat(30) { val (i, ms) = timed { scene.render(t) }; if (reader.next != null) times += ms; i.close(); t += 16_666_667; delay(4) }
        }
        println("${w}x$h, frames of the slide drawn by the processor only: ${times.stats()}")
        scene.close()
    }
    println("calls of the engine from other threads: ${BackgroundThread.violations}")
}
