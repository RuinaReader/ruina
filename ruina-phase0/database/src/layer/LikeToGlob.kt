// The cure without native code: the LIKE pattern as a GLOB pattern that names every case variant of each letter.
// `title LIKE '%мир%'` becomes `title GLOB '*[Мм][Ии][Рр]*'`. GLOB is part of SQLite everywhere.
package phase0.db

object LikeToGlob {
    /** U+0130 and U+0131 (Turkish) stand for themselves only, as in Unicode's default folding. */
    fun fold(c: Int): Int = if (c == 0x130 || c == 0x131) c else Character.toLowerCase(Character.toUpperCase(c))

    private val variants: Map<Int, IntArray> by lazy {
        val classes = HashMap<Int, MutableList<Int>>()
        for (c in 0..0x10FFFF) {
            val f = fold(c)
            if (f != c) classes.getOrPut(f) { mutableListOf(f) }.add(c)
        }
        val map = HashMap<Int, IntArray>()
        for (members in classes.values) for (m in members) map[m] = members.toIntArray()
        map
    }

    fun convert(like: String): String = buildString {
        var i = 0
        while (i < like.length) {
            val c = like.codePointAt(i)
            i += Character.charCount(c)
            val v = variants[c]
            when {
                c == '%'.code -> append('*')
                c == '_'.code -> append('?')
                c == '*'.code || c == '?'.code || c == '['.code -> append('[').appendCodePoint(c).append(']')
                v != null -> {
                    append('[')
                    v.forEach { appendCodePoint(it) }
                    append(']')
                }
                else -> appendCodePoint(c)
            }
        }
    }

    private val LIKE_LITERAL = Regex("LIKE '((?:[^']|'')*)'")

    /** For the test only: does to the app's SQL what a changed DBWrapper would do. */
    fun rewrite(sql: String): String = LIKE_LITERAL.replace(sql) {
        "GLOB '" + convert(it.groupValues[1].replace("''", "'")).replace("'", "''") + "'"
    }
}
