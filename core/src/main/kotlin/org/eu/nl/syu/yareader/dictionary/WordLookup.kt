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

package org.eu.nl.syu.yareader.dictionary

import java.net.URLEncoder

/**
 * Where a computer looks up words.
 *
 * @property id is stored in the settings
 * @property address of a page that everybody has; [WORD] stands for the word
 */
enum class WordLookup(val id: String, val address: String? = null) {
    GOOGLE("web.google", "https://www.google.com/search?q=define%20%s"),
    WIKTIONARY("web.wiktionary", "https://en.wiktionary.org/w/index.php?search=%s"),
    OWN_PAGE("web.own"),
    COMMAND("command");

    companion object {
        const val WORD = "%s"

        fun of(id: String?): WordLookup = entries.firstOrNull { it.id == id } ?: GOOGLE

        /** @return null if [template] is no address of a web page. Without a place for the word, that is at the end */
        fun addressOf(template: String, word: String): String? {
            val address = template.trim()
            if (ADDRESS.matchAt(address, 0) == null) return null
            // A plus sign is only a space after the question mark
            val encoded = URLEncoder.encode(word, "UTF-8").replace("+", "%20")
            return if (WORD in address) address.replace(WORD, encoded) else address + encoded
        }

        /**
         * No shell has a part in this, so nothing in a book can be more than a word.
         *
         * @param line as the user has typed it, with quotes around what has spaces in it
         * @return the program and what it gets, the word last; null if there is no program or a quote doesn't end
         */
        fun commandOf(line: String, word: String, home: String): List<String>? {
            val parts = split(line)?.ifEmpty { null } ?: return null
            // A book must not give options to the program either
            val argument = word.trimStart('-').trim().ifEmpty { return null }
            return parts.map { if (it.startsWith("~/")) home + it.drop(1) else it } + argument
        }

        private fun split(line: String): List<String>? {
            val parts = ArrayList<String>()
            var part: StringBuilder? = null
            var quote: Char? = null
            for (char in line) when {
                quote != null -> if (char == quote) quote = null else part?.append(char)
                char == '"' || char == '\'' -> {
                    quote = char
                    part = part ?: StringBuilder()
                }
                char.isWhitespace() -> {
                    part?.let { parts += it.toString() }
                    part = null
                }
                else -> part = (part ?: StringBuilder()).append(char)
            }
            part?.let { parts += it.toString() }
            return parts.takeIf { quote == null && it.firstOrNull()?.isNotEmpty() != false }
        }

        private val ADDRESS = Regex("https?://[^/\\s]+", RegexOption.IGNORE_CASE)
    }
}
