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

#include "lvfontthreads.h"

#include <crlocks.h>
#include <lvmemman.h>
#include <hb-ot.h>
#include <hb-aat.h>
#include <stdlib.h>
#include <string.h>
#include <new>

// Enough for all words of a very long book. A usual one needs a tenth of that.
#define MAX_BLOCKS     128
#define BLOCK_SIZE     (64 * 1024)
#define TABLE_SIZE     (64 * 1024) // only what is used of it takes memory
#define MAX_WORD_CHARS 255
#define CHECKED_TEXTS  12

// hb-ft locks the face of FreeType for each glyph, and the rest of the font uses that face without this lock. So threads
// get another font: it knows by itself how wide the glyphs are, and asks the first one under FONT_GUARD, which is once.
#define KNOWN_GLYPHS 2048

namespace
{
/// Answers of a font, by their question. Each is one number, so threads can read it while others write it.
struct KnownGlyphs {
    std::atomic<lUInt64> entries[KNOWN_GLYPHS];
    KnownGlyphs() {
        for (int i = 0; i < KNOWN_GLYPHS; i++)
            entries[i].store(0, std::memory_order_relaxed);
    }
    bool get(hb_codepoint_t question, lUInt32& answer) const {
        const lUInt64 entry = entries[question % KNOWN_GLYPHS].load(std::memory_order_relaxed);
        answer = (lUInt32)entry;
        return (lUInt32)(entry >> 32) == question + 1;
    }
    void set(hb_codepoint_t question, lUInt32 answer) {
        entries[question % KNOWN_GLYPHS].store((lUInt64)(question + 1) << 32 | answer, std::memory_order_relaxed);
    }
};

struct SharedFont {
    hb_font_t* font;
    KnownGlyphs glyphs;
    KnownGlyphs advances;
};
} // namespace

static hb_bool_t sharedNominalGlyph(hb_font_t*, void* data, hb_codepoint_t unicode, hb_codepoint_t* glyph, void*) {
    SharedFont* shared = (SharedFont*)data;
    lUInt32 res;
    if (!shared->glyphs.get(unicode, res)) {
        FONT_GUARD
        hb_codepoint_t found = 0;
        // 0 is the glyph for letters that the font doesn't have
        res = hb_font_get_nominal_glyph(shared->font, unicode, &found) ? found : 0;
        shared->glyphs.set(unicode, res);
    }
    *glyph = res;
    return res != 0;
}

static hb_bool_t sharedVariationGlyph(hb_font_t*, void* data, hb_codepoint_t unicode, hb_codepoint_t selector, hb_codepoint_t* glyph, void*) {
    FONT_GUARD
    return hb_font_get_variation_glyph(((SharedFont*)data)->font, unicode, selector, glyph);
}

static hb_position_t sharedAdvance(hb_font_t*, void* data, hb_codepoint_t glyph, void*) {
    SharedFont* shared = (SharedFont*)data;
    lUInt32 res;
    if (!shared->advances.get(glyph, res)) {
        FONT_GUARD
        res = (lUInt32)hb_font_get_glyph_h_advance(shared->font, glyph);
        shared->advances.set(glyph, res);
    }
    return (hb_position_t)res;
}

static hb_bool_t sharedExtents(hb_font_t*, void* data, hb_codepoint_t glyph, hb_glyph_extents_t* extents, void*) {
    FONT_GUARD
    return hb_font_get_glyph_extents(((SharedFont*)data)->font, glyph, extents);
}

static hb_bool_t sharedContourPoint(hb_font_t*, void* data, hb_codepoint_t glyph, unsigned int point, hb_position_t* x, hb_position_t* y, void*) {
    FONT_GUARD
    return hb_font_get_glyph_contour_point(((SharedFont*)data)->font, glyph, point, x, y);
}

static void freeSharedFont(void* data) {
    SharedFont* shared = (SharedFont*)data;
    hb_font_destroy(shared->font);
    delete shared;
}

static hb_font_funcs_t* makeSharedFunctions() {
    hb_font_funcs_t* res = hb_font_funcs_create();
    hb_font_funcs_set_nominal_glyph_func(res, sharedNominalGlyph, NULL, NULL);
    hb_font_funcs_set_variation_glyph_func(res, sharedVariationGlyph, NULL, NULL);
    hb_font_funcs_set_glyph_h_advance_func(res, sharedAdvance, NULL, NULL);
    hb_font_funcs_set_glyph_extents_func(res, sharedExtents, NULL, NULL);
    hb_font_funcs_set_glyph_contour_point_func(res, sharedContourPoint, NULL, NULL);
    hb_font_funcs_make_immutable(res);
    return res;
}

static hb_font_t* makeSharedFont(hb_font_t* font) {
    static hb_font_funcs_t* const functions = makeSharedFunctions();
    SharedFont* shared = new SharedFont;
    shared->font = hb_font_reference(font);
    hb_font_t* res = hb_font_create_sub_font(font);
    hb_font_set_funcs(res, functions, shared, freeSharedFont);
    hb_font_make_immutable(res);
    return res;
}

