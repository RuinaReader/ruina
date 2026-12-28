// Databases of older versions, made with the app's own older code (from the history of the repository),
// then opened with today's DBOpenHelper.
package phase0

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

private val OLD: Map<Int, (Context) -> SQLiteOpenHelper> = mapOf(
    7 to { c -> old.v7.DBOpenHelper(c) }, 9 to { c -> old.v9.DBOpenHelper(c) }, 13 to { c -> old.v13.DBOpenHelper(c) },
    16 to { c -> old.v16.DBOpenHelper(c) }, 18 to { c -> old.v18.DBOpenHelper(c) },
)

/** Fills whatever tables that version had, column by column, so that the upgrade has rows to keep. */
private fun fillOld(db: SQLiteDatabase) {
    fun columns(t: String): List<Pair<String, String>> = db.rawQuery("PRAGMA table_info($t)", null).use { c ->
        buildList { while (c.moveToNext()) add(c.getString(1) to c.getString(2).uppercase()) }
    }
    fun insert(t: String, id: Int, fixed: Map<String, Any?> = emptyMap()) {
        val cols = columns(t)
        if (cols.isEmpty()) return
        val values = cols.map { (name, type) ->
            when {
                name in fixed -> fixed.getValue(name)
                name == "_id" -> id
                "INT" in type -> id
                "BLOB" in type -> ByteArray(8) { id.toByte() }
                else -> "$t $name $id война Müller İ 😀"
            }
        }
        db.execSQL("INSERT INTO $t (${cols.joinToString { it.first }}) VALUES (${cols.joinToString { "?" }})", values.toTypedArray())
    }
    db.beginTransaction()
    for (i in 1..20) {
        for (t in listOf("author", "series", "directory", "keyword", "unsupported_genre", "audio_series")) insert(t, i)
        insert("book", i, mapOf("series" to i, "directory" to i, "format" to 5, "status" to 1, "rating" to 2, "extra" to null, "file_missing" to 0, "encryption" to 0))
        insert("book_author", i, mapOf("book" to i, "author" to i))
        insert("book_keyword", i, mapOf("book" to i, "keyword" to i))
        insert("book_genre", i, mapOf("book" to i))
        insert("bookmark", i, mapOf("book" to i, "type" to 0))
        insert("book_cover", i, mapOf("book" to i))
        insert("reading_session", i, mapOf("book_id" to i))
        insert("audiobook", i, mapOf("series" to i))
        insert("audio_chapter", i, mapOf("audiobook" to i))
        insert("audio_progress", i, mapOf("audiobook" to i))
        insert("book_search_history", i)
    }
    db.setTransactionSuccessful()
    db.endTransaction()
}

/** Columns with type, not-null, default, and indexes: the order of columns may differ after ALTER TABLE. */
private fun schema(engine: String, file: File): Set<String> {
    val out = sortedSetOf<String>()
    for ((type, name) in rows(engine, file, "SELECT type, name FROM sqlite_master WHERE name NOT LIKE 'sqlite_%'").map { it[0]!! to it[1]!! }) {
        if (type == "table") rows(engine, file, "PRAGMA table_info($name)").forEach { out.add("$name.${it[1]} ${it[2]} notnull=${it[3]} default=${it[4]} pk=${it[5]}") }
        else out.add("$type $name")
    }
    return out
}

private fun counts(engine: String, file: File) = rows(engine, file, "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name")
    .associate { it[0]!! to one(engine, file, "SELECT COUNT(*) FROM ${it[0]}").toInt() }

fun upgradesTest() {
    val fresh = scratch("fresh")
    App(fresh, "bundled").close()
    val wanted = schema("bundled", File(fresh, "base.db"))
    // Made by the SQLite of an old phone and opened on the desktop, and made on the desktop
    for (maker in listOf("android6", "bundled")) for ((version, helper) in OLD) {
        val dir = scratch("v$version-$maker")
        val context = Context(dir, driver(maker), journalOf(maker))
        val old = helper(context)
        fillOld(old.writableDatabase)
        old.close()
        val file = File(dir, "base.db")
        val before = counts("bundled", file)
        val versionBefore = one("bundled", file, "PRAGMA user_version")
        takeErrors()
        val books: Any = try {
            App(dir, "bundled").use { app -> app.wrapper.loadBookList(org.eu.nl.syu.yareader.db.DBService.BooksSorting(), org.eu.nl.syu.yareader.db.DBService.BookFilters())!!.size }
        } catch (e: Exception) {
            e
        }
        val errors = takeErrors()
        val after = counts("bundled", file)
        val lost = before.filter { after[it.key] != it.value }
        val now = schema("bundled", file)
        println(
            "v$version made by $maker: user_version $versionBefore -> ${one("bundled", file, "PRAGMA user_version")}, books loaded $books, " +
                "tables with other row counts: ${lost.keys}, integrity ${one("bundled", file, "PRAGMA integrity_check")}, " +
                "foreign keys broken ${rows("bundled", file, "PRAGMA foreign_key_check").size}, errors ${errors.size} ${errors.take(2)}"
        )
        (wanted - now).forEach { println("    only in a fresh v19: $it") }
        (now - wanted).forEach { println("    only after upgrading: $it") }
    }
    // A newer version must be refused and left alone
    val dir = scratch("newer")
    File(fresh, "base.db").copyTo(File(dir, "base.db"))
    phase0.db.DriverSqlDatabase(driver("bundled"), File(dir, "base.db").path).use { it.execute("PRAGMA user_version=20") }
    val before = File(dir, "base.db").readBytes()
    val result = try {
        App(dir, "bundled").close()
        "opened!"
    } catch (e: Exception) {
        "${e.javaClass.simpleName}: ${e.message}"
    }
    println("version 20: $result; file unchanged: ${before.contentEquals(File(dir, "base.db").readBytes())}")
}
