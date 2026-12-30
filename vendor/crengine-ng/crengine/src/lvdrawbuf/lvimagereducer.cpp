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

#include "lvimagereducer.h"

#include <algorithm>

LVImageReducer::LVImageReducer(int src_dx, int src_dy, int dst_dx, int dst_dy)
        : m_src_dy(src_dy)
        , m_dst_dx(dst_dx)
        , m_dst_dy(dst_dy)
        , m_y(0)
        , m_lineY(-1)
        , m_nextSrc(0)
        , m_isRestLeft(false)
        , m_rest(0)
        , m_sum(0)
        , m_perPixel((float)dst_dx / src_dx)
        , m_columns(src_dx)
        , m_reduced((dst_dx + 1) * (size_t)4)
        , m_all(dst_dx * (size_t)4)
        , m_line(dst_dx) {
    for (int x = 0; x < src_dx; x++) {
        // In parts of 1/src_dx, so that nothing is rounded
        const lInt64 from = (lInt64)x * dst_dx;
        const lInt64 to = from + dst_dx;
        const int column = (int)(from / src_dx);
        const lInt64 end = (lInt64)(column + 1) * src_dx;
        m_columns[x].x = column;
        m_columns[x].share = to <= end ? 1.0f : (float)(end - from) / dst_dx;
    }
}

bool LVImageReducer::add(int y, const lUInt32* data) {
    if (m_isRestLeft) {
        m_isRestLeft = false;
        if (m_rest > 0)
            addPart(m_rest);
        return false;
    }
    if (y < m_nextSrc || y >= m_src_dy || m_y >= m_dst_dy)
        return false;
    m_nextSrc = y + 1;
    std::fill(m_reduced.begin(), m_reduced.end(), 0.0f);
    float* const reduced = m_reduced.data();
    const size_t count = m_columns.size();
    for (size_t x = 0; x < count; x++) {
        const lUInt32 cl = data[x];
        const float opacity = (float)(255 - (cl >> 24));
        if (opacity == 0)
            continue;
        // What can't be seen has a colour too, and that must not be mixed with the others
        const float weight = opacity * (1.0f / 255);
        const float b = (cl & 0xFF) * weight;
        const float g = ((cl >> 8) & 0xFF) * weight;
        const float r = ((cl >> 16) & 0xFF) * weight;
        const Column& column = m_columns[x];
        float* to = reduced + column.x * (size_t)4;
        const float share = column.share;
        to[0] += b * share;
        to[1] += g * share;
        to[2] += r * share;
        to[3] += opacity * share;
        if (share < 1) {
            const float rest = 1 - share;
            to[4] += b * rest;
            to[5] += g * rest;
            to[6] += r * rest;
            to[7] += opacity * rest;
        }
    }
    const lInt64 from = (lInt64)y * m_dst_dy;
    const lInt64 to = from + m_dst_dy;
    const lInt64 end = (lInt64)(m_y + 1) * m_src_dy;
    if (to < end) {
        addPart((float)m_dst_dy);
        return false;
    }
    addPart((float)(end - from));
    m_rest = (float)(to - end);
    m_isRestLeft = true;
    complete();
    return true;
}

bool LVImageReducer::finish() {
    if (m_sum <= 0 || m_y >= m_dst_dy)
        return false;
    complete();
    return true;
}

void LVImageReducer::addPart(float share) {
    const size_t count = m_all.size();
    const float* from = m_reduced.data();
    float* to = m_all.data();
    for (size_t i = 0; i < count; i++)
        to[i] += from[i] * share;
    m_sum += share;
}

void LVImageReducer::complete() {
    const float part = m_perPixel / m_sum;
    const float* from = m_all.data();
    for (int x = 0; x < m_dst_dx; x++, from += 4) {
        const float opacity = std::min(from[3] * part, 255.0f);
        const lUInt32 alpha = 255 - (lUInt32)(opacity + 0.5f);
        if (alpha == 255) {
            m_line[x] = 0xFF000000;
            continue;
        }
        const float scale = part * 255 / opacity;
        const lUInt32 b = (lUInt32)std::min(from[0] * scale + 0.5f, 255.0f);
        const lUInt32 g = (lUInt32)std::min(from[1] * scale + 0.5f, 255.0f);
        const lUInt32 r = (lUInt32)std::min(from[2] * scale + 0.5f, 255.0f);
        m_line[x] = (alpha << 24) | (r << 16) | (g << 8) | b;
    }
    std::fill(m_all.begin(), m_all.end(), 0.0f);
    m_sum = 0;
    m_lineY = m_y++;
}
