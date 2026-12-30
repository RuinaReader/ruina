/***************************************************************************
 *   crengine-ng                                                           *
 *   Copyright (C) 2009,2013,2014 Vadim Lopatin <coolreader.org@gmail.com> *
 *   Copyright (C) 2022 Aleksey Chernov <valexlin@gmail.com>               *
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

#include <lvstream.h>
#include <crlog.h>

#include "lvdefstreambuffer.h"
#include "lvfasthash.h"

#if (USE_SHASUM == 1)
extern "C" {
#include <sha.h>
}
#endif

#define CRC_BUF_SIZE 16384

#if (USE_SHASUM == 1)
static lString8 hexOf(const uint8_t* digest, int size) {
    static const char digits[] = "0123456789abcdef";
    lString8 res;
    res.reserve(size * 2);
    for (int i = 0; i < size; i++) {
        res.append(1, digits[digest[i] >> 4]);
        res.append(1, digits[digest[i] & 15]);
    }
    return res;
}

/// With the instructions of the processor for it
static bool fastSha256(LVStream* stream, lString8& dst) {
    const lvpos_t savepos = stream->GetPos();
    const lvsize_t size = stream->GetSize();
    LVFastSha256 sha256;
    LVArray<lUInt8> buf(CRC_BUF_SIZE * 16, 0);
    stream->SetPos(0);
    lvsize_t done = 0;
    while (done < size) {
        lvsize_t bytesRead = 0;
        if (stream->Read(buf.ptr(), buf.length(), &bytesRead) != LVERR_OK || bytesRead == 0)
            break;
        sha256.update(buf.ptr(), bytesRead);
        done += bytesRead;
    }
    stream->SetPos(savepos);
    if (done != size)
        return false;
    uint8_t digest[SHA256HashSize];
    sha256.finish(digest);
    dst = hexOf(digest, SHA256HashSize);
    return true;
}
#endif

/// Get read buffer - default implementation, with RAM buffer
LVStreamBufferRef LVStream::GetReadBuffer(lvpos_t pos, lvpos_t size) {
    LVStreamBufferRef res;
    res = LVDefStreamBuffer::create(LVStreamRef(this), pos, size, true);
    return res;
}

/// Get read/write buffer - default implementation, with RAM buffer
LVStreamBufferRef LVStream::GetWriteBuffer(lvpos_t pos, lvpos_t size) {
    LVStreamBufferRef res;
    res = LVDefStreamBuffer::create(LVStreamRef(this), pos, size, false);
    return res;
}

/// calculate crc32 code for stream, if possible
lverror_t LVStream::getcrc32(lUInt32& dst) {
    dst = 0;
    if (GetMode() == LVOM_READ || GetMode() == LVOM_APPEND) {
        CRLog::debug("LVStream: start to calc CRC32");
        lvpos_t savepos = GetPos();
        lvsize_t size = GetSize();
        lUInt8 buf[CRC_BUF_SIZE];
        SetPos(0);
        lvsize_t bytesRead = 0;
        for (lvpos_t pos = 0; pos < size; pos += CRC_BUF_SIZE) {
            lvsize_t sz = size - pos;
            if (sz > CRC_BUF_SIZE)
                sz = CRC_BUF_SIZE;
            Read(buf, sz, &bytesRead);
            if (bytesRead != sz) {
                SetPos(savepos);
                return LVERR_FAIL;
            }
            dst = lStr_crc32(dst, buf, sz);
        }
        SetPos(savepos);
        CRLog::debug("LVStream: done of CRC32 calculation");
        return LVERR_OK;
    } else {
        // not supported
        return LVERR_NOTIMPL;
    }
}

/// calculate sha256 hash for stream, if possible
lverror_t LVStream::getsha256(lString8& dst) {
#if (USE_SHASUM == 1)
    dst = lString8::empty_str;
    if (GetMode() == LVOM_READ || GetMode() == LVOM_APPEND) {
        CRLog::debug("LVStream: start to calc SHA256...");
        if (LVFastSha256::isSupported())
            return fastSha256(this, dst) ? LVERR_OK : LVERR_FAIL;
        lverror_t res = LVERR_FAIL;
        SHA256Context sha256;
        uint8_t digest[SHA256HashSize] = {};
        // Init hash
        int sharet = SHA256Reset(&sha256);
        if (shaSuccess == sharet) {
            lvpos_t savepos = GetPos();
            lvsize_t size = GetSize();
            lUInt8 buf[CRC_BUF_SIZE];
            SetPos(0);
            lvsize_t bytesRead = 0;
            lverror_t ret = LVERR_OK;
            bool failed = false;
            lvpos_t pos = 0;
            while (pos < size) {
                ret = Read(buf, CRC_BUF_SIZE, &bytesRead);
                if (LVERR_OK != ret) {
                    failed = true;
                    break;
                }
                // Update hash
                sharet = SHA256Input(&sha256, buf, bytesRead);
                if (shaSuccess != sharet) {
                    failed = true;
                    break;
                }
                pos += bytesRead;
                if (bytesRead < CRC_BUF_SIZE)
                    break;
            }
            SetPos(savepos);
            if (!failed) {
                // Format resulting hash to string
                sharet = SHA256Result(&sha256, digest);
                if (shaSuccess == sharet) {
                    dst = hexOf(digest, SHA256HashSize);
                    res = LVERR_OK;
                }
            }
        }
        if (LVERR_OK == res)
            CRLog::debug("LVStream: successful calculation of SHA256");
        else
            CRLog::debug("LVStream: failed to calculate SHA256");
        return res;
    } else {
        // not supported
        return LVERR_NOTIMPL;
    }
#else
    return LVERR_NOTIMPL;
#endif
}
