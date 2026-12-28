// Every read function of DBWrapper, run on several SQLite builds; the answers are compared with Android 6's.
package phase0

import android.database.sqlite.SQLiteDatabase
import phase0.db.LikeToGlob
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBService.BookFilterType.*
import org.eu.nl.syu.yareader.db.DBService.BookSortType.*
import org.eu.nl.syu.yareader.db.DBWrapper
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.FileInfo
import java.io.File

/** What a query answered: one line per item, in the order given. [ordered] says whether the app shows that order. */
class Answer(val lines: List<String>, val keys: List<String?> = emptyList(), val errors: List<String> = emptyList())

class Query(val name: String, val at: String, val run: (DBWrapper) -> Answer)

private fun books(list: Collection<BookInfo>?, key: ((BookInfo) -> String?)? = null): Answer {
    val l = list?.toList().orEmpty()
    return Answer(l.map { "${it.id}" }, if (key == null) emptyList() else l.map(key))
}

private fun full(b: BookInfo) = listOf(
    b.id, b.fileInfo.pathNameWA, b.title, b.authors?.toSortedSet(), b.series, b.seriesNumber, b.keywords?.toSortedSet(),
    b.genresIds?.toSortedSet(), b.unsupportedGenres?.toSortedSet(), b.language, b.description, b.fileInfo.lastAccessTime,
    b.rating, b.readingStatus, b.encryption, b.extraData?.size, b.isFileMissing,
    b.allBookmarks.map { "${it.id}:${it.type}:${it.percent}:${it.startPos}:${it.commentText}" }.sorted(),
).joinToString("¦")

val SEARCHES = listOf(
    "толстой", "Толстой", "ТОЛСТОЙ", "тОлСтОй", "война", "ВОЙНА", "война мир", "Война Мир", "ёж", "Ёж", "ЁЖ", "еж", "щука", "ЩУКА", "йод",
    "müller", "Müller", "MÜLLER", "muller", "äpfel", "ÄPFEL", "über", "ÜBER", "straße", "STRAẞE", "strasse", "éclair", "ÉCLAIR",
    "istanbul", "Istanbul", "ISTANBUL", "İstanbul", "İSTANBUL", "ışık", "IŞIK", "ışIk", "irmak", "IRMAK", "ilk", "İLK",
    "o'brien", "O'BRIEN", "rock'n'roll", "\"quoted\"", "100%", "%", "a_b", "_", "back\\slash", "[bracket]", "star*", "why?",
    "😀", "📚", "nicode", "ﬁn", "σοφία", "ΣΟΦΊΑ", "σ", "Σ", "ς", "kelvin k", "s", "ǆ", "ß", "ẞ", "ⅻ", "ｆｕｌｌ",
    "asimov", "ASIMOV", "discworld", "series 01", "zzzz-nothing", "", "   ",
)

