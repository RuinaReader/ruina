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

/**
 * \file lvstatusbar.h
 * \brief the line above or below a page, with what the reader chose to see there
 */

#ifndef __LVSTATUSBAR_H_INCLUDED__
#define __LVSTATUSBAR_H_INCLUDED__

#include <lvtypes.h>
#include <lvstring.h>
#include <lvfont.h>
#include <crprops.h>

#include <vector>

class LVDrawBuf;

/// Where the screen ends or is interrupted, in the coordinates of the view
struct LVScreenShape
{
    enum { TOP_LEFT, TOP_RIGHT, BOTTOM_RIGHT, BOTTOM_LEFT, CORNER_COUNT };

    /// A quarter of a circle around (x, y). Without a radius the corner is square
    struct Corner
    {
        int x;
        int y;
        int radius;
        bool operator==(const Corner& other) const {
            return x == other.x && y == other.y && radius == other.radius;
        }
    };

    Corner corners[CORNER_COUNT];
    /// Cameras and the like
    std::vector<lvRect> cutouts;

    LVScreenShape()
            : corners() { }
    bool operator==(const LVScreenShape& other) const;
};

/**
 * Titles, page numbers, the time and so on, in three groups: at the left, in the centre and at the
 * right, with a line that shows how much of the book was read.
 *
 * All sizes follow from that of the font, so nothing here has to know the density of the screen.
 * The bar keeps clear of rounded corners and cameras.
 */
class LVStatusBar
{
public:
    enum Item
    {
        TITLE,
        AUTHOR,
        CHAPTER,
        PAGE,
        PERCENT,
        CHAPTER_LEFT,
        CLOCK,
        BATTERY,
        BATTERY_PERCENT,
        ITEM_COUNT
    };
    enum Slot { LEFT, CENTER, RIGHT, SLOT_COUNT };

    /// The page or the two pages that are on the screen
    struct View
    {
        lvRect pages[2];
        int pageCount;
        /// The bar is above the text, and not below it
        bool atTop;
        /// How far from the edge of the page the bar begins
        int inset;
        /// Between the sides of a page and its text, which the bar is aligned with
        int marginLeft;
        int marginRight;
        View()
                : pageCount(1)
                , atTop(true)
                , inset(0)
                , marginLeft(0)
                , marginRight(0) { }
    };

    /// What there is to show on a page
    struct Content
    {
        /// What the items say. Those that are empty are left out
        lString32 texts[ITEM_COUNT];
        /// 0..100, or negative without a battery
        int batteryLevel;
        bool isCharging;
        /// How much was read, 0..1
        double progress;
        /// Where chapters begin, 0..1
        std::vector<double> chapters;
        Content()
                : batteryLevel(-1)
                , isCharging(false)
                , progress(0) { }
    };

    struct Colors
    {
        lUInt32 ink;
        lUInt32 paper;
        /// For the ribbon that marks the open page
        lUInt32 accent;
    };

    LVStatusBar();

    /// Whether this property is one of the bar
    static bool isProperty(const lString8& name);
    /// Takes over the properties of the bar
    void configure(const CRPropRef& props);
    /// Returns false if it was the same before
    bool setScreenShape(const LVScreenShape& shape);

    /// Whether the groups were set at all. If not, the old page header is used
    bool isConfigured() const {
        return m_isConfigured;
    }
    bool isEmpty() const;
    bool shows(Item item) const;
    bool showsProgress() const {
        return m_showsProgress;
    }
    bool showsChapterMarks() const {
        return m_showsProgress && m_showsChapterMarks;
    }

    /// The height of the bar, without the inset of the view
    int getHeight(const View& view, const LVFontRef& font) const;
    void draw(LVDrawBuf& buf, const View& view, int pageNumber, const Content& content,
              const LVFontRef& font, const Colors& colors) const;

    /// If small text in this color can be read without effort
    static bool isLegible(lUInt32 ink, lUInt32 paper);

    /// A part of ink on paper, but never so little that it is hard to read
    static lUInt32 legibleTone(lUInt32 ink, lUInt32 paper, double part);
private:
    struct Span;
    struct Row;
    struct Piece;
    typedef std::vector<Piece> Pieces;

    std::vector<Item> m_slots[SLOT_COUNT];
    bool m_isConfigured;
    bool m_showsProgress;
    bool m_showsChapterMarks;
    bool m_showsRibbon;
    /// What is in the centre moves aside for a camera there. Otherwise the whole bar goes below it
    bool m_goesBesideCamera;
    /// In percents, 100 is usual
    int m_height;
    int m_lineThickness;
    /// In percents of the space between the margins. The shape of the screen may leave less
    int m_textWidth;
    int m_lineWidth;
    LVScreenShape m_shape;

    int lineThickness(int em) const;
    int lineHeight(int em) const;
    Row placePage(const View& view, int pageNumber, int em, int heightPercent) const;
    Row place(const View& view, int pageNumber, int em, int heightPercent) const;
    Span roomAt(const View& view, int pageNumber, int em, int offset) const;
    Row layOut(const View& view, int pageNumber, int em) const;
    int cornerEnd(LVScreenShape::Corner corner, int y, bool isTop, bool isLeft) const;
    Pieces makePieces(Slot slot, const Content& content, const LVFontRef& font) const;
    void fitPieces(Pieces* groups, int count, int room, int gap, const LVFontRef& font) const;
    static bool dropName(Pieces* groups, int count);
    void moveCenterAside(Pieces* groups, int leftRoom, int rightRoom, int em) const;
    void drawPieces(LVDrawBuf& buf, const Pieces& pieces, int x, int baseline, const Content& content,
                    const LVFontRef& font, lUInt32 textColor, lUInt32 softColor) const;
    void drawProgress(LVDrawBuf& buf, const Span& line, int y, bool atTop, int em, double from, double to,
                      const Content& content, const Colors& colors) const;
};

#endif // __LVSTATUSBAR_H_INCLUDED__
