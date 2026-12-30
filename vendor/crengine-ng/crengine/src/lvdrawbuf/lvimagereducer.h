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

#ifndef __LVIMAGEREDUCER_H_INCLUDED__
#define __LVIMAGEREDUCER_H_INCLUDED__

#include <lvtypes.h>

#include <vector>

/**
 * Makes a picture smaller: each pixel of the result is the average of all pixels that it takes the place of.
 *
 * It gets the lines one after another and only keeps one line of the result, so the picture can be of any size.
 * Pixels are 0xAARRGGBB as decoders give them: with an alpha of 0 they are opaque.
 */
class LVImageReducer
{
public:
    /// neither side of the result may be longer than that of the picture
    LVImageReducer(int src_dx, int src_dy, int dst_dx, int dst_dy);

    /// the lines have to come in their order. Returns whether a line of the result is complete; ask again until it isn't
    bool add(int y, const lUInt32* data);

    /// what is there of the last line, if the picture has ended early. False if there is nothing
    bool finish();

    /// the line that is complete, and its place in the result
    const lUInt32* line() const {
        return m_line.data();
    }
    int lineY() const {
        return m_lineY;
    }
private:
    void addPart(float share);
    void complete();

    struct Column
    {
        int x;
        float share; // of the pixel that belongs to this column, the rest to the next one
    };
    int m_src_dy;
    int m_dst_dx;
    int m_dst_dy;
    int m_y;       // the line of the result that is being filled
    int m_lineY;   // the one that was completed last
    int m_nextSrc; // the line that comes next
    bool m_isRestLeft;
    float m_rest; // of the last line that belongs to the next one of the result
    float m_sum;  // of all shares of lines so far
    float m_perPixel;
    std::vector<Column> m_columns;
    std::vector<float> m_reduced; // the last line, four values for each pixel of the result
    std::vector<float> m_all;
    std::vector<lUInt32> m_line;
};

#endif // __LVIMAGEREDUCER_H_INCLUDED__
