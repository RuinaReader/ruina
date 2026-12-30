/***************************************************************************
 *   crengine-ng                                                           *
 *   Copyright (C) 2026 Ruina Contributors                                 *
 *                                                                         *
 *   This program is free software; you can redistribute it and/or         *
 *   modify it under the terms of the GNU General Public License           *
 *   as published by the Free Software Foundation; either version 2        *
 *   of the License, or (at your option) any later version.                *
 *                                                                         *
 *   This program is distributed in the hope that it will be useful,       *
 *   but WITHOUT ANY WARRANTY; without even the implied warranty of        *
 *   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the         *
 *   GNU General Public License for more details.                          *
 *                                                                         *
 *   You should have received a copy of the GNU General Public License     *
 *   along with this program; if not, write to the Free Software           *
 *   Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston,            *
 *   MA 02110-1301, USA.                                                   *
 ***************************************************************************/

#include "lvshapedwords.h"

#if (USE_FREETYPE == 1) && (USE_HARFBUZZ == 1)

#include <hb-ot.h>
#include <hb-aat.h>
#include <string.h>

// Enough for all words of a very long book, about 8 MB. A usual one needs a tenth of that.
#define MAX_GLYPHS     (512 * 1024)
#define MAX_WORD_CHARS 255
#define CHECKED_TEXTS  12

LVShapedWords::LVShapedWords()
        : m_state(NotLooked)
        , m_checksLeft(CHECKED_TEXTS) {
}

void LVShapedWords::forget() {
    std::vector<lUInt32>().swap(m_table);
    std::vector<Word>().swap(m_words);
    std::vector<lChar32>().swap(m_texts);
    std::vector<Glyph>().swap(m_glyphs);
}

void LVShapedWords::clear() {
    forget();
    m_state = NotLooked;
    m_checksLeft = CHECKED_TEXTS;
}

void LVShapedWords::checked(bool isSame) {
    m_checksLeft--;
    if (!isSame) {
        forget();
        m_state = NotUsable;
    }
}

static unsigned read16(const char* data, unsigned size, unsigned pos) {
    return pos + 2 <= size ? ((lUInt8)data[pos] << 8 | (lUInt8)data[pos + 1]) : 0;
}

/// The type of a lookup of GPOS, 0 if it can't be read
static unsigned positionLookupType(const char* data, unsigned size, unsigned lookup) {
    const unsigned list = read16(data, size, 8);
    if (list == 0 || lookup >= read16(data, size, list))
        return 0;
    const unsigned table = list + read16(data, size, list + 2 + 2 * lookup);
    const unsigned type = read16(data, size, table);
    if (type != 9)
        return type;
    // An extension, which has the real type in each of its parts
    const unsigned part = table + read16(data, size, table + 6);
    return read16(data, size, part + 2);
}

/// \param maxType 0: no lookup may have the glyph, else this type and those below it may
static bool isLeftAlone(hb_face_t* face, hb_tag_t table, hb_codepoint_t glyph, const std::vector<hb_tag_t>& features, unsigned maxType) {
    hb_set_t* lookups = hb_set_create();
    hb_set_t* glyphs = hb_set_create();
    hb_ot_layout_collect_lookups(face, table, NULL, NULL, features.data(), lookups);
    hb_blob_t* blob = hb_face_reference_table(face, table);
    unsigned size = 0;
    const char* data = hb_blob_get_data(blob, &size);
    bool res = true;
    hb_codepoint_t lookup = HB_SET_VALUE_INVALID;
    while (res && hb_set_next(lookups, &lookup)) {
        hb_set_clear(glyphs);
        hb_ot_layout_lookup_collect_glyphs(face, table, lookup, glyphs, glyphs, glyphs, glyphs);
        if (hb_set_has(glyphs, glyph)) {
            const unsigned type = maxType > 0 ? positionLookupType(data, size, lookup) : 0;
            res = type != 0 && type <= maxType;
        }
    }
    hb_blob_destroy(blob);
    hb_set_destroy(glyphs);
    hb_set_destroy(lookups);
    return res;
}

bool LVShapedWords::isUsable(hb_font_t* font, const hb_feature_t* features, int featureCount) {
    if (m_state == NotLooked) {
        m_state = NotUsable;
        hb_face_t* face = hb_font_get_face(font);
        hb_codepoint_t space;
        if (!hb_font_get_nominal_glyph(font, ' ', &space))
            return false;
        // The tables of Apple can do anything
        if (hb_aat_layout_has_substitution(face) || hb_aat_layout_has_positioning(face) || hb_aat_layout_has_tracking(face))
            return false;
        // All that HarfBuzz may use for simple alphabets
        static const hb_tag_t usual[] = {
            HB_TAG('c', 'c', 'm', 'p'), HB_TAG('l', 'o', 'c', 'l'), HB_TAG('r', 'l', 'i', 'g'), HB_TAG('c', 'a', 'l', 't'),
            HB_TAG('c', 'l', 'i', 'g'), HB_TAG('l', 'i', 'g', 'a'), HB_TAG('r', 'c', 'l', 't'), HB_TAG('r', 'v', 'r', 'n'),
            HB_TAG('l', 't', 'r', 'a'), HB_TAG('l', 't', 'r', 'm'), HB_TAG('r', 'a', 'n', 'd'), HB_TAG('f', 'r', 'a', 'c'),
            HB_TAG('k', 'e', 'r', 'n'), HB_TAG('d', 'i', 's', 't'), HB_TAG('c', 'u', 'r', 's'), HB_TAG('m', 'a', 'r', 'k'),
            HB_TAG('m', 'k', 'm', 'k'), HB_TAG('a', 'b', 'v', 'm'), HB_TAG('b', 'l', 'w', 'm')
        };
        std::vector<hb_tag_t> tags(usual, usual + sizeof(usual) / sizeof(usual[0]));
        for (int i = 0; i < featureCount; i++) {
            if (features[i].value != 0)
                tags.push_back(features[i].tag);
        }
        tags.push_back(HB_TAG_NONE);
        // In GPOS, 1 moves a glyph and 2 moves a pair of them. The others look farther.
        if (isLeftAlone(face, HB_OT_TAG_GSUB, space, tags, 0) && isLeftAlone(face, HB_OT_TAG_GPOS, space, tags, 2))
            m_state = Usable;
    }
    return m_state == Usable;
}

