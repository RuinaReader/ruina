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

#include <lvstatusbar.h>
#include <lvdocviewprops.h>
#include <lvdrawbuf.h>
#include <lvstring32collection.h>

#include "lvdrawbuf/lvdrawstatesaver.h"

#include <algorithm>
#include <cmath>

// As in the properties, in the order of LVStatusBar::Item
static const char* const s_itemNames[LVStatusBar::ITEM_COUNT] = {
    "title", "author", "chapter", "page", "percent", "chapter.left", "clock", "battery", "battery.percent"
};

static const char* const s_slotProperties[LVStatusBar::SLOT_COUNT] = {
    PROP_STATUS_ITEMS_LEFT, PROP_STATUS_ITEMS_CENTER, PROP_STATUS_ITEMS_RIGHT
};

/// Small text needs this contrast to be read without effort (WCAG 2, level AA)
static const double LEGIBLE_CONTRAST = 4.5;
/// How strong the ink is: of the text, of the pages that were read, and of what is only there to be noticed
static const double TEXT_TONE = 0.82;
static const double READ_TONE = 0.7;
static const double SOFT_TONE = 0.28;

/// Sizes in relation to that of the font
static const double ABOVE_BASELINE = 0.85;
static const double BELOW_BASELINE = 0.30;
static const double EDGE_PADDING = 0.35;
static const double PAGE_PADDING = 0.25;
static const double LINE_GAP = 0.2;
static const double LINE_THICKNESS = 0.085;
static const double RIBBON_WIDTH = 0.3;
/// How far the ribbon hangs out of the line
static const double RIBBON_LENGTH = 0.25;
static const double BATTERY_WIDTH = 1.25;
static const double BATTERY_HEIGHT = 0.62;
/// In percents, see PROP_STATUS_HEIGHT
static const int USUAL_HEIGHT = 100;
/// Text beside a camera needs room for this many letters at each side of it
static const int MIN_GROUP_EMS = 8;
/// A name that has to be shorter than this can't be recognised
static const int MIN_NAME_EMS = 9;

static int scaled(int em, double part, int minimum = 0) {
    return std::max(minimum, (int)lround(em * part));
}

/// The empty space above or below the text
static int padding(int em, double part, int heightPercent) {
    return scaled(em, part * heightPercent / 100);
}

// ------------------------------------------------------------------------- colours

static lUInt32 mixColors(lUInt32 ink, lUInt32 paper, double part) {
    lUInt32 res = 0;
    for (int shift = 0; shift <= 16; shift += 8) {
        const double a = (ink >> shift) & 0xFF;
        const double b = (paper >> shift) & 0xFF;
        res |= (lUInt32)lround(b + (a - b) * part) << shift;
    }
    return res;
}

static double luminance(lUInt32 color) {
    static const double weights[] = { 0.0722, 0.7152, 0.2126 }; // blue, green, red
    double res = 0;
    for (int i = 0; i < 3; i++) {
        const double c = ((color >> (i * 8)) & 0xFF) / 255.0;
        res += weights[i] * (c <= 0.03928 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4));
    }
    return res;
}

static double contrast(lUInt32 a, lUInt32 b) {
    const double la = luminance(a);
    const double lb = luminance(b);
    return (std::max(la, lb) + 0.05) / (std::min(la, lb) + 0.05);
}

bool LVStatusBar::isLegible(lUInt32 ink, lUInt32 paper) {
    return contrast(ink, paper) >= LEGIBLE_CONTRAST;
}

lUInt32 LVStatusBar::legibleTone(lUInt32 ink, lUInt32 paper, double part) {
    const lUInt32 tone = mixColors(ink, paper, part);
    return contrast(tone, paper) >= LEGIBLE_CONTRAST ? tone : (ink & 0xFFFFFF);
}

// ------------------------------------------------------------------------- shapes

