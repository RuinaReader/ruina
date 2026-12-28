// Question 7: a file changed by the desktop (bundled SQLite), then read by Android 6's SQLite (AOSP source, built here).
package phase0

import phase0.db.DriverSqlDatabase
import java.io.File

/** What the desktop does to the file, and what Android is then asked to do with that object. */
private class Feature(val name: String, val make: List<String>, val use: List<String> = emptyList())

private val FEATURES = listOf(
    Feature("nothing changed (control)", emptyList()),
    Feature("ADD COLUMN", listOf("ALTER TABLE book ADD COLUMN x INTEGER DEFAULT 1"), listOf("SELECT x FROM book LIMIT 1")),
    Feature("RENAME COLUMN", listOf("ALTER TABLE keyword RENAME COLUMN name TO name2"), listOf("SELECT name2 FROM keyword")),
    Feature("DROP COLUMN", listOf("ALTER TABLE book DROP COLUMN description"), listOf("SELECT COUNT(*) FROM book")),
    Feature("DESC index", listOf("CREATE INDEX i ON book(title DESC)"), listOf("SELECT title FROM book ORDER BY title DESC LIMIT 1")),
    Feature("partial index", listOf("CREATE INDEX i ON book(title) WHERE rating>0"), listOf("SELECT COUNT(*) FROM book WHERE rating>0")),
    Feature("WITHOUT ROWID table", listOf("CREATE TABLE t(a PRIMARY KEY, b) WITHOUT ROWID"), listOf("INSERT INTO t VALUES(1,2)")),
    Feature("index on an expression", listOf("CREATE INDEX i ON book(lower(title))"), listOf("SELECT COUNT(*) FROM book")),
    Feature("partial index with iif()", listOf("CREATE INDEX i ON book(title) WHERE iif(rating>0,1,0)"), listOf("SELECT COUNT(*) FROM book")),
    Feature("generated column", listOf("CREATE TABLE t(a, b GENERATED ALWAYS AS (a+1))"), listOf("SELECT * FROM t")),
    Feature("STRICT table", listOf("CREATE TABLE t(a INTEGER) STRICT"), listOf("SELECT * FROM t")),
    Feature("column with a collation of its own", listOf("CREATE TABLE t(a TEXT COLLATE RTRIM, b TEXT COLLATE NOCASE)"), listOf("SELECT * FROM t ORDER BY a")),
    Feature("CHECK(json_valid)", listOf("CREATE TABLE t(a CHECK(json_valid(a)))"), listOf("INSERT INTO t VALUES('{}')")),
    Feature("DEFAULT (unixepoch())", listOf("CREATE TABLE t(a, b DEFAULT (unixepoch()))"), listOf("INSERT INTO t(a) VALUES(1)")),
    Feature("trigger with UPSERT", listOf("CREATE TABLE t(a PRIMARY KEY, n)", "CREATE TRIGGER g AFTER INSERT ON keyword BEGIN INSERT INTO t VALUES(new._id,1) ON CONFLICT(a) DO UPDATE SET n=n+1; END"), listOf("INSERT INTO keyword(name) VALUES('zz')")),
    Feature("view with a window function", listOf("CREATE VIEW v AS SELECT row_number() OVER (ORDER BY title) n FROM book"), listOf("SELECT * FROM v LIMIT 1")),
    Feature("view with a CTE and printf()", listOf("CREATE VIEW v AS WITH c AS (SELECT printf('%d', _id) p FROM book) SELECT p FROM c"), listOf("SELECT * FROM v LIMIT 1")),
    Feature("FTS4 table", listOf("CREATE VIRTUAL TABLE f USING fts4(a)", "INSERT INTO f VALUES('word')"), listOf("SELECT * FROM f WHERE f MATCH 'word'")),
    Feature("FTS5 table", listOf("CREATE VIRTUAL TABLE f USING fts5(a)", "INSERT INTO f VALUES('word')"), listOf("SELECT * FROM f")),
    Feature("ANALYZE", listOf("ANALYZE"), listOf("SELECT COUNT(*) FROM book")),
    Feature("left in WAL mode", listOf("PRAGMA journal_mode=WAL"), listOf("SELECT COUNT(*) FROM book")),
    Feature("page_size 8192", listOf("PRAGMA page_size=8192", "VACUUM"), listOf("SELECT COUNT(*) FROM book")),
    Feature("page_size 65536", listOf("PRAGMA page_size=65536", "VACUUM"), listOf("SELECT COUNT(*) FROM book")),
    Feature("auto_vacuum off", listOf("PRAGMA auto_vacuum=0", "VACUUM"), listOf("SELECT COUNT(*) FROM book")),
    Feature("android_metadata dropped", listOf("DROP TABLE android_metadata"), listOf("SELECT locale FROM android_metadata")),
    Feature("user_version 20", listOf("PRAGMA user_version=20")),
    Feature("user_version not set (0)", listOf("PRAGMA user_version=0")),
)