bool LVShapedWords::isSimple(const lChar32* text, int len, hb_script_t& script) {
    script = HB_SCRIPT_INVALID;
    for (int i = 0; i < len; i++) {
        const lChar32 c = text[i];
        if (c < 0x80) {
            if (c < 0x20 || c == 0x7F)
                return false;
            if (script == HB_SCRIPT_INVALID && ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')))
                script = HB_SCRIPT_LATIN;
            continue;
        }
        const bool isLetter = (c >= 0xA0 && c < 0x2B0)       // Latin
                              || (c >= 0x370 && c < 0x483)   // Greek and Cyrillic, up to its combining marks
                              || (c >= 0x48A && c < 0x530)   // Cyrillic
                              || (c >= 0x1E00 && c < 0x2000); // more Latin and Greek
        const bool isSign = (c >= 0x2010 && c < 0x2028) || (c >= 0x2030 && c < 0x205F) || (c >= 0x20A0 && c < 0x20D0);
        if (!isLetter && !isSign)
            return false;
        if (script == HB_SCRIPT_INVALID) {
            const hb_script_t its = hb_unicode_script(hb_unicode_funcs_get_default(), c);
            if (its != HB_SCRIPT_COMMON && its != HB_SCRIPT_INHERITED && its != HB_SCRIPT_UNKNOWN)
                script = its;
        }
    }
    return true;
}

int LVShapedWords::wordEnd(const lChar32* text, int len, int pos) {
    // The space before the word is a part of it
    int end = pos + 1;
    while (end < len && text[end] != ' ')
        end++;
    return end;
}

lUInt32 LVShapedWords::hashOf(const lChar32* word, int len, bool spaceFollows, hb_script_t script) {
    lUInt32 res = (lUInt32)script * 31 + (spaceFollows ? 1 : 0);
    for (int i = 0; i < len; i++)
        res = (res ^ (lUInt32)word[i]) * 0x01000193u;
    return res ^ (res >> 15);
}

bool LVShapedWords::find(const lChar32* word, int len, bool spaceFollows, hb_script_t script, hb_language_t language,
                         const Glyph*& glyphs, int& count) {
    if (m_table.empty())
        return false;
    const lUInt32 hash = hashOf(word, len, spaceFollows, script);
    const lUInt32 mask = (lUInt32)m_table.size() - 1;
    for (lUInt32 i = hash & mask; m_table[i] != 0; i = (i + 1) & mask) {
        const Word& w = m_words[m_table[i] - 1];
        if (w.hash == hash && w.length == len && w.spaceFollows == spaceFollows && w.script == script && w.language == language
            && memcmp(&m_texts[w.text], word, len * sizeof(lChar32)) == 0) {
            glyphs = m_glyphs.data() + w.glyphs;
            count = w.glyphCount;
            return true;
        }
    }
    return false;
}

void LVShapedWords::grow() {
    std::vector<lUInt32> table(m_table.empty() ? 1024 : m_table.size() * 2, 0);
    const lUInt32 mask = (lUInt32)table.size() - 1;
    for (size_t k = 0; k < m_words.size(); k++) {
        lUInt32 i = m_words[k].hash & mask;
        while (table[i] != 0)
            i = (i + 1) & mask;
        table[i] = (lUInt32)k + 1;
    }
    m_table.swap(table);
}

void LVShapedWords::add(const lChar32* word, int len, bool spaceFollows, hb_script_t script, hb_language_t language,
                        const std::vector<Glyph>& glyphs) {
    if (len > MAX_WORD_CHARS || glyphs.size() > 0xFFFF)
        return;
    if (m_glyphs.size() + glyphs.size() > MAX_GLYPHS || m_texts.size() + len > MAX_GLYPHS)
        forget();
    if ((m_words.size() + 1) * 2 > m_table.size())
        grow();
    Word w;
    w.hash = hashOf(word, len, spaceFollows, script);
    w.text = (lUInt32)m_texts.size();
    w.glyphs = (lUInt32)m_glyphs.size();
    w.script = script;
    w.language = language;
    w.length = (lUInt16)len;
    w.glyphCount = (lUInt16)glyphs.size();
    w.spaceFollows = spaceFollows;
    m_texts.insert(m_texts.end(), word, word + len);
    m_glyphs.insert(m_glyphs.end(), glyphs.begin(), glyphs.end());
    m_words.push_back(w);
    const lUInt32 mask = (lUInt32)m_table.size() - 1;
    lUInt32 i = w.hash & mask;
    while (m_table[i] != 0)
        i = (i + 1) & mask;
    m_table[i] = (lUInt32)m_words.size();
}

#endif // (USE_FREETYPE == 1) && (USE_HARFBUZZ == 1)