/// Fills the points for which contains(x, y) is true, with smooth edges
template <typename Shape>
static void fillShape(LVDrawBuf& buf, const lvRect& bounds, lUInt32 color, const Shape& contains) {
    static const int SAMPLES = 4; // in each direction
    for (int y = bounds.top; y < bounds.bottom; y++) {
        for (int x = bounds.left; x < bounds.right; x++) {
            int hits = 0;
            for (int i = 0; i < SAMPLES * SAMPLES; i++) {
                if (contains(x + (i % SAMPLES + 0.5) / SAMPLES, y + (i / SAMPLES + 0.5) / SAMPLES))
                    hits++;
            }
            if (hits > 0) {
                // The highest byte says how transparent the colour is
                const lUInt32 transparency = 255 - 255 * hits / (SAMPLES * SAMPLES);
                buf.FillRect(x, y, x + 1, y + 1, (color & 0xFFFFFF) | (transparency << 24));
            }
        }
    }
}

struct RoundRect
{
    double left, top, right, bottom, radius;
    bool contains(double x, double y) const {
        if (x < left || x > right || y < top || y > bottom)
            return false;
        const double dx = std::max(std::max(left + radius - x, x - right + radius), 0.0);
        const double dy = std::max(std::max(top + radius - y, y - bottom + radius), 0.0);
        return dx * dx + dy * dy <= radius * radius;
    }
    RoundRect shrunk(double by) const {
        RoundRect res = { left + by, top + by, right - by, bottom - by, std::max(radius - by, 0.0) };
        return res;
    }
};

static bool isInPolygon(const double (*points)[2], int count, double x, double y) {
    bool res = false;
    for (int i = 0, j = count - 1; i < count; j = i++) {
        if ((points[i][1] > y) != (points[j][1] > y) &&
            x < (points[j][0] - points[i][0]) * (y - points[i][1]) / (points[j][1] - points[i][1]) + points[i][0])
            res = !res;
    }
    return res;
}

static void drawBattery(LVDrawBuf& buf, int x, int baseline, int em, int level, bool isCharging, lUInt32 color) {
    const double height = scaled(em, BATTERY_HEIGHT);
    const double stroke = std::max(em * 0.06, 1.0);
    const double pole = std::max(em * 0.08, 1.0);
    // In the middle of the figures beside it, which are about 0.7 em high
    const double top = lround(baseline - em * 0.35 - height / 2);
    const double right = x + scaled(em, BATTERY_WIDTH) - pole;
    const RoundRect body = { (double)x, top, right, top + height, em * 0.17 };
    const RoundRect hollow = body.shrunk(stroke);
    RoundRect charge = body.shrunk(stroke * 2);
    charge.right = charge.left + (charge.right - charge.left) * std::min(std::max(level, 0), 100) / 100;
    // A lightning in a box of 1 x 1
    static const double bolt[][2] = { { .60, 0 }, { .22, .56 }, { .47, .56 }, { .38, 1 }, { .78, .40 }, { .53, .40 } };
    const double boltSize = height * 0.95;
    const double boltLeft = (body.left + body.right - boltSize) / 2;
    const double boltTop = top + (height - boltSize) / 2;
    const lvRect bounds(x, (int)top, (int)ceil(right + pole), (int)ceil(top + height));
    fillShape(buf, bounds, color, [&](double px, double py) {
        if (px > body.right)
            return px <= body.right + pole && fabs(py - (top + height / 2)) <= height * 0.2;
        if (!hollow.contains(px, py))
            return body.contains(px, py);
        // Cut out of the charge, and drawn where there is none
        const bool isBolt = isCharging && isInPolygon(bolt, 6, (px - boltLeft) / boltSize, (py - boltTop) / boltSize);
        return charge.contains(px, py) != isBolt;
    });
}

/// The ribbon of the page scrubber, small. It hangs from the line below the text, but at the
/// bottom of the page the text is below the line: there it ends at the line
static void drawRibbon(LVDrawBuf& buf, double center, int lineTop, int lineHeight, bool atTop, int em, lUInt32 color) {
    const double width = std::max(em * RIBBON_WIDTH, 4.0);
    const double height = lineHeight + std::max(em * RIBBON_LENGTH, 3.0);
    const double left = center - width / 2;
    const int top = atTop ? lineTop : lineTop + lineHeight - (int)ceil(height);
    const lvRect bounds((int)floor(left), top, (int)ceil(left + width), top + (int)ceil(height));
    fillShape(buf, bounds, color, [&](double x, double y) {
        const double notch = width * 0.45 * (1 - fabs(x - center) / (width / 2));
        return x >= left && x <= left + width && y - top <= height - notch;
    });
}

