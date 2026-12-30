/***************************************************************************
 *   crengine-ng, unit testing                                             *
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
 * \file tests_statusbar.cpp
 * \brief Tests the bar with the title, the page and so on above or below a page
 */

#include <lvstatusbar.h>
#include <lvdocview.h>
#include <lvdocviewprops.h>
#include <lvcolordrawbuf.h>
#include <lvfntman.h>
#include <lvstreamutils.h>

#include "gtest/gtest.h"

#include <cmath>

static const lUInt32 PAPER = 0xF9F1E2;
static const lUInt32 INK = 0x2A2118;
static const lUInt32 ACCENT = 0x8C4A1E;

static double luminance(lUInt32 color) {
    static const double weights[] = { 0.0722, 0.7152, 0.2126 };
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

// Fixtures

/// A phone with round corners and a camera in the middle of its upper edge
class StatusBarTests: public testing::Test
{
protected:
    static const int WIDTH = 1080;
    static const int HEIGHT = 2340;
    static const int RADIUS = 105;

    LVStatusBar m_bar;
    LVStatusBar::View m_view;
    LVStatusBar::Content m_content;
    LVScreenShape m_shape;
    CRPropRef m_props;
    LVFontRef m_font;
    LVRef<LVColorDrawBuf> m_buf;

    virtual void SetUp() override {
        m_font = fontMan->GetFont(34, 400, false, css_ff_serif, cs8("FreeSerif"), 0, -1);
        ASSERT_FALSE(m_font.isNull());
        m_props = LVCreatePropsContainer();
        m_view.pages[0] = lvRect(0, 0, WIDTH, HEIGHT);
        m_view.marginLeft = m_view.marginRight = 50;
        const int corners[][2] = { { RADIUS, RADIUS }, { WIDTH - RADIUS, RADIUS }, { WIDTH - RADIUS, HEIGHT - RADIUS }, { RADIUS, HEIGHT - RADIUS } };
        for (int i = 0; i < LVScreenShape::CORNER_COUNT; i++) {
            m_shape.corners[i].x = corners[i][0];
            m_shape.corners[i].y = corners[i][1];
            m_shape.corners[i].radius = RADIUS;
        }
        m_shape.cutouts.push_back(lvRect(515, 0, 566, 94));
        m_bar.setScreenShape(m_shape);
        m_content.texts[LVStatusBar::TITLE] = cs32("The Lighthouse Keeper");
        m_content.texts[LVStatusBar::AUTHOR] = cs32("Eleanor Marchbanks");
        m_content.texts[LVStatusBar::CHAPTER] = cs32("What the River Said");
        m_content.texts[LVStatusBar::PAGE] = cs32("58 / 174");
        m_content.texts[LVStatusBar::PERCENT] = cs32("33%");
        m_content.texts[LVStatusBar::CHAPTER_LEFT] = cs32("9 left");
        m_content.texts[LVStatusBar::CLOCK] = cs32("21:45");
        m_content.texts[LVStatusBar::BATTERY_PERCENT] = cs32("78%");
        m_content.batteryLevel = 78;
        m_content.progress = 0.33;
        m_content.chapters.push_back(0.1);
        m_content.chapters.push_back(0.5);
    }

    void setItems(const char* left, const char* center, const char* right) {
        m_props->setString(PROP_STATUS_ITEMS_LEFT, left);
        m_props->setString(PROP_STATUS_ITEMS_CENTER, center);
        m_props->setString(PROP_STATUS_ITEMS_RIGHT, right);
        m_bar.configure(m_props);
    }

    void draw() {
        const lvRect& last = m_view.pages[m_view.pageCount - 1];
        m_buf = LVRef<LVColorDrawBuf>(new LVColorDrawBuf(last.right, last.bottom, 32));
        m_buf->Clear(PAPER);
        const LVStatusBar::Colors colors = { INK, PAPER, ACCENT };
        for (int i = 0; i < m_view.pageCount; i++)
            m_bar.draw(*m_buf, m_view, i, m_content, m_font, colors);
    }

    bool hasInk(int x, int y) const {
        return (m_buf->GetPixel(x, y) & 0xFFFFFF) != PAPER;
    }

    /// The part of the area that something was drawn in
    lvRect inkIn(const lvRect& area) const {
        lvRect res(area.right, area.bottom, area.left, area.top);
        for (int y = area.top; y < area.bottom; y++) {
            for (int x = area.left; x < area.right; x++) {
                if (!hasInk(x, y))
                    continue;
                res.left = std::min(res.left, x);
                res.right = std::max(res.right, x + 1);
                res.top = std::min(res.top, y);
                res.bottom = std::max(res.bottom, y + 1);
            }
        }
        return res;
    }

    lvRect ink() const {
        return inkIn(lvRect(0, 0, m_buf->GetWidth(), m_buf->GetHeight()));
    }

    /// How much was drawn where the screen can't show it
    int hiddenInk() const {
        int res = 0;
        const lvRect all = ink();
        for (int y = all.top; y < all.bottom; y++) {
            for (int x = all.left; x < all.right; x++) {
                bool isHidden = false;
                for (size_t i = 0; i < m_shape.cutouts.size(); i++)
                    isHidden |= m_shape.cutouts[i].isPointInside(lvPoint(x, y));
                for (int i = 0; i < LVScreenShape::CORNER_COUNT; i++) {
                    const LVScreenShape::Corner& corner = m_shape.corners[i];
                    const bool isLeft = i == LVScreenShape::TOP_LEFT || i == LVScreenShape::BOTTOM_LEFT;
                    const bool isTop = i == LVScreenShape::TOP_LEFT || i == LVScreenShape::TOP_RIGHT;
                    const double dx = isLeft ? corner.x - x : x + 1 - corner.x;
                    const double dy = isTop ? corner.y - y : y + 1 - corner.y;
                    isHidden |= dx > 0 && dy > 0 && dx * dx + dy * dy > corner.radius * corner.radius;
                }
                if (isHidden && hasInk(x, y))
                    res++;
            }
        }
        return res;
    }

    /// How many separate things stand beside each other in these rows
    int countGroups(int top, int bottom, int gap) const {
        int res = 0;
        int empty = gap;
        for (int x = 0; x < m_buf->GetWidth(); x++) {
            bool isEmpty = true;
            for (int y = top; y < bottom && isEmpty; y++)
                isEmpty = !hasInk(x, y);
            if (!isEmpty && empty >= gap)
                res++;
            empty = isEmpty ? empty + 1 : 0;
        }
        return res;
    }
};

// Tests

TEST_F(StatusBarTests, isOnlyUsedWhenConfigured) {
    m_bar.configure(m_props);
    EXPECT_FALSE(m_bar.isConfigured());
    setItems("", "", "");
    EXPECT_TRUE(m_bar.isConfigured());
    EXPECT_FALSE(m_bar.isEmpty()); // there is still the line
    m_props->setBool(PROP_STATUS_PROGRESS_LINE, false);
    m_bar.configure(m_props);
    EXPECT_TRUE(m_bar.isEmpty());
    EXPECT_EQ(0, m_bar.getHeight(m_view, m_font));
}

TEST_F(StatusBarTests, ignoresUnknownItems) {
    setItems("clock,nonsense,battery", "", "page");
    EXPECT_TRUE(m_bar.shows(LVStatusBar::CLOCK));
    EXPECT_TRUE(m_bar.shows(LVStatusBar::BATTERY));
    EXPECT_TRUE(m_bar.shows(LVStatusBar::PAGE));
    EXPECT_FALSE(m_bar.shows(LVStatusBar::TITLE));
}

TEST_F(StatusBarTests, keepsClearOfCornersAndCamera) {
    static const char* const layouts[][3] = {
        { "clock,battery", "title", "page" },
        { "title", "", "page,percent" },
        { "author,title,chapter", "clock", "battery,battery.percent,page,percent" },
        { "", "title,author,page", "" },
        { "", "", "" },
    };
    for (int atTop = 0; atTop < 2; atTop++) {
        for (int margin = 0; margin <= 50; margin += 25) {
            for (size_t n = 0; n < 6 * sizeof(layouts) / sizeof(layouts[0]); n++) {
                const size_t i = n / 6;
                m_props->setInt(PROP_STATUS_HEIGHT, (int)(n / 2 % 3) * 100);
                m_props->setBool(PROP_STATUS_BESIDE_CAMERA, n % 2 != 0);
                m_view.atTop = atTop != 0;
                m_view.marginLeft = m_view.marginRight = margin;
                setItems(layouts[i][0], layouts[i][1], layouts[i][2]);
                draw();
                EXPECT_EQ(0, hiddenInk()) << "layout " << i << ", at top " << atTop << ", margin " << margin;
                EXPECT_FALSE(ink().isEmpty());
            }
        }
    }
}

/// Without it the test above would prove nothing
TEST_F(StatusBarTests, isCutWithoutTheShapeOfTheScreen) {
    m_bar.setScreenShape(LVScreenShape());
    m_view.marginLeft = m_view.marginRight = 0;
    setItems("clock,battery", "title", "page");
    draw();
    EXPECT_GT(hiddenInk(), 100);
}

TEST_F(StatusBarTests, staysWithinItsHeight) {
    static const char* const centers[] = { "title", "" };
    for (int atTop = 0; atTop < 2; atTop++) {
        for (int i = 0; i < 2; i++) {
            m_view.atTop = atTop != 0;
            setItems("clock,battery", centers[i], "page");
            draw();
            const int height = m_bar.getHeight(m_view, m_font);
            const lvRect drawn = ink();
            if (atTop)
                EXPECT_LE(drawn.bottom, height + 1);
            else
                EXPECT_GE(drawn.top, HEIGHT - height - 1);
        }
    }
}

TEST_F(StatusBarTests, centersTheTitle) {
    m_props->setBool(PROP_STATUS_PROGRESS_LINE, false);
    m_props->setBool(PROP_STATUS_BESIDE_CAMERA, false);
    setItems("clock,battery,battery.percent", "title", "page");
    draw();
    // Between what is at the left and at the right, so without them
    const lvRect title = inkIn(lvRect(320, 0, 860, HEIGHT));
    EXPECT_NEAR(WIDTH / 2, (title.left + title.right) / 2, 3);
}

TEST_F(StatusBarTests, alignsWithTheText) {
    setItems("title", "", "page");
    draw();
    const lvRect drawn = ink();
    EXPECT_EQ(m_view.marginLeft, drawn.left);
    EXPECT_EQ(WIDTH - m_view.marginRight, drawn.right);
}

TEST_F(StatusBarTests, textAndLineHaveTheirOwnWidths) {
    const int room = WIDTH - m_view.marginLeft - m_view.marginRight;
    static const int percents[][2] = { { 100, 100 }, { 100, 40 }, { 70, 100 }, { 80, 60 } };
    m_bar.setScreenShape(LVScreenShape()); // corners may leave less
    m_props->setBool(PROP_STATUS_CHAPTER_MARKS, false);
    m_props->setBool(PROP_STATUS_PROGRESS_RIBBON, false);
    for (int i = 0; i < 4; i++) {
        m_props->setInt(PROP_STATUS_TEXT_WIDTH, percents[i][0]);
        m_props->setInt(PROP_STATUS_LINE_WIDTH, percents[i][1]);
        setItems("title", "", "page");
        draw();
        // The line is the last thing in the bar
        const lvRect all = ink();
        const lvRect line = inkIn(lvRect(0, all.bottom - 1, WIDTH, all.bottom));
        const lvRect text = inkIn(lvRect(0, 0, WIDTH, all.bottom - 8));
        EXPECT_NEAR(room * percents[i][0] / 100, text.width(), 4) << i;
        EXPECT_NEAR(room * percents[i][1] / 100, line.width(), 1) << i;
        EXPECT_NEAR(WIDTH / 2, (line.left + line.right) / 2, 1) << i;
    }
}

TEST_F(StatusBarTests, isAsHighAsTheReaderLikes) {
    setItems("clock", "title", "page");
    static const int percents[] = { 0, 100, 200, 400 };
    for (int atTop = 0; atTop < 2; atTop++) {
        m_view.atTop = atTop != 0;
        int previous = 0;
        for (int i = 0; i < 4; i++) {
            m_props->setInt(PROP_STATUS_HEIGHT, percents[i]);
            m_bar.configure(m_props);
            const int height = m_bar.getHeight(m_view, m_font);
            EXPECT_GT(height, previous) << percents[i];
            previous = height;
            draw();
            EXPECT_EQ(0, hiddenInk()) << percents[i];
        }
    }
}

TEST_F(StatusBarTests, lineIsAsThickAsTheReaderLikes) {
    m_props->setBool(PROP_STATUS_CHAPTER_MARKS, false);
    m_content.progress = 1; // the ribbon is at the end
    setItems("", "", "");
    int previous = 0;
    static const int percents[] = { 10, 100, 200, 400 };
    for (int i = 0; i < 4; i++) {
        m_props->setInt(PROP_STATUS_LINE_THICKNESS, percents[i]);
        m_bar.configure(m_props);
        draw();
        const lvRect line = inkIn(lvRect(0, 0, WIDTH / 2, HEIGHT));
        EXPECT_GT(line.height(), previous) << percents[i];
        EXPECT_LE(line.bottom, m_bar.getHeight(m_view, m_font)) << percents[i];
        previous = line.height();
    }
}

TEST_F(StatusBarTests, needsNoRoomForTheCameraAtTheOtherEdge) {
    m_props->setBool(PROP_STATUS_BESIDE_CAMERA, false);
    setItems("clock", "title", "page");
    const int withCamera = m_bar.getHeight(m_view, m_font);
    m_view.atTop = false;
    EXPECT_LT(m_bar.getHeight(m_view, m_font), withCamera);
}

/// Even though there is more room further from the round corners, or below a camera next to one
TEST_F(StatusBarTests, higherBarHasTheSameWidths) {
    static const int percents[] = { 0, 100, 200, 400 };
    m_view.marginLeft = m_view.marginRight = 0;
    for (int hasCornerCamera = 0; hasCornerCamera < 2; hasCornerCamera++) {
        m_shape.cutouts.clear();
        if (hasCornerCamera)
            m_shape.cutouts.push_back(lvRect(90, 0, 140, 60));
        m_bar.setScreenShape(m_shape);
        for (int atTop = 0; atTop < 2; atTop++) {
            m_view.atTop = atTop != 0;
            lvRect lines[4];
            lvRect texts[4];
            for (int i = 0; i < 4; i++) {
                m_props->setInt(PROP_STATUS_HEIGHT, percents[i]);
                m_props->setBool(PROP_STATUS_PROGRESS_LINE, true);
                setItems("", "", "");
                draw();
                lines[i] = ink();
                EXPECT_EQ(0, hiddenInk()) << percents[i];
                m_props->setBool(PROP_STATUS_PROGRESS_LINE, false);
                setItems("clock", "", "page");
                draw();
                texts[i] = ink();
                EXPECT_EQ(0, hiddenInk()) << percents[i];
            }
            for (int i = 1; i < 4; i++) {
                EXPECT_EQ(lines[0].left, lines[i].left) << percents[i];
                EXPECT_EQ(lines[0].right, lines[i].right) << percents[i];
            }
            // Below the usual height the corners may leave less
            for (int i = 2; i < 4; i++) {
                EXPECT_EQ(texts[1].left, texts[i].left) << percents[i];
                EXPECT_EQ(texts[1].right, texts[i].right) << percents[i];
            }
        }
    }
}

/// Things that can't be shortened don't cover each other or the camera in a narrow bar
TEST_F(StatusBarTests, narrowTextStaysReadable) {
    m_props->setBool(PROP_STATUS_PROGRESS_LINE, false);
    for (int hasCamera = 0; hasCamera < 2; hasCamera++) {
        if (!hasCamera)
            m_shape.cutouts.clear();
        else
            m_shape.cutouts.push_back(lvRect(515, 0, 566, 94));
        m_bar.setScreenShape(m_shape);
        int groups[2];
        for (int i = 0; i < 2; i++) {
            m_props->setInt(PROP_STATUS_TEXT_WIDTH, i == 0 ? 100 : 10);
            setItems("clock,battery,battery.percent", "", "page,percent,chapter.left");
            draw();
            const lvRect drawn = ink();
            EXPECT_EQ(0, hiddenInk());
            groups[i] = countGroups(drawn.top, drawn.bottom, 12);
        }
        EXPECT_EQ(groups[0], groups[1]);
    }
}

/// The room at both sides of the camera is not left empty because of a title in the centre
TEST_F(StatusBarTests, movesTheCenterBesideTheCamera) {
    m_props->setBool(PROP_STATUS_PROGRESS_LINE, false);
    m_content.texts[LVStatusBar::TITLE] = cs32("The Extraordinary and Entirely True History of the Lighthouse");
    const lvRect& camera = m_shape.cutouts[0];
    const lvRect left(0, 0, camera.left, HEIGHT);
    const lvRect right(camera.right, 0, WIDTH, HEIGHT);
    m_props->setBool(PROP_STATUS_BESIDE_CAMERA, false);
    setItems("clock,battery,battery.percent", "", "page");
    draw();
    const lvRect clock = inkIn(left);
    const lvRect page = inkIn(right);
    setItems("clock,battery,battery.percent", "title", "page");
    const int below = m_bar.getHeight(m_view, m_font);
    m_props->setBool(PROP_STATUS_BESIDE_CAMERA, true);
    setItems("clock,battery,battery.percent", "title", "page");
    EXPECT_LT(m_bar.getHeight(m_view, m_font), below - 40);
    draw();
    EXPECT_EQ(0, hiddenInk());
    EXPECT_LT(ink().top, camera.bottom);
    // At the side with fewer things, and the others stay where they are
    EXPECT_EQ(clock.right, inkIn(left).right);
    EXPECT_LT(inkIn(right).left, page.left - 100);
    EXPECT_EQ(page.right, inkIn(right).right);
    setItems("clock", "title", "battery,battery.percent,page");
    draw();
    EXPECT_GT(inkIn(left).right, clock.right);
    EXPECT_EQ(0, hiddenInk());
}

TEST_F(StatusBarTests, ribbonCanBeLeftOut) {
    for (int shows = 0; shows < 2; shows++) {
        m_props->setBool(PROP_STATUS_PROGRESS_RIBBON, shows != 0);
        setItems("", "", "");
        draw();
        int count = 0;
        const lvRect all = ink();
        for (int y = all.top; y < all.bottom; y++) {
            for (int x = all.left; x < all.right; x++)
                count += (m_buf->GetPixel(x, y) & 0xFFFFFF) == ACCENT;
        }
        EXPECT_EQ(shows != 0, count > 0);
    }
}

TEST_F(StatusBarTests, leavesOutTheAuthorWhenThereIsNoRoom) {
    m_props->setBool(PROP_STATUS_PROGRESS_LINE, false);
    m_content.texts[LVStatusBar::TITLE] = cs32("The Extraordinary and Entirely True History of the Lighthouse");
    setItems("clock,battery,battery.percent", "title", "page,percent");
    draw();
    const lvRect expected = ink();
    const int groups = countGroups(expected.top, expected.bottom, 12);
    setItems("clock,battery,battery.percent", "author,title", "page,percent");
    draw();
    EXPECT_EQ(groups, countGroups(expected.top, expected.bottom, 12));
    // With enough room both are there
    m_content.texts[LVStatusBar::TITLE] = cs32("Emma");
    m_content.texts[LVStatusBar::AUTHOR] = cs32("Jane Austen");
    setItems("clock", "author,title", "page");
    draw();
    const int both = countGroups(expected.top, expected.bottom, 12);
    setItems("clock", "title", "page");
    draw();
    EXPECT_GT(both, countGroups(expected.top, expected.bottom, 12));
}

TEST_F(StatusBarTests, survivesTooLittleRoom) {
    m_view.pages[0] = lvRect(0, 0, 120, 200);
    setItems("clock,battery,battery.percent,title", "author,title,chapter", "page,percent,chapter.left");
    draw();
    m_view.pages[0] = lvRect(0, 0, 60, 200);
    draw();
}

TEST_F(StatusBarTests, spreadsOverTwoPages) {
    m_shape = LVScreenShape();
    m_bar.setScreenShape(m_shape);
    m_view.pages[0] = lvRect(0, 0, 1170, HEIGHT / 2);
    m_view.pages[1] = lvRect(1170, 0, 2340, HEIGHT / 2);
    m_view.pageCount = 2;
    m_props->setBool(PROP_STATUS_PROGRESS_LINE, false);
    setItems("clock", "title", "page");
    draw();
    const lvRect second = inkIn(lvRect(1170, 0, 2340, HEIGHT / 2));
    EXPECT_NEAR(2340 - 50, second.right, 4);
    EXPECT_GT(second.left, 2340 - 250); // only the page
    EXPECT_LT(ink().left, 60);
}

TEST_F(StatusBarTests, textIsLegible) {
    // Black, sepia, night, grey, and colours that are close to each other
    static const lUInt32 pairs[][2] = {
        { 0x000000, 0xFFFFFF }, { INK, PAPER }, { 0xC8CCD4, 0x17181D }, { 0xB0B0B0, 0x2B2B2B }, { 0x6A6A6A, 0xF0F0F0 }
    };
    for (size_t i = 0; i < sizeof(pairs) / sizeof(pairs[0]); i++)
        EXPECT_GE(contrast(LVStatusBar::legibleTone(pairs[i][0], pairs[i][1], 0.82), pairs[i][1]), 4.5) << "pair " << i;
    // The ink of the reader is as good as it gets
    EXPECT_EQ(0x909090u, LVStatusBar::legibleTone(0x909090, 0xA0A0A0, 0.82));
}

/// In a view with a document, where the text has to give way
TEST(StatusBarInDocumentTests, textGivesWay) {
    lString8 css;
    ASSERT_TRUE(LVLoadStylesheetFile(Utf8ToUnicode(CSS_DIR "fb2.css"), css));
    LVDocView view(32, false);
    view.setStyleSheet(css);
    CRPropRef props = LVCreatePropsContainer();
    props->setString(PROP_FONT_FACE, "FreeSerif");
    props->setString(PROP_STATUS_FONT_FACE, "FreeSerif");
    props->setInt(PROP_STATUS_FONT_SIZE, 20);
    props->setInt(PROP_STATUS_LINE, 1);
    props->setString(PROP_STATUS_ITEMS_LEFT, "title");
    EXPECT_EQ(0, view.propsApply(props)->getCount());
    view.Resize(600, 800);
    ASSERT_TRUE(view.LoadDocument(TESTS_DATADIR "hello_fb2.fb2"));
    const int height = view.getPageHeaderHeight();
    EXPECT_GT(height, 20);

    // Larger letters need more, at once
    props->setInt(PROP_STATUS_FONT_SIZE, 30);
    view.propsApply(props);
    const int larger = view.getPageHeaderHeight();
    EXPECT_GT(larger, height);

    LVScreenShape shape;
    shape.cutouts.push_back(lvRect(280, 0, 320, 60));
    props->setString(PROP_STATUS_ITEMS_CENTER, "page");
    props->setBool(PROP_STATUS_BESIDE_CAMERA, false);
    view.propsApply(props);
    view.setScreenShape(shape);
    EXPECT_GT(view.getPageHeaderHeight(), larger);

    props->setInt(PROP_STATUS_LINE, 0);
    view.propsApply(props);
    EXPECT_EQ(0, view.getPageHeaderHeight());
}

/// The reader may have edited the title in the library
TEST(StatusBarInDocumentTests, showsTheTitleOfTheLibrary) {
    lString8 css;
    ASSERT_TRUE(LVLoadStylesheetFile(Utf8ToUnicode(CSS_DIR "fb2.css"), css));
    LVDocView view(32, false);
    view.setStyleSheet(css);
    CRPropRef props = LVCreatePropsContainer();
    props->setString(PROP_FONT_FACE, "FreeSerif");
    props->setString(PROP_STATUS_FONT_FACE, "FreeSerif");
    props->setInt(PROP_STATUS_FONT_SIZE, 20);
    props->setInt(PROP_STATUS_LINE, 1);
    props->setString(PROP_STATUS_ITEMS_LEFT, "title");
    props->setBool(PROP_STATUS_PROGRESS_LINE, false);
    view.propsApply(props);
    view.Resize(600, 800);
    ASSERT_TRUE(view.LoadDocument(TESTS_DATADIR "hello_fb2.fb2"));
    const lString32 title = view.getTitle();
    ASSERT_FALSE(title.empty());
    const auto widthOfTitle = [&]() {
        LVDocImageRef image = view.getPageImage(0);
        LVDrawBuf* buf = image->getDrawBuf();
        int res = 0;
        for (int y = 0; y < view.getPageHeaderHeight(); y++) {
            for (int x = 0; x < buf->GetWidth(); x++) {
                if ((buf->GetPixel(x, y) & 0xFFFFFF) != (view.getBackgroundColor() & 0xFFFFFF))
                    res = std::max(res, x);
            }
        }
        return res;
    };
    const int before = widthOfTitle();
    EXPECT_GT(before, 0);
    view.setShownDetails(cs32("My own and much longer title"), lString32::empty_str);
    EXPECT_NE(before, widthOfTitle());
    EXPECT_EQ(title, view.getTitle()); // what is in the file stays the same
    view.setShownDetails(lString32::empty_str, lString32::empty_str);
    EXPECT_EQ(before, widthOfTitle());
    // Another document starts with its own
    view.setShownDetails(cs32("My own and much longer title"), lString32::empty_str);
    ASSERT_TRUE(view.LoadDocument(TESTS_DATADIR "hello_fb2.fb2"));
    EXPECT_EQ(before, widthOfTitle());
}

// The color a book sets for its pages

/// Draws the first page of a book with the reader's own colors: light gray on nearly black
static void s_drawPageOf(const char* bodyStyle, bool isScroll, bool hasOwnStyle, LVColorDrawBuf& buf) {
    lString8 html("<html><head><style>body { margin: 20px; ");
    html << bodyStyle << " } div { background-color: #FF0000; margin: 40px }</style></head><body><p>First words.</p><div>In a box.</div>";
    for (int i = 0; i < 60; i++)
        html << "<p>Nobody in the village had seen the lamp go out before, not even in winter.</p>";
    html << "</body></html>";
    LVDocView view(32, false);
    view.setStyleSheet(cs8("body, div, p { display: block }"));
    CRPropRef props = LVCreatePropsContainer();
    props->setString(PROP_FONT_FACE, "FreeSerif");
    props->setString(PROP_STATUS_FONT_FACE, "FreeSerif");
    props->setInt(PROP_STATUS_FONT_SIZE, 20);
    props->setInt(PROP_STATUS_LINE, 1);
    props->setString(PROP_STATUS_ITEMS_LEFT, "page");
    props->setHex(PROP_BACKGROUND_COLOR, 0x101010);
    props->setHex(PROP_FONT_COLOR, 0xD0D0D0);
    props->setBool(PROP_EMBEDDED_STYLES, hasOwnStyle);
    view.propsApply(props);
    view.setViewMode(isScroll ? DVM_SCROLL : DVM_PAGES, 1);
    view.Resize(buf.GetWidth(), buf.GetHeight());
    ASSERT_TRUE(view.LoadDocument(LVCreateStringStream(html), U"page.html"));
    view.checkRender();
    view.Draw(buf, 0, isScroll ? -1 : 0, false, false);
}

static bool s_hasColor(LVColorDrawBuf& buf, int top, int bottom, bool (*isIt)(lUInt32)) {
    for (int y = top; y < bottom; y++) {
        for (int x = 0; x < buf.GetWidth(); x++) {
            if (isIt(buf.GetPixel(x, y) & 0xFFFFFF))
                return true;
        }
    }
    return false;
}

TEST(BookBackgroundTests, coversTheWholePage) {
    LVColorDrawBuf buf(600, 800, 32);
    s_drawPageOf("background-color: #FFFFFF; color: #000000", false, true, buf);
    int others = 0;
    for (int y = 0; y < 800; y++) {
        for (int x = 0; x < 600; x += 599)
            others += (buf.GetPixel(x, y) & 0xFFFFFF) != 0xFFFFFF;
    }
    EXPECT_EQ(0, others);
    // The status bar can be read on it, and boxes on the page are still there
    EXPECT_TRUE(s_hasColor(buf, 0, 24, [](lUInt32 color) { return luminance(color) < 0.2; }));
    EXPECT_TRUE(s_hasColor(buf, 0, 800, [](lUInt32 color) { return color == 0xFF0000; }));
}

TEST(BookBackgroundTests, coversTheWidthWhenScrolling) {
    LVColorDrawBuf buf(600, 800, 32);
    s_drawPageOf("background-color: #FFFFFF; color: #000000", true, true, buf);
    EXPECT_EQ(0xFFFFFFu, buf.GetPixel(0, 400) & 0xFFFFFF);
    EXPECT_EQ(0xFFFFFFu, buf.GetPixel(599, 400) & 0xFFFFFF);
}

TEST(BookBackgroundTests, isTheReadersOwnWithoutOne) {
    LVColorDrawBuf buf(600, 800, 32);
    s_drawPageOf("color: #000000", false, true, buf);
    EXPECT_EQ(0x101010u, buf.GetPixel(0, 0) & 0xFFFFFF);
    EXPECT_EQ(0x101010u, buf.GetPixel(599, 799) & 0xFFFFFF);
    s_drawPageOf("background-color: #FFFFFF", false, false, buf);
    EXPECT_EQ(0x101010u, buf.GetPixel(0, 0) & 0xFFFFFF);
    EXPECT_EQ(0x101010u, buf.GetPixel(300, 600) & 0xFFFFFF);
}

// Room for a camera at the edge of the screen

TEST(PageInsetsTests, twoPagesStayAroundTheMiddle) {
    lString8 html("<html><body>");
    for (int i = 0; i < 60; i++)
        html << "<p>Nobody in the village had seen the lamp go out before, not even in winter, and nobody "
                "could say afterwards who had been the first to see it.</p>";
    html << "</body></html>";
    LVDocView view(32, false);
    view.setStyleSheet(cs8("body, p { display: block; margin: 0 }"));
    CRPropRef props = LVCreatePropsContainer();
    props->setString(PROP_FONT_FACE, "FreeSerif");
    props->setInt(PROP_FONT_SIZE, 24);
    props->setInt(PROP_STATUS_LINE, 0);
    view.propsApply(props);
    view.setViewMode(DVM_PAGES, 2);
    view.setPageMargins(lvRect(30, 30, 30, 30));
    view.Resize(1200, 600);
    ASSERT_TRUE(view.LoadDocument(LVCreateStringStream(html), U"page.html"));

    LVColorDrawBuf buf(1200, 600, 32);
    /// Where the lines of a page begin
    auto left = [&](int from) {
        for (int x = from; x < 1200; x++) {
            for (int y = 0; y < 600; y++) {
                if ((buf.GetPixel(x, y) & 0xFFFFFF) != (view.getBackgroundColor() & 0xFFFFFF))
                    return x;
            }
        }
        return 1200;
    };
    view.checkRender();
    ASSERT_EQ(2, view.getVisiblePageCount());
    view.Draw(buf, 0, 0, false, false);
    EXPECT_NEAR(30, left(0), 3);
    const int second = left(600);

    view.setPageInsets(lvInsets(100, 0, 0, 0), true);
    view.checkRender();
    view.Draw(buf, 0, 0, false, false);
    EXPECT_NEAR(100, left(0), 3);
    EXPECT_NEAR(second, left(600), 3); // not moved to the right by it
    EXPECT_EQ(1200, left(1101));

    // A single page only leaves room where the camera is
    view.setVisiblePageCount(1);
    view.checkRender();
    view.Draw(buf, 0, 0, false, false);
    EXPECT_NEAR(100, left(0), 3);
    EXPECT_LT(left(1105), 1200);
}
