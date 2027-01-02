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

#ifndef __LVFASTHASH_H_INCLUDED__
#define __LVFASTHASH_H_INCLUDED__

#include <stddef.h>
#include <stdint.h>

/// SHA-256 with the instructions that most processors have for it. About ten times as fast as without them.
class LVFastSha256
{
    uint32_t m_state[8];
    uint8_t m_rest[64];
    size_t m_restSize;
    uint64_t m_total;
public:
    /// If not, this class can't be used
    static bool isSupported();

    LVFastSha256();
    void update(const uint8_t* data, size_t size);
    void finish(uint8_t digest[32]);
};

/// The same as crc32() of zlib, if the processor has an instruction for it
/// \return false if it has none
bool LVFastCrc32(uint32_t& crc, const uint8_t* data, size_t size);

#endif // __LVFASTHASH_H_INCLUDED__
