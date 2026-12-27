/***************************************************************************
 *   crengine-ng, unit testing                                             *
 *   Copyright (C) 2026 YAReader Contributors                              *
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
 * \file tests_damaged_files.cpp
 * \brief Damaged and malicious books and images must not end the application
 *
 * Without the checks most of these tests crash. The others only read or write a little outside
 * of the memory: build with -fsanitize=address to see them.
 */

#include <lvdocview.h>
#include <lvcolordrawbuf.h>
#include <lvimg.h>
#include <lvstreamutils.h>
#include <ldomdocument.h>
#include <lvtinydomutils.h>

#include "gtest/gtest.h"

#include <string>

#ifndef TESTS_DATADIR
#error Please define TESTS_DATADIR, which points to the directory with the data files for the tests
#endif

// Helpers

/// Loads a book, lays it out and draws the first pages
/// \return the text of the first page, empty if the book can not be opened
static lString32 readBook(const std::string& data, const lChar32* name) {
    LVStreamRef stream = LVCreateMemoryStream((void*)data.data(), (int)data.size(), true, LVOM_READ);
    LVDocView view(32, false);
    view.Resize(400, 600);
    if (!view.LoadDocument(stream, name, false))
        return lString32::empty_str;
    view.checkRender();
    LVColorDrawBuf buf(400, 600, 32);
    for (int i = 0; i < view.getPageCount() && i < 3; i++) {
        view.goToPage(i);
        view.Draw(buf, false);
    }
    view.goToPage(0);
    LVRef<ldomXRange> range = view.getPageDocumentRange(-1);
    return range.isNull() ? lString32::empty_str : range->getRangeText(' ', 1000);
}

static LVImageSourceRef openImage(const std::string& data) {
    return LVCreateStreamImageSource(LVCreateMemoryStream((void*)data.data(), (int)data.size(), true, LVOM_READ));
}

/// \return the color of the pixel in the middle
static lUInt32 drawImage(const std::string& data) {
    LVImageSourceRef img = openImage(data);
    if (img.isNull())
        return 0xFFFFFFFF;
    LVColorDrawBuf buf(40, 40, 32);
    buf.Clear(0x00123456);
    buf.Draw(img, 0, 0, 40, 40, false);
    return ((lUInt32*)buf.GetScanLine(20))[20] & 0xFFFFFF;
}

static std::string readFile(const char* name) {
    std::string res;
    LVStreamRef stream = LVOpenFileStream(name, LVOM_READ);
    if (!stream.isNull()) {
        res.resize(stream->GetSize());
        stream->Read(&res[0], res.size(), NULL);
    }
    return res;
}

/// A picture of 4x4 pixels, all with color 1
/// \param table the global color table
/// \param codeSize the first byte of the data, 2 is right for these
static std::string gif(const std::string& table, char codeSize) {
    std::string res("GIF89a\x04\0\x04\0", 10);
    res += table.empty() ? '\x01' : '\x81';
    res += std::string("\0\0", 2);
    res += table;
    res += std::string(",\0\0\0\0\x04\0\x04\0\0", 10);
    res += codeSize;
    // clear, 16 times 1 with codes of 3 and 4 bits, end
    res += std::string("\x04\x8c\x8f\x19\x05", 5);
    res += std::string("\0;", 2);
    res += std::string(16, '\0'); // smaller files are not opened
    return res;
}

static void put32(std::string& s, size_t pos, lUInt32 value) {
    for (int i = 0; i < 4; i++)
        s[pos + i] = (char)(value >> (24 - i * 8));
}

/// A book without compression: the header, one record with text, and one more
static std::string mobi(lUInt32 firstNonBookIndex, lUInt32 firstImageIndex) {
    const std::string text = "<html><body><p>Text of the book</p></body></html>";
    std::string head(78 + 3 * 8 + 2, '\0');
    head.replace(0, 4, "Book");
    head.replace(60, 8, "BOOKMOBI");
    head[77] = 3;
    std::string rec0(0xE8 + 16, '\0');
    rec0[1] = 1; // no compression
    put32(rec0, 4, (lUInt32)text.size());
    rec0[9] = 1;     // records with text
    rec0[10] = 0x10; // 4096 bytes each
    rec0.replace(16, 4, "MOBI");
    put32(rec0, 20, 0xE8);
    put32(rec0, 24, 2);
    put32(rec0, 28, 65001);
    put32(rec0, 80, firstNonBookIndex);
    put32(rec0, 108, firstImageIndex);
    put32(head, 78, (lUInt32)head.size());
    put32(head, 86, (lUInt32)(head.size() + rec0.size()));
    put32(head, 94, (lUInt32)(head.size() + rec0.size() + text.size()));
    return head + rec0 + text + std::string(64, '\0');
}

