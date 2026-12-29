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

package org.eu.nl.syu.yareader.tts

import java.io.BufferedReader
import org.eu.nl.syu.yareader.core.SRLog

/**
 * What is spoken instead of some words. The user writes it in a text file, with a word and its replacement in each line;
 * quotes around them if there are spaces inside. A `^` before the word stands for the beginning of a sentence.
 */
object PronunciationDictionary {
    private val log = SRLog.create("pronunciation")

    fun read(reader: BufferedReader): HashMap<String, String> {
        val dict = HashMap<String, String>()
        var line: String? = reader.readLine()
        while (!line.isNullOrEmpty()) {
            splitLine(line)?.let { (word, replacement) -> if (word in dict) log.debug("there twice: $word") else dict[word] = replacement }
            line = reader.readLine()
        }
        return dict
    }

    private val IntRange.length
        get() = last - first + 1

    fun replace(utterance: String, dict: Map<String, String>): String {
        // Replace algorithm with exclusion of previously replaced fragments, optimized
        // The library search function is used
        // First find all the fragments, then replace them from the last to the first
        val searchResults = ArrayList<Pair<Int, String>>()
        val allowedSearchRanges = ArrayList<IntRange>()
        allowedSearchRanges.add(IntRange(0, utterance.length - 1))
        var repeat: Boolean
        for ((key, _) in dict) {
            var ri = 0
            while (ri < allowedSearchRanges.size) {
                repeat = false
                val range = allowedSearchRanges[ri]
                if (key.length > 1 && '^' == key[0]) {
                    val key1 = key.substring(1)
                    if (0 == range.first) {
                        if ((range.length >= key1.length)) {
                            if (utterance.startsWith(key1)) {
                                searchResults.add(Pair(0, key))
                                allowedSearchRanges.removeAt(ri)
                                // Add to allowed ranges list spaces around replaced fragment
                                var spacesEnd = 0
                                while (spacesEnd < key1.length && key1[key1.length - spacesEnd - 1].isWhitespace())
                                    spacesEnd++
                                val r = IntRange(key1.length - spacesEnd, range.last)
                                if (r.length > 0)
                                    allowedSearchRanges.add(ri, r)
                            }
                        }
                    }
                } else {
                    if (range.length >= key.length) {
                        val idx = utterance.indexOfInRange(key, range)
                        if (idx >= 0) {
                            searchResults.add(Pair(idx, key))
                            allowedSearchRanges.removeAt(ri)
                            // Add to allowed ranges list spaces around replaced fragment
                            var spacesStart = 0
                            while (spacesStart < key.length && key[spacesStart].isWhitespace())
                                spacesStart++
                            var spacesEnd = 0
                            while (spacesEnd < key.length && key[key.length - spacesEnd - 1].isWhitespace())
                                spacesEnd++
                            var insIdx = ri
                            if (idx > range.first) {
                                allowedSearchRanges.add(
                                    insIdx,
                                    IntRange(range.first, idx - 1 + spacesStart)
                                )
                                insIdx++
                            } else {
                                repeat = true
                            }
                            val r = IntRange(idx + key.length - spacesEnd, range.last)
                            if (r.length > 0)
                                allowedSearchRanges.add(insIdx, r)
                        }
                    }
                }
                if (!repeat)
                    ri++
            }
        }
        searchResults.sortBy { it.first }
        val stringBuilder = StringBuilder()
        var i = searchResults.size - 1
        var head = utterance
        while (i >= 0) {
            val pair = searchResults[i]
            val idx = pair.first
            var key = pair.second
            // value can't be null here
            val value = dict[key]
            if (null != value) {
                if (key.isNotEmpty() && key.startsWith('^'))
                    key = key.substring(1)
                val tailLength = head.length - idx - key.length
                if (tailLength > 0) {
                    stringBuilder.prepend(head.takeLast(tailLength))
                } else {
                    // Remove overlapping spaces
                    stringBuilder.delete(0, 0 - tailLength)
                }
                stringBuilder.prepend(value)
            }
            head = head.take(idx)
            i--
        }
        if (head.isNotEmpty())
            stringBuilder.prepend(head)
        return stringBuilder.toString()
    }

    // throws IndexOutOfBoundsException
    private inline fun String.indexOfInRange(str: String, range: IntRange): Int {
        val idx = substring(range).indexOf(str)
        if (idx >= 0)
            return range.first + idx
        return -1
    }

    private inline fun StringBuilder.prepend(str: String): StringBuilder = this.insert(0, str)

    private fun splitLine(line: String): Pair<String, String>? {
        // Split string to pair like this:
        //  first second -> { "first", "second" }
        //  first "second" -> { "first", "second" }
        //  "first" second -> { "first", "second" }
        //  "first" "second" -> { "first", "second" }
        //  ^"first" "second" -> { "^first", "second" }
        var key = ""
        var value = ""
        var state = 0
        var haveErrors = false
        // 0 -> initial state
        // 1 -> adding to key
        // 2 -> delimiter between key and value
        // 3 -> adding to value
        // 4 -> end parsing
        var keyInQuotes = false
        var valueInQuotes = false
        for (i in line.indices) {
            val c = line[i]
            when (state) {
                0 -> {
                    if (0xFEFF.toChar() == c) {
                        // Just skip it
                    } else if ('^' == c && key.isEmpty()) {
                        key += c
                    } else if ('"' == c) {
                        state = 1
                        keyInQuotes = true
                    } else if (!c.isWhitespace()) {
                        state = 1
                        keyInQuotes = false
                        key += c
                    }
                }

                1 -> {
                    if (keyInQuotes) {
                        if (c != '"')
                            key += c
                        else
                            state = 2
                    } else {
                        if (!c.isWhitespace())
                            key += c
                        else
                            state = 2
                    }
                }

                2 -> {
                    if (c.isWhitespace()) {
                        // Just skip it
                    } else if ('"' == c) {
                        valueInQuotes = true
                        state = 3
                    } else {
                        valueInQuotes = false
                        value += c
                        state = 3
                    }
                }

                3 -> {
                    if (valueInQuotes) {
                        if (c != '"')
                            value += c
                        else
                            state = 4
                    } else {
                        if ('"' == c) {
                            haveErrors = true
                            state = 4
                        }
                        if (!c.isWhitespace())
                            value += c
                        else
                            state = 4
                    }
                }

                4 -> {
                    break
                }

                else -> {
                    break
                }
            }
            if (haveErrors)
                break
        }
        if (3 == state && !valueInQuotes)
            state = 4
        if (4 != state)
            haveErrors = true
        if (haveErrors) {
            log.error("Broken dictionary line: $line")
        } else {
            if (key.isNotEmpty() && value.isNotEmpty())
                return Pair(key, value)
        }
        return null
    }
}
