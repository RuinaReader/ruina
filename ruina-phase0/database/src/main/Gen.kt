// Made-up books, written with the app's own save functions.
package phase0

import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudioSeries
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.OverviewCacheRecord
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.ReadingSession
import kotlin.random.Random

val TITLE_WORDS = listOf(
    "war", "War", "WAR", "peace", "the", "island", "Zebra", "apple", "éclair", "Éclair", "naïve",
    "война", "Война", "ВОЙНА", "мир", "Мир", "толстой", "Толстой", "ёж", "Ёлка", "еж", "щука", "Щука", "йод", "Иван",
    "Müller", "müller", "MÜLLER", "Muller", "Mueller", "Äpfel", "äpfel", "Öl", "Über", "über", "Straße", "STRASSE", "Zauberberg",
    "Istanbul", "İstanbul", "istanbul", "ışık", "IŞIK", "Irmak", "ırmak", "ilk", "İlk",
    "O'Brien", "rock'n'roll", "\"quoted\"", "100%", "%", "a_b", "_", "snake_case", "back\\slash", "[bracket]", "star*", "why?",
    "😀", "📚", "𝔘nicode", "ﬁn", "σοφία", "ΣΟΦΊΑ", "ς", "Kelvin K", "ſ", "ǅ", "ẞ", "Ⅻ", "ｆｕｌｌ", "ＦＵＬＬ",
)
val AUTHORS = listOf(
    "Лев Толстой", "толстой Алексей", "Фёдор Достоевский", "Антон Чехов", "Isaac Asimov", "isaac newton", "Ursula K. Le Guin",
    "Jürgen Müller", "Thomas Mann", "İlhan Berk", "Orhan Pamuk", "Flann O'Brien", "Ärzte, Die", "Zola, Émile", "Ærø", "Åke",
    "Жюль Верн", "Ёрш Ершов", "_underscore_", "100% Author", "Emoji 😀", "Stanisław Lem", "Čapek", "de la Mare",
)
val SERIES = listOf(
    "Война и мир", "война и мир", "Discworld", "discworld", "Müller-Krimis", "İstanbul Üçlemesi", "O'Brien's", "100%", "a_b", "😀 series",
    "Ärger", "Zebra", "apple", "Ёжики", "Ежи", "Яблоко",
) + (1..150).map { "Series %03d".format(it) }
val KEYWORDS = listOf("fiction", "Fiction", "классика", "Классика", "Über", "a_b", "100%", "😀", "o'neil", "history")
val LANGUAGES = listOf("en", "ru", "de", "tr", "fr", "uk", null)

const val BASE_TIME = 1_700_000_000_000L

fun makeBook(i: Int, random: Random, tag: String = "b"): BookInfo {
    val inSync = i % 3 == 0
    val dir = if (inSync) "stream:/files/shelf${i % 17}" else "/storage/emulated/0/Books/shelf${i % 17}"
    val archived = i % 41 == 5
    val path = if (archived) "$dir/pack$i.zip@/$tag$i.fb2" else "$dir/$tag$i.epub"
    val fi = FileInfo(path)
    fi.dirPath = dir
    fi.fileName = "$tag$i." + if (archived) "fb2" else "epub"
    fi.size = 1000L + random.nextInt(5_000_000)
    fi.fingerprint = "fp-$tag-%08d".format(i)
    fi.modificationTime = BASE_TIME - random.nextInt(1_000_000_000)
    // A third was read; some at exactly the same time, as after a restore
    fi.lastAccessTime = if (i % 3 != 1) 0 else if (i % 30 == 1) BASE_TIME else BASE_TIME - random.nextInt(1_000_000_000)
    val b = BookInfo(fi)
    fun words(n: Int) = (1..n).joinToString(" ") { TITLE_WORDS[random.nextInt(TITLE_WORDS.size)] }
    b.title = when {
        i % 97 == 0 -> null
        i % 89 == 0 -> "Same title"
        i % 83 == 0 -> " " + words(2)
        else -> words(1 + random.nextInt(4))
    }
    if (i % 13 != 0) {
        val authors = LinkedHashSet<String>()
        repeat(1 + if (random.nextInt(5) == 0) 2 else 0) {
            // later authors have lower or higher ids than earlier ones: GROUP_CONCAT order shows
            authors.add(if (random.nextInt(3) == 0) "Author %04d".format(random.nextInt(600)) else AUTHORS[random.nextInt(AUTHORS.size)])
        }
        b.authors = authors
    }
    if (i % 3 != 2) {
        b.series = SERIES[random.nextInt(SERIES.size)]
        b.seriesNumber = if (i % 11 == 0) null else random.nextInt(20)
    }
    if (i % 4 == 0) b.keywords = setOf(KEYWORDS[random.nextInt(KEYWORDS.size)], KEYWORDS[random.nextInt(KEYWORDS.size)])
    if (i % 2 == 0) b.genresIds = setOf(listOf(100, 101, 102, 7, 8, 9)[random.nextInt(6)], 1 + random.nextInt(20))
    if (i % 19 == 0) b.unsupportedGenres = setOf("weird_${random.nextInt(4)}")
    b.language = LANGUAGES[random.nextInt(LANGUAGES.size)]
    if (i % 5 == 0) b.description = "Описание — Beschreibung 'quoted' $i " + "x".repeat(random.nextInt(400))
    b.format = if (archived) DocumentFormat.FB2 else DocumentFormat.EPUB
    b.domVersion = 20200824
    b.blockRenderingFlags = 0x7b
    b.rating = if (i % 7 == 0) 1 + random.nextInt(5) else 0
    b.readingStatus = BookInfo.ReadingStatus.byOrdinal(if (i % 6 == 0) 1 + random.nextInt(3) else 0)
    if (i % 101 == 0) b.isFileMissing = true
    b.encryption = if (i % 53 == 0) BookEncryption.entries.last() else BookEncryption.entries.first()
    if (i % 71 == 0) b.extraData = java.io.ByteArrayOutputStream().also { out -> java.io.ObjectOutputStream(out).use { it.writeObject("extra $i") } }.toByteArray()
    if (i % 5 == 1) {
        b.addBookmark(Bookmark().apply {
            type = Bookmark.TYPE_LAST_POSITION; startPos = "/body/p[$i]"; percent = random.nextInt(10001)
            timeStamp = BASE_TIME + i; readingTime = 1000L * i; posText = "Позиция $i"
        })
    }
    if (i % 25 == 0) repeat(3) { n ->
        b.addBookmark(Bookmark().apply {
            type = Bookmark.TYPE_COMMENT; startPos = "/body/p[$i]/text().$n"; endPos = "/body/p[$i]/text().${n + 5}"
            percent = 100 * n; timeStamp = BASE_TIME + i + n; titleText = "Глава $n"; setCommentText("note ' % _ 😀 $n")
        })
    }
    return b
}

