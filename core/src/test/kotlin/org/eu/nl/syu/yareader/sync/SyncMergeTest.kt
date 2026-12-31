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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Two devices that follow the rules, with a folder between them. */
class SyncMergeTest {
    private var clock = 1_000L

    /** Stands for the database and the memory of one device. */
    private inner class Tester(val id: String, var facts: BookFacts = facts()) {
        var book = ChangeFinder.first(facts, id)
        var questions = emptySet<SyncQuestionField>()

        fun change(edit: BookFacts.() -> BookFacts) {
            clock += 100
            facts = facts.edit()
            book = ChangeFinder.next(book, facts, id, clock)
        }

        fun read(percent: Int) = change { copy(place = place(percent), placeAt = clock) }

        fun take(result: SyncMerge.Result) {
            book = result.book
            questions = result.questions
            store()
        }

        fun store() {
            facts = facts.copy(
                about = book.about.value, place = book.position.value, placeAt = book.position.at, status = book.status.value,
                rating = book.rating.value, marks = book.marks.mapNotNull { (key, mark) -> mark.value?.let { key to it } }.toMap(),
                readingTime = book.totalReadingTime, sessions = book.sessions.filterValues { it != BookState.DELETED }
            )
        }

        /** Looks at the database again although nobody has done anything. */
        fun lookAgain() {
            clock += 100
            val before = book
            book = ChangeFinder.next(book, facts, id, clock)
            assertEquals("a look at the database must not change anything", before, book)
        }
    }

    private fun place(percent: Int) = Place("/body/p[$percent]", percent, pageCounter = "1/400")

    private fun facts(percent: Int? = null, at: Long = 0L) = BookFacts(
        fileName = "dune.epub", about = About("Dune", listOf("Frank Herbert")), place = percent?.let(::place), placeAt = at,
        status = 0, rating = 0, marks = emptyMap(), readingTime = 0L, sessions = emptyMap(), lastRead = at
    )

    /** Both see what the other had before. */
    private fun meet(a: Tester, b: Tester) {
        val ofA = a.book
        val ofB = b.book
        a.take(SyncMerge.merge(ofA, ofB))
        b.take(SyncMerge.merge(ofB, ofA))
        a.lookAgain()
        b.lookAgain()
    }

    private fun note(text: String, at: Long = 5L) = Mark(type = 2, startPos = "/body/p[7]", timeStamp = at, comment = text)

    @Test
    fun aNewDeviceTakesOverEverything() {
        val phone = Tester("phone", facts(4000, 500L).copy(status = 1, rating = 4, marks = mapOf("c" to note("good")), readingTime = 60_000L, sessions = mapOf(10L to 60_000L)))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        assertEquals(phone.facts.copy(lastRead = 0L), tablet.facts.copy(lastRead = 0L))
        assertTrue(phone.questions.isEmpty() && tablet.questions.isEmpty())
    }

    @Test
    fun readingGoesBackAndForthWithoutAQuestion() {
        val phone = Tester("phone", facts(1000, 500L))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        tablet.read(3000)
        meet(phone, tablet)
        assertEquals(3000, phone.facts.place?.percent)
        // Reading it again from the beginning counts as well: the furthest place isn't the right one
        phone.read(200)
        meet(phone, tablet)
        assertEquals(200, tablet.facts.place?.percent)
        assertTrue(phone.questions.isEmpty() && tablet.questions.isEmpty())
    }

    @Test
    fun asksWhenBothHaveReadOn() {
        val phone = Tester("phone", facts(1000, 500L))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        phone.read(3000)
        tablet.read(6000)
        meet(phone, tablet)
        assertEquals(setOf(SyncQuestionField.Position), phone.questions)
        assertEquals(setOf(SyncQuestionField.Position), tablet.questions)
        assertEquals("nothing changes before the answer", 3000, phone.facts.place?.percent)
        assertEquals(6000, tablet.facts.place?.percent)
    }

    @Test
    fun theAnswerIsValidOnBothDevices() {
        for (choice in listOf("phone", "tablet")) {
            val phone = Tester("phone", facts(1000, 500L))
            val tablet = Tester("tablet")
            meet(phone, tablet)
            phone.read(3000)
            tablet.read(6000)
            meet(phone, tablet)
            clock += 100
            phone.book = SyncMerge.resolve(phone.book, if (choice == "phone") phone.book else tablet.book, listOf(tablet.book), phone.questions, "phone", clock)
            phone.store()
            meet(phone, tablet)
            val expected = if (choice == "phone") 3000 else 6000
            assertEquals(expected, phone.facts.place?.percent)
            assertEquals(expected, tablet.facts.place?.percent)
            assertTrue(phone.questions.isEmpty() && tablet.questions.isEmpty())
        }
    }