// ------------------------------------------------------------------------- settings

bool LVScreenShape::operator==(const LVScreenShape& other) const {
    return std::equal(corners, corners + CORNER_COUNT, other.corners) &&
           cutouts.size() == other.cutouts.size() &&
           std::equal(cutouts.begin(), cutouts.end(), other.cutouts.begin());
}

LVStatusBar::LVStatusBar()
        : m_isConfigured(false)
        , m_showsProgress(true)
        , m_showsChapterMarks(true)
        , m_showsRibbon(true)
        , m_goesBesideCamera(true)
        , m_height(USUAL_HEIGHT)
        , m_lineThickness(100)
        , m_textWidth(100)
        , m_lineWidth(100) {
}

bool LVStatusBar::isProperty(const lString8& name) {
    static const char* const names[] = {
        PROP_STATUS_ITEMS_LEFT, PROP_STATUS_ITEMS_CENTER, PROP_STATUS_ITEMS_RIGHT, PROP_STATUS_PROGRESS_LINE,
        PROP_STATUS_PROGRESS_RIBBON, PROP_STATUS_BESIDE_CAMERA,
        PROP_STATUS_HEIGHT, PROP_STATUS_LINE_THICKNESS, PROP_STATUS_TEXT_WIDTH, PROP_STATUS_LINE_WIDTH,
        PROP_STATUS_CHAPTER_LEFT_FORMAT
    };
    for (size_t i = 0; i < sizeof(names) / sizeof(names[0]); i++) {
        if (name == names[i])
            return true;
    }
    return false;
}

void LVStatusBar::configure(const CRPropRef& props) {
    m_isConfigured = false;
    for (int slot = 0; slot < SLOT_COUNT; slot++) {
        m_slots[slot].clear();
        lString32 value;
        if (!props->getString(s_slotProperties[slot], value))
            continue;
        m_isConfigured = true;
        lString32Collection names;
        names.split(value, cs32(","));
        for (int i = 0; i < names.length(); i++) {
            for (int item = 0; item < ITEM_COUNT; item++) {
                if (names[i] == s_itemNames[item])
                    m_slots[slot].push_back((Item)item);
            }
        }
    }
    m_showsProgress = props->getBoolDef(PROP_STATUS_PROGRESS_LINE, true);
    m_showsChapterMarks = props->getBoolDef(PROP_STATUS_CHAPTER_MARKS, true);
    m_showsRibbon = props->getBoolDef(PROP_STATUS_PROGRESS_RIBBON, true);
    m_goesBesideCamera = props->getBoolDef(PROP_STATUS_BESIDE_CAMERA, true);
    m_height = std::min(std::max(props->getIntDef(PROP_STATUS_HEIGHT, USUAL_HEIGHT), 0), 1000);
    m_lineThickness = std::min(std::max(props->getIntDef(PROP_STATUS_LINE_THICKNESS, 100), 10), 1000);
    m_textWidth = std::min(std::max(props->getIntDef(PROP_STATUS_TEXT_WIDTH, 100), 10), 100);
    m_lineWidth = std::min(std::max(props->getIntDef(PROP_STATUS_LINE_WIDTH, 100), 10), 100);
}

bool LVStatusBar::setScreenShape(const LVScreenShape& shape) {
    if (m_shape == shape)
        return false;
    m_shape = shape;
    return true;
}

bool LVStatusBar::isEmpty() const {
    return !m_showsProgress && m_slots[LEFT].empty() && m_slots[CENTER].empty() && m_slots[RIGHT].empty();
}

bool LVStatusBar::shows(Item item) const {
    for (int slot = 0; slot < SLOT_COUNT; slot++) {
        if (std::find(m_slots[slot].begin(), m_slots[slot].end(), item) != m_slots[slot].end())
            return true;
    }
    return false;
}

// ------------------------------------------------------------------------- layout

/// From the left to the right
struct LVStatusBar::Span
{
    int left;
    int right;
    int width() const {
        return right - left;
    }
};

/// Where the text of the bar and its line go on one page
struct LVStatusBar::Row
{
    /// Between the edge of the page and the text
    int offset;
    /// Between the edge of the page and the line that shows the progress
    int lineOffset;
    /// What the shape of the screen leaves for the text
    Span room;
    /// What the reader wants of it
    Span text;
    Span line;
    /// What a camera takes out of the middle; empty if cutLeft == cutRight
    int cutLeft;
    int cutRight;
};

