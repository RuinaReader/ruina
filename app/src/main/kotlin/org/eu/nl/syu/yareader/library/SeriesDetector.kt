/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.eu.nl.syu.yareader.library

import org.eu.nl.syu.yareader.models.BookInfo

/**
 * Books that look as if they belong together, though their files don't say so.
 *
 * @property isNew false if there is a series of that name already, to which they would be added.
 */
data class SeriesSuggestion(val name: String, val books: List<Numbered>, val isNew: Boolean) {
    /** @property number null if there is none, or one that isn't whole: the library can't keep that. */
    data class Numbered(val book: BookInfo, val number: Int?)
}

/**
 * What is known about a series that the user makes of some books.
 *
 * @property name what it may be called, null if the books don't agree on that.
 * @property numbers the number of each book, by its id.
 */
data class SeriesDraft(val name: String?, val numbers: Map<Long, Int?>)

/**
 * Finds series by the titles of books, or by the names of their files: "Dune, Book 2", "Dune Vol. 2", "Dune #2".
 *
 * It only guesses. The user has to be asked before anything is made of it.
 */
object SeriesDetector {
    /** @property names what the series may be called; the first is the most likely one. */
    internal data class Guess(val names: List<String>, val number: Double)

    private class Entry(val book: BookInfo, val name: String, val number: Double) {
        val key = keyOf(name)
        val authors = authorsOf(book)
    }

    /**
     * @param books the whole library: a book can also belong to a series that is there already.
     * @param isOpen whether the user may be asked about a book.
     * @param isNameOpen whether the user may be asked about a new series, by its [keyOf].
     */
    fun find(books: List<BookInfo>, isOpen: (BookInfo) -> Boolean = { true }, isNameOpen: (String) -> Boolean = { true }): List<SeriesSuggestion> {
        val series = books.filter { !it.series.isNullOrBlank() }.groupBy { keyOf(it.series!!) }
        var guesses = books.filter { it.series.isNullOrBlank() && it.id != null && isOpen(it) }
            .mapNotNull { book -> guess(book)?.let { book to it } }
        val found = ArrayList<SeriesSuggestion>()
        // A part of the title only counts if the whole doesn't lead to a series
        for (level in 0 until (guesses.maxOfOrNull { it.second.names.size } ?: 0)) {
            val entries = guesses.mapNotNull { (book, guess) -> guess.names.getOrNull(level)?.let { Entry(book, it, guess.number) } }
            val taken = HashSet<BookInfo>()
            for ((key, sameName) in entries.groupBy { it.key }) {
                for (group in byAuthor(sameName)) {
                    val existing = series[key].orEmpty().filter { book -> isSameAuthor(authorsOf(book), group.flatMapTo(HashSet()) { it.authors }) }
                    if (existing.isEmpty() && (group.distinctBy { it.number }.size < 2 || !isNameOpen(key))) continue
                    val name = (existing.map { it.series!!.trim() }.ifEmpty { group.map { it.name } })
                        .groupingBy { it }.eachCount().maxBy { it.value }.key
                    val numbered = group.sortedBy { it.number }.map { entry ->
                        SeriesSuggestion.Numbered(entry.book, whole(entry.number))
                    }
                    found.add(SeriesSuggestion(name, numbered, existing.isEmpty()))
                    group.mapTo(taken) { it.book }
                }
            }
            guesses = guesses.filter { it.first !in taken }
        }
        return found.sortedBy { it.name.lowercase() }
    }

