// Phase 0, throwaway code: reads the pixels of our own window from the X server, and of no other window.
package phase0

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG

object X11 {
    private val linker = Linker.nativeLinker()
    private val lib = SymbolLookup.libraryLookup("libX11.so.6", Arena.global())
    private fun f(name: String, d: FunctionDescriptor) = linker.downcallHandle(lib.find(name).get(), d)
    private val open = f("XOpenDisplay", FunctionDescriptor.of(ADDRESS, ADDRESS))
    private val close = f("XCloseDisplay", FunctionDescriptor.of(JAVA_INT, ADDRESS))
    private val geometry = f("XGetGeometry", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS))
    private val getImage = f("XGetImage", FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_LONG, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT, JAVA_LONG, JAVA_INT))

    class Shot(val width: Int, val height: Int, val rgb: IntArray)

    fun read(window: Long): Shot = Arena.ofConfined().use { a ->
        val d = open.invokeWithArguments(MemorySegment.NULL) as MemorySegment
        check(d.address() != 0L) { "no X display" }
        try {
            val v = a.allocate(64)
            geometry.invokeWithArguments(d, window, v, v.asSlice(8), v.asSlice(16), v.asSlice(20), v.asSlice(24), v.asSlice(28), v.asSlice(32))
            val w = v.get(JAVA_INT, 20); val h = v.get(JAVA_INT, 24)
            val img = (getImage.invokeWithArguments(d, window, 0, 0, w, h, -1L, 2) as MemorySegment).reinterpret(64)
            val perLine = img.get(JAVA_INT, 44); check(img.get(JAVA_INT, 48) == 32) { "bits per pixel" }
            val data = img.get(ADDRESS, 16).reinterpret(perLine.toLong() * h)
            Shot(w, h, IntArray(w * h) { data.get(JAVA_INT, (it / w).toLong() * perLine + (it % w) * 4L) and 0xFFFFFF })
        } finally { close.invokeWithArguments(d) }
    }
}