int LVStatusBar::lineThickness(int em) const {
    return m_lineThickness == 100 ? scaled(em, LINE_THICKNESS, 2) : scaled(em, LINE_THICKNESS * m_lineThickness / 100, 1);
}

/// With the marks of chapters, which stick out at both sides of the line
int LVStatusBar::lineHeight(int em) const {
    return lineThickness(em) + 2 * scaled(em, LINE_THICKNESS, 2);
}

/// Where the screen begins or ends at the height y, for a corner of it
int LVStatusBar::cornerEnd(LVScreenShape::Corner corner, int y, bool isTop, bool isLeft) const {
    const double dy = isTop ? corner.y - y : y - corner.y;
    const double dx = dy < corner.radius ? sqrt((double)corner.radius * corner.radius - dy * dy) : 0;
    return isLeft ? (int)ceil(corner.x - dx) : (int)floor(corner.x + dx);
}

static bool isAtLeft(const lvRect& cutout, const lvRect& page) {
    return cutout.right < page.left + page.width() / 3;
}

static bool isAtRight(const lvRect& cutout, const lvRect& page) {
    return cutout.left > page.right - page.width() / 3;
}

/// If the cutout is at the same edge of the page as the bar, how far it reaches into the page
static int depthOf(const lvRect& cutout, const lvRect& page, bool atTop) {
    const bool isAtThisEdge = atTop ? cutout.top <= page.top : cutout.bottom >= page.bottom;
    if (!isAtThisEdge)
        return 0;
    return atTop ? cutout.bottom - page.top : page.bottom - cutout.top;
}

/// How far from the edge the text and the line are, and what is cut out of the middle. Not how wide they are
LVStatusBar::Row LVStatusBar::placePage(const View& view, int pageNumber, int em, int heightPercent) const {
    const lvRect& page = view.pages[pageNumber];
    const int height = scaled(em, ABOVE_BASELINE) + scaled(em, BELOW_BASELINE);
    const int gap = scaled(em, 0.5);
    int left = page.left + view.marginLeft;
    int right = page.right - view.marginRight;
    Row row = Row();
    row.offset = view.inset + padding(em, EDGE_PADDING, heightPercent);
    int cutDepth = 0;
    for (size_t i = 0; i < m_shape.cutouts.size(); i++) {
        const lvRect& cutout = m_shape.cutouts[i];
        const int depth = depthOf(cutout, page, view.atTop);
        if (depth <= row.offset || cutout.right <= left || cutout.left >= right)
            continue;
        const bool hasRoomBeside = cutout.left - left >= MIN_GROUP_EMS * em && right - cutout.right >= MIN_GROUP_EMS * em;
        if (isAtLeft(cutout, page)) {
            left = cutout.right + gap;
        } else if (isAtRight(cutout, page)) {
            right = cutout.left - gap;
        } else if ((m_slots[CENTER].empty() || m_goesBesideCamera) && hasRoomBeside) {
            row.cutLeft = cutout.left - gap;
            row.cutRight = cutout.right + gap;
            cutDepth = depth;
        } else {
            row.offset = depth + scaled(em, 0.15);
            continue;
        }
        // Beside the camera: at the same height
        row.offset = std::max(row.offset, (depth - height) / 2);
    }
    // The text can go around a camera, but not the line
    row.lineOffset = std::max(row.offset + height + padding(em, LINE_GAP, heightPercent), cutDepth);
    return row;
}

/// The same, but two pages have their text at the same height
LVStatusBar::Row LVStatusBar::place(const View& view, int pageNumber, int em, int heightPercent) const {
    Row row = placePage(view, pageNumber, em, heightPercent);
    for (int i = 0; i < view.pageCount; i++) {
        const Row other = placePage(view, i, em, heightPercent);
        row.offset = std::max(row.offset, other.offset);
        row.lineOffset = std::max(row.lineOffset, other.lineOffset);
    }
    return row;
}

