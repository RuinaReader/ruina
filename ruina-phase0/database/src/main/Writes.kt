// Every writing function of DBWrapper on two SQLite builds, starting from the same file: are the files the same after?
package phase0

import org.eu.nl.syu.yareader.backup.ReadingInfoBackup
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.OverviewCacheRecord
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.eu.nl.syu.yareader.audio.AudioSeries
import java.io.File
import kotlin.random.Random

private fun exercise(app: App): List<String> {
    val w = app.wrapper
    val log = ArrayList<String>()
    fun step(name: String, run: () -> Any?) {
        takeErrors()
        val result = try {
            run().toString()
        } catch (e: Exception) {
            "threw ${e.javaClass.simpleName}: ${e.message?.take(120)}"
        }
        val errors = takeErrors()
        log.add("$name -> $result" + if (errors.isEmpty()) "" else "  ERRORS ${errors.first().take(150)}")
    }
    fun book(n: Int) = w.findBooksByFingerprint("fp-b-%08d".format(n))!!.first()
    step("save new") { w.saveBookInfo(makeBook(9001, Random(1), "new")) }
    step("save changed") {
        w.saveBookInfo(book(10).apply { title = "Новое 'название' %_ 😀"; authors = setOf("New Author", "Лев Толстой"); series = "New series"; keywords = setOf("new"); genresIds = setOf(3); rating = 4 })
    }
    step("save with bookmarks changed") {
        w.saveBookInfo(book(25).apply { setBookmarks(allBookmarks.drop(2)); addBookmark(Bookmark().apply { type = Bookmark.TYPE_COMMENT; startPos = "/x"; endPos = "/y"; timeStamp = BASE_TIME }) })
    }
    step("save unknown id, same path") { w.saveBookInfo(BookInfo(book(26)).apply { id = null; rating = 0 }) }
    step("remove") { w.removeBookInfo(book(11)) }
    step("remove with reading sessions and series icon") { w.removeBookInfo(book(1)) }
    step("cover replace") { w.saveBookCoverData(book(10), ByteArray(100) { 1 }) }
    step("cover delete") { w.saveBookCoverData(book(19), null) }
    step("missing") { w.markBookMissing(book(12).id!!) }
    step("not missing") { w.clearBookMissing(book(12).id!!) }
    step("encryption") { w.setBookEncryption(book(13).id!!, BookEncryption.entries.last()) }
    step("move by fingerprint") { w.updateBookPathByFingerprint("fp-b-00000014", "stream:/files/moved.epub", "stream:/files", "moved.epub") }
    step("updateMissingBooks") { w.updateMissingBooks(setOf("stream:/files/shelf3/b3.epub")) }
    step("portBookInfo") { w.portBookInfo(book(31).id!!, book(32).id!!) }
    step("remove from recent") { w.removeBooksFromRecent(book(15)) }
    step("restoreReadingInfo") {
        val a = BookInfo(book(16)).apply { rating = 5; title = "Restored"; addBookmark(Bookmark().apply { type = Bookmark.TYPE_LAST_POSITION; startPos = "/z"; percent = 9000; timeStamp = BASE_TIME; readingTime = 1 }) }
        val placeholder = makeBook(9002, Random(2), "gone")
        w.restoreReadingInfo(listOf(a, placeholder), true, listOf(ReadingInfoBackup.ReadingHistoryEntry("fp-b-00000016", BASE_TIME, 5)))
    }
    step("reading session") { w.saveReadingSession(ReadingSession(bookId = book(17).id!!, startTime = BASE_TIME, duration = 7)) }
    step("reading session of no book") { w.saveReadingSession(ReadingSession(bookId = 999_999, startTime = 1, duration = 1)) }
    step("delete sessions of a day") { w.deleteReadingSessionsByBookAndDay(book(17).id!!, BASE_TIME - 1, BASE_TIME + 1) }
    step("search history") { w.saveBookSearchHistoryItem(DBService.SearchHistoryItem(BASE_TIME + 100, "x'y")) }
    step("search history, same time twice") { w.saveBookSearchHistoryItem(DBService.SearchHistoryItem(BASE_TIME + 100, "again")) }
    step("search history remove") { w.removeBookSearchHistoryItem(DBService.SearchHistoryItem(BASE_TIME, "")) }
    step("text search twice") { w.saveTextSearchHistoryItem(DBService.SearchHistoryItem(BASE_TIME + 200, "мир")); w.saveTextSearchHistoryItem(DBService.SearchHistoryItem(BASE_TIME + 201, "мир", true, true)) }
    step("text search twice, with a quote") { w.saveTextSearchHistoryItem(DBService.SearchHistoryItem(BASE_TIME + 202, "a'b")); w.saveTextSearchHistoryItem(DBService.SearchHistoryItem(BASE_TIME + 203, "a'b")) }
    step("definition twice") { w.saveDefinitionHistoryItem(DBService.SearchHistoryItem(BASE_TIME + 300, "Öl")); w.saveDefinitionHistoryItem(DBService.SearchHistoryItem(BASE_TIME + 301, "Öl")) }
    step("current book twice") { w.setCurrentBook("stream:/files/a'b.epub", BASE_TIME + 1); w.setCurrentBook("stream:/files/a'b.epub", BASE_TIME + 2) }
    step("rename series into another") { w.renameSeries("Discworld", "discworld") }
    step("disband series") { w.disbandSeries("Zebra") }
    step("series icon") { w.saveSeriesIcon("Яблоко", null, ByteArray(10), BASE_TIME) }
    step("group into series") { w.groupIntoSeries("Grouped", mapOf(book(40).id!! to 1, book(41).id!! to 2), true) }
    step("add to series") { w.addBooksToSeries(listOf(book(42).id!!, book(43).id!!), "Grouped") }
    step("forget icons") { w.forgetIconsOfEmptySeries() }
    step("overview cache") { w.saveOverviewCacheRecord(OverviewCacheRecord("key1", "page", 3, "p", 1, true, "s", "b", 2, "{}", null, BASE_TIME)) }
    step("overview cache clears") { listOf(w.clearOverviewCacheByPathKey("p"), w.clearOverviewCacheByType("page"), w.clearOverviewCacheByBookId(3), w.clearOverviewCache()) }
    step("audiobooks save again") { w.saveAudiobooks(w.loadAudiobooks().take(3)) }
    step("audio progress") { w.saveAudiobookProgress(AudiobookProgress(w.loadAudiobooks().first().id!!, 2, 3, BASE_TIME)) }
    step("audio series") { w.saveAudiobookSeries(AudioSeries(rootPath = "/storage/audio/s1", name = "Renamed")) }
    step("clear histories") { listOf(w.clearTextSearchHistoryItem(), w.clearDefinitionHistoryItem()) }
    step("unset current book") { w.unsetCurrentBook() }
    step("save after all that") { w.saveBookInfo(makeBook(9003, Random(3), "last")) }
    return log
}

