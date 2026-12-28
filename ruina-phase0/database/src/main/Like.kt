// Does LIKE with the cures say the same as Android's for every letter there is?
package phase0

import phase0.db.DriverSqlDatabase
import phase0.db.LikeToGlob
import java.io.File

fun likeTest() {
    val icu = Regex("\\{0x([0-9A-F]+),0x([0-9A-F]+)\\}").findAll(File(ROOT, "ref/fold_table.h").readText())
        .associate { it.groupValues[1].toInt(16) to it.groupValues[2].toInt(16) }
    fun usable(c: Int) = c != 0 && c !in 0xD800..0xDFFF && c != '%'.code && c != '_'.code
    val icuClass = HashMap<Int, MutableSet<Int>>()
    val javaClass = HashMap<Int, MutableSet<Int>>()
    for (c in 1..0x10FFFF) {
        if (!usable(c)) continue
        icuClass.getOrPut(icu[c] ?: c) { sortedSetOf() }.add(c)
        javaClass.getOrPut(LikeToGlob.fold(c)) { sortedSetOf() }.add(c)
    }
    val pairs = LinkedHashSet<Pair<Int, Int>>()
    for (group in icuClass.values + javaClass.values) if (group.size > 1) for (a in group) for (b in group) pairs.add(a to b)
    for (c in 1..0x10FFFF) if (usable(c)) {
        for (d in intArrayOf(c, Character.toUpperCase(c), Character.toLowerCase(c), Character.toTitleCase(c))) if (usable(d)) pairs.add(c to d)
        if (c < 0x3000 && c != 'x'.code) pairs.add(c to 'x'.code) // some that must not match
    }
    println("${pairs.size} pairs of characters (string, pattern)")
    val dir = scratch("like")
    fun ask(engine: String, sql: String, pattern: (Int) -> String): List<Boolean> {
        val db = DriverSqlDatabase(driver(engine), File(dir, "$engine.db").path)
        try {
            return pairs.map { (s, p) ->
                db.query(sql, listOf(String(Character.toChars(s)), pattern(p))).use { it.next(); it.long(0) != 0L }
            }
        } finally {
            db.close()
        }
    }
    val asIs: (Int) -> String = { String(Character.toChars(it)) }
    val reference = ask("android6", "SELECT ?1 LIKE ?2", asIs)
    println("pairs that match on android6: ${reference.count { it }}")
    for ((engine, sql, pattern) in listOf(
        Triple("android15", "SELECT ?1 LIKE ?2", asIs),
        Triple("bundled", "SELECT ?1 LIKE ?2", asIs),
        Triple("bundled+ext", "SELECT ?1 LIKE ?2", asIs),
        Triple("bundled", "SELECT ?1 GLOB ?2", { p: Int -> LikeToGlob.convert(asIs(p)) }),
    )) {
        val got = ask(engine, sql, pattern)
        val wrong = pairs.withIndex().filter { got[it.index] != reference[it.index] }
        val name = if ("GLOB" in sql) "$engine with GLOB" else engine
        println("$name: ${wrong.size} answers differ from android6" + wrong.take(6).joinToString(prefix = " ", separator = ", ") {
            "U+%04X/U+%04X".format(it.value.first, it.value.second)
        })
    }
}
