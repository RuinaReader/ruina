// Question 5: a process that writes with the app's own code is killed with kill -9 at random moments.
package phase0

import phase0.db.DriverSqlDatabase
import java.io.File
import kotlin.random.Random

private const val BATCH = 20

/** Every saved book gets these, so that a half saved one can be told apart. */
private fun killBook(n: Int) = makeBook(n, Random(n.toLong()), "kill").apply {
    authors = setOf("Kill Author $n", "Kill Second $n")
    keywords = setOf("killkeyword")
    description = "d".repeat(2000)
    if (allBookmarks.isEmpty()) addBookmark(org.eu.nl.syu.yareader.reader.Bookmark().apply {
        type = org.eu.nl.syu.yareader.reader.Bookmark.TYPE_COMMENT; startPos = "/a"; endPos = "/b"; timeStamp = BASE_TIME
    })
}

/** The child process. Prints "ack n" after what has been committed; runs until it is killed. */
fun writer(dir: File, engine: String, mode: String, journal: String, first: Int) {
    val context = android.content.Context(dir, driver(engine), journal, "en_US")
    val helper = org.eu.nl.syu.yareader.db.DBOpenHelper(context)
    val db = helper.writableDatabase
    val w = org.eu.nl.syu.yareader.db.DBWrapper(db, context)
    fun say(s: String) { println(s); System.out.flush() }
    say("ready")
    var n = first
    while (true) {
        when (mode) {
            // As DBService.saveMultipleBookInfo: no transaction around the loop
            "app" -> {
                check(w.saveBookInfo(killBook(n))) { "save $n failed: ${takeErrors().take(3)}" }
                say("ack $n")
                n++
            }
            // The same with one transaction around a batch
            "batch" -> {
                db.beginTransaction()
                try {
                    repeat(BATCH) { check(w.saveBookInfo(killBook(n + it))) { "save failed: ${takeErrors().take(3)}" } }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                say("ack ${n + BATCH - 1}")
                n += BATCH
            }
            // Every row rewritten in one transaction: more than the page cache, so the file is changed before the commit
            "big" -> {
                db.beginTransaction()
                try {
                    db.execSQL("UPDATE book SET description='gen $n ' || hex(randomblob(600))")
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                say("ack $n")
                n++
            }
        }
    }
}

/** Bytes 0..7 of a rollback journal that SQLite will roll back. */
private val JOURNAL_MAGIC = byteArrayOf(0xd9.toByte(), 0xd5.toByte(), 0x05, 0xf9.toByte(), 0x20, 0xa1.toByte(), 0x63, 0xd7.toByte())

private fun hot(journal: File): Boolean = journal.length() >= 512 && journal.inputStream().use { it.readNBytes(8) }.contentEquals(JOURNAL_MAGIC)

private fun value(db: DriverSqlDatabase, sql: String): String = db.query(sql).use { r ->
    buildList { while (r.next()) add((0 until r.columnCount).joinToString("|") { r.text(it).toString() }) }.joinToString("; ")
}

/** The raw state of a copy of the folder: integrity, and what of the writer's work is there. */
private fun look(engine: String, file: File, mode: String, lastAck: Int, first: Int): Map<String, Any> {
    val db = DriverSqlDatabase(driver(engine), file.path)
    try {
        val out = linkedMapOf<String, Any>()
        out["integrity"] = value(db, "PRAGMA integrity_check")
        out["fkBroken"] = value(db, "PRAGMA foreign_key_check").let { if (it.isEmpty()) 0 else it.split("; ").size }
        if (mode == "big") {
            val gens = value(db, "SELECT DISTINCT CASE WHEN description LIKE 'gen %' THEN substr(description,1,instr(substr(description,5),' ')+4) ELSE 'original' END FROM book")
                .split("; ").map { it.trim() }
            out["generations"] = gens.size
            val gen = gens.first().removePrefix("gen ").toIntOrNull()
            out["ackedLost"] = if (lastAck >= first && (gen == null || gen < lastAck)) 1 else 0
        } else {
            val present = value(db, "SELECT filename FROM book WHERE filename LIKE 'kill%'").split("; ")
                .mapNotNull { it.removePrefix("kill").substringBefore('.').toIntOrNull() }.toSet()
            out["ackedLost"] = (first..lastAck).count { it !in present }
            out["unacked"] = present.count { it > maxOf(lastAck, first - 1) }
            // Batches that are there only in part
            if (mode == "batch") out["partBatches"] = present.filter { it >= first }.groupBy { (it - first) / BATCH }.count { it.value.size != BATCH }
            val half = "SELECT COUNT(*) FROM book b WHERE filename LIKE 'kill%' AND "
            out["noAuthors"] = value(db, half + "(SELECT COUNT(*) FROM book_author WHERE book=b._id)<2").toInt()
            out["noKeyword"] = value(db, half + "NOT EXISTS(SELECT 1 FROM book_keyword WHERE book=b._id)").toInt()
            out["noBookmark"] = value(db, half + "NOT EXISTS(SELECT 1 FROM bookmark WHERE book=b._id)").toInt()
        }
        return out
    } finally {
        db.close()
    }
}

private fun snapshot(from: File, name: String, withJournal: Boolean): File {
    val to = scratch(name)
    for (f in from.listFiles()!!) if (withJournal || f.name == "base.db") f.copyTo(File(to, f.name), overwrite = true)
    return File(to, "base.db")
}

/** kill <base> <engine> <mode> <journal> <times> */
fun killTest(base: File, engine: String, mode: String, journal: String, times: Int) {
    val dir = scratch("kill-$engine-$mode-$journal").also { copyDb(base, it) }
    val random = Random(5)
    val java = ProcessHandle.current().info().command().get()
    val total = linkedMapOf<String, Int>()
    fun add(k: String, n: Int) = total.merge(k, n, Int::plus)
    var next = 0
    repeat(times) { round ->
        val process = ProcessBuilder(
            java, "-Xmx512m", "--enable-native-access=ALL-UNNAMED", "-Dphase0.root=${ROOT.absolutePath}", "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-cp", System.getProperty("java.class.path"), "phase0.MainKt",
            "writer", dir.absolutePath, engine, mode, journal, next.toString(),
        ).directory(File("/")).redirectErrorStream(true).start()
        val out = process.inputStream.bufferedReader()
        var lastAck = next - 1
        var ready = false
        val other = ArrayList<String>()
        fun read(line: String) {
            if (line.startsWith("ack ")) line.removePrefix("ack ").toIntOrNull()?.let { lastAck = it }
            else if (line == "ready") ready = true
            else if ("Exception" in line) other.add(line)
        }
        while (!ready) read(out.readLine() ?: error("writer died: ${other.take(5)}"))
        val reader = Thread { out.forEachLine { read(it) } }.apply { start() }
        Thread.sleep(random.nextLong(0, 700))
        check(process.isAlive) { "writer ended by itself: ${other.take(5)}" }
        // destroyForcibly() would do the same, but the task says kill -9
        ProcessBuilder("kill", "-9", process.pid().toString()).start().waitFor()
        add("exit137", if (process.waitFor() == 137) 1 else 0)
        reader.join()

        val wasHot = hot(File(dir, "base.db-journal"))
        add("kills", 1)
        add("hotJournal", if (wasHot) 1 else 0)
        add("journalFileLeft", if (File(dir, "base.db-journal").exists()) 1 else 0)
        add("acked", maxOf(0, if (mode == "big") (if (lastAck >= next) lastAck - next + 1 else 0) else lastAck - next + 1))
        if (wasHot) {
            // What an old phone makes of the folder as it is, and what a copy of base.db alone is worth
            val android = look("android6", snapshot(dir, "kill-recover-android6", true), mode, lastAck, next)
            add("android6RecoveredOk", if (android["integrity"] == "ok" && android["ackedLost"] == 0 && android["generations"].let { it == null || it == 1 }) 1 else 0)
            val alone = try {
                val l = look(engine, snapshot(dir, "kill-alone", false), mode, lastAck, next)
                if (l["integrity"] == "ok" && l["ackedLost"] == 0 && l["generations"].let { it == null || it == 1 } && (l["partBatches"] ?: 0) == 0) "fine" else "wrong"
            } catch (e: Exception) {
                "wrong"
            }
            add("copyWithoutJournal_$alone", 1)
        }
        val found = look(engine, File(dir, "base.db"), mode, lastAck, next)
        add("integrityOk", if (found["integrity"] == "ok") 1 else 0)
        if (found["integrity"] != "ok") println("  round $round: ${found["integrity"].toString().take(300)}")
        for (k in listOf("fkBroken", "ackedLost", "partBatches", "unacked")) found[k]?.let { add(k, it as Int) }
        found["generations"]?.let { add("roundsWithMixedGenerations", if (it as Int > 1) 1 else 0) }
        // Half saved books stay in the file: the last look counts them all
        for (k in listOf("noAuthors", "noKeyword", "noBookmark")) found[k]?.let { total[k] = it as Int }
        next = if (mode == "big") lastAck + 2 else {
            val db = DriverSqlDatabase(driver(engine), File(dir, "base.db").path)
            val max = value(db, "SELECT filename FROM book WHERE filename LIKE 'kill%'").split("; ")
                .mapNotNull { it.removePrefix("kill").substringBefore('.').toIntOrNull() }.maxOrNull()
            db.close()
            maxOf(next, (max ?: -1) + 1)
        }
    }
    println("$engine, $mode, journal $journal: $total; books at the end ${one(engine, File(dir, "base.db"), "SELECT COUNT(*) FROM book")}")
}
