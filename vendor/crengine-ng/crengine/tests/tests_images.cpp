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
 * \file tests_images.cpp
 * \brief Tests how pictures are made smaller and larger
 */

#include <lvcolordrawbuf.h>
#include <lvimg.h>

#include "../src/lvimg/lvimagedecodercallback.h"

#include "gtest/gtest.h"

#include <cstdlib>
#include <functional>

typedef std::function<lUInt32(int x, int y)> Painter;

static const lUInt32 PAPER = 0xFFFFFF;

/// Gives its lines one by one, as the decoders of files do
class PaintedPicture: public LVImageSource
{
    int m_dx;
    int m_dy;
    int m_lines;
    Painter m_painter;
public:
    /// @param lines that come before it breaks off
    PaintedPicture(int dx, int dy, Painter painter, int lines = -1)
            : m_dx(dx)
            , m_dy(dy)
            , m_lines(lines < 0 ? dy : lines)
            , m_painter(painter) {
    }
    virtual ldomNode* GetSourceNode() {
        return NULL;
    }
    virtual LVStream* GetSourceStream() {
        return NULL;
    }
    virtual void Compact() { }
    virtual int GetWidth() const {
        return m_dx;
    }
    virtual int GetHeight() const {
        return m_dy;
    }
    virtual bool Decode(LVImageDecoderCallback* callback) {
        callback->OnStartDecode(this);
        std::vector<lUInt32> line(m_dx);
        for (int y = 0; y < m_lines; y++) {
            for (int x = 0; x < m_dx; x++)
                line[x] = m_painter(x, y);
            callback->OnLineDecoded(this, y, line.data());
        }
        callback->OnEndDecode(this, m_lines < m_dy);
        return true;
    }
};

class ImageTests: public testing::Test
{
protected:
    LVColorDrawBuf m_page { 64, 64, 32 };

    void draw(int dx, int dy, Painter painter, int width, int height, int lines = -1) {
        m_page.Clear(PAPER);
        m_page.setSmoothScalingImages(true);
        m_page.Draw(LVImageSourceRef(new PaintedPicture(dx, dy, painter, lines)), 0, 0, width, height, false);
    }
    lUInt32 at(int x, int y) {
        return ((lUInt32*)m_page.GetScanLine(y))[x] & 0xFFFFFF;
    }
    int gray(int x, int y) {
        return at(x, y) & 0xFF;
    }
};

TEST_F(ImageTests, SmallerPictureIsTheAverageOfItsPixels) {
    // Without an average this is all black or all white
    draw(80, 80, [](int x, int y) { return (x + y) % 2 ? 0xFFFFFFu : 0u; }, 40, 40);
    for (int y = 0; y < 40; y++)
        for (int x = 0; x < 40; x++)
            ASSERT_NEAR(gray(x, y), 128, 1) << x << ", " << y;
    EXPECT_EQ(at(40, 0), PAPER);
    EXPECT_EQ(at(0, 40), PAPER);
}

TEST_F(ImageTests, NoPixelIsLostAtAnySize) {
    // The ink of one thin line stays the same, wherever it is
    for (int size = 1; size <= 50; size += 7) {
        for (int place = 0; place < 53; place += 4) {
            draw(53, 53, [place](int x, int) { return x == place ? 0u : 0xFFFFFFu; }, size, size);
            for (int y = 0; y < size; y += 3) {
                int ink = 0;
                for (int x = 0; x < size; x++)
                    ink += 255 - gray(x, y);
                ASSERT_NEAR(ink, 255.0 * size / 53, 2) << size << " wide, line at " << place;
            }
        }
    }
}

TEST_F(ImageTests, OnlyOneSideIsMadeSmaller) {
    draw(40, 30, [](int x, int) { return x % 2 ? 0xFFFFFFu : 0u; }, 20, 30);
    EXPECT_NEAR(gray(0, 0), 128, 1);
    EXPECT_NEAR(gray(19, 29), 128, 1);
    EXPECT_EQ(at(0, 30), PAPER);
}

TEST_F(ImageTests, PlainColorStaysAsItIs) {
    for (int size : { 7, 33, 60 }) {
        draw(33, 47, [](int, int) { return 0x4080C0u; }, size, size);
        EXPECT_EQ(at(0, 0), 0x4080C0u) << size;
        EXPECT_EQ(at(size / 2, size / 2), 0x4080C0u) << size;
        EXPECT_EQ(at(size - 1, size - 1), 0x4080C0u) << size;
    }
}

TEST_F(ImageTests, LargerPictureIsNotMadeOfSquares) {
    draw(2, 1, [](int x, int) { return x ? 0xFFFFFFu : 0u; }, 40, 1);
    EXPECT_EQ(gray(0, 0), 0);
    EXPECT_EQ(gray(39, 0), 255);
    int most = 0;
    for (int x = 1; x < 40; x++) {
        EXPECT_GE(gray(x, 0), gray(x - 1, 0));
        most = std::max(most, gray(x, 0) - gray(x - 1, 0));
    }
    EXPECT_LT(most, 25);
}

TEST_F(ImageTests, ColorOfTransparentPixelsIsNotSeen) {
    // White, and a green that is transparent next to it: nothing may become green
    Painter painter = [](int x, int) { return x % 3 ? 0xFFFFFFu : 0xFF00FF00u; };
    for (int size : { 13, 60 }) {
        draw(31, 31, painter, size, size);
        for (int x = 0; x < size; x++) {
            const lUInt32 color = at(x, size / 2);
            ASSERT_NEAR((int)(color & 0xFF), 255, 3) << x << " of " << size;
            ASSERT_NEAR((int)((color >> 16) & 0xFF), 255, 3) << x << " of " << size;
        }
    }
}

TEST_F(ImageTests, PictureThatBreaksOffIsShownSoFar) {
    draw(60, 60, [](int, int) { return 0x4080C0u; }, 30, 30, 21);
    EXPECT_EQ(at(5, 9), 0x4080C0u);
    EXPECT_EQ(at(5, 10), 0x4080C0u);
    EXPECT_EQ(at(5, 11), PAPER);
}

TEST_F(ImageTests, PictureAboveThePageIsCutOff) {
    m_page.Clear(PAPER);
    m_page.setSmoothScalingImages(true);
    m_page.Draw(LVImageSourceRef(new PaintedPicture(100, 100, [](int, int) { return 0u; })), -10, -10, 50, 50, false);
    EXPECT_EQ(at(0, 0), 0u);
    EXPECT_EQ(at(39, 39), 0u);
    EXPECT_EQ(at(40, 39), PAPER);
    EXPECT_EQ(at(39, 40), PAPER);
}
