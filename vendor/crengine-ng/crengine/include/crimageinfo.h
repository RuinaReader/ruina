/***************************************************************************
 *   crengine-ng                                                           *
 *   Copyright (C) 2025 Aleksey Chernov <valexlin@gmail.com>               *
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

#ifndef __CRIMAGEINFO_H_INCLUDED__
#define __CRIMAGEINFO_H_INCLUDED__

#include <lvstring.h>
#include <lvstream.h>

/// Describes an image found in a document during enumeration.
struct cr_image_info_t {
    lString32 refName;    ///< image reference (src path, xlink:href, blob name, etc.)
    int width;            ///< decoded width in pixels
    int height;           ///< decoded height in pixels
    LVStreamRef stream;   ///< raw image byte stream (for extraction)

    cr_image_info_t() : width(0), height(0) {}
};

#endif // __CRIMAGEINFO_H_INCLUDED__
