/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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
package org.eu.nl.syu.yareader.sync

import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitLoadSeriesPicture
import org.eu.nl.syu.yareader.db.awaitSaveSeriesIcon
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.SeriesIcon
import org.eu.nl.syu.yareader.models.normalizeSeriesName
import java.io.IOException
import java.security.MessageDigest

/** What this device remembers about the icons of its series, by the name of the series. */
@Serializable
internal data class IconMemory(
    /** What it tells the others. */
    val shared: Map<String, Stamped<SeriesLook?>> = emptyMap(),
    /**
     * What its database contained last time, for the series about which it said something. This isn't always what is
     * [shared]: a book or a picture may not have arrived yet.
     */
    val shown: Map<String, SeriesLook?> = emptyMap()
)

/** The rules for the icons of series. As in [SyncMerge], all devices have to come to the same result. */
internal object SeriesIconRules {
    /**
     * What the database says about a series.
     *
     * @property look null if the user has gone back to the first book.
     * @property isReadable false if there is an icon, but it can't be told to another device what it is.
     */
    class Here(val look: SeriesLook?, val at: Long, val isReadable: Boolean = true)

    /**
     * Finds out what has been changed in the database of this device.
     *
     * If it says nothing about a series, that is no change: an icon also vanishes together with its book, or with
     * all books of the series. A series that doesn't exist here any more is no longer talked about.
     *
     * @param here all series there are now; null for those about which nothing is said.
     * @param origins for a series that is new, the one it was before it got another name.
     */
    fun look(before: IconMemory, here: Map<String, Here?>, origins: Map<String, String>, device: String, time: Long): IconMemory {
        val shared = HashMap<String, Stamped<SeriesLook?>>()
        val shown = HashMap<String, SeriesLook?>()
        for ((name, icon) in here) {
            var state = before.shared[name]
            if (icon != null && icon.isReadable) {
                if (name !in before.shown || before.shown[name] != icon.look)
                    state = SyncMerge.change(state ?: Stamped(null), icon.look, device, time).copy(at = icon.at)
                shown[name] = icon.look
            } else if (icon != null && name in before.shown) {
                shown[name] = before.shown[name]
            }
            // Under its old name, a later choice may have been known that isn't in the database (yet)
            val old = origins[name]?.let { before.shared[it] }
            if (old != null && (state == null || old.at > state.at))
                state = SyncMerge.change(state ?: Stamped(null), old.value, device, time).copy(at = old.at)
            if (state != null) shared[name] = state
        }
        return IconMemory(shared, shown)
    }

    /**
     * Series that have got another name, here or on another device: all their books are in one that is new.
     *
     * @param before the series of each book; empty for none.
     * @return the old names by the new ones.
     */
    fun origins(before: Map<String, String>, now: Map<String, String>): Map<String, String> {
        val old = before.values.toSet()
        val gone = old - now.values.toSet() - ""
        if (gone.isEmpty()) return emptyMap()
        val successors = before.entries.filter { it.value in gone && it.key in now }
            .groupBy({ it.value }, { now.getValue(it.key) })
            .mapNotNull { (name, names) -> names.distinct().singleOrNull()?.takeIf { it.isNotEmpty() && it !in old }?.let { name to it } }
        // If several were put together, none of them is the new one
        return successors.groupBy({ it.second }, { it.first }).mapNotNull { (new, names) -> names.singleOrNull()?.let { new to it } }.toMap()
    }

    /** An icon is not worth a question: the one that was chosen later is right. */
    fun merge(mine: Stamped<SeriesLook?>?, theirs: Stamped<SeriesLook?>?): Stamped<SeriesLook?>? {
        if (mine == null || theirs == null) return mine ?: theirs
        return when (SyncMerge.compare(mine.versions, theirs.versions)) {
            SyncMerge.Order.Newer -> mine
            SyncMerge.Order.Older -> theirs
            else -> maxOf(mine, theirs, compareBy({ it.at }, { it.value.toString() }))
                .copy(versions = SyncMerge.join(mine.versions, theirs.versions))
        }
    }
}

/**
 * The part of an exchange that is about the icons of series.
 *
 * A picture is a file of its own next to the status files. Like those it belongs to the device that has written it:
 * each device that shows a picture has a copy there, and only deletes its own.
 *
 * @param isBusy whether the library is being changed; asked on the main thread.
 */
