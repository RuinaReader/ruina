// Phase 0, throwaway code. args: case line of cases.txt. One process for each case.
package phase0

import android.content.Context
import java.io.File
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val cache = java.nio.file.Files.createTempDirectory(Dirs.data.toPath(), "cache").toFile()
    val code = try {
        val sys = System.getProperty("ruina.sysfonts")?.let { File(it).listFiles()!!.sorted() }.orEmpty()
        runCase(args.joinToString(" "), File(System.getProperty("ruina.books")!!), Context(Dirs.data, cache), sys) { b ->
            ByteArray(b.stride * b.height).also { b.buffer!!.duplicate().clear().get(it) }
        }
        0
    } catch (e: Throwable) { e.printStackTrace(); 1 } finally { cache.deleteRecursively() }
    exitProcess(code)
}