// units tests

TEST(DamagedFilesTests, longCharset) {
    const std::string html = "<html><head><meta http-equiv=\"Content-Type\" content=\"text/html; charset=" + std::string(5000, 'A') + "\"></head><body><p>Hello caf\xe9</p></body></html>";
    EXPECT_TRUE(readBook(html, U"a.html").pos("Hello") >= 0);
}

TEST(DamagedFilesTests, hugeSvg) {
    EXPECT_NE(0xFFFFFFFFu, drawImage("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"65534\" height=\"65534\"><rect width=\"9\" height=\"9\"/></svg>"));
    EXPECT_TRUE(openImage("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"9e30\" height=\"9e30\"><rect width=\"9\" height=\"9\"/></svg>").isNull());
}

TEST(DamagedFilesTests, gif) {
    const std::string table("\0\0\0\xff\0\0\0\xff\0\0\0\xff", 12);
    EXPECT_EQ(0xFF0000u, drawImage(gif(table, 2)));
    for (int size = 0; size < 256; size++)
        drawImage(gif(table, (char)size));
    // no color table: all is black
    EXPECT_EQ(0u, drawImage(gif("", 2)));
}

TEST(DamagedFilesTests, mobiRecordNumbers) {
    const lUInt32 numbers[] = { 0, 1, 2, 3, 4, 2000, 0x7FFFFFFF, 0x80000000, 0xFFFFFFFF };
    for (lUInt32 n : numbers) {
        EXPECT_TRUE(readBook(mobi(n, 3), U"a.mobi").pos("Text of the book") >= 0) << "firstNonBookIndex " << n;
        EXPECT_TRUE(readBook(mobi(2, n), U"a.mobi").pos("Text of the book") >= 0) << "firstImageIndex " << n;
    }
}

TEST(DamagedFilesTests, emptyMath) {
    const char* names[] = { "msub", "msup", "msubsup", "mmultiscripts", "munder", "mover", "munderover", "mfrac", "msqrt", "mroot" };
    for (const char* name : names) {
        const std::string tag(name);
        EXPECT_TRUE(readBook("<html><body><p>Before <math><" + tag + "></" + tag + "></math> after</p></body></html>", U"a.html").pos("after") >= 0) << tag;
    }
}

TEST(DamagedFilesTests, unfinishedCssUrl) {
    EXPECT_TRUE(readBook("<html><head><style>p{background:url(</style></head><body><p>Hello</p></body></html>", U"a.html").pos("Hello") >= 0);
}

TEST(DamagedFilesTests, notXml) {
    const std::string data[] = { "", "x", "this is not XML at all, only some text", "<?xml version=\"1.0\"?>" };
    for (const std::string& s : data) {
        ldomDocument* doc = LVParseXMLStream(LVCreateMemoryStream((void*)s.data(), (int)s.size(), true, LVOM_READ));
        delete doc;
    }
}

#if (USE_ANTIWORD == 1)
TEST(DamagedFilesTests, word) {
    const std::string good = readFile(TESTS_DATADIR "simple-doc.doc");
    ASSERT_GT(good.size(), 2048u);
    const lString32 text = readBook(good, U"a.doc");
    EXPECT_FALSE(text.empty());
    // Where the tables of the file are, in its header. Antiword gives up on these with exit().
    for (size_t pos = 0x2c; pos < 0x50; pos += 4) {
        for (char c : { '\0', '\x7f', '\xff' }) {
            std::string bad = good;
            bad.replace(pos, 4, 4, c);
            readBook(bad, U"a.doc");
        }
    }
    // It still works after all these errors
    EXPECT_EQ(text, readBook(good, U"a.doc"));
}
#endif