/// What the margins, the corners, and cameras near a corner leave for something this far from the edge of the page
LVStatusBar::Span LVStatusBar::roomAt(const View& view, int pageNumber, int em, int offset) const {
    const lvRect& page = view.pages[pageNumber];
    const int gap = scaled(em, 0.5);
    Span room = { page.left + view.marginLeft, page.right - view.marginRight };
    for (size_t i = 0; i < m_shape.cutouts.size(); i++) {
        const lvRect& cutout = m_shape.cutouts[i];
        if (depthOf(cutout, page, view.atTop) <= offset || cutout.right <= room.left || cutout.left >= room.right)
            continue;
        if (isAtLeft(cutout, page))
            room.left = cutout.right + gap;
        else if (isAtRight(cutout, page))
            room.right = cutout.left - gap;
    }
    const int y = view.atTop ? page.top + offset : page.bottom - offset;
    const int clearance = scaled(em, EDGE_PADDING);
    for (int i = 0; i < LVScreenShape::CORNER_COUNT; i++) {
        const LVScreenShape::Corner& corner = m_shape.corners[i];
        const bool isTop = i == LVScreenShape::TOP_LEFT || i == LVScreenShape::TOP_RIGHT;
        const bool isLeft = i == LVScreenShape::TOP_LEFT || i == LVScreenShape::BOTTOM_LEFT;
        const bool isReached = isTop ? y < corner.y : y > corner.y;
        if (corner.radius <= 0 || isTop != view.atTop || !isReached)
            continue;
        const int end = cornerEnd(corner, y, isTop, isLeft);
        if (isLeft)
            room.left = std::max(room.left, end + clearance);
        else
            room.right = std::min(room.right, end - clearance);
    }
    room.right = std::max(room.right, room.left);
    return room;
}

LVStatusBar::Row LVStatusBar::layOut(const View& view, int pageNumber, int em) const {
    const lvRect& page = view.pages[pageNumber];
    int total = 0;
    for (int i = 0; i < view.pageCount; i++)
        total += std::max(view.pages[i].width() - view.marginLeft - view.marginRight, 0);
    // Over two pages the bar is one, so only its outer ends move
    const auto narrowed = [&](Span span, int percent) {
        const int inset = total * (100 - percent) / 200;
        if (pageNumber == 0)
            span.left = std::max(span.left, page.left + view.marginLeft + inset);
        if (pageNumber == view.pageCount - 1)
            span.right = std::min(span.right, page.right - view.marginRight - inset);
        span.right = std::max(span.right, span.left);
        return span;
    };

    Row row = place(view, pageNumber, em, m_height);
    // There is more room further from round corners, but a higher bar must not become wider. So the line has the
    // room of the lowest bar. The text would lose too much by that, and only has that of the usual one
    const int textOffset = place(view, pageNumber, em, std::min(m_height, USUAL_HEIGHT)).offset;
    const int lineOffset = place(view, pageNumber, em, 0).lineOffset;
    row.room = roomAt(view, pageNumber, em, std::min(textOffset, row.offset));
    row.text = narrowed(row.room, m_textWidth);
    row.line = narrowed(roomAt(view, pageNumber, em, std::min(lineOffset, row.lineOffset)), m_lineWidth);
    if (row.cutRight > row.cutLeft) {
        row.text.left = std::min(row.text.left, std::max(row.room.left, row.cutLeft - MIN_GROUP_EMS * em));
        row.text.right = std::max(row.text.right, std::min(row.room.right, row.cutRight + MIN_GROUP_EMS * em));
    }
    return row;
}

int LVStatusBar::getHeight(const View& view, const LVFontRef& font) const {
    if (isEmpty() || font.isNull())
        return 0;
    const int em = font->getSize();
    const Row row = layOut(view, 0, em);
    const int end = m_showsProgress ? row.lineOffset + lineHeight(em)
                                    : row.offset + scaled(em, ABOVE_BASELINE) + scaled(em, BELOW_BASELINE);
    return end - view.inset + padding(em, PAGE_PADDING, m_height);
}

// ------------------------------------------------------------------------- text

/// An item in a group
struct LVStatusBar::Piece
{
    Item item;
    lString32 text;
    int width;
    /// In front of it. With a dot between things that don't belong together
    int gap;
    bool hasDot;
    bool canShrink() const {
        return item == TITLE || item == AUTHOR || item == CHAPTER;
    }
};