    @Test
    fun aPageMoreOrLessIsNotWorthAQuestion() {
        val phone = Tester("phone", facts(1000, 500L))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        phone.read(2000)
        tablet.read(2040)
        meet(phone, tablet)
        assertTrue(phone.questions.isEmpty() && tablet.questions.isEmpty())
        assertEquals(2040, phone.facts.place?.percent)
        assertEquals(phone.facts.place, tablet.facts.place)
    }

    @Test
    fun openingABookIsNotReading() {
        val phone = Tester("phone", facts(5000, 500L))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        val before = tablet.book.position
        // The page of the tablet begins a little earlier
        tablet.read(4980)
        assertEquals(before, tablet.book.position)
        tablet.read(5025)
        assertFalse(before == tablet.book.position)
    }

    @Test
    fun typedInProgressCounts() {
        val phone = Tester("phone", facts(1000, 500L))
        val before = phone.book.position
        phone.change { copy(place = place!!.copy(percent = 10000, pageCounter = "400/400")) }
        assertFalse(before == phone.book.position)
    }

    @Test
    fun aDeletedBookmarkStaysDeleted() {
        val phone = Tester("phone", facts(1000, 500L).copy(marks = mapOf("a" to note("a"), "b" to note("b"))))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        tablet.change { copy(marks = marks - "a") }
        meet(phone, tablet)
        assertEquals(setOf("b"), phone.facts.marks.keys)
        meet(phone, tablet)
        assertEquals(setOf("b"), tablet.facts.marks.keys)
    }

    @Test
    fun bookmarksOfBothDevicesAreKept() {
        val phone = Tester("phone")
        val tablet = Tester("tablet")
        phone.change { copy(marks = mapOf("a" to note("a"))) }
        tablet.change { copy(marks = mapOf("b" to note("b"))) }
        meet(phone, tablet)
        assertEquals(setOf("a", "b"), phone.facts.marks.keys)
        assertEquals(setOf("a", "b"), tablet.facts.marks.keys)
    }

    @Test
    fun noWrittenNoteIsLost() {
        val phone = Tester("phone", facts(1000, 500L).copy(marks = mapOf("a" to note("draft"))))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        phone.change { copy(marks = mapOf("a" to note("from the phone", 6L))) }
        tablet.change { copy(marks = mapOf("a" to note("from the tablet", 7L))) }
        meet(phone, tablet)
        assertEquals("from the phone\n\nfrom the tablet", phone.facts.marks["a"]?.comment)
        assertEquals(phone.facts.marks, tablet.facts.marks)
        // Changed here and deleted there
        phone.change { copy(marks = mapOf("a" to note("changed again", 8L))) }
        tablet.change { copy(marks = emptyMap()) }
        meet(phone, tablet)
        assertEquals("changed again", tablet.facts.marks["a"]?.comment)
        assertEquals("changed again", phone.facts.marks["a"]?.comment)
    }

    @Test
    fun readingTimeAddsUp() {
        val phone = Tester("phone", facts(1000, 500L).copy(readingTime = 100L, sessions = mapOf(1L to 100L)))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        phone.change { copy(readingTime = readingTime + 30L, sessions = sessions + (2L to 30L)) }
        tablet.change { copy(readingTime = readingTime + 5L, sessions = sessions + (3L to 5L)) }
        meet(phone, tablet)
        meet(phone, tablet)
        assertEquals(135L, phone.facts.readingTime)
        assertEquals(135L, tablet.facts.readingTime)
        assertEquals(setOf(1L, 2L, 3L), tablet.facts.sessions.keys)
    }

    @Test
    fun copiedReadingTimeCountsOnce() {
        val copied = facts(1000, 500L).copy(readingTime = 100L, sessions = mapOf(1L to 100L))
        val phone = Tester("phone", copied)
        val tablet = Tester("tablet", copied)
        meet(phone, tablet)
        phone.change { copy(readingTime = readingTime + 30L) }
        tablet.change { copy(readingTime = readingTime + 5L) }
        meet(phone, tablet)
        assertEquals(135L, phone.facts.readingTime)
        assertEquals(135L, tablet.facts.readingTime)
        assertTrue(phone.questions.isEmpty())
    }

