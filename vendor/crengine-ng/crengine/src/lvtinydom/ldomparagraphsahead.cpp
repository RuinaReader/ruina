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

#include "ldomparagraphsahead.h"

#include <ldomdocument.h>
#include <ldomnode.h>
#include <lvfont.h>
#include <lvrend.h>

#include "renderrectaccessor.h"
#include "../lvfont/lvfontthreads.h"
#include "../textlang.h"

#include <system_error>

// How many paragraphs are prepared. The others need about as long for these as this thread does until it has the next ones.
#define AHEAD 1024
// How many a thread takes at once
#define PORTION 8
#define MAX_THREADS 6
// With fewer paragraphs, starting threads isn't worth it
#define MIN_PARAGRAPHS 200
// How often a guess may be wrong in a row until no more time is spent on it
#define MAX_MISSES 24

// What of the flags of a rectangle makes a difference for the text
#define TEXT_FLAGS (RENDER_RECT_FLAG_NO_INTERLINE_SCALE_UP | RENDER_RECT_FLAG_DO_MATH_TRANSFORM)

bool ldomParagraphsAhead::isUseful(int paragraphs) {
    return paragraphs >= MIN_PARAGRAPHS && std::thread::hardware_concurrency() > 1;
}

ldomParagraphsAhead::ldomParagraphsAhead(ldomDocument* document, ldomNode* root)
        : _document(document)
        , _paragraphs(AHEAD)
        , _taken(0)
        , _begun(0)
        , _filled(0)
        , _isOver(false)
        , _sleeping(0) {
    _path.push_back({ root, 0 });
    LVFontThreads::begin();
    int count = (int)std::thread::hardware_concurrency() - 1;
    if (count > MAX_THREADS)
        count = MAX_THREADS;
    for (int i = 0; i < count; i++) {
        // (If the system has no more threads, this one does the rest)
        try {
            _threads.emplace_back(&ldomParagraphsAhead::run, this);
        } catch (const std::system_error&) {
            break;
        }
    }
}

ldomParagraphsAhead::~ldomParagraphsAhead() {
    {
        std::lock_guard<std::mutex> lock(_mutex);
        _isOver = true;
    }
    _wakeUp.notify_all();
    for (size_t i = 0; i < _threads.size(); i++)
        _threads[i].join();
    LVFontThreads::end();
}

// The other threads

void ldomParagraphsAhead::run() {
    LVFontThreads::enter();
    while (!_isOver) {
        if (work(PORTION))
            continue;
        // The next ones are usually there at once
        bool has_more = false;
        for (int i = 0; i < 200 && !has_more; i++) {
            std::this_thread::yield();
            has_more = _begun != _filled || _isOver;
        }
        if (has_more)
            continue;
        std::unique_lock<std::mutex> lock(_mutex);
        _sleeping++;
        _wakeUp.wait(lock, [this] { return _isOver || _begun != _filled; });
        _sleeping--;
    }
}

bool ldomParagraphsAhead::work(unsigned most) {
    unsigned from = _begun;
    unsigned count;
    do {
        count = _filled - from;
        if (count == 0)
            return false;
        if (count > most)
            count = most;
    } while (!_begun.compare_exchange_weak(from, from + count));
    for (unsigned i = from; i != from + count; i++) {
        Paragraph& paragraph = _paragraphs[i % AHEAD];
        if (paragraph.formatted)
            format(paragraph);
        paragraph.is_done.store(true, std::memory_order_release);
    }
    return true;
}

void ldomParagraphsAhead::format(Paragraph& paragraph) {
    const Place& place = paragraph.place;
    BlockFloatFootprint noFloats;
    const int height = paragraph.formatted->Format((lUInt16)place.width, (lUInt16)place.page_height, place.direction, place.left_overflow,
                                                   place.right_overflow, place.hanging_punctuation, &noFloats);
    // (Format() begins anew when it is called again)
    paragraph.has_lines = !LVFontThreads::takeGivenUp();
    paragraph.height = height;
}

// The thread of the document

ldomNode* ldomParagraphsAhead::nextParagraph() {
    while (!_path.empty()) {
        Level& level = _path.back();
        if (level.next >= (int)level.node->getChildCount()) {
            _path.pop_back();
            continue;
        }
        ldomNode* child = level.node->getChildNode(level.next++);
        if (!child || !child->isElement())
            continue;
        const lvdom_element_render_method method = child->getRendMethod();
        if (method == erm_final)
            return child;
        // How wide a floating element or the cell of a table is, can't be guessed
        if (method == erm_block && !child->isFloatingBox())
            _path.push_back({ child, 0 });
    }
    return NULL;
}

ldomParagraphsAhead::Guess& ldomParagraphsAhead::guessFor(ldomNode* node) {
    const lUInt32 style = _document->getNodeStyleIndex(node->getDataIndex());
    ldomNode* parent = node->getParentNode();
    const lUInt32 outer = parent && !parent->isNull() ? _document->getNodeStyleIndex(parent->getDataIndex()) : 0;
    return _guesses[style << 16 | outer]; // (a new one is empty)
}

