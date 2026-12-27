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
package org.eu.nl.syu.yareader.sync

import org.eu.nl.syu.yareader.sync.SeriesIconRules.Here
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Devices that follow the rules, with a folder between them. */
class SeriesIconRulesTest {
    private var clock = 1_000L

    private val red = SeriesLook(book = "red")
    private val blue = SeriesLook(book = "blue")
    private val photo = SeriesLook(picture = "abc")

    /** Stands for the database and the memory of one device. */
    private inner class Tester(val id: String, vararg series: String) {
        /** The series of each book. */
        val books = HashMap(series.flatMap { name -> (listOf("red", "blue").takeIf { name == "Dune" } ?: listOf("$name 1")).map { it to name } }.toMap())
        val rows = HashMap<String, Here>()
        val pictures = hashSetOf("abc")
        var memory = IconMemory()
        private var known: Map<String, String> = emptyMap()

        fun choose(series: String, look: SeriesLook?) {
            clock += 100
            rows[series] = Here(look, clock)
        }

        /** As the database does it: the icon goes along. */
        fun rename(series: String, name: String) {
            books.replaceAll { _, old -> if (old == series) name else old }
            rows.remove(series)?.let { rows[name] = it }
        }

        /** As the database does it: the icon is gone if it was this book, or the last one. */
        fun delete(book: String) {
            books.remove(book)
            rows.values.removeAll { it.look?.book == book }
            rows.keys.retainAll(books.values.toSet())
        }

        /** @param moved the books that get another series in this exchange, because the other device says so. */
        fun exchange(vararg others: Tester, moved: Map<String, String> = emptyMap()) {
            clock += 100
            look()
            if (moved.isNotEmpty()) {
                books.putAll(moved)
                rows.keys.retainAll(books.values.toSet())
                look()
            }
            val shared = HashMap(memory.shared)
            val shown = HashMap(memory.shown)
            for (name in books.values.toSet()) {
                val state = others.fold(shared[name]) { mine, other -> SeriesIconRules.merge(mine, other.memory.shared[name]) } ?: continue
                shared[name] = state
                val look = state.value
                val isHere = look == null || look.book in books || look.picture in pictures
                if (look != shown[name] && isHere) {
                    rows[name] = Here(look, state.at)
                    shown[name] = look
                }
            }
            memory = IconMemory(shared, shown)
        }

        private fun look() {
            memory = SeriesIconRules.look(memory, books.values.toSet().associateWith { rows[it] }, SeriesIconRules.origins(known, books), id, clock)
            known = HashMap(books)
        }

        operator fun get(series: String) = rows[series]?.look
    }

    private fun meet(a: Tester, b: Tester) = repeat(2) {
        a.exchange(b)
        b.exchange(a)
    }

    @Test
    fun anIconGoesToTheOtherDeviceAndBackToTheDefault() {
        val phone = Tester("phone", "Dune")
        val tablet = Tester("tablet", "Dune")
        phone.choose("Dune", red)
        meet(phone, tablet)
        assertEquals(red, tablet["Dune"])
        tablet.choose("Dune", photo)
        meet(phone, tablet)
        assertEquals(photo, phone["Dune"])
        phone.choose("Dune", null)
        meet(phone, tablet)
        assertNull(tablet["Dune"])
        assertNull(phone["Dune"])
    }

    @Test
    fun nothingChangesWithoutTheUser() {
        val phone = Tester("phone", "Dune", "Other")
        val tablet = Tester("tablet", "Dune", "Other")
        phone.choose("Dune", red)
        meet(phone, tablet)
        val before = phone.memory to tablet.memory
        meet(phone, tablet)
        assertEquals(before, phone.memory to tablet.memory)
        assertFalse("a series without an icon has nothing to say", "Other" in phone.memory.shared)
    }

    @Test
    fun theLaterChoiceCountsOnBoth() {
        val phone = Tester("phone", "Dune")
        val tablet = Tester("tablet", "Dune")
        tablet.choose("Dune", blue)
        phone.choose("Dune", red)
        meet(phone, tablet)
        assertEquals(red, phone["Dune"])
        assertEquals(red, tablet["Dune"])
        // Also when both know each other already
        phone.choose("Dune", photo)
        tablet.choose("Dune", blue)
        meet(tablet, phone)
        assertEquals(blue, phone["Dune"])
        assertEquals(blue, tablet["Dune"])
        assertEquals(phone.memory.shared, tablet.memory.shared)
    }

