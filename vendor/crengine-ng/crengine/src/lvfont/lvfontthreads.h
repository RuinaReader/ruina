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

#ifndef __LV_FONTTHREADS_H_INCLUDED__
#define __LV_FONTTHREADS_H_INCLUDED__

#include <lvtypes.h>

/// While several threads lay out text, they measure it with the same fonts.
///
/// Fonts and everything else of the engine belong to the thread of the document. Between begin() and end() it may have
/// others that call LVFont::measureText() and ask for the metrics of fonts for which LVFont::prepareForThreads() was true.
/// What a font knows already is read without a lock. Everything that FreeType has to be asked for is under FONT_GUARD.
class LVFontThreads
{
public:
    /// Called by the thread of the document before it starts others, and after the last of them has ended
    static void begin();
    static void end();

    static bool isActive() {
        return s_isActive;
    }

    /// Called at the start of each of the others
    static void enter();

    /// Whether this is one of them. They must not change the number of references to a font, which is not atomic.
    static bool isOther();

    /// For one of them that needs something only the thread of the document can do, such as loading another font.
    /// What is measured after that is wrong, and must not be kept.
    static void giveUp();

    /// Whether this thread gave up
    static bool hasGivenUp();

    /// \return whether this thread gave up since it was asked for the last time
    static bool takeGivenUp();

private:
    static bool s_isActive;
};

#endif // __LV_FONTTHREADS_H_INCLUDED__