    @Test
    fun aDeletedSessionStaysDeleted() {
        val phone = Tester("phone", facts(1000, 500L).copy(sessions = mapOf(1L to 100L, 2L to 50L)))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        phone.change { copy(sessions = sessions - 1L) }
        meet(phone, tablet)
        meet(phone, tablet)
        assertEquals(setOf(2L), tablet.facts.sessions.keys)
        assertEquals(setOf(2L), phone.facts.sessions.keys)
    }

    @Test
    fun statusAndRatingAreAskedAboutOnlyIfBothHaveSetThem() {
        val phone = Tester("phone")
        val tablet = Tester("tablet")
        phone.change { copy(status = 2) }
        tablet.change { copy(rating = 5) }
        meet(phone, tablet)
        assertTrue(phone.questions.isEmpty())
        assertEquals(2, tablet.facts.status)
        assertEquals(5, phone.facts.rating)
        phone.change { copy(rating = 1) }
        tablet.change { copy(rating = 3) }
        meet(phone, tablet)
        assertEquals(setOf(SyncQuestionField.Rating), phone.questions)
    }

    @Test
    fun aRatingCanBeTakenBack() {
        val phone = Tester("phone", facts(1000, 500L).copy(rating = 5))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        tablet.change { copy(rating = 0) }
        meet(phone, tablet)
        assertEquals(0, phone.facts.rating)
    }

    @Test
    fun anEditedTitleTravels() {
        val phone = Tester("phone")
        val tablet = Tester("tablet")
        meet(phone, tablet)
        phone.change { copy(about = about.copy(title = "Dune I")) }
        meet(phone, tablet)
        assertEquals("Dune I", tablet.facts.about.title)
    }

    @Test
    fun aTitleEditedBeforeTheFirstSyncWinsOverTheOneInTheFile() {
        val file = About("Dune", listOf("Frank Herbert"))
        val phone = Tester("phone", facts().copy(about = file.copy(series = "Dune", seriesNumber = 1)))
        val tablet = Tester("tablet", facts().copy(about = file))
        assertEquals(setOf(SyncQuestionField.About), SyncMerge.merge(tablet.book, phone.book).questions)
        val onTablet = SyncMerge.edited(tablet.book.about, "tablet", phone.book.about, "phone", file)!!
        val onPhone = SyncMerge.edited(phone.book.about, "phone", tablet.book.about, "tablet", file)!!
        assertEquals("both come to the same result", onPhone, onTablet)
        assertEquals("Dune", onTablet.value.series)
        assertEquals(SyncMerge.Order.Newer, SyncMerge.compare(onTablet.versions, tablet.book.about.versions))
        // One device may have settled it before the other has looked
        val later = SyncMerge.merge(tablet.book, phone.book.copy(about = onPhone))
        assertTrue(later.questions.isEmpty())
        assertEquals("Dune", later.book.about.value.series)
        assertNull("both edited: only the user knows", SyncMerge.edited(tablet.book.about, "tablet", phone.book.about, "phone", About("Der Wüstenplanet")))
    }

    @Test
    fun aThirdDeviceBringsNoOldNews() {
        val phone = Tester("phone", facts(1000, 500L))
        val tablet = Tester("tablet")
        val laptop = Tester("laptop")
        meet(phone, tablet)
        meet(phone, laptop)
        phone.read(3000)
        meet(phone, tablet)
        // The laptop still knows the old place
        meet(tablet, laptop)
        assertEquals(3000, laptop.facts.place?.percent)
        assertEquals(3000, tablet.facts.place?.percent)
        assertTrue(tablet.questions.isEmpty() && laptop.questions.isEmpty())
    }

    @Test
    fun aRemovalIsNewsAndKeepingTheBookIsAnAnswer() {
        val phone = Tester("phone", facts(1000, 500L))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        val gone = BookState(removed = SyncMerge.change(phone.book.removed, true, "phone", clock + 1))
        val seen = SyncMerge.merge(tablet.book, gone).book
        assertTrue(seen.removed.value)
        val kept = SyncMerge.resolve(seen, tablet.book, listOf(gone), setOf(SyncQuestionField.Removed), "tablet", clock + 2)
        assertFalse(kept.removed.value)
        assertFalse("asked only once", SyncMerge.merge(kept, gone).book.removed.value)
    }

    @Test
    fun aFileSurvivesTheWayThroughTheFolder() {
        val phone = Tester("phone", facts(1000, 500L).copy(marks = mapOf("a" to note("„ä“ & \"b\"")), sessions = mapOf(1L to 2L)))
        phone.change { copy(marks = emptyMap()) }
        val state = DeviceState(device = "0123456789abcdef", name = "Phone", updatedAt = 7L, books = mapOf("sha256:1" to phone.book))
        val text = SyncJson.encodeToString(DeviceState.serializer(), state)
        assertEquals(state, SyncJson.decodeFromString(DeviceState.serializer(), text))
        assertTrue("the format must be in the file even if it is the current one", text.contains("\"format\":1"))
        assertNull(SyncJson.decodeFromString(DeviceState.serializer(), text).books.values.first().marks["a"]?.value)
    }

