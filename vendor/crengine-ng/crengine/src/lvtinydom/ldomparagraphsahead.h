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

#ifndef __LDOMPARAGRAPHSAHEAD_H_INCLUDED__
#define __LDOMPARAGRAPHSAHEAD_H_INCLUDED__

#include <lvtypes.h>
#include <lvtextfm.h>
#include <lvtinynodecollection.h>

#include <atomic>
#include <condition_variable>
#include <map>
#include <mutex>
#include <thread>
#include <vector>

struct ldomNode;
class ldomDocument;
class RenderRectAccessor;
class BlockFloatFootprint;

/// Lays out the next paragraphs of a document in other threads, while its own thread puts them on pages.
///
/// The text of a long book takes a second to lay out, and everything else of the rendering a quarter of that. But where a
/// paragraph is, and so how wide it may be, is only known when all before it are done. So its place is guessed: the last
/// one with the same style, in an element with the same style, has shown it. When the document gets to the paragraph, the
/// result is only taken if each value was guessed right. Else the paragraph is laid out as it always was. So a wrong
/// guess costs time, but never changes a page.
///
/// Only the thread of the document touches nodes, styles and references to fonts. The others get a copy of the text,
/// and only such text that needs nothing else: no pictures, tables, or floating elements. For fonts see LVFontThreads.
class ldomParagraphsAhead
{
public:
    /// Everything that the layout of a paragraph depends on, besides its nodes
    struct Place {
        // For the text
        int direction;
        int flags;
        int outer_width;
        int lang_node;
        // For the lines
        int width;
        int page_height;
        int left_overflow;
        int right_overflow;
        bool hanging_punctuation;

        bool operator==(const Place& o) const {
            return direction == o.direction && flags == o.flags && outer_width == o.outer_width && lang_node == o.lang_node && width == o.width && page_height == o.page_height && left_overflow == o.left_overflow && right_overflow == o.right_overflow && hanging_punctuation == o.hanging_punctuation;
        }
    };

    enum Result {
        Nothing,  // nobody has begun with this paragraph
        HasText,  // the text is there, but it has to be laid out
        HasLines, // all is done
    };

    /// Whether it is worth it for that many paragraphs, on this device
    static bool isUseful(int paragraphs);

    ldomParagraphsAhead(ldomDocument* document, ldomNode* root);
    ~ldomParagraphsAhead();

    /// Called for each paragraph. height is only set with HasLines.
    Result take(ldomNode* node, RenderRectAccessor* fmt, int width, int page_height, const BlockFloatFootprint* floats,
                LFormattedTextRef& text, int& height);

private:
    struct Paragraph {
        lUInt32 node;
        bool has_text;
        Place place;
        LFormattedTextRef text;
        LFormattedText* formatted; // the same, for the other threads
        int height;
        bool has_lines;
        std::atomic<bool> is_done;
    };
    /// What is known about the paragraphs of a style
    struct Guess {
        bool is_known;
        int misses;
        int waiting; // paragraphs without text, because it isn't known
        Place place;
    };
    struct Level {
        ldomNode* node;
        int next; // child
    };

    void run();
    /// \return false if there is nothing to do
    bool work(unsigned most);
    static void format(Paragraph& paragraph);
    void fill();
    void publish(unsigned end);
    ldomNode* nextParagraph();
    bool prepare(Paragraph& paragraph, ldomNode* node, Guess& guess);
    Guess& guessFor(ldomNode* node);

    ldomDocument* _document;
    std::vector<Level> _path; // where nextParagraph() goes on
    std::map<lUInt32, Guess> _guesses;

    // A ring. Numbers only grow, a paragraph is at its number % the size.
    std::vector<Paragraph> _paragraphs;
    unsigned _taken;
    std::atomic<unsigned> _begun;
    std::atomic<unsigned> _filled;

    std::vector<std::thread> _threads;
    std::atomic<bool> _isOver;
    std::atomic<int> _sleeping;
    std::mutex _mutex;
    std::condition_variable _wakeUp;
};

#endif // __LDOMPARAGRAPHSAHEAD_H_INCLUDED__
