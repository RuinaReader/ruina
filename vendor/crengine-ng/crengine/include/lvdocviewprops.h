/***************************************************************************
 *   crengine-ng                                                           *
 *   Copyright (C) 2007,2011,2013 Vadim Lopatin <coolreader.org@gmail.com> *
 *   Copyright (C) 2020 Jellby <jellby@yahoo.com>                          *
 *   Copyright (C) 2020 Konstantin Potapov <pkbo@users.sourceforge.net>    *
 *   Copyright (C) 2018-2021 poire-z <poire-z@users.noreply.github.com>    *
 *   Copyright (C) 2018,2020-2023 Aleksey Chernov <valexlin@gmail.com>     *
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

#ifndef LVDOCVIEWPROPS_H
#define LVDOCVIEWPROPS_H

// standard properties supported by LVDocView
#define PROP_FONT_GAMMA              "font.gamma" // currently supported: 0.30..4.00, see crengine/src/lvfont/lvgammatbl.c
#define PROP_FONT_ANTIALIASING       "font.antialiasing.mode"
#define PROP_FONT_HINTING            "font.hinting.mode"
#define PROP_FONT_SHAPING            "font.shaping.mode"
#define PROP_FONT_KERNING_ENABLED    "font.kerning.enabled"
#define PROP_FONT_COLOR              "font.color.default"
#define PROP_FONT_FACE               "font.face.default"
#define PROP_FONT_BASE_WEIGHT        "font.face.base.weight" // replaces PROP_FONT_WEIGHT_EMBOLDEN ("font.face.weight.embolden")
#define PROP_BACKGROUND_COLOR        "background.color.default"
#define PROP_TXT_OPTION_PREFORMATTED "crengine.file.txt.preformatted"
#define PROP_FONT_SIZE               "crengine.font.size"
#define PROP_FALLBACK_FONT_FACES     "crengine.font.fallback.faces"
#define PROP_STATUS_FONT_COLOR       "crengine.page.header.font.color"
#define PROP_STATUS_FONT_FACE        "crengine.page.header.font.face"
#define PROP_STATUS_FONT_SIZE        "crengine.page.header.font.size"
#define PROP_PAGE_MARGIN_TOP         "crengine.page.margin.top"
#define PROP_PAGE_MARGIN_BOTTOM      "crengine.page.margin.bottom"
#define PROP_PAGE_MARGIN_LEFT        "crengine.page.margin.left"
#define PROP_PAGE_MARGIN_RIGHT       "crengine.page.margin.right"
#define PROP_PAGE_VIEW_MODE          "crengine.page.view.mode" // pages/scroll
#define PROP_INTERLINE_SPACE         "crengine.interline.space"
#define PROP_PARAGRAPH_SPACE         "crengine.paragraph.space" // at least, in percent of a line
#if CR_INTERNAL_PAGE_ORIENTATION == 1
#define PROP_ROTATE_ANGLE "window.rotate.angle"
#endif
#define PROP_EMBEDDED_STYLES      "crengine.doc.embedded.styles.enabled"
#define PROP_EMBEDDED_FONTS       "crengine.doc.embedded.fonts.enabled"
#define PROP_NONLINEAR_PAGEBREAK  "crengine.doc.nonlinear.pagebreak.force"
#define PROP_DISPLAY_INVERSE      "crengine.display.inverse"
#define PROP_STATUS_LINE          "window.status.line"
#define PROP_FOOTNOTES            "crengine.footnotes"
#define PROP_SHOW_TIME            "window.status.clock"
#define PROP_SHOW_TIME_12HOURS    "window.status.clock.12hours"
#define PROP_SHOW_TITLE           "window.status.title"
#define PROP_STATUS_CHAPTER_MARKS "crengine.page.header.chapter.marks"
#define PROP_SHOW_BATTERY         "window.status.battery"
#define PROP_SHOW_POS_PERCENT     "window.status.pos.percent"
#define PROP_SHOW_PAGE_COUNT      "window.status.pos.page.count"
#define PROP_SHOW_PAGE_NUMBER     "window.status.pos.page.number"
#define PROP_SHOW_BATTERY_PERCENT "window.status.battery.percent"
// What the status bar shows, see lvstatusbar.h: names of items, separated by commas.
// If none of the three is set, then the page header with the options above is used
#define PROP_STATUS_ITEMS_LEFT          "window.status.items.left"
#define PROP_STATUS_ITEMS_CENTER        "window.status.items.center"
#define PROP_STATUS_ITEMS_RIGHT         "window.status.items.right"
#define PROP_STATUS_PROGRESS_LINE       "window.status.progress.line"
#define PROP_STATUS_PROGRESS_RIBBON     "window.status.progress.ribbon"
#define PROP_STATUS_BESIDE_CAMERA       "window.status.beside.camera"
// The empty space above and below the text and how thick the line is, in percents of what is usual
#define PROP_STATUS_HEIGHT              "window.status.thickness"
#define PROP_STATUS_LINE_THICKNESS      "window.status.progress.thickness"
// In percents of the space between the margins of the page
#define PROP_STATUS_TEXT_WIDTH          "window.status.text.width"
#define PROP_STATUS_LINE_WIDTH          "window.status.progress.width"
#define PROP_STATUS_CHAPTER_LEFT_FORMAT "window.status.chapter.left.format" // "%d left"
#define PROP_LANDSCAPE_PAGES      "window.landscape.pages"

// Generic font families font faces
// For css_font_family_t enum (cssdef.h)
#define PROP_GENERIC_SERIF_FONT_FACE      "crengine.generic.serif.font.face"
#define PROP_GENERIC_SANS_SERIF_FONT_FACE "crengine.generic.sans-serif.font.face"
#define PROP_GENERIC_CURSIVE_FONT_FACE    "crengine.generic.cursive.font.face"
#define PROP_GENERIC_FANTASY_FONT_FACE    "crengine.generic.fantasy.font.face"
#define PROP_GENERIC_MONOSPACE_FONT_FACE  "crengine.generic.monospace.font.face"

// Obsolete hyph settings:
#define PROP_HYPHENATION_DICT_VALUE_NONE      "@none"
#define PROP_HYPHENATION_DICT_VALUE_ALGORITHM "@algorithm"
// Still used hyph settings:
#define PROP_HYPHENATION_DICT               "crengine.hyphenation.directory"
#define PROP_HYPHENATION_LEFT_HYPHEN_MIN    "crengine.hyphenation.left.hyphen.min"
#define PROP_HYPHENATION_RIGHT_HYPHEN_MIN   "crengine.hyphenation.right.hyphen.min"
#define PROP_HYPHENATION_TRUST_SOFT_HYPHENS "crengine.hyphenation.trust.soft.hyphens"
// New textlang typography settings:
#define PROP_TEXTLANG_MAIN_LANG              "crengine.textlang.main.lang"
#define PROP_TEXTLANG_EMBEDDED_LANGS_ENABLED "crengine.textlang.embedded.langs.enabled"
#define PROP_TEXTLANG_HYPHENATION_ENABLED    "crengine.textlang.hyphenation.enabled"
#define PROP_TEXTLANG_HYPH_SOFT_HYPHENS_ONLY "crengine.textlang.hyphenation.soft.hyphens.only"
#define PROP_TEXTLANG_HYPH_FORCE_ALGORITHMIC "crengine.textlang.hyphenation.force.algorithmic"

#define PROP_FLOATING_PUNCTUATION "crengine.style.floating.punctuation.enabled"
// At least two lines of a paragraph on each side of a page break, where the book doesn't say anything else
#define PROP_AVOID_SINGLE_LINES "crengine.style.avoid.single.lines.enabled"

#define PROP_FORMAT_SPACE_WIDTH_SCALE_PERCENT    "crengine.style.space.width.scale.percent"
#define PROP_FORMAT_MIN_SPACE_CONDENSING_PERCENT "crengine.style.space.condensing.percent"
// % of unused space on a line to trigger hyphenation, or addition of letter spacing for justification
#define PROP_FORMAT_UNUSED_SPACE_THRESHOLD_PERCENT "crengine.style.unused.space.threshold.percent"
// Max allowed added letter spacing (% of font size)
#define PROP_FORMAT_MAX_ADDED_LETTER_SPACING_PERCENT "crengine.style.max.added.letter.spacing.percent"

// default is 96 (1 css px = 1 screen px)
// use 0 for old crengine behaviour (no support for absolute units and 1css px = 1 screen px)
#define PROP_RENDER_DPI                   "crengine.render.dpi"
#define PROP_RENDER_SCALE_FONT_WITH_DPI   "crengine.render.scale.font.with.dpi"
#define PROP_RENDER_BLOCK_RENDERING_FLAGS "crengine.render.block.rendering.flags"
#define PROP_REQUESTED_DOM_VERSION        "crengine.render.requested_dom_version"

#define PROP_CACHE_VALIDATION_ENABLED            "crengine.cache.validation.enabled"
#define PROP_MIN_FILE_SIZE_TO_CACHE              "crengine.cache.filesize.min"
#define PROP_FORCED_MIN_FILE_SIZE_TO_CACHE       "crengine.cache.forced.filesize.min"
#define PROP_HIGHLIGHT_COMMENT_BOOKMARKS         "crengine.highlight.bookmarks"
#define PROP_HIGHLIGHT_SELECTION_COLOR           "crengine.highlight.selection.color"
#define PROP_HIGHLIGHT_BOOKMARK_COLOR_COMMENT    "crengine.highlight.bookmarks.color.comment"
#define PROP_HIGHLIGHT_BOOKMARK_COLOR_CORRECTION "crengine.highlight.bookmarks.color.correction"
// image scaling settings
// mode: 0=disabled, 1=integer scaling factors, 2=free scaling
// scale: 0=auto based on font size, 1=no zoom, 2=scale up to *2, 3=scale up to *3
#define PROP_IMG_SCALING_ZOOMIN_INLINE_MODE   "crengine.image.scaling.zoomin.inline.mode"
#define PROP_IMG_SCALING_ZOOMIN_INLINE_SCALE  "crengine.image.scaling.zoomin.inline.scale"
#define PROP_IMG_SCALING_ZOOMOUT_INLINE_MODE  "crengine.image.scaling.zoomout.inline.mode"
#define PROP_IMG_SCALING_ZOOMOUT_INLINE_SCALE "crengine.image.scaling.zoomout.inline.scale"
#define PROP_IMG_SCALING_ZOOMIN_BLOCK_MODE    "crengine.image.scaling.zoomin.block.mode"
#define PROP_IMG_SCALING_ZOOMIN_BLOCK_SCALE   "crengine.image.scaling.zoomin.block.scale"
#define PROP_IMG_SCALING_ZOOMOUT_BLOCK_MODE   "crengine.image.scaling.zoomout.block.mode"
#define PROP_IMG_SCALING_ZOOMOUT_BLOCK_SCALE  "crengine.image.scaling.zoomout.block.scale"

#endif // LVDOCVIEWPROPS_H