/// \return whether the other threads can do the rest
bool ldomParagraphsAhead::prepare(Paragraph& paragraph, ldomNode* node, Guess& guess) {
    const Place& place = guess.place;
    css_style_ref_t style = node->getStyle();
    if (node->isFloatingBox() || style->display == css_d_list_item_block || style->display == css_d_list_item_legacy)
        return false;
    paragraph.place = place;
    // The one that was here before has room enough for most paragraphs
    if (!paragraph.text.isNull() && paragraph.text.getRefCount() == 1)
        paragraph.text->reuse();
    else
        paragraph.text = LFormattedTextRef(_document->createFormattedText());
    RenderRectAccessor fmt(node, RenderRectAccessor::Temporary);
    fmt.setFlags(place.direction | place.flags);
    fmt.setWidth(place.outer_width);
    lUInt32 flags = styleToTextFmtFlags(true, style, 0, place.direction);
    TextLangCfg* lang = TextLangMan::getTextLangCfg(place.lang_node > 0 ? _document->getTinyNode(place.lang_node) : NULL);
    LFormattedText* text = paragraph.text.get();
    ::renderFinalBlock(node, text, &fmt, flags, 0, -1, lang);
    text->requestLightFormatting();
    paragraph.has_text = true;
    LVFont* ready = NULL;
    for (int i = 0; i < text->GetSrcCount(); i++) {
        const src_text_fragment_t* source = text->GetSrcInfo(i);
        // All of these ask nodes for something
        if (source->flags & (LTEXT_SRC_IS_OBJECT | LTEXT_SRC_IS_INLINE_BOX | LTEXT_SRC_IS_FLOAT | LTEXT_HAS_EXTRA | LTEXT_FLAG_NOWRAP | LTEXT_MATH_TRANSFORM))
            return false;
        LVFont* font = (LVFont*)source->u.t.font;
        if (!font || (font != ready && !font->prepareForThreads()))
            return false;
        ready = font;
    }
    return true;
}

void ldomParagraphsAhead::fill() {
    unsigned end = _filled;
    while (end - _taken < AHEAD) {
        ldomNode* node = nextParagraph();
        if (!node)
            break;
        Guess& guess = guessFor(node);
        if (!guess.is_known) {
            // The first one shows it. The second has to wait for that, or there would be many without a guess.
            if (guess.waiting > 0 && end != _taken) {
                _path.back().next--;
                break;
            }
            guess.waiting++;
        }
        Paragraph& paragraph = _paragraphs[end % AHEAD];
        paragraph.node = node->getDataIndex();
        paragraph.has_text = false;
        paragraph.has_lines = false;
        paragraph.formatted = NULL;
        paragraph.is_done.store(false, std::memory_order_relaxed);
        if (guess.is_known && guess.misses < MAX_MISSES && prepare(paragraph, node, guess))
            paragraph.formatted = paragraph.text.get();
        end++;
        // Some can begin before the others are there
        if (end % 64 == 0)
            publish(end);
    }
    publish(end);
}

void ldomParagraphsAhead::publish(unsigned end) {
    if (end == _filled)
        return;
    _filled = end;
    if (_sleeping > 0) {
        std::lock_guard<std::mutex> lock(_mutex);
        _wakeUp.notify_all();
    }
}

ldomParagraphsAhead::Result ldomParagraphsAhead::take(ldomNode* node, RenderRectAccessor* fmt, int width, int page_height,
                                                      const BlockFloatFootprint* floats, LFormattedTextRef& text, int& height) {
    Place place;
    place.direction = RENDER_RECT_PTR_GET_DIRECTION(fmt);
    place.flags = fmt->getFlags() & TEXT_FLAGS;
    place.outer_width = fmt->getWidth();
    place.lang_node = fmt->getLangNodeIndex();
    place.width = width;
    place.page_height = page_height;
    place.left_overflow = fmt->getUsableLeftOverflow();
    place.right_overflow = fmt->getUsableRightOverflow();
    place.hanging_punctuation = _document->getHangingPunctiationEnabled();

    // Not every paragraph is here, such as those in tables. And not every one that is here has to come.
    const lUInt32 index = node->getDataIndex();
    unsigned at = _taken;
    while (at != _filled && _paragraphs[at % AHEAD].node != index)
        at++;
    Result result = Nothing;
    if (at != _filled) {
        while (true) {
            Paragraph& paragraph = _paragraphs[_taken % AHEAD];
            // Help the others instead of waiting for them
            while (!paragraph.is_done.load(std::memory_order_acquire)) {
                if (!work(1))
                    std::this_thread::yield();
            }
            if (_taken++ == at)
                break;
        }
        Paragraph& paragraph = _paragraphs[at % AHEAD];
        const bool has_marker = fmt->getListPropNodeIndex() != 0;
        if (paragraph.has_text && !has_marker) {
            if (paragraph.place == place) {
                text = paragraph.text;
                // (floats next to it, and what is asked for below is from the text itself)
                result = paragraph.has_lines && floats->floats_cnt == 0 ? HasLines : HasText;
                height = paragraph.height;
            }
        }
    }
    Guess& guess = guessFor(node);
    guess.misses = guess.is_known && !(guess.place == place) ? guess.misses + 1 : 0;
    guess.is_known = true;
    guess.place = place;
    if (_filled - _taken <= AHEAD - 64)
        fill();
    return result;
}