internal class SeriesIconExchange(
    private val database: LibraryAccess,
    private val store: SyncStore,
    files: List<SyncStore.Entry>,
    private val device: String,
    private val isBusy: () -> Boolean
) {
    private val pictures = files.mapNotNull { file -> PictureName.parse(file.name)?.let { it to file } }

    /** By their hash; those that were not in the folder before have their content. */
    private val own = pictures.filter { (name, _) -> name.device == device }.associateTo(HashMap<String, ByteArray?>()) { (name, _) -> name.hash to null }

    /** Series with an icon that can't be told to the others. It is still what the user wants to see here. */
    private var unreadable = emptySet<String>()

    /** How many icons have been changed in the database. */
    var changed = 0
        private set

    /**
     * Finds out what has been changed in the database.
     *
     * @param seriesBefore the series of each book, by fingerprint, when [before] was made.
     * @param icons read before the [books]: a series that vanishes in between is then one that isn't there.
     */
    suspend fun look(before: IconMemory, seriesBefore: Map<String, String>, icons: Map<String, SeriesIcon>, books: List<BookInfo>, now: Long): IconMemory {
        val fingerprints = books.mapNotNull { book -> book.fileInfo.fingerprint?.ifEmpty { null }?.let { book.id to it } }.toMap()
        val here = books.mapTo(HashSet()) { normalizeSeriesName(it.series) }.minus("")
            .associateWith { name -> icons[name]?.let { read(name, it, fingerprints) } }
        unreadable = here.filterValues { it?.isReadable == false }.keys
        return SeriesIconRules.look(before, here, SeriesIconRules.origins(seriesBefore, seriesOf(books)), device, now)
    }

    /** Takes over what the [others] know. */
    suspend fun take(memory: IconMemory, books: List<BookInfo>, others: List<DeviceState>): IconMemory {
        val shared = HashMap(memory.shared)
        val shown = HashMap(memory.shown)
        for ((name, booksOfSeries) in books.groupBy { normalizeSeriesName(it.series) } - "") {
            val state = others.fold(shared[name]) { mine, other -> SeriesIconRules.merge(mine, other.series[name]) } ?: continue
            shared[name] = state
            // Without an icon it is the first book that is shown anyway
            if (state.value == shown[name] || name in unreadable) continue
            if (show(name, state, booksOfSeries, books)) {
                shown[name] = state.value
                changed++
            }
        }
        return IconMemory(shared, shown)
    }

    /** Before the status file is written: whoever reads that should find the pictures too. */
    @Throws(IOException::class)
    suspend fun writePictures(memory: IconMemory) {
        for ((name, look) in memory.shown) {
            val hash = look?.picture ?: continue
            if (memory.shared[name]?.value != look || hash in own) continue
            val picture = database.awaitLoadSeriesPicture(name)?.takeIf { hashOf(it) == hash } ?: continue
            store.write(PictureName(device, hash).toString(), picture)
            own[hash] = picture
        }
    }

    /** After the status file is written: nothing of this device speaks of them any more. */
    fun deleteOldPictures(memory: IconMemory) {
        val used = memory.shared.values.mapNotNullTo(HashSet()) { it.value?.picture }
        for ((name, file) in pictures) if (name.device == device && name.hash !in used) store.delete(file.name)
    }

    private suspend fun read(name: String, icon: SeriesIcon, fingerprints: Map<Long?, String>): SeriesIconRules.Here {
        if (icon.isDefault) return SeriesIconRules.Here(null, icon.changed)
        val look = if (icon.isPicture) database.awaitLoadSeriesPicture(name)?.let { SeriesLook(picture = hashOf(it)) }
            else fingerprints[icon.bookId]?.let { SeriesLook(book = it) }
        return SeriesIconRules.Here(look, icon.changed, isReadable = look != null)
    }

    /** @return false if it isn't possible, or not possible yet. */
    private suspend fun show(name: String, icon: Stamped<SeriesLook?>, booksOfSeries: List<BookInfo>, allBooks: List<BookInfo>): Boolean {
        val look = icon.value
        val bookId = look?.book?.let { wanted ->
            (booksOfSeries.firstOrNull { it.fileInfo.fingerprint == wanted } ?: allBooks.firstOrNull { it.fileInfo.fingerprint == wanted })?.id
        }
        val picture = if (bookId == null) look?.picture?.let(::findPicture) else null
        if (look != null && bookId == null && picture == null) return false
        // The user changes the library from the main thread: there, nothing can begin between the question and the saving
        return withContext(TaskQueues.main.asDispatcher()) {
            if (isBusy()) false else database.awaitSaveSeriesIcon(name, bookId, picture, icon.at)
        }
    }

    private fun findPicture(hash: String): ByteArray? = own[hash] ?: pictures.asSequence().filter { (name, _) -> name.hash == hash }.firstNotNullOfOrNull { (_, file) ->
        try {
            // It may not be complete yet
            file.readBytes()?.takeIf { it.size <= MAX_PICTURE_SIZE && hashOf(it) == hash }
        } catch (e: Exception) {
            // Not only an IOException: a folder that is known by its address has other ways to say that a file is gone
            log.warn("cannot read ${file.name}: ${e.message}")
            null
        }
    }

    companion object {
        private val log = SRLog.create("devicesync")

        /** More can't be read from the database in one piece. The pictures the app makes are far smaller. */
        private const val MAX_PICTURE_SIZE = 1_500_000

        /** The series of each book, by its fingerprint; empty for none. */
        fun seriesOf(books: List<BookInfo>): Map<String, String> = books.mapNotNull { book ->
            book.fileInfo.fingerprint?.ifEmpty { null }?.let { it to normalizeSeriesName(book.series) }
        }.toMap()

        internal fun hashOf(picture: ByteArray): String =
            org.eu.nl.syu.yareader.sync.direct.PeerTalk.toHex(MessageDigest.getInstance("SHA-256").digest(picture))
    }
}

/** The name of the file with a picture: who has written it, and what is in it. */
internal data class PictureName(val device: String, val hash: String) {
    override fun toString() = "$device-$hash.jpg"

    companion object {
        private val PATTERN = Regex("([0-9a-f]{8,})-([0-9a-f]{64})\\.jpg")

        /** @return null if it is something else, or a copy that a sync program has made. */
        fun parse(name: String): PictureName? = PATTERN.matchEntire(name)?.destructured?.let { (device, hash) -> PictureName(device, hash) }
    }
}