fun queries(db: File): List<Query> {
    fun ids(table: String, where: String) = one("bundled", db, "SELECT _id FROM $table WHERE $where")
    val asimov = ids("author", "name='Isaac Asimov'")
    val tolstoy = ids("author", "name='Лев Толстой'")
    val series = ids("series", "name='Discworld'")
    val keyword = ids("keyword", "name='классика'")
    val title: (BookInfo) -> String? = { it.title }
    val seriesKey: (BookInfo) -> String? = { it.series }
    val timeKey: (BookInfo) -> String? = { it.fileInfo.lastAccessTime.toString() }
    val list = ArrayList<Query>()
    fun q(name: String, at: String, run: (DBWrapper) -> Answer) = list.add(Query(name, at, run))
    fun filters(vararg f: Pair<DBService.BookFilterType, String>) =
        DBService.BookFilters().apply { f.forEach { add(DBService.BookFilter(it.first, it.second)) } }
    val none = DBService.BooksSorting()

    for ((sort, line, key) in listOf(
        Triple(SortNone, 863, null), Triple(SortByAuthor, 1064, null), Triple(SortByTitle, 1065, title),
        Triple(SortBySeries, 1066, seriesKey), Triple(SortByLastReadTime, 1067, timeKey),
    )) for (desc in listOf(false, true)) {
        if (sort == SortNone && desc) continue
        q("loadBookList $sort${if (desc) " desc" else ""}", "DBWrapper.kt:$line") {
            books(it.loadBookList(DBService.BooksSorting(sort, desc), filters()), key)
        }
    }
    val text = listOf("толстой" to FilterAuthor, "ТОЛСТОЙ" to FilterAuthor, "müller" to FilterAuthor, "MÜLLER" to FilterAuthor,
        "Война" to FilterSeries, "ВОЙНА" to FilterSeries, "istanbul" to FilterSeries, "ärger" to FilterSeries, "discworld" to FilterSeries,
        "КЛАССИКА" to FilterKeyword, "über" to FilterKeyword, "fiction" to FilterKeyword)
    for ((value, type) in text) q("filter $type '$value'", "DBWrapper.kt:${when (type) { FilterAuthor -> 901; FilterSeries -> 921; else -> 1001 }}") {
        books(it.loadBookList(DBService.BooksSorting(SortByTitle), filters(type to value)), title)
    }
    q("filter FilterAuthor with a quote (O'Brien)", "DBWrapper.kt:901") { books(it.loadBookList(none, filters(FilterAuthor to "O'Brien"))) }
    for ((name, f) in listOf(
        "authorId" to filters(FilterAuthorId to asimov), "two authorIds" to filters(FilterAuthorId to asimov, FilterAuthorId to tolstoy),
        "seriesId" to filters(FilterSeriesId to series), "genre 100 (parent)" to filters(FilterGenreId to "100"),
        "genre 7" to filters(FilterGenreId to "7"), "genre unsupported" to filters(FilterGenreId to "${DBService.UnsupportedGenreIdBase + 1}"),
        "keywordId" to filters(FilterKeywordId to keyword), "language ru" to filters(FilterLanguage to "ru"),
        "status 1" to filters(FilterStatus to "1"), "rating 5" to filters(FilterRating to "5"),
        "encrypted" to filters(FilterEncrypted to "1"), "not encrypted" to filters(FilterEncrypted to "0"),
        "combined" to filters(FilterAuthorId to asimov, FilterGenreId to "100", FilterLanguage to "en", FilterLanguage to "de"),
    )) for (sort in listOf(SortByTitle, SortByAuthor)) q("filter $name, $sort", "DBWrapper.kt:863") {
        books(it.loadBookList(DBService.BooksSorting(sort), f), if (sort == SortByTitle) title else null)
    }
    for (s in SEARCHES) q("searchBooks '$s'", "DBWrapper.kt:1240") { books(it.searchBooks(s, DBService.BooksSorting(SortByTitle)), title) }
    for (s in listOf("война", "Müller")) for (sort in listOf(SortByAuthor, SortBySeries, SortByLastReadTime))
        q("searchBooks '$s', $sort", "DBWrapper.kt:1240") { books(it.searchBooks(s, DBService.BooksSorting(sort, true))) }

    q("loadRecentBooks 30", "DBWrapper.kt:621") { books(it.loadRecentBooks(30), timeKey) }
    q("loadRecentBooks all", "DBWrapper.kt:621") { books(it.loadRecentBooks(100000), timeKey) }
    q("loadMissingBooks", "DBWrapper.kt:662") { books(it.loadMissingBooks()) }
    q("loadAllReadingInfo", "DBWrapper.kt:3029") { books(it.loadAllReadingInfo()) }
    q("loadBookPaths", "DBWrapper.kt:647") { Answer(it.loadBookPaths().sorted()) }
    q("every field of every book", "DBContract.kt:300 (SQL_QUERY_ALL)") { w -> Answer(w.loadBookList(none, filters())!!.map(::full).sorted()) }
    for (n in listOf(1, 26, 101, 205)) {
        val path = "/storage/emulated/0/Books/shelf${n % 17}/b$n.epub"
        q("findBooksByPathName #$n", "DBWrapper.kt:314") { books(it.findBooksByPathName(path)) }
        q("findBooksByFingerprint #$n", "DBWrapper.kt:329") { books(it.findBooksByFingerprint("fp-b-%08d".format(n))) }
        q("loadBookInfo #$n", "DBWrapper.kt:146") { books(listOfNotNull(it.loadBookInfo(FileInfo(path)))) }
        q("findBooks by metadata #$n", "DBWrapper.kt:2400") { w ->
            val b = w.findBooksByFingerprint("fp-b-%08d".format(n))?.first()
            if (b == null) Answer(emptyList()) else {
                val probe = BookInfo(b).apply { id = null; fileInfo.fingerprint = null }
                books(w.findBooks(probe))
            }
        }
    }
    for (type in DBService.HandbookType.entries) q("getHandbook $type", "DBWrapper.kt:1096") { w ->
        Answer(w.getHandbook(type).map { "${it.id}=${it.name}" }.sorted())
    }
    q("getHandbook HandbookLanguage, order", "DBWrapper.kt:2026") { w ->
        Answer(w.getHandbook(DBService.HandbookType.HandbookLanguage).sortedBy { it.id }.map { "${it.name}" })
    }
    q("book search history", "DBWrapper.kt:1135") { w -> Answer(w.loadBookSearchHistory(50)!!.map { "${it.timeStamp} ${it.searchQuery}" }) }
    q("text search history", "DBWrapper.kt:1284") { w -> Answer(w.loadTextSearchHistory(50)!!.map { "$it" }) }
    q("definition history", "DBWrapper.kt:1401") { w -> Answer(w.loadDefinitionHistory(50)!!.map { "$it" }) }
    q("global reading history", "DBWrapper.kt:3338") { w -> Answer(w.loadGlobalReadingHistory().map { "${it.id} ${it.bookId} ${it.startTime} ${it.duration}" }) }
    q("reading history of one book", "DBWrapper.kt:3388") { w ->
        val id = w.loadGlobalReadingHistory().first().bookId
        Answer(w.loadBookReadingHistory(id).map { "${it.id} ${it.startTime}" })
    }
    q("series icons", "DBWrapper.kt:1773") { w -> Answer(w.loadSeriesIcons()!!.map { "${it.key}=${it.value}" }.sorted()) }
    q("series picture", "DBWrapper.kt:1796") { w -> Answer(listOf("${w.loadSeriesPicture("война и мир")?.size} ${w.loadSeriesPicture("Война и мир")?.size}")) }
    q("current book", "DBWrapper.kt:1505") { Answer(listOf(it.getCurrentBook())) }
    q("recent overview cache", "DBWrapper.kt:490") { w -> Answer(w.loadRecentOverviewCacheRecords(10)!!.map { "${it.cacheKey} ${it.updatedAt}" }) }
    q("audiobooks (ORDER BY title COLLATE NOCASE)", "DBWrapper.kt:3474") { w -> Answer(w.loadAudiobooks().map { it.title }) }
    q("audio chapters (sort_order, file_name COLLATE NOCASE)", "DBWrapper.kt:3677") { w ->
        Answer(w.loadAudiobooks().flatMap { b -> b.chapters.map { "${b.folderName}/${it.fileName}" } })
    }
    q("covers", "DBWrapper.kt:347") { w ->
        Answer(w.loadRecentBooks(200)!!.map { "${it.id}:${w.getBookCoverData(it)?.contentHashCode()}" }.sorted())
    }
    return list
}

