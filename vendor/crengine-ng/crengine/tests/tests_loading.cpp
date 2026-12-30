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
 * \file tests_archive_entry.cpp
 * \brief Opening a certain file of an archive
 */
#include <lvcolordrawbuf.h>
#include <lvdocview.h>
#include <lvdocprops.h>
#include <lvstreamutils.h>
#include <ldomdocument.h>

#include "gtest/gtest.h"

#include <string>
#include <utility>
#include <vector>

typedef std::vector<std::pair<std::string, std::string>> Files;

/// A ZIP archive without compression. Our reader doesn't check the checksums, so they are 0.
static std::string makeZip(const Files& files) {
    std::string data, directory;
    auto number = [](std::string& out, unsigned value, int bytes) {
        for (int i = 0; i < bytes; i++)
            out += (char)(value >> (8 * i));
    };
    for (const auto& file : files) {
        std::string common;
        number(common, 20, 2);                 // version
        number(common, 0, 2);                  // flags
        number(common, 0, 2);                  // stored
        number(common, 0, 4);                  // time
        number(common, 0, 4);                  // checksum
        number(common, file.second.size(), 4); // packed
        number(common, file.second.size(), 4);
        number(common, file.first.size(), 2);
        number(common, 0, 2); // extra field
        const unsigned offset = data.size();
        data += "PK\3\4" + common + file.first + file.second;
        directory += "PK\1\2";
        number(directory, 20, 2);
        directory += common;
        number(directory, 0, 2); // comment
        number(directory, 0, 2); // disk
        number(directory, 0, 2); // attributes
        number(directory, 0, 4);
        number(directory, offset, 4);
        directory += file.first;
    }
    const unsigned start = data.size();
    data += directory + "PK\5\6";
    number(data, 0, 4);
    number(data, files.size(), 2);
    number(data, files.size(), 2);
    number(data, directory.size(), 4);
    number(data, start, 4);
    number(data, 0, 2);
    return data;
}

static LVStreamRef streamOf(const std::string& data) {
    return LVCreateMemoryStream((void*)data.data(), (int)data.size(), true, LVOM_READ);
}

/// Each chapter has other words in its paragraphs
static std::string epub(int chapters, int paragraphs) {
    Files files = { { "mimetype", "application/epub+zip" },
                    { "META-INF/container.xml",
                      "<?xml version=\"1.0\"?><container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\"><rootfiles>"
                      "<rootfile full-path=\"book.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles></container>" } };
    std::string manifest, spine;
    for (int c = 1; c <= chapters; c++) {
        const std::string number = std::to_string(c);
        manifest += "<item id=\"c" + number + "\" href=\"c" + number + ".xhtml\" media-type=\"application/xhtml+xml\"/>";
        spine += "<itemref idref=\"c" + number + "\"/>";
        std::string text = "<?xml version=\"1.0\" encoding=\"utf-8\"?><html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>x</title></head><body><h1>Chapter " + number + "</h1>";
        for (int p = 1; p <= paragraphs; p++)
            text += "<p>In chapter " + number + ", paragraph " + std::to_string(p) + ", the <i>rain</i> had not stopped since the morning, and nobody in the house spoke of it.</p>";
        files.push_back({ "c" + number + ".xhtml", text + "</body></html>" });
    }
    files.push_back({ "book.opf", "<?xml version=\"1.0\"?><package xmlns=\"http://www.idpf.org/2007/opf\" version=\"2.0\"><metadata xmlns:dc=\"http://purl.org/dc/elements/1.1/\">"
                                  "<dc:title>Long</dc:title></metadata><manifest>" + manifest + "</manifest><spine>" + spine + "</spine></package>" });
    return makeZip(files);
}

class LoadingTests: public testing::Test
{
protected:
    const int width = 400, height = 600;
    /// The line above the page shows the time and the number of the page
    const int headerHeight = 60;

    void prepare(LVDocView& view) {
        view.Resize(width, height);
        view.setFontSize(20);
        // Each file of a book begins on a new page
        lString8 css;
        ASSERT_TRUE(LVLoadStylesheetFile(cs32(CSS_DIR "epub.css"), css));
        view.setStyleSheet(css);
    }

    /// The page that is shown, without the line above it
    std::vector<lUInt32> draw(LVDocView& view) {
        LVColorDrawBuf page(width, height, 32);
        view.Draw(page, false);
        std::vector<lUInt32> pixels;
        for (int y = headerHeight; y < height; y++)
            pixels.insert(pixels.end(), (lUInt32*)page.GetScanLine(y), (lUInt32*)page.GetScanLine(y) + width);
        return pixels;
    }
};

