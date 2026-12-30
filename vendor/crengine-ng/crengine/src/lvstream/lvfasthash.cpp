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

#include "lvfasthash.h"

#include <string.h>

#if defined(__x86_64__) && (defined(__GNUC__) || defined(__clang__))
#define FASTHASH_X86 1
#include <cpuid.h>
#include <immintrin.h>
#elif defined(__aarch64__) && defined(__linux__) && (defined(__GNUC__) || defined(__clang__))
#define FASTHASH_ARM 1
#include <sys/auxv.h>
#include <arm_neon.h>
#include <arm_acle.h>
// Of asm/hwcap.h
#define FASTHASH_HWCAP_SHA2  (1 << 6)
#define FASTHASH_HWCAP_CRC32 (1 << 7)
#endif

#if FASTHASH_X86 == 1 || FASTHASH_ARM == 1
static const uint32_t K[64] = {
    0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
    0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
    0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
    0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
};
#endif

#if FASTHASH_X86 == 1

__attribute__((target("sha,sse4.1")))
static void processBlocks(uint32_t state[8], const uint8_t* data, size_t count) {
    const __m128i swap = _mm_set_epi64x(0x0c0d0e0f08090a0bLL, 0x0405060700010203LL);
    __m128i tmp = _mm_shuffle_epi32(_mm_loadu_si128((const __m128i*)&state[0]), 0xB1); // CDAB
    __m128i s1 = _mm_shuffle_epi32(_mm_loadu_si128((const __m128i*)&state[4]), 0x1B);  // EFGH
    __m128i s0 = _mm_alignr_epi8(tmp, s1, 8);                                          // ABEF
    s1 = _mm_blend_epi16(s1, tmp, 0xF0);                                               // CDGH
    for (; count > 0; count--, data += 64) {
        const __m128i before0 = s0, before1 = s1;
        __m128i w[4];
        for (int i = 0; i < 4; i++)
            w[i] = _mm_shuffle_epi8(_mm_loadu_si128((const __m128i*)(data + 16 * i)), swap);
        for (int i = 0; i < 16; i++) {
            __m128i now = w[i & 3];
            if (i >= 4) {
                // The next four words out of the last sixteen
                const __m128i w1 = w[(i + 1) & 3], w2 = w[(i + 2) & 3], w3 = w[(i + 3) & 3];
                now = _mm_add_epi32(_mm_sha256msg1_epu32(now, w1), _mm_alignr_epi8(w3, w2, 4));
                now = _mm_sha256msg2_epu32(now, w3);
                w[i & 3] = now;
            }
            const __m128i sum = _mm_add_epi32(now, _mm_loadu_si128((const __m128i*)&K[4 * i]));
            s1 = _mm_sha256rnds2_epu32(s1, s0, sum);
            s0 = _mm_sha256rnds2_epu32(s0, s1, _mm_shuffle_epi32(sum, 0x0E));
        }
        s0 = _mm_add_epi32(s0, before0);
        s1 = _mm_add_epi32(s1, before1);
    }
    tmp = _mm_shuffle_epi32(s0, 0x1B); // FEBA
    s1 = _mm_shuffle_epi32(s1, 0xB1);  // DCHG
    _mm_storeu_si128((__m128i*)&state[0], _mm_blend_epi16(tmp, s1, 0xF0));
    _mm_storeu_si128((__m128i*)&state[4], _mm_alignr_epi8(s1, tmp, 8));
}

static bool findSha() {
    unsigned a, b, c, d;
    if (!__get_cpuid(1, &a, &b, &c, &d) || !(c & (1u << 19)) || !(c & (1u << 9))) // SSE4.1, SSSE3
        return false;
    return __get_cpuid_count(7, 0, &a, &b, &c, &d) && (b & (1u << 29));
}

#elif FASTHASH_ARM == 1

#if defined(__clang__)
#define TARGET_SHA __attribute__((target("sha2")))
#define TARGET_CRC __attribute__((target("crc")))
#else
#define TARGET_SHA __attribute__((target("+crypto")))
#define TARGET_CRC __attribute__((target("+crc")))
#endif

