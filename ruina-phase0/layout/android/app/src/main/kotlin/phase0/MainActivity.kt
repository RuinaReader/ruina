// Phase 0, throwaway code: runs all cases of assets/cases.txt, each in a new process, and shows how far it is. Writes only into its own folder.
package phase0

import android.app.Activity
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.nio.ByteBuffer
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var button: Button
    private lateinit var send: Button
    private lateinit var pictures: Button
    private val handler = Handler(Looper.getMainLooper())
    private var cases = emptyList<String>()
    private var next = 0
    private var failed = 0

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        status = TextView(this).apply { textSize = 18f; text = "Ready. Nothing of other apps is read." }
        button = Button(this).apply { text = "Run all cases"; setOnClickListener { begin() } }
        send = Button(this).apply { text = "Send results"; isEnabled = false; setOnClickListener { export(".json") } }
        pictures = Button(this).apply { text = "Send pictures"; isEnabled = false; setOnClickListener { export(".gz") } }
        val remove = Button(this).apply { text = "Uninstall me"; setOnClickListener { startActivity(Intent(Intent.ACTION_DELETE, android.net.Uri.parse("package:$packageName"))) } }
        setContentView(LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(60, 250, 60, 60); addView(button); addView(send); addView(pictures); addView(remove); addView(status) })
    }

    private fun begin() {
        button.isEnabled = false
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status.text = "Preparing"
        thread {
            for (d in listOf("fonts", "raw", "books")) File(filesDir, d).also { it.deleteRecursively(); it.mkdirs() }.let { dir ->
                for (n in assets.list(d).orEmpty()) assets.open("$d/$n").use { i -> File(dir, n).outputStream().use { i.copyTo(it) } }
            }
            File(filesDir, "out").apply { deleteRecursively(); mkdirs() }
            cases = assets.open("cases.txt").reader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }
            handler.post { step() }
        }
    }

    /** Results go into this app's own log: "file number/count crc base64". Files that aren't packed yet are packed first. */
    private fun export(suffix: String) {
        status.text = "Sending"
        thread {
            File(filesDir, "out/info.json").writeText("order of files/fonts: ${File(filesDir, "fonts").list()?.joinToString()}\nlocale: ${java.util.Locale.getDefault()}\nabi: ${android.os.Build.SUPPORTED_ABIS.joinToString()}\n")
            val files = File(filesDir, "out").listFiles()!!.filter { it.name.endsWith(suffix) }.sorted()
            for (f in files) {
                val raw = if (suffix == ".gz") f.readBytes() else java.io.ByteArrayOutputStream().also { o -> java.util.zip.GZIPOutputStream(o).use { it.write(f.readBytes()) } }.toByteArray()
                val parts = (0 until raw.size step 2400).map { raw.copyOfRange(it, minOf(it + 2400, raw.size)) }
                for ((i, p) in parts.withIndex()) {
                    val crc = java.util.zip.CRC32().also { it.update(p) }.value
                    android.util.Log.i("phase0data", "${f.name} ${i + 1}/${parts.size} $crc ${android.util.Base64.encodeToString(p, android.util.Base64.NO_WRAP)}")
                    Thread.sleep(3)
                }
            }
            handler.post { status.text = "Sent ${files.size} files" }
        }
    }

    private fun step() {
        if (next == cases.size) {
            val bad = File(filesDir, "out").listFiles()!!.filter { it.name.endsWith(".failed") }.joinToString("") { "\n${it.name}: ${it.readText().take(300)}" }
            status.text = "Finished: ${cases.size} cases, $failed failed$bad"
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); send.isEnabled = true; pictures.isEnabled = true; return
        }
        val case = cases[next]; val name = parseCase(case).first
        status.text = "Case ${next + 1} of ${cases.size}: $name"
        startService(Intent(this, CaseService::class.java).putExtra("case", case))
        wait(name, 0)
    }

    private fun wait(name: String, n: Int): Unit = run {
        val ok = File(filesDir, "out/$name.ok"); val bad = File(filesDir, "out/$name.failed")
        val gone = CaseService.processOf(filesDir)?.let { !File("/proc/$it").exists() } ?: false
        when {
            (ok.exists() || bad.exists()) && gone -> { if (bad.exists()) failed++; next++; handler.postDelayed({ step() }, 300) }
            gone && n > 40 -> { bad.writeText("the process died\n"); failed++; next++; step() }
            else -> handler.postDelayed({ wait(name, n + 1) }, 100)
        }
    }
}

class CaseService : Service() {
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        val line = intent!!.getStringExtra("case")!!
        val (name, opt) = parseCase(line)
        File(filesDir, "pid").writeText("${Process.myPid()}")
        System.setProperty("ruina.data", filesDir.path); System.setProperty("ruina.out", File(filesDir, "out").path)
        System.setProperty("ruina.raw", File(filesDir, "raw").path)
        System.setProperty("ruina.engine.library", if (opt["lib"] == "nosys") "crengine_ng_jni_nosys" else "crengine_ng_jni")
        thread {
            val out = File(filesDir, "out")
            try {
                File(cacheDir, "engineCache").deleteRecursively()
                runCase(line, File(filesDir, "books"), this, emptyList()) { b -> ByteArray(b.rowBytes * b.height).also { b.copyPixelsToBuffer(ByteBuffer.wrap(it)) } }
                File(out, "$name.ok").writeText("")
            } catch (e: Throwable) { File(out, "$name.failed").writeText(e.stackTraceToString()) }
            stopSelf()
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() { Process.killProcess(Process.myPid()) }
    companion object { fun processOf(dir: File): Int? = File(dir, "pid").takeIf { it.exists() }?.readText()?.toIntOrNull() }
}