    /** @param books they were chosen by the user, and can come from other series. */
    fun draft(books: List<BookInfo>): SeriesDraft {
        books.singleOrNull()?.let { book ->
            // Nothing confirms the guess here, so the title has to say that it is a volume: not "Fahrenheit 451"
            val guess = book.title?.takeIf { book.series.isNullOrBlank() }?.let { read(it, isFile = true) }
            return SeriesDraft(guess?.names?.last(), listOfNotNull(book.id).associateWith { guess?.number?.let(::whole) })
        }
        val guesses = books.map { book ->
            val series = book.series?.trim()?.ifEmpty { null }
            if (series != null) listOf(series) to book.seriesNumber else guess(book).let { it?.names.orEmpty() to it?.number?.let(::whole) }
        }
        // What only one of them says proves nothing
        val levels = 0 until (guesses.maxOfOrNull { it.first.size } ?: 0)
        val best = levels.flatMap { level -> guesses.mapNotNull { it.first.getOrNull(level) } }.distinctBy(::keyOf)
            .map { name -> name to guesses.count { (names, _) -> names.any { keyOf(it) == keyOf(name) } } }
            .filter { it.second > 1 }.maxByOrNull { it.second }
        // A number that was meant for another series would be wrong in this one
        val numbers = books.zip(guesses).mapNotNull { (book, guess) ->
            val isOfBest = best != null && guess.first.any { keyOf(it) == keyOf(best.first) }
            book.id?.let { it to guess.second.takeIf { isOfBest } }
        }.toMap()
        return SeriesDraft(best?.takeIf { it.second == books.size }?.first, numbers)
    }

    /** What makes a name the same in spite of capitals, spaces and punctuation. */
    fun keyOf(name: String): String = name.lowercase().filter { it.isLetterOrDigit() }

    private fun guess(book: BookInfo): Guess? {
        book.title?.let { read(it) }?.let { return it }
        val file = book.fileInfo.fileName?.ifBlank { null } ?: return null
        // "dune_vol_2.fb2.zip"
        val name = file.replace(EXTENSION, "").replace('_', ' ')
        val withoutAuthor = name.substringBefore(" - ").takeIf { it != name && authorKey(it) in authorsOf(book) }?.let { name.substringAfter(" - ") }
        return read(withoutAuthor ?: name, isFile = true)
    }

    /** @param isFile then a number alone means nothing: "scan 2" */
    internal fun read(text: String, isFile: Boolean = false): Guess? {
        // Asked about every book each time the library is loaded, and most titles have no number at all
        if (text.length > MAX_LENGTH || (text.none(Char::isDigit) && !WRITTEN_MARK.containsMatchIn(text))) return null
        val marked = MARKED.find(text)
        val bare = if (marked != null || isFile) null else
            BARE.findAll(text).firstOrNull { match -> (0 until match.range.first).any { text[it].isLetter() } }
        val digits = marked?.groupValues?.drop(2)?.first { it.isNotEmpty() } ?: bare?.groupValues?.get(1) ?: return null
        val number = numberOf(digits) ?: return null
        val before = (marked?.groupValues?.get(1) ?: text.substring(0, bare!!.range.first)).trim()
        // "The Chamber of Secrets (Harry Potter, #2)"
        val open = maxOf(before.lastIndexOf('('), before.lastIndexOf('['))
        val whole = if (open > maxOf(before.lastIndexOf(')'), before.lastIndexOf(']'))) before.substring(open + 1).trim() else before
        // "The Final Empire: Mistborn Book One"
        val part = PART.findAll(whole).lastOrNull()?.let { whole.substring(it.range.last + 1).trim() }
        return listOfNotNull(whole, part).map { it.replace(FULL_STOP, "") }.distinct().filter(::canBeName).ifEmpty { null }?.let { Guess(it, number) }
    }

    private fun whole(number: Double): Int? = number.toInt().takeIf { it.toDouble() == number }

    private fun canBeName(name: String): Boolean {
        val key = keyOf(name)
        return key.length >= 2 && key.any(Char::isLetter) && key !in MEANINGLESS
    }

    private fun numberOf(text: String): Double? {
        text.replace(',', '.').toDoubleOrNull()?.let { return it }
        val word = text.lowercase()
        return (WORDS.indexOf(word).takeIf { it >= 0 } ?: ROMANS.indexOf(word).takeIf { it >= 0 })?.let { it + 1.0 }
    }

