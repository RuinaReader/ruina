/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

package org.eu.nl.syu.genrescollection

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GenresCollectionTest {

    @After
    fun backToEnglish() = GenresCollection.setLanguage("en")

    private fun all(genres: GenresCollection) = genres.collection.values.flatMap { it.childs + it }.distinct()

    @Test
    fun everyLanguageHasTheSameGenres() {
        val codes = GenresCollection.LANGUAGES.map { language ->
            GenresCollection.setLanguage(language)
            val genres = all(GenresCollection.getInstance())
            assertTrue(genres.all { it.name.isNotBlank() && !it.name.startsWith("genre_") })
            genres.map { it.id to it.code }
        }
        assertEquals(1, codes.distinct().size)
        assertEquals(24, GenresCollection.getInstance().groups.size)
    }

    @Test
    fun idsAreUnique() {
        val genres = all(GenresCollection.getInstance())
        assertEquals(genres.size, genres.distinctBy { it.id }.size)
        for (genre in genres) assertSame(genre, GenresCollection.getInstance().byId(genre.id))
    }

    @Test
    fun aGenreInTwoGroupsIsTheSame() {
        val groups = GenresCollection.getInstance().collection
        val cozy = groups.getValue("group_romance").childs.first { it.code == "det_cozy" }
        assertSame(cozy, groups.getValue("group_detectives").childs.first { it.code == "det_cozy" })
        assertEquals("Ladies' detective novel", cozy.name)
    }

    @Test
    fun aliases() {
        val genres = GenresCollection.getInstance()
        assertSame(genres.byCode("sf_fantasy_city"), genres.byCode("city_fantasy"))
        assertNull(genres.byCode("no such genre"))
        assertEquals("no such genre", genres.translate("no such genre"))
    }

    @Test
    fun namesFollowTheLanguage() {
        val english = GenresCollection.getInstance()
        GenresCollection.setLanguage("en")
        assertSame(english, GenresCollection.getInstance())
        GenresCollection.setLanguage("ru")
        val russian = GenresCollection.getInstance()
        assertNotSame(english, russian)
        assertEquals("Бухучет и аудит", russian.translate("accounting"))
        assertEquals("Accounting and audit", english.translate("accounting"))
        GenresCollection.setLanguage("de")
        assertEquals("Accounting and audit", GenresCollection.getInstance().translate("accounting"))
    }
}
