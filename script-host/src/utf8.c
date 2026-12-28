/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

#include "utf8.h"

/**
 * Reads one character.
 *
 * @param used how many bytes belong to it, or to what should have been one. At least 1.
 * @return -1 if it is none.
 */
static int32_t next_character(const uint8_t *bytes, size_t size, size_t *used) {
    uint8_t first = bytes[0], low = 0x80, high = 0xbf;
    int32_t character;
    size_t length;
    *used = 1;
    if (first < 0x80) return first;
    if (first >= 0xc2 && first <= 0xdf) {
        length = 2;
        character = first & 0x1f;
    } else if (first >= 0xe0 && first <= 0xef) {
        length = 3;
        character = first & 0x0f;
        if (first == 0xe0) low = 0xa0;
        if (first == 0xed) high = 0x9f;
    } else if (first >= 0xf0 && first <= 0xf4) {
        length = 4;
        character = first & 0x07;
        if (first == 0xf0) low = 0x90;
        if (first == 0xf4) high = 0x8f;
    } else {
        return -1;
    }
    for (size_t i = 1; i < length; i++) {
        if (i >= size || bytes[i] < low || bytes[i] > high) return -1;
        character = character << 6 | (bytes[i] & 0x3f);
        low = 0x80;
        high = 0xbf;
        *used = i + 1;
    }
    return character;
}

bool utf8_is_valid(const uint8_t *bytes, size_t size) {
    for (size_t i = 0, used; i < size; i += used) {
        if (next_character(bytes + i, size - i, &used) < 0) return false;
    }
    return true;
}

size_t utf8_to_utf16(const uint8_t *bytes, size_t size, uint16_t *target) {
    size_t length = 0;
    for (size_t i = 0, used; i < size; i += used) {
        int32_t character = next_character(bytes + i, size - i, &used);
        if (character < 0) {
            target[length++] = 0xfffd;
        } else if (character < 0x10000) {
            target[length++] = (uint16_t) character;
        } else {
            target[length++] = (uint16_t) (0xd800 + ((character - 0x10000) >> 10));
            target[length++] = (uint16_t) (0xdc00 + (character & 0x3ff));
        }
    }
    return length;
}
