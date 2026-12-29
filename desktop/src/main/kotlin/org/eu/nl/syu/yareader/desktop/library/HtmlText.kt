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

package org.eu.nl.syu.yareader.desktop.library

/**
 * What a piece of HTML says, for descriptions of books. Paragraphs and other blocks are separated by an empty line, as
 * Android's `Html.fromHtml` does it. Mistakes in the HTML don't matter: every tag stands for itself.
 */
internal object HtmlText {

    fun of(html: String): String {
        val text = StringBuilder()
        var at = 0
        while (at < html.length) {
            val end = if (html[at] == '<') endOfTag(html, at) else -1
            if (end < 0) {
                val next = html.indexOf('<', at + 1).let { if (it < 0) html.length else it }
                text.appendWords(decode(html.substring(at, next)))
                at = next
                continue
            }
            val tag = TAG_NAME.matchAt(html, at)
            val name = tag?.groupValues?.get(1)?.lowercase()
            at = end
            when (name) {
                "br" -> text.append('\n')
                in BLOCKS -> text.endBlock()
                in HIDDEN -> if (html[tag!!.range.first + 1] != '/')
                    at = html.indexOf("</$name", end, ignoreCase = true).let { if (it < 0) html.length else it }
            }
        }
        return text.toString()
    }

    /** The index after a tag or comment, -1 if the '<' is only a character. */
    private fun endOfTag(html: String, start: Int): Int {
        if (html.startsWith("<!--", start)) return html.indexOf("-->", start).let { if (it < 0) html.length else it + 3 }
        val next = html.getOrNull(start + 1) ?: return -1
        if (!next.isLetter() && next !in "/!?") return -1
        return html.indexOf('>', start).let { if (it < 0) -1 else it + 1 }
    }

    /** All spaces between two words are one. */
    private fun StringBuilder.appendWords(words: String) {
        for (c in words) {
            if (c == ' ' || c == '\n' || c == '\t' || c == '\r') {
                if (isNotEmpty() && last() != ' ' && last() != '\n') append(' ')
            } else append(c)
        }
    }

    private fun StringBuilder.endBlock() {
        if (isBlank()) return setLength(0)
        while (last() == ' ') setLength(length - 1)
        while (!endsWith("\n\n")) append('\n')
    }

    private fun decode(text: String): String = if ('&' !in text) text else ENTITY.replace(text) { match ->
        val name = match.groupValues[1]
        val code = when {
            name.startsWith("#x") || name.startsWith("#X") -> name.drop(2).toIntOrNull(16)
            name.startsWith("#") -> name.drop(1).toIntOrNull()
            else -> NAMES[name]
        }
        if (code == null || !Character.isValidCodePoint(code) || code == 0) match.value else Character.toString(code)
    }

    private val TAG_NAME = Regex("</?([a-zA-Z][a-zA-Z0-9]*)")
    private val ENTITY = Regex("&(#[0-9]+|#[xX][0-9a-fA-F]+|[a-zA-Z][a-zA-Z0-9]*);")
    private val BLOCKS = setOf("p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "li", "blockquote", "table", "tr", "hr")
    private val HIDDEN = setOf("script", "style", "title")

    /** The names of HTML 4, except for Greek letters and mathematics. */
    private val NAMES: Map<String, Int> = buildMap {
        // From U+00A0 on
        ("nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr deg plusmn sup2 sup3 acute micro para " +
            "middot cedil sup1 ordm raquo frac14 frac12 frac34 iquest Agrave Aacute Acirc Atilde Auml Aring AElig Ccedil Egrave " +
            "Eacute Ecirc Euml Igrave Iacute Icirc Iuml ETH Ntilde Ograve Oacute Ocirc Otilde Ouml times Oslash Ugrave Uacute " +
            "Ucirc Uuml Yacute THORN szlig agrave aacute acirc atilde auml aring aelig ccedil egrave eacute ecirc euml igrave " +
            "iacute icirc iuml eth ntilde ograve oacute ocirc otilde ouml divide oslash ugrave uacute ucirc uuml yacute thorn yuml")
            .split(' ').forEachIndexed { i, name -> put(name, 0xA0 + i) }
        putAll(
            mapOf(
                "amp" to '&'.code, "lt" to '<'.code, "gt" to '>'.code, "quot" to '"'.code, "apos" to '\''.code,
                "OElig" to 0x152, "oelig" to 0x153, "Scaron" to 0x160, "scaron" to 0x161, "Yuml" to 0x178,
                "ensp" to 0x2002, "emsp" to 0x2003, "thinsp" to 0x2009, "zwnj" to 0x200C, "zwj" to 0x200D,
                "ndash" to 0x2013, "mdash" to 0x2014, "lsquo" to 0x2018, "rsquo" to 0x2019, "sbquo" to 0x201A,
                "ldquo" to 0x201C, "rdquo" to 0x201D, "bdquo" to 0x201E, "dagger" to 0x2020, "Dagger" to 0x2021,
                "bull" to 0x2022, "hellip" to 0x2026, "permil" to 0x2030, "prime" to 0x2032, "lsaquo" to 0x2039,
                "rsaquo" to 0x203A, "euro" to 0x20AC, "trade" to 0x2122,
            )
        )
    }
}