fun answers(dir: File, engine: String, list: List<Query>): Map<String, Answer> = App(dir, engine.removeSuffix("+glob")).use { app ->
    SQLiteDatabase.rewrite = if (engine.endsWith("+glob")) LikeToGlob::rewrite else null
    list.associate { q ->
        takeErrors()
        val a = try {
            q.run(app.wrapper)
        } catch (e: Exception) {
            Answer(emptyList(), errors = listOf(e.toString()))
        }
        q.name to Answer(a.lines, a.keys, a.errors + takeErrors())
    }
}

class Difference(val query: Query, val kind: String, val detail: String)

fun compare(q: Query, reference: Answer, other: Answer): Difference? {
    if (other.errors.isNotEmpty() || reference.errors.isNotEmpty()) {
        val where = listOfNotNull("reference".takeIf { reference.errors.isNotEmpty() }, "other".takeIf { other.errors.isNotEmpty() })
        return Difference(q, "ERROR in ${where.joinToString(" and ")}", (other.errors + reference.errors).first().take(160))
    }
    if (reference.lines == other.lines) return null
    val detail = "reference ${reference.lines.size} items, other ${other.lines.size}"
    if (reference.lines.sorted() != other.lines.sorted()) return Difference(q, "DIFFERENT ITEMS", detail)
    // Same items. If the sort keys come in the same order, only items with equal keys changed places
    val onlyTies = reference.keys.isNotEmpty() && reference.keys == other.keys
    val moved = reference.lines.indices.count { reference.lines[it] != other.lines[it] }
    return Difference(q, if (onlyTies) "order among equal keys" else "ORDER", "$moved of ${reference.lines.size} positions differ")
}

fun runQueries(db: File, reference: String, others: List<String>) {
    val list = queries(db)
    fun dirFor(engine: String) = scratch("q-$engine").also { copyDb(db, it) }
    val ref = answers(dirFor(reference), reference, list)
    println("${list.size} queries; reference engine: $reference")
    println("queries with errors on the reference: " + ref.values.count { it.errors.isNotEmpty() })
    println("sizes on the reference, searches: " + SEARCHES.joinToString { "'$it'=${ref.getValue("searchBooks '$it'").lines.size}" })
    for (engine in others) {
        val got = answers(dirFor(engine), engine, list)
        val differences = list.mapNotNull { compare(it, ref.getValue(it.name), got.getValue(it.name)) }
        println("\n=== $engine against $reference: ${list.size - differences.size} same, ${differences.size} differ")
        for ((kind, group) in differences.groupBy { it.kind }) {
            println("  -- $kind: ${group.size}")
            for (d in group) {
                val extra = if (d.query.name.startsWith("searchBooks") || d.query.name.startsWith("filter ")) "" else ""
                println("     ${d.query.at}  ${d.query.name}: ${d.detail}$extra")
            }
        }
    }
}