LVStatusBar::Pieces LVStatusBar::makePieces(Slot slot, const Content& content, const LVFontRef& font) const {
    const int em = font->getSize();
    Pieces res;
    for (size_t i = 0; i < m_slots[slot].size(); i++) {
        Piece piece;
        piece.item = m_slots[slot][i];
        piece.text = content.texts[piece.item];
        if (piece.item == BATTERY ? content.batteryLevel < 0 : piece.text.empty())
            continue;
        piece.width = piece.item == BATTERY ? scaled(em, BATTERY_WIDTH) : (int)font->getTextWidth(piece.text.c_str(), piece.text.length());
        const bool isSameThing = !res.empty() && res.back().item == BATTERY && piece.item == BATTERY_PERCENT;
        piece.hasDot = !res.empty() && !isSameThing;
        piece.gap = res.empty() ? 0 : scaled(em, isSameThing ? 0.28 : 1.0);
        res.push_back(piece);
    }
    return res;
}

/// The width that is left for each of the widths, if together they may only take the room that there is
static int fairShare(std::vector<int> widths, int room) {
    std::sort(widths.begin(), widths.end());
    for (size_t i = 0; i < widths.size(); i++) {
        const int share = std::max(room, 0) / (int)(widths.size() - i);
        if (widths[i] > share)
            return share;
        room -= widths[i];
    }
    return widths.empty() ? 0 : widths.back();
}

static lString32 shorten(const lString32& text, const LVFontRef& font, int width) {
    if ((int)font->getTextWidth(text.c_str(), text.length()) <= width)
        return text;
    for (int len = text.length() - 1; len > 0; len--) {
        lString32 res = text.substr(0, len);
        res.trim();
        res += U'\x2026';
        if ((int)font->getTextWidth(res.c_str(), res.length()) <= width)
            return res;
    }
    return lString32::empty_str;
}

/// Shortens names until the groups fit in the room that there is. The gap is between two groups
void LVStatusBar::fitPieces(Pieces* groups, int count, int room, int gap, const LVFontRef& font) const {
    const int readable = MIN_NAME_EMS * font->getSize();
    for (;;) {
        std::vector<int> names;
        int left = room;
        int used = 0;
        for (int group = 0; group < count; group++) {
            left -= !groups[group].empty() && used++ > 0 ? gap : 0;
            for (size_t i = 0; i < groups[group].size(); i++) {
                const Piece& piece = groups[group][i];
                left -= piece.gap;
                if (piece.canShrink())
                    names.push_back(piece.width);
                else
                    left -= piece.width;
            }
        }
        const int share = fairShare(names, left);
        // One name that can be read is better than two that can't
        if (names.size() > 1 && share < readable && share < *std::max_element(names.begin(), names.end()) && dropName(groups, count))
            continue;
        for (int group = 0; group < count; group++) {
            for (size_t i = 0; i < groups[group].size(); i++) {
                Piece& piece = groups[group][i];
                if (piece.canShrink() && piece.width > share) {
                    piece.text = shorten(piece.text, font, share);
                    piece.width = font->getTextWidth(piece.text.c_str(), piece.text.length());
                }
            }
        }
        return;
    }
}

/// Leaves out the author, or else the title if there is a chapter
bool LVStatusBar::dropName(Pieces* groups, int count) {
    static const Item order[] = { AUTHOR, TITLE };
    for (size_t n = 0; n < sizeof(order) / sizeof(order[0]); n++) {
        for (int group = 0; group < count; group++) {
            for (size_t i = 0; i < groups[group].size(); i++) {
                if (groups[group][i].item != order[n])
                    continue;
                groups[group].erase(groups[group].begin() + i);
                if (i == 0 && !groups[group].empty()) {
                    groups[group][0].gap = 0;
                    groups[group][0].hasDot = false;
                }
                return true;
            }
        }
    }
    return false;
}

