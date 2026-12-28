@file:Suppress("unused", "UNUSED_PARAMETER")
package org.eu.nl.syu.yareader.core
object Utils {
    fun byteArrayIsEquals(a1: ByteArray?, a2: ByteArray?): Boolean = if (null != a1) a1.contentEquals(a2) else null == a2
    fun sanitizeHtmlText(value: String?): String? = value?.trim()?.ifBlank { null } // the app also turns HTML into text
    fun timeStamp() = System.currentTimeMillis()
    fun getNativeFile(uri: android.net.Uri, checkPresence: Boolean = true): java.io.File? = null
}
/** Errors are counted: DBWrapper catches them and only logs, so this is how a test sees a failed query. */
class SRLog private constructor(private val tag: String) {
    fun verbose(msg: String) {}
    fun debug(msg: String) {}
    fun info(msg: String) { if (show) println("  [$tag] $msg") }
    fun warn(msg: String) { println("  [$tag] WARN $msg") }
    fun warn(msg: String, t: Throwable?) { println("  [$tag] WARN $msg $t") }
    fun error(msg: String) = record(msg)
    fun error(msg: String, t: Throwable?) = record("$msg: $t")
    private fun record(msg: String) { errors.add("[$tag] $msg"); if (show) println("  [$tag] ERROR $msg") }
    companion object {
        val errors = ArrayList<String>()
        var show = false
        fun create(tag: String) = SRLog(tag)
    }
}
