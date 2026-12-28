// Question 6. One engine per JVM, so that loading the native library is in the first number.
package phase0

import android.database.sqlite.SQLiteDatabase
import org.eu.nl.syu.yareader.db.DBService
import phase0.db.LikeToGlob
import java.io.File
import kotlin.random.Random

private fun ms(run: () -> Unit): Double {
    val start = System.nanoTime()
    run()
    return (System.nanoTime() - start) / 1e6
}

private fun median(n: Int, run: () -> Unit): Double = List(n) { ms(run) }.sorted()[n / 2]

fun speed(engine: String, base: File) {
    val name = engine.removeSuffix("+glob")
    val dir = scratch("speed").also { copyDb(base, it) }
    // Load the library, open, read the version
    val load = ms {
        val db = phase0.db.DriverSqlDatabase(driver(name), File(dir, "base.db").path)
        db.query("SELECT sqlite_version()").use { it.next() }
        db.close()
    }
    var app: App? = null
    // The app's own way: helper, PRAGMAs, and the handbooks DBWrapper loads at once
    val open = ms { app = App(dir, name) }
    val w = app!!.wrapper
    SQLiteDatabase.rewrite = if (engine.endsWith("+glob")) LikeToGlob::rewrite else null
    val byTitle = DBService.BooksSorting(DBService.BookSortType.SortByTitle)
    var books = 0
    val first = ms { books = w.loadBookList(byTitle, DBService.BookFilters())!!.size }
    val list = median(15) { w.loadBookList(byTitle, DBService.BookFilters()) }
    var found = 0
    val hit = median(15) { found = w.searchBooks("толстой", byTitle)!!.size }
    var none = 0
    val miss = median(15) { none = w.searchBooks("qqqzzz", byTitle)?.size ?: 0 }
    app!!.close()
    SQLiteDatabase.rewrite = null
    val times = if (System.getProperty("phase0.nosave") != null) listOf(0.0, 0.0) else listOf(false, true).map { oneTransaction ->
        val to = scratch("speed-save").also { copyDb(base, it) }
        App(to, name).use { a ->
            val new = List(1000) { makeBook(20_000 + it, Random(it.toLong()), "speed") }
            ms {
                if (oneTransaction) a.db.beginTransaction()
                for (b in new) check(a.wrapper.saveBookInfo(b))
                if (oneTransaction) {
                    a.db.setTransactionSuccessful()
                    a.db.endTransaction()
                }
            }
        }
    }
    check(takeErrors().isEmpty())
    println(
        "%-12s load+first open %6.1f ms | app open %6.1f | list of %d: first %6.1f, median %6.1f | search %d hits %6.1f, %d hits %6.1f | save 1000: as the app %7.0f, in one transaction %6.0f ms"
            .format(engine, load, open, books, first, list, found, hit, none, miss, times[0], times[1]),
    )
}

/** save <engine> <base> <dir> <books> <app|one>: only saving, into any folder (tmpfs: without the disk's share). */
fun saveOnly(engine: String, base: File, dir: File, n: Int, one: Boolean) {
    dir.mkdirs()
    base.copyTo(File(dir, "base.db"), overwrite = true)
    App(dir, engine).use { a ->
        val new = List(n) { makeBook(20_000 + it, Random(it.toLong()), "speed") }
        val t = ms {
            if (one) a.db.beginTransaction()
            for (b in new) check(a.wrapper.saveBookInfo(b))
            if (one) {
                a.db.setTransactionSuccessful()
                a.db.endTransaction()
            }
        }
        println("$engine save $n ${if (one) "in one transaction" else "as the app"}: ${t.toLong()} ms in ${dir.path.substringBeforeLast('/')}")
    }
}

/** Commits one saved book costs when there is no transaction around the loop. */
fun commits(base: File) {
    val dir = scratch("commits").also { copyDb(base, it) }
    App(dir, "bundled").use { a ->
        var n = 0
        val write = Regex("^\\s*(INSERT|UPDATE|DELETE)", RegexOption.IGNORE_CASE)
        var statements = 0
        SQLiteDatabase.trace = { if (write.containsMatchIn(it)) statements++ }
        repeat(100) { check(a.wrapper.saveBookInfo(makeBook(30_000 + it, Random(it.toLong()), "commit"))) }
        SQLiteDatabase.trace = null
        println("write statements seen for 100 new books: $statements")
    }
}