    @Test
    fun choicesOfTheSameMomentEndTheSameOnBoth() {
        val a = Stamped<SeriesLook?>(red, mapOf("phone" to 5L), 7L)
        val b = Stamped<SeriesLook?>(null, mapOf("tablet" to 6L), 7L)
        assertEquals(SeriesIconRules.merge(a, b), SeriesIconRules.merge(b, a))
        // The same choice twice: the time has to be the same on both too
        val c = Stamped<SeriesLook?>(red, mapOf("tablet" to 6L), 9L)
        assertEquals(SeriesIconRules.merge(a, c), SeriesIconRules.merge(c, a))
    }

    @Test
    fun whatHasNotArrivedIsNotTakenAway() {
        val phone = Tester("phone", "Dune")
        val tablet = Tester("tablet", "Dune")
        tablet.pictures.clear()
        phone.choose("Dune", photo)
        meet(phone, tablet)
        meet(phone, tablet)
        assertNull(tablet["Dune"])
        assertEquals(photo, phone["Dune"])
        tablet.pictures.add("abc")
        tablet.exchange(phone)
        assertEquals(photo, tablet["Dune"])
        // The user can choose another one while it is on its way
        val laptop = Tester("laptop", "Dune")
        laptop.pictures.clear()
        laptop.exchange(phone)
        laptop.choose("Dune", blue)
        meet(laptop, phone)
        assertEquals(blue, phone["Dune"])
    }

    @Test
    fun theBookOfTheIconIsMissingOnOneDevice() {
        val phone = Tester("phone", "Dune")
        val tablet = Tester("tablet", "Dune")
        phone.choose("Dune", red)
        meet(phone, tablet)
        tablet.delete("red")
        meet(phone, tablet)
        assertEquals(red, phone["Dune"])
        assertNull(tablet["Dune"])
        tablet.books["red"] = "Dune"
        tablet.exchange(phone)
        assertEquals(red, tablet["Dune"])
    }

    @Test
    fun aBookThatLeftAndCameBackUnnoticedTakesNoIconAway() {
        val phone = Tester("phone", "Dune")
        val tablet = Tester("tablet", "Dune")
        phone.choose("Dune", red)
        meet(phone, tablet)
        // Without an exchange in between, for example because the sync was off
        tablet.delete("red")
        tablet.books["red"] = "Dune"
        meet(tablet, phone)
        assertEquals(red, phone["Dune"])
        assertEquals(red, tablet["Dune"])
    }

    @Test
    fun theIconGoesWithARenamedSeries() {
        val phone = Tester("phone", "Dune")
        val tablet = Tester("tablet", "Dune")
        phone.choose("Dune", red)
        meet(phone, tablet)
        phone.rename("Dune", "Arrakis")
        phone.exchange(tablet)
        assertFalse("Dune" in phone.memory.shared)
        tablet.exchange(phone, moved = mapOf("red" to "Arrakis", "blue" to "Arrakis"))
        meet(phone, tablet)
        assertEquals(red, phone["Arrakis"])
        assertEquals(red, tablet["Arrakis"])
        assertEquals(phone.memory, tablet.memory)
        val before = phone.memory to tablet.memory
        meet(phone, tablet)
        assertEquals(before, phone.memory to tablet.memory)
    }

    @Test
    fun aLaterChoiceSurvivesTheRenamingOnAnotherDevice() {
        val phone = Tester("phone", "Dune")
        val tablet = Tester("tablet", "Dune")
        phone.choose("Dune", red)
        meet(phone, tablet)
        // The phone doesn't know about the picture yet
        tablet.choose("Dune", photo)
        phone.rename("Dune", "Arrakis")
        phone.exchange()
        tablet.exchange(phone, moved = mapOf("red" to "Arrakis", "blue" to "Arrakis"))
        phone.exchange(tablet)
        assertEquals(photo, tablet["Arrakis"])
        assertEquals(photo, phone["Arrakis"])
    }