    /** Books of the same name can still be by different people; one book often has several authors, not always the same ones. */
    private fun byAuthor(entries: List<Entry>): List<List<Entry>> {
        val groups = ArrayList<Pair<HashSet<String>, ArrayList<Entry>>>()
        for (entry in entries.filter { it.authors.isNotEmpty() }) {
            val matching = groups.filter { (authors, _) -> authors.any { it in entry.authors } }
            val group = matching.firstOrNull() ?: (HashSet<String>() to ArrayList<Entry>()).also(groups::add)
            for (other in matching.drop(1)) {
                group.first.addAll(other.first)
                group.second.addAll(other.second)
                groups.removeAll { it === other }
            }
            group.first.addAll(entry.authors)
            group.second.add(entry)
        }
        val unknown = entries.filter { it.authors.isEmpty() }
        // Without an author it can't be told which of several it is
        return if (unknown.isEmpty() || groups.size > 1) groups.map { it.second } else listOf(groups.singleOrNull()?.second.orEmpty() + unknown)
    }

    private fun isSameAuthor(a: Set<String>, b: Set<String>) = a.isEmpty() || b.isEmpty() || a.any { it in b }

    private fun authorsOf(book: BookInfo): Set<String> = book.authors.orEmpty().mapNotNullTo(HashSet(), ::authorKey)

    /** "Hyuuga, Natsu" is "Natsu Hyuuga". */
    private fun authorKey(author: String): String? =
        author.lowercase().split(NO_LETTERS).filter { it.isNotEmpty() }.sorted().joinToString("").ifEmpty { null }

    private val WORDS = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")
    private val ROMANS = listOf(
        "i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x", "xi", "xii", "xiii", "xiv", "xv", "xvi", "xvii", "xviii", "xix", "xx"
    )
    private val MEANINGLESS = setOf(
        "book", "volume", "vol", "part", "chapter", "untitled", "unknown", "document", "file", "scan", "image", "img", "page", "lecture", "the"
    )

    /** Whatever is longer is no title, and could keep the expressions busy for seconds. */
    private const val MAX_LENGTH = 500

    private const val NUMBER = "\\d{1,3}(?:[.,]\\d{1,2})?(?![\\p{L}\\p{N}])"
    private const val MARK = "volumes?|volumen|volumul|vol\\.?|book|bk\\.?|part|pt\\.?|tome|tomo|tom|band|bd\\.?|teil|libro|livre|cartea|partea|" +
        "том|книга|кн\\.?|часть"

    /** What is between the name and the number; a dash can also be the end of a name. */
    private const val GAP = "(?:\\s+[-–—]+(?=\\s)|[\\s,:;|(\\[])*"

    /** The words for a number are ordinary ones too: "The Book I Read". */
    private val WRITTEN = "(?:${(WORDS + ROMANS).sortedByDescending { it.length }.joinToString("|")})(?=\\s*(?:$|[:,;.()\\[\\]–—-]))"

    private val MARKED = Regex(
        "^(.+?)$GAP(?<![\\p{L}\\p{N}])(?:(?:$MARK)\\s*(?:[#№]\\s*)?($NUMBER|$WRITTEN)|v\\.?($NUMBER)|[#№]\\s*($NUMBER))", RegexOption.IGNORE_CASE
    )

    /** Without digits: "Book One". */
    private val WRITTEN_MARK = Regex("(?<![\\p{L}\\p{N}])(?:$MARK)\\s*(?:[#№]\\s*)?$WRITTEN", RegexOption.IGNORE_CASE)

    /** A number alone, after something with a letter in it. That is not part of the expression, which would take far longer. */
    private val BARE = Regex(",?\\s+($NUMBER)(?=\\s*(?:$|[:(\\[]|[-–—]\\s))")
    private val PART = Regex(":\\s+|\\s[-–—]\\s+")
    private val EXTENSION = Regex("(?:\\.fb2)?\\.\\p{L}[\\p{L}\\p{N}]{1,4}$", RegexOption.IGNORE_CASE)

    /** The end of a sentence, but not that of "Jr." or "S.T.A.L.K.E.R." */
    private val FULL_STOP = Regex("(?<=[\\p{L}\\p{N}]{3})\\.$")
    private val NO_LETTERS = Regex("[^\\p{L}\\p{N}]+")
}
