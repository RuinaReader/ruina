package phase0

import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.models.BookInfo
import phase0.db.DriverSqlDatabase
import phase0.db.OnConflict
import phase0.db.SqlDatabase
import phase0.db.transaction
import java.io.File
import kotlin.random.Random

private var failures = 0
private fun expect(what: String, ok: Boolean, got: Any? = null) {
    if (!ok) failures++
    println("  ${if (ok) "ok  " else "FAIL"} $what" + if (got != null) " -> $got" else "")
}

private fun thrown(block: () -> Unit): String? = try {
    block(); null
} catch (e: Exception) {
    "${e.javaClass.simpleName}: ${e.message?.take(100)}"
}

private fun early(db: SqlDatabase): Boolean {
    db.transaction {
        db.execute("INSERT INTO t(v) VALUES ('return')")
        return false
    }
}

fun txTest(engine: String) {
    val dir = scratch("tx-$engine")
    val file = File(dir, "t.db").path
    val db = DriverSqlDatabase(driver(engine), file)
    val other = DriverSqlDatabase(driver(engine), file)
    println("transactions on $engine")
    db.execute("CREATE TABLE t(v TEXT UNIQUE)")
    fun insert(v: String) = db.insert("t", mapOf("v" to v))
    fun all() = db.query("SELECT v FROM t ORDER BY v").use { r -> buildList { while (r.next()) add(r.text(0)!!) } }
    fun case(name: String, expected: List<String>, block: () -> Unit) {
        db.execute("DELETE FROM t")
        val error = thrown(block)
        expect(name, error == null && all() == expected && !db.inTransaction, "rows ${all()}${error?.let { ", threw $it" } ?: ""}")
    }
    case("commit", listOf("a")) { db.transaction { insert("a"); commit() } }
    case("no commit: undone, no exception", listOf()) { db.transaction { insert("a") } }
    case("nested, both commit", listOf("a", "b")) { db.transaction { insert("a"); db.transaction { insert("b"); commit() }; commit() } }
    case("inner without commit: all undone, no exception", listOf()) { db.transaction { insert("a"); db.transaction { insert("b") }; insert("c"); commit() } }
    case("outer without commit: all undone", listOf()) { db.transaction { insert("a"); db.transaction { insert("b"); commit() } } }
    case("exception in inner, caught, outer commits: all undone", listOf()) {
        db.transaction { insert("a"); thrown { db.transaction { insert("b"); error("boom") } }; commit() }
    }
    case("three levels, one of two siblings fails", listOf()) {
        db.transaction {
            db.transaction { db.transaction { insert("a"); commit() }; commit() }
            db.transaction { insert("b") }
            commit()
        }
    }
    case("return out of the block", listOf()) { early(db) }
    case("a constraint error inside, caught: the transaction goes on", listOf("a", "b")) {
        db.transaction { insert("a"); thrown { insert("a") }; insert("b"); commit() }
    }
    case("INSERT OR ROLLBACK ends the transaction inside SQLite: end() copes", listOf()) {
        db.transaction { insert("a"); thrown { db.insert("t", mapOf("v" to "a"), OnConflict.ROLLBACK) } }
    }
    db.execute("DELETE FROM t")
    var twice: String? = null
    var after: String? = null
    db.transaction {
        commit()
        twice = thrown { commit() }
        after = thrown { db.transaction { } }
    }
    expect("commit twice throws, as on Android", twice != null, twice)
    expect("begin after commit throws, as on Android", after != null, after)
    var seen = ""
    db.transaction {
        insert("a")
        seen = thrown { seen = other.query("SELECT count(*) FROM t").use { it.next(); "rows ${it.long(0)}" } } ?: seen
        commit()
    }
    expect("another connection during BEGIN EXCLUSIVE is refused", "locked" in seen || "busy" in seen, seen)
    // Disk full in the middle: SQLite rolls back by itself
    db.execute("DELETE FROM t")
    val pages = db.query("PRAGMA page_count").use { it.next(); it.long(0) }
    db.execute("PRAGMA max_page_count=${pages + 3}")
    var inside: String? = null
    val outer = thrown {
        db.transaction {
            insert("a")
            inside = thrown { db.execute("INSERT INTO t(v) VALUES (zeroblob(1000000))") }
            insert("after the error")
            commit()
        }
    }
    db.execute("PRAGMA max_page_count=1000000")
    println("  disk full inside a transaction: statement threw '$inside', the block then threw ${outer ?: "nothing"}, rows left ${all()}")
    db.close()
    other.close()
    println("  failures: $failures")
}