    @Test
    fun aPendingIconSurvivesTheRenaming() {
        val phone = Tester("phone", "Dune")
        val tablet = Tester("tablet", "Dune")
        phone.pictures.clear()
        phone.choose("Dune", red)
        meet(phone, tablet)
        tablet.choose("Dune", photo)
        meet(phone, tablet)
        assertEquals(red, phone["Dune"])
        phone.rename("Dune", "Arrakis")
        phone.exchange(tablet)
        tablet.exchange(phone, moved = mapOf("red" to "Arrakis", "blue" to "Arrakis"))
        phone.pictures.add("abc")
        meet(phone, tablet)
        assertEquals(photo, tablet["Arrakis"])
        assertEquals(photo, phone["Arrakis"])
    }

    @Test
    fun goingBackToTheDefaultSurvivesTheRenaming() {
        val phone = Tester("phone", "Dune")
        val tablet = Tester("tablet", "Dune")
        phone.choose("Dune", red)
        meet(phone, tablet)
        phone.choose("Dune", null)
        phone.rename("Dune", "Arrakis")
        phone.exchange(tablet)
        tablet.exchange(phone, moved = mapOf("red" to "Arrakis", "blue" to "Arrakis"))
        meet(phone, tablet)
        assertNull(tablet["Arrakis"])
        assertNull(phone["Arrakis"])
    }

    @Test
    fun aSeriesThatGrowsKeepsItsOwnIcon() {
        val phone = Tester("phone", "Dune", "Other")
        phone.choose("Dune", photo)
        phone.exchange()
        phone.choose("Other", blue)
        phone.exchange()
        // Merged into a series that was there before
        phone.books.replaceAll { _, _ -> "Other" }
        phone.rows.remove("Dune")
        phone.exchange()
        assertEquals(blue, phone.memory.shared["Other"]?.value)
        assertEquals(setOf("Other"), phone.memory.shared.keys)
    }

    @Test
    fun originsOfSeries() {
        fun of(before: Map<String, String>, now: Map<String, String>) = SeriesIconRules.origins(before, now)
        assertEquals(mapOf("New" to "Old"), of(mapOf("1" to "Old", "2" to "Old", "3" to ""), mapOf("1" to "New", "2" to "New", "3" to "")))
        assertTrue("disbanded", of(mapOf("1" to "Old"), mapOf("1" to "")).isEmpty())
        assertTrue("deleted", of(mapOf("1" to "Old", "2" to "Other"), mapOf("2" to "Other")).isEmpty())
        assertTrue("not all of it", of(mapOf("1" to "Old", "2" to "Old"), mapOf("1" to "New", "2" to "Old")).isEmpty())
        assertTrue("in two", of(mapOf("1" to "Old", "2" to "Old"), mapOf("1" to "New", "2" to "Newer")).isEmpty())
        assertTrue("two in one", of(mapOf("1" to "Old", "2" to "Older"), mapOf("1" to "New", "2" to "New")).isEmpty())
    }

    @Test
    fun anIconThatCannotBeReadIsNoChange() {
        val phone = Tester("phone", "Dune")
        val tablet = Tester("tablet", "Dune")
        phone.choose("Dune", red)
        meet(phone, tablet)
        phone.rows["Dune"] = Here(null, clock, isReadable = false)
        val before = phone.memory
        assertEquals(before, SeriesIconRules.look(before, phone.rows.toMap(), emptyMap(), "phone", clock + 1))
    }

    @Test
    fun iconsSurviveTheFile() {
        val state = DeviceState(device = "0123456789abcdef", name = "Phone", series = mapOf("A" to Stamped(photo, mapOf("x" to 1L), 2L), "B" to Stamped(null, mapOf("x" to 3L), 4L)))
        val text = SyncJson.encodeToString(DeviceState.serializer(), state)
        assertEquals(state, SyncJson.decodeFromString(DeviceState.serializer(), text))
        assertTrue(SyncJson.decodeFromString(DeviceState.serializer(), """{"format":1,"device":"0123456789abcdef","name":"Old"}""").series.isEmpty())
    }
}