TEST_F(LoadingTests, HashesAreTheOnesThatEverybodyKnows) {
    const std::string a(1000000, 'a');
    EXPECT_STREQ(streamOf(a)->getsha256().c_str(), "cdc76e5c9914fb9281a1c7e284d73e67f1809a48a497200e046d39ccc7112cd0");
    EXPECT_STREQ(streamOf("abc")->getsha256().c_str(), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    // As long as a block with its end, and a bit more
    EXPECT_STREQ(streamOf(std::string(55, 'a'))->getsha256().c_str(), "9f4390f8d30c2dd92ec9f095b65e2b9ae9b0a925a5258e241c9f1e910f734318");
    EXPECT_STREQ(streamOf(std::string(56, 'a'))->getsha256().c_str(), "b35439a4ac6f0948b6d6f9e3c6af0f5f590ce20f1bde7090ef7970686ec6738a");
    EXPECT_STREQ(streamOf(std::string(64, 'a'))->getsha256().c_str(), "ffe054fe7ae0cb6dc65c3af9b61d5209f439851db43d0ba5997337df154668eb");
    EXPECT_EQ(streamOf("123456789")->getcrc32(), 0xCBF43926u);
    EXPECT_EQ(streamOf(a)->getcrc32(), 0xDC25BFBCu);
}

TEST_F(LoadingTests, AHashThatIsKnownIsNotCalculatedAgain) {
    const std::string name = std::string(TESTS_TMPDIR) + "known-hash.fb2";
    {
        LVStreamRef out = LVOpenFileStream(name.c_str(), LVOM_WRITE);
        const std::string text = "<?xml version=\"1.0\" encoding=\"utf-8\"?><FictionBook><body><section><p>Text</p></section></body></FictionBook>";
        ASSERT_FALSE(out.isNull());
        out->Write(text.data(), text.size(), NULL);
    }
    LVStreamRef stream = LVOpenFileStream(name.c_str(), LVOM_READ);
    stream->setKnownSha256(cs8("0123"));
    LVDocView view(32, false);
    ASSERT_TRUE(view.LoadDocument(stream, U"known-hash.fb2", true));
    EXPECT_EQ(view.getDocProps()->getStringDef(DOC_PROP_FILE_HASH, ""), lString32(U"sha256:0123"));
}

TEST_F(LoadingTests, APageOfAPartLooksAsInTheWholeBook) {
    const std::string book = epub(60, 100);
    for (const lChar32* position : { U"", U"/body/DocFragment[1]/body/p[30]/text()[1].0", U"/body/DocFragment[40]/body/p[50]/text()[1].0" }) {
        SCOPED_TRACE(LCSTR(lString32(position)));
        auto pageOf = [&](LVDocView& view) {
            if (*position)
                view.goToBookmark(view.getDocument()->createXPointer(lString32(position)));
            view.checkPos();
            return draw(view);
        };
        LVDocView part(32, false), whole(32, false);
        prepare(part);
        prepare(whole);
        bool isPart = false;
        ASSERT_TRUE(part.LoadDocumentPart(streamOf(book), U"book.epub", nullptr, lString32(position), isPart));
        EXPECT_TRUE(isPart);
        ASSERT_TRUE(whole.LoadDocument(streamOf(book), U"book.epub"));
        EXPECT_EQ(pageOf(part), pageOf(whole));
        EXPECT_LT(part.getPageCount() * 5, whole.getPageCount());
        // The same view gets the rest
        ASSERT_TRUE(part.LoadDocument(streamOf(book), U"book.epub"));
        EXPECT_EQ(pageOf(part), pageOf(whole));
        EXPECT_EQ(part.getPageCount(), whole.getPageCount());
    }
}

TEST_F(LoadingTests, AShortBookIsLoadedAsAWhole) {
    LVDocView view(32, false);
    prepare(view);
    bool isPart = true;
    ASSERT_TRUE(view.LoadDocumentPart(streamOf(epub(5, 20)), U"book.epub", nullptr, lString32(), isPart));
    EXPECT_FALSE(isPart);
}

/// A book may not say what it has, or the position may be from another book
TEST_F(LoadingTests, APositionThatIsNotThereIsNoProblem) {
    LVDocView view(32, false);
    prepare(view);
    bool isPart = true;
    ASSERT_TRUE(view.LoadDocumentPart(streamOf(epub(60, 100)), U"book.epub", nullptr, lString32(U"/body/DocFragment[99999999999]/body"), isPart));
    EXPECT_FALSE(isPart);
    EXPECT_FALSE(view.LoadDocumentPart(streamOf("no book"), U"book.epub", nullptr, lString32(), isPart));
    EXPECT_FALSE(isPart);
}