fun typesTest() {
    for (engine in listOf("bundled", "android6", "jdbc")) {
        val dir = scratch("types-$engine")
        val db = DriverSqlDatabase(driver(engine), File(dir, "t.db").path)
        println("types on $engine")
        db.execute("CREATE TABLE t(id INTEGER PRIMARY KEY, i INTEGER, s VARCHAR, t TEXT, b BLOB)")
        fun roundTrip(name: String, column: String, value: Any?, read: (phase0.db.SqlRows) -> Any?, same: (Any?) -> Boolean) {
            val result = try {
                val id = db.insert("t", mapOf(column to value))
                db.query("SELECT $column, typeof($column), length($column) FROM t WHERE id=?", listOf(id)).use {
                    it.next()
                    val got = read(it)
                    Triple(same(got), "typeof ${it.text(1)}, length ${it.text(2)}", got)
                }
            } catch (e: Throwable) {
                Triple(false, "threw ${e.javaClass.simpleName}: ${e.message?.take(100)}", null)
            }
            expect("$name (${result.second})", result.first, if (result.first) null else result.third?.toString()?.take(60))
        }
        for (v in listOf(Long.MIN_VALUE, Long.MAX_VALUE, 1L shl 40)) roundTrip("long $v", "i", v, { it.long(0) }, { it == v })
        roundTrip("boolean true is 1", "i", true, { it.long(0) }, { it == 1L })
        roundTrip("null as text", "s", null, { it.text(0) }, { it == null })
        roundTrip("null as long is 0", "i", null, { it.long(0) }, { it == 0L })
        roundTrip("null as blob", "b", null, { it.blob(0) }, { it == null })
        roundTrip("empty string", "s", "", { it.text(0) }, { it == "" })
        roundTrip("empty blob is an empty array", "b", ByteArray(0), { it.blob(0) }, { it is ByteArray && it.isEmpty() })
        for (mb in listOf(2, 10)) {
            val blob = ByteArray(mb shl 20) { (it % 251).toByte() }
            roundTrip("blob $mb MB + 1", "b", blob + 1, { it.blob(0) }, { it is ByteArray && it.contentEquals(blob + 1) })
        }
        val long = "ß😀".repeat(1_000_000)
        roundTrip("text of 3 million UTF-16 units", "t", long, { it.text(0) }, { it == long })
        for ((name, text) in listOf("U+0000 inside" to "ab\u0000cd", "emoji and combining" to "📚 é 𝔘", "unpaired surrogate" to "a\uD800b")) {
            roundTrip(name, "s", text, { it.text(0) }, { it == text })
        }
        val nul = db.query("SELECT ?1 LIKE '%cd%', hex(?1), group_concat(?1), ?1 = 'ab'", listOf("ab\u0000cd")).use {
            it.next(); "LIKE '%cd%'=${it.long(0)}, hex=${it.text(1)}, group_concat length=${it.text(2)!!.length}, ='ab' ${it.long(3)}"
        }
        println("  SQL with U+0000: $nul")
        db.close()
    }

    println("the driver's own statement on NULL (bundled)")
    val raw = driver("bundled").open(":memory:")
    raw.prepare("SELECT NULL").use { s ->
        s.step()
        println("  getText: " + (thrown { println("    returned '${s.getText(0)}'") } ?: "no exception"))
        println("  getBlob: " + (thrown { println("    returned ${s.getBlob(0).contentToString()}") } ?: "no exception"))
        println("  getLong: " + (thrown { println("    returned ${s.getLong(0)}") } ?: "no exception"))
    }
    println("  busy_timeout of a new connection: " + raw.prepare("PRAGMA busy_timeout").use { it.step(); it.getLong(0) } +
        " ms; foreign_keys: " + raw.prepare("PRAGMA foreign_keys").use { it.step(); it.getLong(0) } +
        "; journal_mode of a file: " + driver("bundled").open(File(scratch("j"), "j.db").path).prepare("PRAGMA journal_mode").use { it.step(); it.getText(0) })
    raw.close()
}

/** What is really in the columns of the generated database, and odd values through the app's own functions. */
fun appTypes(base: File) {
    println("declared type -> affinity, and the types stored in the generated database")
    for (t in rows("bundled", base, "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name").map { it[0]!! }) {
        println("  $t: " + rows("bundled", base, "PRAGMA table_info($t)").joinToString("; ") { column ->
            val declared = column[2]!!.uppercase()
            val affinity = when {
                "INT" in declared -> "INTEGER"
                "CHAR" in declared || "TEXT" in declared -> "TEXT"
                "BLOB" in declared || declared.isEmpty() -> "BLOB"
                else -> "NUMERIC/REAL"
            }
            val stored = rows("bundled", base, "SELECT DISTINCT typeof(${column[1]}) FROM $t").joinToString(",") { it[0]!! }
            "${column[1]} $declared=$affinity [$stored]"
        })
    }
    for (engine in listOf("bundled", "android6")) {
        val dir = scratch("odd-$engine").also { copyDb(base, it) }
        App(dir, engine).use { app ->
            val w = app.wrapper
            takeErrors()
            val book = makeBook(9100, Random(5), "odd").apply {
                title = "nul\u0000title"; authors = setOf("A\u0000uthor", "Zed"); description = "d".repeat(3 shl 20); series = "S'1"
            }
            val saved = w.saveBookInfo(book)
            val back = w.findBooksByFingerprint(book.fileInfo.fingerprint!!)?.first()
            println("$engine, DBWrapper: book with U+0000 saved=$saved, title back '${back?.title?.replace("\u0000", "\\0")}', authors back ${back?.authors?.map { it.replace("\u0000", "\\0") }}, description ${back?.description?.length} chars")
            println("  errors: ${takeErrors().map { it.take(140) }}")
            val again = BookInfo(back!!).apply { id = null; fileInfo.fingerprint = null }
            val found = w.findBooks(again)
            println("  findBooks by metadata (value put into the SQL text): ${found?.map { it.id }}; errors ${takeErrors().map { it.take(140) }}")
            println("  search 'title' finds it: ${w.searchBooks("title", DBService.BooksSorting())!!.any { it.id == back.id }}")
            val row = one(engine, File(dir, "base.db"), "SELECT length(CAST(description AS BLOB)) FROM book WHERE _id=${back.id}")
            println("  bytes of that row's description: $row (Android's CursorWindow holds 2097152 bytes)")
        }
    }
}
