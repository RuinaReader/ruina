// Question 5: two connections and two processes on one file.
package phase0

import phase0.db.DriverSqlDatabase
import java.io.File
import kotlin.random.Random

private fun open(file: File, timeout: Int) = DriverSqlDatabase(driver("bundled"), file.path).apply { execute("PRAGMA busy_timeout=$timeout") }

private fun attempt(run: () -> Any?): String {
    val start = System.nanoTime()
    val result = try {
        run()?.toString() ?: "ok"
    } catch (e: Exception) {
        "${e.message?.substringAfter("Error code: ")}"
    }
    return "$result (${(System.nanoTime() - start) / 1_000_000} ms)"
}

private fun DriverSqlDatabase.count() = query("SELECT COUNT(*) FROM t").use { it.next(); it.long(0) }

private fun files(dir: File) = dir.listFiles()!!.sortedBy { it.name }.joinToString { "${it.name} ${it.length()}" }

private fun locks(journal: String) {
    val dir = scratch("two-locks")
    val file = File(dir, "base.db")
    val a = open(file, 2500)
    println("journal_mode=$journal")
    a.query("PRAGMA journal_mode=$journal").use { it.next() }
    a.execute("CREATE TABLE t(x)")
    a.execute("INSERT INTO t VALUES(1)")
    val b = open(file, 0)
    println("  new connection, before PRAGMA busy_timeout: " + DriverSqlDatabase(driver("bundled"), file.path).use { c -> c.query("PRAGMA busy_timeout").use { it.next(); "${it.long(0)} ms" } })
    for (begin in listOf("BEGIN EXCLUSIVE", "BEGIN IMMEDIATE")) {
        a.execute(begin)
        a.execute("INSERT INTO t VALUES(2)")
        println("  A is in $begin with one row not committed")
        println("    B reads, timeout 0:     ${attempt { b.count() }}")
        println("    B writes, timeout 0:    ${attempt { b.execute("INSERT INTO t VALUES(3)") }}")
        b.execute("PRAGMA busy_timeout=2500")
        println("    B writes, timeout 2500: ${attempt { b.execute("INSERT INTO t VALUES(3)") }}")
        val release = Thread { Thread.sleep(500); a.execute("ROLLBACK") }.apply { start() }
        println("    B writes, A ends after 500 ms: ${attempt { b.execute("INSERT INTO t VALUES(3)") }}")
        release.join()
        b.execute("PRAGMA busy_timeout=0")
    }
    // A deferred transaction that has read, and then wants to write: busy at once, whatever the timeout
    b.execute("PRAGMA busy_timeout=2500")
    b.execute("BEGIN")
    b.count()
    a.execute("BEGIN IMMEDIATE")
    println("  B has read in BEGIN, A holds BEGIN IMMEDIATE; B writes, timeout 2500: ${attempt { b.execute("INSERT INTO t VALUES(4)") }}")
    a.execute("ROLLBACK")
    b.execute("ROLLBACK")
    println("  files while open: ${files(dir)}")
    val alone = scratch("two-alone")
    a.execute("INSERT INTO t VALUES(5)")
    file.copyTo(File(alone, "base.db"))
    val copy = try { open(File(alone, "base.db"), 0).use { "${it.count()} rows" } } catch (e: Exception) { "${e.message}" }
    println("  rows committed: ${a.count()}; a copy of base.db alone, made while open, has: $copy")
    a.close()
    b.close()
    println("  files after closing both: ${files(dir)}")
}

/** A second instance of the app: waits for the file "go", saves books that have authors in common with the other one. */
fun peer(dir: File, tag: String, count: Int) {
    App(dir, "bundled").use { app ->
        println("ready")
        System.out.flush()
        while (!File(dir, "go").exists()) Thread.sleep(5)
        var saved = 0
        var refused = 0
        val errors = HashMap<String, Int>()
        repeat(count) { i ->
            val book = makeBook(i, Random(i.toLong()), tag).apply { authors = setOf("Peer Author $i") }
            if (app.wrapper.saveBookInfo(book)) saved++ else refused++
            takeErrors().forEach { errors.merge(it.replace(Regex("\\d+"), "N").take(150), 1, Int::plus) }
        }
        println("$tag: saveBookInfo true $saved, false $refused; logged errors $errors")
    }
}

private fun instances(base: File) {
    val dir = scratch("two-apps").also { copyDb(base, it) }
    val java = ProcessHandle.current().info().command().get()
    val peers = listOf("peera", "peerb").map { tag ->
        ProcessBuilder(
            java, "-Xmx512m", "--enable-native-access=ALL-UNNAMED", "-Dphase0.root=${ROOT.absolutePath}", "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-cp", System.getProperty("java.class.path"), "phase0.MainKt", "peer", dir.absolutePath, tag, "200",
        ).directory(File("/")).redirectErrorStream(true).start()
    }
    val readers = peers.map { it.inputStream.bufferedReader() }
    readers.forEach { r -> while (true) { val line = r.readLine() ?: error("peer died"); if (line == "ready") break } }
    File(dir, "go").createNewFile()
    println("two processes save 200 books each at the same time, the same new author for book i:")
    readers.forEach { r -> r.forEachLine { if (it.startsWith("peer")) println("  $it") } }
    peers.forEach { it.waitFor() }
    val file = File(dir, "base.db")
    println("  books of the two: ${one("bundled", file, "SELECT COUNT(*) FROM book WHERE filename LIKE 'peer%'")}, " +
        "without author: ${one("bundled", file, "SELECT COUNT(*) FROM book b WHERE filename LIKE 'peer%' AND NOT EXISTS(SELECT 1 FROM book_author WHERE book=b._id)")}, " +
        "integrity ${one("bundled", file, "PRAGMA integrity_check")}")
}

fun twoTest(base: File) {
    for (journal in listOf("truncate", "wal")) locks(journal)
    instances(base)
}