    @Test
    fun aDeviceKnowsAllOnlyIfNothingIsMissing() {
        val old = BookState(status = Stamped(1, mapOf("a" to 5L)), marks = mapOf("m" to Stamped(null, mapOf("a" to 1L))))
        assertTrue(SyncMerge.knowsAll(old, old))
        val read = old.copy(position = Stamped(Place("x", 10), mapOf("a" to 6L)))
        assertFalse(SyncMerge.knowsAll(old, read))
        assertTrue("what this one misses is the business of the other question", SyncMerge.knowsAll(read, old))
        assertFalse(SyncMerge.knowsAll(old, old.copy(marks = old.marks + ("n" to Stamped(null, mapOf("a" to 2L))))))
        assertFalse(SyncMerge.knowsAll(old.copy(status = Stamped(2, mapOf("b" to 9L))), old))
    }

    // ---- deleting everywhere

    @Test
    fun aBookThatCameBackIsNotDeletedAgain() {
        val deleted = BookState(removed = Stamped(true, mapOf("a" to 1L)), deleteFrom = Stamped(setOf("b", "c"), mapOf("a" to 1L)))
        // b has deleted it, and then a gets it back
        val onB = SyncMerge.merge(BookState(), deleted).book
        assertEquals(setOf("b", "c"), onB.deleteFrom.value)
        val again = deleted.copy(removed = SyncMerge.change(deleted.removed, false, "a", 2L), deleteFrom = SyncMerge.change(deleted.deleteFrom, emptySet(), "a", 2L))
        val after = SyncMerge.mergeAway(onB, again)
        assertEquals(false, after.removed.value)
        assertEquals(emptySet<String>(), after.deleteFrom.value)
    }

    @Test
    fun whatWasOnlyRemovedHereStaysRemovedHere() {
        val here = BookState(removed = Stamped(true, mapOf("b" to 1L)))
        assertEquals(true, SyncMerge.mergeAway(here, BookState()).removed.value)
        // Removed and brought back there, without knowing of this
        assertEquals(true, SyncMerge.mergeAway(here, BookState(removed = Stamped(false, mapOf("a" to 7L)))).removed.value)
    }

    @Test
    fun negativeReadingTimeNeverCorruptsTotal() {
        val phone = Tester("phone", facts(1000, 500L).copy(readingTime = 1_000L))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        // Tablet's DB has less reading time than merged total (e.g. older backup restored)
        tablet.change { copy(readingTime = 200L) }
        assertTrue("reading share must never be negative: ${tablet.book.readingTime}", tablet.book.readingTime.values.all { it.duration >= 0L })
        meet(phone, tablet)
        assertTrue(phone.facts.readingTime >= 1_000L)
    }

    @Test
    fun differentAnswersOnTwoDevicesAskAgain() {
        val phone = Tester("phone", facts(1000, 500L))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        phone.read(3000)
        tablet.read(6000)
        meet(phone, tablet)
        val phoneBefore = phone.book
        val tabletBefore = tablet.book
        clock += 100
        phone.book = SyncMerge.resolve(phoneBefore, phoneBefore, listOf(tabletBefore), phone.questions, "phone", clock)
        phone.store()
        clock += 100
        tablet.book = SyncMerge.resolve(tabletBefore, tabletBefore, listOf(phoneBefore), tablet.questions, "tablet", clock)
        tablet.store()
        meet(phone, tablet)
        assertEquals(setOf(SyncQuestionField.Position), phone.questions)
        assertEquals(setOf(SyncQuestionField.Position), tablet.questions)
    }

    @Test
    fun clockJumpBackwardDoesNotRegressSequentialRead() {
        val phone = Tester("phone", facts(1000, 5000L))
        val tablet = Tester("tablet")
        meet(phone, tablet)
        // Simulate tablet clock jumping far backward
        clock = 100L
        tablet.facts = tablet.facts.copy(place = place(4000), placeAt = 10L)
        tablet.book = ChangeFinder.next(tablet.book, tablet.facts, "tablet", 10L)
        meet(phone, tablet)
        assertEquals(4000, phone.facts.place?.percent)
        assertTrue(phone.questions.isEmpty())
    }
}
