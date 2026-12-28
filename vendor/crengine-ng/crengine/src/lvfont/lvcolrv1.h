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
 * \file lvcolrv1.h
 * \brief draws color glyphs of the format COLR version 1, which FreeType only describes
 */

#ifndef __LV_COLRV1_H_INCLUDED__
#define __LV_COLRV1_H_INCLUDED__

#include "lvfontglyphcache.h"

#if (USE_FREETYPE == 1) && (USE_HARFBUZZ == 1)

#include <ft2build.h>
#include FT_FREETYPE_H
#include <hb.h>

/**
 * @brief Draw a glyph if it is of the format COLR version 1.
 * @param face font with its size set
 * @param hb_font of this face, made by hb_ft_font_create()
 * @param glyph index in the font
 * @param local_cache cache that the new item will belong to
 * @param key of the item in this cache
 * @param advance of the glyph in pixels, is only passed on
 * @return the picture with premultiplied colors (BGRA), not yet in the cache. NULL if the glyph
 *         is of another format, is damaged, or takes too long; then draw it as any other.
 * @note overwrites the glyph slot of the face
 */
LVFontGlyphCacheItem* LVDrawColrV1Glyph(FT_Face face, hb_font_t* hb_font, FT_UInt glyph,
                                        LVFontLocalGlyphCache* local_cache, LVFontGlyphCacheKeyType key, lUInt16 advance);

#endif // (USE_FREETYPE == 1) && (USE_HARFBUZZ == 1)

#endif // __LV_COLRV1_H_INCLUDED__