/// Puts the centre next to the camera, at the side with fewer things. That depends on the settings and
/// not on widths, or the title would jump from one side to the other between pages
void LVStatusBar::moveCenterAside(Pieces* groups, int leftRoom, int rightRoom, int em) const {
    if (groups[CENTER].empty())
        return;
    int fixedWidths[SLOT_COUNT] = { 0, 0, 0 };
    for (int slot = 0; slot < SLOT_COUNT; slot++) {
        for (size_t i = 0; i < groups[slot].size(); i++)
            fixedWidths[slot] += groups[slot][i].gap + (groups[slot][i].canShrink() ? 0 : groups[slot][i].width);
    }
    const bool fitsLeft = fixedWidths[LEFT] + em + fixedWidths[CENTER] <= leftRoom;
    const bool fitsRight = fixedWidths[RIGHT] + em + fixedWidths[CENTER] <= rightRoom;
    bool goesLeft = m_slots[LEFT].size() <= m_slots[RIGHT].size();
    if (fitsLeft != fitsRight)
        goesLeft = fitsLeft;
    Pieces& first = groups[goesLeft ? LEFT : CENTER];
    Pieces& second = groups[goesLeft ? CENTER : RIGHT];
    if (!first.empty() && !second.empty()) {
        second[0].gap = scaled(em, 1.0);
        second[0].hasDot = true;
    }
    Pieces all(first);
    all.insert(all.end(), second.begin(), second.end());
    groups[CENTER].clear();
    groups[goesLeft ? LEFT : RIGHT].swap(all);
}

void LVStatusBar::drawPieces(LVDrawBuf& buf, const Pieces& pieces, int x, int baseline, const Content& content,
                             const LVFontRef& font, lUInt32 textColor, lUInt32 softColor) const {
    const int em = font->getSize();
    const int textTop = baseline - font->getBaseline();
    for (size_t i = 0; i < pieces.size(); i++) {
        const Piece& piece = pieces[i];
        if (piece.hasDot) {
            const double radius = std::max(em * 0.06, 1.0);
            const double cx = x + piece.gap / 2.0;
            const double cy = baseline - em * 0.3;
            const lvRect bounds((int)floor(cx - radius), (int)floor(cy - radius), (int)ceil(cx + radius), (int)ceil(cy + radius));
            fillShape(buf, bounds, softColor, [&](double px, double py) {
                return (px - cx) * (px - cx) + (py - cy) * (py - cy) <= radius * radius;
            });
        }
        x += piece.gap;
        if (piece.item == BATTERY) {
            drawBattery(buf, x, baseline, em, content.batteryLevel, content.isCharging, textColor);
        } else {
            buf.SetTextColor(textColor);
            font->DrawTextString(&buf, x, textTop, piece.text.c_str(), piece.text.length(), U' ', NULL, false);
        }
        x += piece.width;
    }
}

// ------------------------------------------------------------------------- drawing

void LVStatusBar::drawProgress(LVDrawBuf& buf, const Span& line, int y, bool atTop, int em, double from, double to,
                               const Content& content, const Colors& colors) const {
    const int thickness = lineThickness(em);
    const int height = lineHeight(em);
    const int width = line.width();
    if (width <= 0 || to <= from)
        return;
    const lUInt32 readColor = mixColors(colors.ink, colors.paper, READ_TONE);
    const lUInt32 unreadColor = mixColors(colors.ink, colors.paper, SOFT_TONE);
    // This page may only show a part of the line: the left or the right half
    const double local = (content.progress - from) / (to - from);
    const int readEnd = line.left + (int)lround(std::min(std::max(local, 0.0), 1.0) * width);
    // Chapters begin at a longer mark, like the longer edges of the scrubber
    const int lineTop = y + (height - thickness) / 2;
    buf.FillRect(line.left, lineTop, readEnd, lineTop + thickness, readColor);
    buf.FillRect(readEnd, lineTop, line.right, lineTop + thickness, unreadColor);
    if (showsChapterMarks()) {
        const int markWidth = scaled(em, LINE_THICKNESS * 2 / 3, 1);
        for (size_t i = 0; i < content.chapters.size(); i++) {
            const double at = (content.chapters[i] - from) / (to - from);
            if (at < 0 || at > 1)
                continue;
            const int x = line.left + (int)lround(at * (width - markWidth));
            buf.FillRect(x, y, x + markWidth, y + height, x < readEnd ? readColor : unreadColor);
        }
    }
    if (m_showsRibbon && local >= 0 && local <= 1) {
        const double half = std::max(em * RIBBON_WIDTH, 4.0) / 2;
        drawRibbon(buf, std::min(std::max((double)readEnd, line.left + half), line.right - half), y, height, atTop, em, colors.accent);
    }
}

