/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

import java.util.Properties
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

/** All genres the app knows, with their names in one language. Made from the files in `resources/genres`. */
class GenresCollection private constructor(language: String) {

    // key: code of the group
    private val mCollection: MutableMap<String, GenreRecord> = LinkedHashMap()

    // key: genre code or alias
    private val mAllGenres: MutableMap<String, GenreRecord> = HashMap()
    val version: Int
    val collection: Map<String, GenreRecord>
        get() = mCollection
    val groups: List<String>
        get() = mCollection.keys.toList()

    init {
        val names = Properties()
        // What is missing in the language stays English
        for (name in listOf(DEFAULT_LANGUAGE, language).distinct())
            open("names_$name.properties").reader().use { names.load(it) }
        fun nameOf(element: Element): String {
            val key = element.getAttribute("name")
            return names.getProperty(key) ?: error("no name for $key")
        }

        val root = open("union_genres.xml").use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it).documentElement
        }
        version = root.getAttribute("version").toInt()
        for (groupElement in root.children("group")) {
            val groupCode = groupElement.getAttribute("code")
            val group = GenreRecord(groupElement.getAttribute("id").toInt(), groupCode, nameOf(groupElement), 0)
            mCollection[groupCode] = group
            mAllGenres[groupCode] = group
            for (element in groupElement.children("genre")) {
                val code = element.getAttribute("code")
                val id = element.getAttribute("id").toInt()
                // A genre can be in several groups, always with the same id
                val genre = mAllGenres.getOrPut(code) { GenreRecord(id, code, nameOf(element), 1) }
                check(genre.id == id) { "genre $code has the ids $id and ${genre.id}" }
                group.childs.add(genre)
            }
        }
        // Only after all genres are known
        for (element in root.children("aliases").flatMap { it.children("alias") }) {
            val genre = checkNotNull(byCode(element.getAttribute("code"))) { "alias of an unknown genre" }
            val alias = element.textContent.trim()
            if (genre.addAlias(alias)) mAllGenres[alias] = genre
        }
    }

    fun byCode(code: String): GenreRecord? {
        return mAllGenres[code]
    }

    fun byId(strId: String): GenreRecord? {
        val id = strId.toIntOrNull() ?: return null
        return if (id > 0) byId(id) else null
    }

    fun byId(id: Int): GenreRecord? = mAllGenres.values.firstOrNull { it.id == id }

    fun translate(code: String): String {
        val record = mAllGenres[code]
        // If not found, return as is.
        return record?.name ?: code
    }

    companion object {
        private const val DEFAULT_LANGUAGE = "en"

        /** There is a file with names for each of them. */
        val LANGUAGES = listOf(DEFAULT_LANGUAGE, "ru")

        private var mLanguage = DEFAULT_LANGUAGE
        private var mInstance: GenresCollection? = null

        /** The collection in the language that was set last. It is read on first use. */
        @Synchronized
        fun getInstance(): GenresCollection =
            mInstance ?: GenresCollection(mLanguage).also { mInstance = it }

        /** Names are English if [language] isn't one of [LANGUAGES]. Objects that were given out before keep theirs. */
        @Synchronized
        fun setLanguage(language: String) {
            val known = language.takeIf { it in LANGUAGES } ?: DEFAULT_LANGUAGE
            if (known == mLanguage) return
            mLanguage = known
            mInstance = null
        }

        // From the root: R8 may move this class to another package
        private fun open(name: String) =
            checkNotNull(GenresCollection::class.java.getResourceAsStream("/genres/$name")) { "$name is missing" }

        private fun Element.children(tag: String): List<Element> =
            generateSequence(firstChild, Node::getNextSibling).filterIsInstance<Element>().filter { it.tagName == tag }.toList()
    }
}
