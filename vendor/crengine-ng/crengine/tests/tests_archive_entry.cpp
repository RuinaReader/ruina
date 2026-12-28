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

#include <lvdocview.h>
#include <lvstreamutils.h>

#include "gtest/gtest.h"

#include <string>

/// A ZIP archive without compression. Our reader doesn't check the checksums, so they are 0.
static std::string makeZip(const std::initializer_list<std::pair<std::string, std::string>>& files) {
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

static std::string fb2(const std::string& title) {
    return "<?xml version=\"1.0\" encoding=\"utf-8\"?><FictionBook><description><title-info><book-title>" + title +
           "</book-title></title-info></description><body><section><p>Text</p></section></body></FictionBook>";
}

class ArchiveEntryTests: public testing::Test
{
protected:
    LVDocView view { 32, false };
    const std::string archive = makeZip({ { "note.nfo", "x" }, { "one.fb2", fb2("One") }, { "in/two.fb2", fb2("Two") }, { "in/book.bin", fb2("Three") } });

    /// \return title of the book, "-" if it can not be opened
    std::string open(const lChar32* entry) {
        LVStreamRef stream = LVCreateMemoryStream((void*)archive.data(), (int)archive.size(), true, LVOM_READ);
        if (!view.LoadDocument(stream, U"pack.zip", true, entry))
            return "-";
        return UnicodeToUtf8(view.getTitle()).c_str();
    }
};

TEST_F(ArchiveEntryTests, opensTheFirstBookWithoutAWish) {
    EXPECT_EQ(open(nullptr), "One");
    EXPECT_EQ(open(U""), "One");
}

TEST_F(ArchiveEntryTests, opensTheWantedOne) {
    EXPECT_EQ(open(U"in/two.fb2"), "Two");
    EXPECT_EQ(view.getDocProps()->getStringDef(DOC_PROP_FILE_NAME, ""), lString32(U"in/two.fb2"));
    EXPECT_EQ(view.getDocProps()->getStringDef(DOC_PROP_ARC_NAME, ""), lString32(U"pack.zip"));
    EXPECT_EQ(open(U"one.fb2"), "One");
}

TEST_F(ArchiveEntryTests, theExtensionOfTheWantedOneDoesNotMatter) {
    EXPECT_EQ(open(U"in/book.bin"), "Three");
}

TEST_F(ArchiveEntryTests, failsIfTheWantedOneIsMissing) {
    EXPECT_EQ(open(U"two.fb2"), "-");
    EXPECT_EQ(open(U"in"), "-");
    // The view can still be used
    EXPECT_EQ(open(U"one.fb2"), "One");
}