void LVStatusBar::draw(LVDrawBuf& buf, const View& view, int pageNumber, const Content& content,
                       const LVFontRef& font, const Colors& colors) const {
    if (isEmpty() || font.isNull())
        return;
    const int em = font->getSize();
    const lvRect& page = view.pages[pageNumber];
    const Row row = layOut(view, pageNumber, em);
    const int above = scaled(em, ABOVE_BASELINE);
    const int below = scaled(em, BELOW_BASELINE);
    const int textTop = view.atTop ? page.top + row.offset : page.bottom - row.offset - above - below;
    const int gap = scaled(em, 1.2);

    // On two pages the groups at the left and in the centre are on the first, the other is on the second
    const bool isFirst = pageNumber == 0;
    const bool isLast = pageNumber == view.pageCount - 1;
    Pieces pieces[SLOT_COUNT];
    if (isFirst) {
        pieces[LEFT] = makePieces(LEFT, content, font);
        pieces[CENTER] = makePieces(CENTER, content, font);
    }
    if (isLast)
        pieces[RIGHT] = makePieces(RIGHT, content, font);

    // Long names get what the rest leaves. Beside a camera each group has its own side of it
    Span text = row.text;
    const bool isCut = row.cutRight > row.cutLeft;
    if (isCut) {
        moveCenterAside(pieces, row.cutLeft - text.left, text.right - row.cutRight, em);
        fitPieces(&pieces[LEFT], 1, row.cutLeft - text.left, gap, font);
        fitPieces(&pieces[RIGHT], 1, text.right - row.cutRight, gap, font);
    } else {
        fitPieces(pieces, SLOT_COUNT, text.width(), gap, font);
    }
    int widths[SLOT_COUNT] = { 0, 0, 0 };
    for (int slot = 0; slot < SLOT_COUNT; slot++) {
        for (size_t i = 0; i < pieces[slot].size(); i++)
            widths[slot] += pieces[slot][i].gap + pieces[slot][i].width;
    }
    // Things like the clock can't be shortened. Rather than over each other they go outside of the width that was set
    if (isCut) {
        text.left = std::max(row.room.left, std::min(text.left, row.cutLeft - widths[LEFT]));
        text.right = std::min(row.room.right, std::max(text.right, row.cutRight + widths[RIGHT]));
    } else {
        int needed = 0;
        for (int slot = 0; slot < SLOT_COUNT; slot++)
            needed += widths[slot] > 0 ? widths[slot] + (needed > 0 ? gap : 0) : 0;
        if (needed > text.width()) {
            text.left = std::max(row.room.left, text.left - (needed - text.width()) / 2);
            text.right = std::min(row.room.right, text.left + needed);
            text.left = std::max(row.room.left, text.right - needed);
        }
    }

    LVDrawStateSaver saver(buf);
    lvRect clip = page;
    buf.SetClipRect(&clip);
    const lUInt32 textColor = legibleTone(colors.ink, colors.paper, TEXT_TONE);
    const lUInt32 softColor = mixColors(colors.ink, colors.paper, 0.5);
    const int baseline = textTop + above;
    const int rightStart = text.right - widths[RIGHT];
    // In the centre of the page, unless one of the others is in the way
    int centerStart = (page.left + page.right - widths[CENTER]) / 2;
    const int centerEnd = pieces[RIGHT].empty() ? text.right : rightStart - gap;
    centerStart = std::min(centerStart, centerEnd - widths[CENTER]);
    centerStart = std::max(centerStart, pieces[LEFT].empty() ? text.left : text.left + widths[LEFT] + gap);
    drawPieces(buf, pieces[LEFT], text.left, baseline, content, font, textColor, softColor);
    drawPieces(buf, pieces[CENTER], centerStart, baseline, content, font, textColor, softColor);
    drawPieces(buf, pieces[RIGHT], rightStart, baseline, content, font, textColor, softColor);

    if (m_showsProgress) {
        const int y = view.atTop ? page.top + row.lineOffset : page.bottom - row.lineOffset - lineHeight(em);
        drawProgress(buf, row.line, y, view.atTop, em, pageNumber / (double)view.pageCount, (pageNumber + 1) / (double)view.pageCount,
                     content, colors);
    }
}
