/***************************************************************************
 *   crengine-ng, unit testing                                             *
 *   Copyright (C) 2023 Aleksey Chernov <valexlin@gmail.com>               *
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
 * \file tests_fontman_funcs.cpp
 * \brief Tests various functions of the LVFontManager classes.
 */

#include <crlog.h>
#include <lvcolordrawbuf.h>
#include <lvfntman.h>
#include <lvstreamutils.h>
#include <lvstring8collection.h>

#include <stdio.h>
#include <stdlib.h>
#include <string>
#include <vector>

#ifndef FONTS_DIR
#define FONTS_DIR "./"
#endif

#ifndef TESTS_TMPDIR
#define TESTS_TMPDIR "/tmp/"
#endif

#if (USE_FREETYPE == 1) && (USE_LOCALE_DATA == 1)

#include "gtest/gtest.h"

// units tests

TEST(FontManFuncsTests, TestGetFaceListFiltered) {
    CRLog::info("================================");
    CRLog::info("Starting TestGetFaceListFiltered");

    lString32Collection allFaces;
    lString32Collection monoFaces;
    lString32Collection monoFacesForEN;
    lString32Collection monoFacesForZH;
    lString32Collection monoFacesForInvalidLang;

    // get all registered fonts faces
    fontMan->getFaceList(allFaces);
    // get all registered monospace fonts faces
    fontMan->getFaceListFiltered(monoFaces, css_ff_monospace, lString8::empty_str);
    // get all registered monospace fonts faces for "en" language tag
    fontMan->getFaceListFiltered(monoFacesForEN, css_ff_monospace, cs8("en"));
    // get all registered monospace fonts faces for "zh" language tag
    fontMan->getFaceListFiltered(monoFacesForZH, css_ff_monospace, cs8("zh"));
    // get all registered monospace fonts faces for invalid language tag
    fontMan->getFaceListFiltered(monoFacesForInvalidLang, css_ff_monospace, cs8("inv-INV"));

    EXPECT_GE(allFaces.length(), 0);
    EXPECT_GE(allFaces.length(), monoFaces.length());
    EXPECT_EQ(monoFaces.length(), 1);
    EXPECT_STREQ(LCSTR(monoFaces[0]), "FreeMono");
    EXPECT_EQ(monoFacesForEN.length(), 1);
    EXPECT_STREQ(LCSTR(monoFacesForEN[0]), "FreeMono");
    EXPECT_EQ(monoFacesForZH.length(), 0);
    EXPECT_EQ(monoFacesForInvalidLang.length(), 0);

    CRLog::info("Finished TestGetFaceListFiltered");
    CRLog::info("================================");
}

TEST(FontManFuncsTests, TestCheckFontLangCompat) {
    CRLog::info("================================");
    CRLog::info("Starting TestCheckFontLangCompat");

    EXPECT_EQ(fontMan->checkFontLangCompat(cs8("FreeSans"), cs8("en")), font_lang_compat_full);
    EXPECT_EQ(fontMan->checkFontLangCompat(cs8("FreeSans"), cs8("de")), font_lang_compat_full);
    EXPECT_EQ(fontMan->checkFontLangCompat(cs8("FreeSans"), cs8("ar")), font_lang_compat_none);
    EXPECT_EQ(fontMan->checkFontLangCompat(cs8("FreeSans"), cs8("zh")), font_lang_compat_none);
    EXPECT_EQ(fontMan->checkFontLangCompat(cs8("FreeSans"), cs8("invalid")), font_lang_compat_invalid_tag);
    EXPECT_EQ(fontMan->checkFontLangCompat(cs8("NotExistingFont"), cs8("en")), font_lang_compat_none);
    EXPECT_EQ(fontMan->checkFontLangCompat(cs8("NotExistingFont"), cs8("invalid")), font_lang_compat_invalid_tag);

    CRLog::info("Finished TestCheckFontLangCompat");
    CRLog::info("================================");
}

