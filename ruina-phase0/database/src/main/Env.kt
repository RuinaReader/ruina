package phase0

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.DBOpenHelper
import org.eu.nl.syu.yareader.db.DBWrapper
import phase0.drivers.JdbcDriver
import phase0.drivers.NativeDriver
import java.io.File

val ROOT = File(System.getProperty("phase0.root", "."))

fun driver(engine: String): SQLiteDriver = when (engine) {
    "bundled" -> BundledSQLiteDriver()
    // The bundled driver with a loadable extension that makes LIKE ignore case as Android's does
    "bundled+ext" -> BundledSQLiteDriver().also { it.addExtension(File(ROOT, "ref/androidlike").absolutePath, "sqlite3_androidlike_init") }
    "jdbc" -> JdbcDriver()
    else -> NativeDriver(File(ROOT, "ref/$engine.so").path) // android6, android9, android15
}

/** Android 6 keeps the rollback journal ("PERSIST"), newer ones truncate it. */
fun journalOf(engine: String) = if (engine == "android6") "PERSIST" else "TRUNCATE"

class App(val dir: File, val engine: String, val locale: String = "en_US") : AutoCloseable {
    val context = Context(dir.apply { mkdirs() }, driver(engine), journalOf(engine), locale)
    private val helper = DBOpenHelper(context)
    val db: SQLiteDatabase = helper.writableDatabase
    val wrapper = DBWrapper(db, context)
    override fun close() {
        wrapper.close()
    }
}

/** A scratch directory below work/, emptied. */
fun scratch(name: String): File = File(ROOT, "work/$name").apply { deleteRecursively(); mkdirs() }

fun copyDb(from: File, toDir: File) {
    from.copyTo(File(toDir, "base.db"), overwrite = true)
}

/** A connection without the app's helper, to look at a file. */
fun rows(engine: String, file: File, sql: String, vararg args: Any?): List<List<String?>> {
    val db = phase0.db.DriverSqlDatabase(driver(engine), file.path)
    try {
        return db.query(sql, args.toList()).use { r ->
            buildList { while (r.next()) add((0 until r.columnCount).map { r.text(it) }) }
        }
    } finally {
        db.close()
    }
}

fun one(engine: String, file: File, sql: String): String = rows(engine, file, sql).joinToString("; ") { it.joinToString("|") }

fun takeErrors(): List<String> = ArrayList(SRLog.errors).also { SRLog.errors.clear() }