fun fill(app: App, books: Int, seed: Int = 20261228) {
    val w = app.wrapper
    val random = Random(seed)
    val saved = ArrayList<BookInfo>()
    app.db.beginTransaction()
    for (i in 1..books) {
        val b = makeBook(i, random)
        check(w.saveBookInfo(b)) { "book $i not saved" }
        saved.add(b)
    }
    for (i in 0 until 4000) {
        val b = saved[random.nextInt(saved.size / 3)]
        w.saveReadingSession(ReadingSession(bookId = b.id!!, startTime = BASE_TIME - random.nextInt(2_000_000_000), duration = 1000L + random.nextInt(3_600_000)))
    }
    for (i in 0 until books step 9) w.saveBookCoverData(saved[i], ByteArray(20_000 + i % 1000) { (it * 31 + i).toByte() })
    for ((n, name) in SERIES.take(40).withIndex()) {
        val member = saved.firstOrNull { it.series == name } ?: continue
        w.saveSeriesIcon(name, if (n % 3 == 0) member.id else null, if (n % 3 == 1) ByteArray(30_000) { n.toByte() } else null, BASE_TIME + n)
    }
    for ((n, q) in listOf("война", "Müller", "O'Brien", "100%", "İstanbul", "a_b", "😀").withIndex()) {
        w.saveBookSearchHistoryItem(DBService.SearchHistoryItem(BASE_TIME + n, q))
        if ('\'' !in q) {
            w.saveTextSearchHistoryItem(DBService.SearchHistoryItem(BASE_TIME + n, q, n % 2 == 0, n % 3 == 0))
            w.saveDefinitionHistoryItem(DBService.SearchHistoryItem(BASE_TIME + n, q))
        }
    }
    for (i in 1..5) w.saveOverviewCacheRecord(OverviewCacheRecord("key$i", "page", saved[i].id, saved[i].fileInfo.pathNameWA!!, BASE_TIME, i % 2 == 0, "s", "b", 1, "{}", ByteArray(100), BASE_TIME + i))
    val titles = listOf("война и мир", "Война и мир", "Zebra", "apple", "Äpfel", "äpfel", "İz", "iz", "Ёж", "Zauberberg")
    w.saveAudiobooks(titles.mapIndexed { n, t ->
        AudiobookInfo(
            folderPath = "/storage/audio/$n", folderName = "$n", title = t,
            series = AudioSeries(rootPath = "/storage/audio/s${n % 3}", name = "S${n % 3}", displayName = "Серия ${n % 3}"),
            chapters = (1..5).map { c -> AudioChapter(title = "Ch $c", fileName = if (c % 2 == 0) "B$c.mp3" else "a$c.mp3", uri = "file:///storage/audio/$n/$c", sortOrder = c / 3, durationMs = 60_000L * c) },
            progress = if (n % 2 == 0) AudiobookProgress(0, 1, 5000, BASE_TIME) else null,
        )
    })
    saved.lastOrNull()?.let { w.setCurrentBook(it.fileInfo.pathNameWA!!, BASE_TIME) }
    app.db.setTransactionSuccessful()
    app.db.endTransaction()
}