TEST(FontManFuncsTests, TestFinePositions) {
    CRLog::info("================================");
    CRLog::info("Starting TestFinePositions");

    const lString32 text = cs32("minimum illumination of the whole filling");
    const int len = text.length();
    hinting_mode_t hinting = fontMan->GetHintingMode();
    shaping_mode_t shaping = fontMan->GetShapingMode();
    const shaping_mode_t modes[] = { SHAPING_MODE_HARFBUZZ_LIGHT, SHAPING_MODE_HARFBUZZ };
    for (int m = 0; m < 2; m++) {
        fontMan->SetShapingMode(modes[m]);
        // The exact width, from letters that are so large that rounding doesn't matter
        fontMan->SetHintingMode(HINTING_MODE_DISABLED);
        std::vector<lUInt16> exact(len), widths(len);
        std::vector<lUInt8> flags(len);
        LVFontRef large = fontMan->GetFont(20 * 20, 400, false, css_ff_sans_serif, cs8("FreeSans"));
        ASSERT_EQ(large->measureText(text.c_str(), len, exact.data(), flags.data(), 60000, '?', NULL, 0, false), len);

        fontMan->SetHintingMode(HINTING_MODE_AUTOHINT_FINE);
        LVFontRef font = fontMan->GetFont(20, 400, false, css_ff_sans_serif, cs8("FreeSans"));
        ASSERT_EQ(font->measureText(text.c_str(), len, widths.data(), flags.data(), 3000, '?', NULL, 0, false), len);
        for (int i = 0; i < len; i++)
            EXPECT_NEAR(widths[i], exact[i] / 20.0, 1.0) << "mode " << modes[m] << ", letter " << i;

        // What is drawn is as wide as what was measured
        LVColorDrawBuf buf(600, 60, 32);
        lUInt32 colors[] = { 0 };
        EXPECT_EQ(font->DrawTextString(&buf, 5, 5, text.c_str(), len, '?', colors), widths[len - 1]);
    }
    fontMan->SetHintingMode(hinting);
    fontMan->SetShapingMode(shaping);

    CRLog::info("Finished TestFinePositions");
    CRLog::info("================================");
}

#if (USE_FONTCONFIG == 1) && !defined(_WIN32)

TEST(FontManFuncsTests, TestRegisterSystemFonts) {
    CRLog::info("================================");
    CRLog::info("Starting TestRegisterSystemFonts");

    // A system with one font, FreeSans under another name. Fontconfig reads its settings when it is used for the first time.
    lString32 dir = cs32(TESTS_TMPDIR "system-fonts/");
    LVCreateDirectory(dir);
    {
        LVStreamRef font = LVOpenFileStream(cs32(FONTS_DIR "FreeSans.otf").c_str(), LVOM_READ);
        LVStreamRef copy = LVOpenFileStream((dir + "FreeTest.otf").c_str(), LVOM_WRITE);
        ASSERT_FALSE(font.isNull());
        ASSERT_FALSE(copy.isNull());
        std::string data(font->GetSize(), 0);
        ASSERT_EQ(font->Read(&data[0], data.size(), NULL), LVERR_OK);
        const std::string names[2][2] = { { "FreeSans", "FreeTest" }, { std::string("\0F\0r\0e\0e\0S\0a\0n\0s", 16), std::string("\0F\0r\0e\0e\0T\0e\0s\0t", 16) } };
        for (int i = 0; i < 2; i++) {
            for (size_t pos = data.find(names[i][0]); pos != std::string::npos; pos = data.find(names[i][0], pos))
                data.replace(pos, names[i][0].size(), names[i][1]);
        }
        ASSERT_EQ(copy->Write(data.data(), data.size(), NULL), LVERR_OK);
    }
    FILE* conf = fopen(TESTS_TMPDIR "fonts.conf", "w");
    ASSERT_TRUE(conf != NULL);
    fputs("<?xml version=\"1.0\"?><!DOCTYPE fontconfig SYSTEM \"fonts.dtd\"><fontconfig><dir>" TESTS_TMPDIR "system-fonts</dir>"
          "<cachedir>" TESTS_TMPDIR "fontconfig-cache</cachedir></fontconfig>",
          conf);
    fclose(conf);
    setenv("FONTCONFIG_FILE", TESTS_TMPDIR "fonts.conf", 1);

    lString8 fallback = fontMan->GetFallbackFontFaces();
    int count = fontMan->GetFontCount();
    lString8Collection except;
    except.add(cs8("Literata"));
    except.add(cs8("freetest"));
    EXPECT_FALSE(fontMan->RegisterSystemFonts(except));
    EXPECT_EQ(fontMan->GetFontCount(), count);

    except.clear();
    except.add(cs8("FreeTest Bold")); // only whole names count
    EXPECT_TRUE(fontMan->RegisterSystemFonts(except));
    EXPECT_GT(fontMan->GetFontCount(), count);
    EXPECT_STREQ(fontMan->GetFallbackFontFaces().c_str(), fallback.c_str());

    CRLog::info("Finished TestRegisterSystemFonts");
    CRLog::info("================================");
}

#endif // (USE_FONTCONFIG == 1) && !defined(_WIN32)

#endif // (USE_FREETYPE == 1) && (USE_LOCALE_DATA == 1)
