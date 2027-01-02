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

#ifndef __LV_SHAPEDWORDS_H_INCLUDED__
#define __LV_SHAPEDWORDS_H_INCLUDED__

#include <crsetup.h>

#if (USE_FREETYPE == 1) && (USE_HARFBUZZ == 1)

#include <lvtypes.h>
#include <hb.h>
#include <atomic>
#include <vector>

/// The words a font has already shaped.
///
/// A book has the same few thousand words again and again, and HarfBuzz takes much longer to shape one than it takes to
/// look it up. A word is kept together with the space before it, and with whether another one follows, because fonts
/// move letters closer to a space, or a space closer to a letter. Only text where nothing else can matter is put
/// together from words: simple alphabets from left to right, and fonts whose rules don't look at spaces in other ways.
///
/// Several threads may look up and add words at the same time, see LVFontThreads. Only clear() needs the font for itself.
class LVShapedWords
{
public:
    struct Glyph {
        lInt32 advance;
        lUInt32 cluster : 31; // where its first character is
        lUInt32 found : 1;    // whether the font has it
        bool operator==(const Glyph& other) const {
            return advance == other.advance && cluster == other.cluster && found == other.found;
        }
    };

    LVShapedWords();
    ~LVShapedWords();

    /// Forgets everything, to be called whenever the font shapes in another way
    void clear();

    /// The font to ask, and what is switched on in it. Has to be called before the other methods.
    /// defChar, hasFallback: what is shaped in place of letters that the font doesn't have
    bool isUsable(hb_font_t* font, const hb_feature_t* features, int featureCount, lChar32 defChar, bool hasFallback);

    /// Like the font given to isUsable(), but several threads can shape with it at the same time
    hb_font_t* getFont() const {
        return m_font;
    }

    /// Whether all of this can be put together from words, and in which script HarfBuzz would shape it
    static bool isSimple(const lChar32* text, int len, hb_script_t& script);

    /// The end of the word that begins at pos, which may be a space
    static int wordEnd(const lChar32* text, int len, int pos);

    /// \return whether it is known. Its glyphs are valid until the next call of clear(), or of add() without other threads.
    bool find(const lChar32* word, int len, bool spaceFollows, hb_script_t script, hb_language_t language,
              const Glyph*& glyphs, int& count) const;

    /// Remembers a word that find() didn't know
    void add(const lChar32* word, int len, bool spaceFollows, hb_script_t script, hb_language_t language,
             const std::vector<Glyph>& glyphs);

    /// The first texts are shaped in both ways, to notice fonts that are not as they seem
    bool hasToCheck() const {
        return m_checksLeft.load(std::memory_order_relaxed) > 0;
    }
    void checked(bool isSame);

private:
    /// Followed by its glyphs, and then by its characters
    struct Word {
        const Word* next; // with the same place in the table
        hb_language_t language;
        lUInt32 hash;
        hb_script_t script;
        lUInt16 length;
        lUInt16 glyphCount;
        bool spaceFollows;
        const Glyph* glyphs() const {
            return (const Glyph*)(this + 1);
        }
        const lChar32* text() const {
            return (const lChar32*)(glyphs() + glyphCount);
        }
    };
    enum State {
        NotLooked,
        Usable,
        NotUsable
    };
    static lUInt32 hashOf(const lChar32* word, int len, bool spaceFollows, hb_script_t script);
    void forget();
    void look(hb_font_t* font, const hb_feature_t* features, int featureCount);

    std::atomic<int> m_state;
    std::atomic<int> m_checksLeft;
    lChar32 m_defChar;
    bool m_hasFallback;
    hb_font_t* m_font;
    std::atomic<const Word*>* m_table;
    std::vector<char*> m_blocks; // the words, one after the other
    size_t m_blockUsed;
};

#endif // (USE_FREETYPE == 1) && (USE_HARFBUZZ == 1)

#endif // __LV_SHAPEDWORDS_H_INCLUDED__