LVShapedWords::LVShapedWords()
        : m_state(NotLooked)
        , m_checksLeft(CHECKED_TEXTS)
        , m_defChar(0)
        , m_hasFallback(false)
        , m_font(NULL)
        , m_table(NULL)
        , m_blockUsed(0) {
}

LVShapedWords::~LVShapedWords() {
    clear();
}

void LVShapedWords::forget() {
    free((void*)m_table);
    m_table = NULL;
    for (size_t i = 0; i < m_blocks.size(); i++)
        free(m_blocks[i]);
    m_blocks.clear();
    m_blockUsed = 0;
}

void LVShapedWords::clear() {
    forget();
    if (m_font)
        hb_font_destroy(m_font);
    m_font = NULL;
    m_state = NotLooked;
    m_checksLeft = CHECKED_TEXTS;
}

void LVShapedWords::checked(bool isSame) {
    // Only the thread of the document checks, and no other uses the words before it is done
    m_checksLeft--;
    if (!isSame)
        m_state = NotUsable;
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

/// Whether the rules of a font for simple alphabets leave spaces alone
static bool canBeSplit(hb_font_t* font, const hb_feature_t* features, int featureCount) {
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
    return isLeftAlone(face, HB_OT_TAG_GSUB, space, tags, 0) && isLeftAlone(face, HB_OT_TAG_GPOS, space, tags, 2);
}

bool LVShapedWords::isUsable(hb_font_t* font, const hb_feature_t* features, int featureCount, lChar32 defChar, bool hasFallback) {
    int state = m_state.load(std::memory_order_acquire);
    if (state != NotLooked && (m_defChar != defChar || m_hasFallback != hasFallback)) {
        // Letters that the font doesn't have were replaced with others
        if (LVFontThreads::isActive())
            return false; // somebody may be reading the words
        clear();
        state = NotLooked;
    }
    if (state == NotLooked) {
        FONT_GUARD
        if (m_state.load(std::memory_order_relaxed) == NotLooked) {
            m_defChar = defChar;
            m_hasFallback = hasFallback;
            m_font = makeSharedFont(font);
            const bool isUsable = canBeSplit(font, features, featureCount);
            if (isUsable)
                m_table = (std::atomic<const Word*>*)calloc(TABLE_SIZE, sizeof(std::atomic<const Word*>));
            // Last, because nobody waits who sees it
            m_state.store(isUsable && m_table ? Usable : NotUsable, std::memory_order_release);
        }
        return isUsable(font, features, featureCount, defChar, hasFallback);
    }
    return state == Usable;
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
                         const Glyph*& glyphs, int& count) const {
    const lUInt32 hash = hashOf(word, len, spaceFollows, script);
    for (const Word* w = m_table[hash % TABLE_SIZE].load(std::memory_order_acquire); w; w = w->next) {
        if (w->hash == hash && w->length == len && w->spaceFollows == spaceFollows && w->script == script && w->language == language
            && memcmp(w->text(), word, len * sizeof(lChar32)) == 0) {
            glyphs = w->glyphs();
            count = w->glyphCount;
            return true;
        }
    }
    return false;
}

void LVShapedWords::add(const lChar32* word, int len, bool spaceFollows, hb_script_t script, hb_language_t language,
                        const std::vector<Glyph>& glyphs) {
    if (len > MAX_WORD_CHARS || glyphs.size() > 4 * MAX_WORD_CHARS)
        return;
    const size_t size = (sizeof(Word) + glyphs.size() * sizeof(Glyph) + len * sizeof(lChar32) + alignof(Word) - 1) / alignof(Word) * alignof(Word);
    FONT_GUARD
    if (m_blocks.empty() || m_blockUsed + size > BLOCK_SIZE) {
        if (m_blocks.size() >= MAX_BLOCKS) {
            if (LVFontThreads::isActive())
                return; // somebody may be reading the others
            forget();
            m_table = (std::atomic<const Word*>*)calloc(TABLE_SIZE, sizeof(std::atomic<const Word*>));
        }
        char* block = (char*)malloc(BLOCK_SIZE);
        if (!block || !m_table)
            crFatalError(-3, "no memory for words");
        m_blocks.push_back(block);
        m_blockUsed = 0;
    }
    Word* w = new (m_blocks.back() + m_blockUsed) Word;
    m_blockUsed += size;
    w->hash = hashOf(word, len, spaceFollows, script);
    w->script = script;
    w->language = language;
    w->length = (lUInt16)len;
    w->glyphCount = (lUInt16)glyphs.size();
    w->spaceFollows = spaceFollows;
    if (!glyphs.empty())
        memcpy((void*)w->glyphs(), glyphs.data(), glyphs.size() * sizeof(Glyph));
    memcpy((void*)w->text(), word, len * sizeof(lChar32));
    // The word has to be complete before others can find it. Two threads may add the same one, which does no harm.
    std::atomic<const Word*>& place = m_table[w->hash % TABLE_SIZE];
    w->next = place.load(std::memory_order_relaxed);
    place.store(w, std::memory_order_release);
}

#endif // (USE_FREETYPE == 1) && (USE_HARFBUZZ == 1)
