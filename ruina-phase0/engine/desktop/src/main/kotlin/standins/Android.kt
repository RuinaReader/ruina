// Phase 0, throwaway code. The few Android types that the engine's classes and its JNI code name.
@file:Suppress("PackageDirectoryMismatch", "unused")

package android.graphics

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Memory outside of the Java heap: RGBA, 8 bits each. The JNI code reads the four fields. */
class Bitmap private constructor(@JvmField val width: Int, @JvmField val height: Int) {
    @JvmField val stride: Int = width * 4
    @JvmField var buffer: ByteBuffer? =
        ByteBuffer.allocateDirect(stride * height).order(ByteOrder.nativeOrder())

    val isRecycled: Boolean get() = buffer == null

    fun recycle() { buffer = null }

    enum class Config { ALPHA_8, RGB_565, ARGB_4444, ARGB_8888 }

    companion object {
        @JvmStatic
        fun createBitmap(width: Int, height: Int, @Suppress("UNUSED_PARAMETER") config: Config) = Bitmap(width, height)
    }
}

class Point(@JvmField var x: Int = 0, @JvmField var y: Int = 0) {
    override fun toString() = "Point($x, $y)"
}
