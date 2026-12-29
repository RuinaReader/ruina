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

package org.eu.nl.syu.yareader.dictionary

import java.io.File

@org.eu.nl.syu.yareader.engine.UsedInJNI
data class HyphenationDict(
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    val code: String,
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    val type: Int,
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    val resource: String?,
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    val name: String,       // Human readable language name (English)
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    val languages: Array<LanguageItem>,
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    val isHidden: Boolean
) {
    // Skip this property in auto generated methods
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    var file: File? = null
        private set

    constructor(code: String, type: Int, resource: String?, name: String, language: LanguageItem) :
            this(code, type, resource, name, arrayOf(language), false)

    constructor(
        code: String,
        type: Int,
        resource: String?,
        name: String,
        language1: LanguageItem,
        language2: LanguageItem
    ) :
            this(code, type, resource, name, arrayOf(language1, language2), false)

    constructor(f: File) :
            this(f.name, HYPH_DICT, null, f.name, arrayOf(LanguagesRegistry.LANG_UND), false) {
        file = f
    }

    companion object {
        const val HYPH_NONE = 0
        const val HYPH_ALGO = 1
        const val HYPH_SOFTHYPHENS = 2
        const val HYPH_DICT = 3
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as HyphenationDict

        if (code != other.code) return false
        if (type != other.type) return false
        if (resource != other.resource) return false
        if (name != other.name) return false
        if (!languages.contentEquals(other.languages)) return false
        if (isHidden != other.isHidden) return false
        if (file != other.file) return false

        return true
    }

    override fun hashCode(): Int {
        var result = code.hashCode()
        result = 31 * result + type
        result = 31 * result + resource.hashCode()
        result = 31 * result + name.hashCode()
        result = 31 * result + languages.contentHashCode()
        result = 31 * result + isHidden.hashCode()
        result = 31 * result + (file?.hashCode() ?: 0)
        return result
    }
}