/** A fresh file in another text encoding: it can only be chosen before the first table. */
private fun utf16(dir: File) {
    val file = File(dir, "base.db")
    file.delete()
    DriverSqlDatabase(driver("bundled"), file.path).use {
        it.execute("PRAGMA encoding='UTF-16le'")
        it.execute("CREATE TABLE unused(x)")
    }
    App(dir, "bundled").close()
}

private fun tryRun(run: () -> Unit): String? = try {
    run()
    null
} catch (e: Exception) {
    "${e.javaClass.simpleName}: ${e.message?.replace('\n', ' ')?.take(150)}"
}

fun compatTest(base: File, engine: String) {
    println("made with bundled, opened with $engine")
    val all = FEATURES + Feature("text encoding UTF-16", emptyList(), listOf("SELECT COUNT(*) FROM book"))
    for (f in all) {
        val dir = scratch("compat").also { copyDb(base, it) }
        val file = File(dir, "base.db")
        val made = tryRun {
            if (f.name == "text encoding UTF-16") utf16(dir)
            else DriverSqlDatabase(driver("bundled"), file.path).use { db -> f.make.forEach { s -> db.query(s).use { while (it.next()) Unit } } }
        }
        if (made != null) {
            println("${f.name}: could not be made: $made")
            continue
        }
        takeErrors()
        // As Android does on opening: the first statement that reads the schema
        var problem = tryRun {
            DriverSqlDatabase(driver(engine), file.path).use { db ->
                db.query("SELECT COUNT(*) FROM sqlite_master").use { it.next() }
            }
        }?.let { "reading the schema: $it" }
        if (problem == null) problem = tryRun {
            App(dir, engine).use { app ->
                val books = app.wrapper.loadBookList(org.eu.nl.syu.yareader.db.DBService.BooksSorting(), org.eu.nl.syu.yareader.db.DBService.BookFilters())?.size
                check(books != null && (books > 0 || f.name == "text encoding UTF-16")) { "books loaded: $books" }
                check(app.wrapper.saveBookInfo(makeBook(40_000, kotlin.random.Random(1), "compat"))) { "save refused" }
            }
        }?.let { "the app: $it" }
        val used = if (problem != null && problem.startsWith("reading")) null else f.use.firstNotNullOfOrNull { sql ->
            tryRun { DriverSqlDatabase(driver(engine), file.path).use { db -> db.query(sql).use { while (it.next()) Unit } } }?.let { "'$sql': $it" }
        }
        val integrity = tryRun {
            val r = one(engine, file, "PRAGMA integrity_check")
            check(r == "ok") { r.take(100) }
        }
        val errors = takeErrors()
        val ok = problem == null && used == null && integrity == null && errors.isEmpty()
        println("${f.name}: " + if (ok) "works" else listOfNotNull(problem, used, integrity?.let { "integrity_check: $it" }, errors.firstOrNull()?.take(150)).joinToString(" | "))
    }
}
