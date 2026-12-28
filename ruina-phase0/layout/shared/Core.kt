// Phase 0, throwaway code: small versions of the app's own classes that need Android.
@file:Suppress("PackageDirectoryMismatch")

package org.eu.nl.syu.yareader.core

import android.content.Context
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import org.eu.nl.syu.yareader.R

class SRLog private constructor(private val tag: String) {
    private fun out(level: Int, letter: Char, msg: String?, tr: Throwable? = null): Int {
        if (level <= LEVEL) System.err.println("$letter/$tag: $msg" + (tr?.let { "\n$it" } ?: ""))
        return 0
    }
    fun error(msg: String?, tr: Throwable? = null) = out(1, 'E', msg, tr)
    fun warn(msg: String?, tr: Throwable? = null) = out(2, 'W', msg, tr)
    fun info(msg: String?, tr: Throwable? = null) = out(3, 'I', msg, tr)
    fun debug(msg: String?, tr: Throwable? = null) = out(4, 'D', msg, tr)
    fun verbose(msg: String?, tr: Throwable? = null) = out(5, 'V', msg, tr)
    companion object {
        val LEVEL = Integer.getInteger("ruina.log", 2)!!
        fun create(tag: String) = SRLog(tag)
    }
}

object ProgramLogging {
    class Level(val engineLevel: Int)
    fun currentEngineLevel() = Level(SRLog.LEVEL)
}

object AssetFiles {
    fun install(@Suppress("UNUSED_PARAMETER") ctx: Context, @Suppress("UNUSED_PARAMETER") asset: String, dir: String) = File(dir)
}

object Utils {
    /** The app's own files, read where they are */
    fun readRawResource(@Suppress("UNUSED_PARAMETER") ctx: Context, id: Int): ByteArray =
        File(System.getProperty("ruina.raw")!!, R.raw.files.getValue(id)).readBytes()
    fun readFromFile(file: File): ByteArray = file.readBytes()
}

/** The engine queue of the plan (3.23): one thread for the whole run, a big stack for deep documents. */
class BackgroundThread private constructor() {
    companion object {
        @Volatile private var thread: Thread? = null
        /** How often something that belongs on this thread was called from another one */
        @Volatile var violations = 0
        val queue: ExecutorService = Executors.newSingleThreadExecutor { task ->
            Thread(null, task, "engine", 8L shl 20).also { it.isDaemon = true; thread = it }
        }
        val isCurrent: Boolean get() = Thread.currentThread() === thread
        @JvmStatic fun ensureBackground() {
            if (!isCurrent) {
                violations++
                throw IllegalStateException("not the engine thread: ${Thread.currentThread().name}")
            }
        }
        fun <T> call(block: () -> T): T = if (isCurrent) block() else try {
            queue.submit<T> { block() }.get()
        } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }
        fun post(block: () -> Unit) { queue.execute(block) }
    }
}
