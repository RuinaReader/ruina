package android.net
class Uri(val text: String) {
    val authority: String? get() = null
    val scheme: String? get() = text.substringBefore(':', "").ifEmpty { null }
    val path: String? get() = text.substringAfter(':')
    override fun toString() = text
    class Builder { private var s = ""; private var p = ""; fun scheme(v: String) = apply { s = v }; fun path(v: String) = apply { p = v }; fun build() = Uri("$s:$p") }
    companion object { @JvmStatic fun parse(s: String) = Uri(s) }
}