/** Every table of the file, with times of "now" masked. */
fun dump(engine: String, file: File): List<String> {
    val now = System.currentTimeMillis()
    val out = ArrayList<String>()
    for (t in rows(engine, file, "SELECT name FROM sqlite_master WHERE type='table' ORDER BY name").map { it[0]!! }) {
        // quote(): blobs as hex, whatever the driver makes of a blob read as text
        val columns = rows(engine, file, "PRAGMA table_info($t)").joinToString { "quote(${it[1]})" }
        val content = rows(engine, file, "SELECT $columns FROM $t").map { row ->
            row.joinToString("|") { v -> v?.toLongOrNull()?.takeIf { kotlin.math.abs(it - now) < 3_600_000 }?.let { "NOW" } ?: v.toString() }
        }.sorted()
        content.forEach { out.add("$t: $it") }
    }
    return out
}

fun writesTest(base: File, engines: List<String>) {
    val results = engines.map { engine ->
        val dir = scratch("w-$engine").also { copyDb(base, it) }
        val log = App(dir, engine).use { exercise(it) }
        Triple(engine, log, dump(engine, File(dir, "base.db")))
    }
    val (refName, refLog, refDump) = results.first()
    println("on $refName:")
    refLog.forEach { println("  $it") }
    for ((engine, log, content) in results.drop(1)) {
        val differentSteps = refLog.indices.filter { refLog[it].substringBefore("  ERRORS") != log[it].substringBefore("  ERRORS") || ("ERRORS" in refLog[it]) != ("ERRORS" in log[it]) }
        val onlyRef = refDump.toSet() - content.toSet()
        val onlyOther = content.toSet() - refDump.toSet()
        println("$engine against $refName: steps that answered differently: ${differentSteps.size}; rows only in $refName: ${onlyRef.size}, only in $engine: ${onlyOther.size} (of ${refDump.size})")
        differentSteps.take(5).forEach { println("    ${refLog[it]}\n    ${log[it]}") }
        (onlyRef.take(3) + onlyOther.take(3)).forEach { println("    ${it.take(200)}") }
        val dir = File(ROOT, "work/w-$engine")
        println("  $engine file after: integrity=${one(engine, File(dir, "base.db"), "PRAGMA integrity_check")}, foreign keys broken=${rows(engine, File(dir, "base.db"), "PRAGMA foreign_key_check").size}")
    }
}