TARGET_SHA static void processBlocks(uint32_t state[8], const uint8_t* data, size_t count) {
    uint32x4_t s0 = vld1q_u32(&state[0]), s1 = vld1q_u32(&state[4]);
    for (; count > 0; count--, data += 64) {
        const uint32x4_t before0 = s0, before1 = s1;
        uint32x4_t w[4];
        for (int i = 0; i < 4; i++)
            w[i] = vreinterpretq_u32_u8(vrev32q_u8(vld1q_u8(data + 16 * i)));
        for (int i = 0; i < 16; i++) {
            uint32x4_t now = w[i & 3];
            if (i >= 4) {
                // The next four words out of the last sixteen
                now = vsha256su1q_u32(vsha256su0q_u32(now, w[(i + 1) & 3]), w[(i + 2) & 3], w[(i + 3) & 3]);
                w[i & 3] = now;
            }
            const uint32x4_t sum = vaddq_u32(now, vld1q_u32(&K[4 * i]));
            const uint32x4_t old = s0;
            s0 = vsha256hq_u32(s0, s1, sum);
            s1 = vsha256h2q_u32(s1, old, sum);
        }
        s0 = vaddq_u32(s0, before0);
        s1 = vaddq_u32(s1, before1);
    }
    vst1q_u32(&state[0], s0);
    vst1q_u32(&state[4], s1);
}

TARGET_CRC static uint32_t crcOf(uint32_t crc, const uint8_t* data, size_t size) {
    for (; size >= 8; size -= 8, data += 8) {
        uint64_t v;
        memcpy(&v, data, 8);
        crc = __crc32d(crc, v);
    }
    for (; size > 0; size--, data++)
        crc = __crc32b(crc, *data);
    return crc;
}

static bool findSha() {
    return (getauxval(AT_HWCAP) & FASTHASH_HWCAP_SHA2) != 0;
}

#else

static void processBlocks(uint32_t*, const uint8_t*, size_t) { }

static bool findSha() {
    return false;
}

#endif

bool LVFastSha256::isSupported() {
    static const bool res = findSha();
    return res;
}

LVFastSha256::LVFastSha256()
        : m_restSize(0)
        , m_total(0) {
    static const uint32_t start[8] = { 0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19 };
    memcpy(m_state, start, sizeof(start));
}

void LVFastSha256::update(const uint8_t* data, size_t size) {
    m_total += size;
    if (m_restSize > 0) {
        size_t part = sizeof(m_rest) - m_restSize;
        if (part > size)
            part = size;
        memcpy(m_rest + m_restSize, data, part);
        m_restSize += part;
        data += part;
        size -= part;
        if (m_restSize < sizeof(m_rest))
            return;
        processBlocks(m_state, m_rest, 1);
        m_restSize = 0;
    }
    if (size >= 64)
        processBlocks(m_state, data, size / 64);
    m_restSize = size % 64;
    memcpy(m_rest, data + size - m_restSize, m_restSize);
}

void LVFastSha256::finish(uint8_t digest[32]) {
    uint8_t end[128] = {};
    memcpy(end, m_rest, m_restSize);
    end[m_restSize] = 0x80;
    const size_t size = m_restSize < 56 ? 64 : 128;
    const uint64_t bits = m_total * 8;
    for (int i = 0; i < 8; i++)
        end[size - 1 - i] = (uint8_t)(bits >> (8 * i));
    processBlocks(m_state, end, size / 64);
    for (int i = 0; i < 32; i++)
        digest[i] = (uint8_t)(m_state[i / 4] >> (24 - 8 * (i % 4)));
}

bool LVFastCrc32(uint32_t& crc, const uint8_t* data, size_t size) {
#if FASTHASH_ARM == 1
    static const bool isSupported = (getauxval(AT_HWCAP) & FASTHASH_HWCAP_CRC32) != 0;
    if (isSupported) {
        crc = ~crcOf(~crc, data, size);
        return true;
    }
#else
    (void)crc;
    (void)data;
    (void)size;
#endif
    return false;
}
