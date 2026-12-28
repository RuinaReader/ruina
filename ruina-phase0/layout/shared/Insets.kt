@file:Suppress("PackageDirectoryMismatch")
package androidx.core.graphics

data class Insets(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    companion object { @JvmField val NONE = Insets(0, 0, 0, 0) }
}
