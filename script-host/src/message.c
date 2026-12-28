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

#include "message.h"

#include <errno.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "utf8.h"

static int fields_of(uint8_t type) {
    switch (type) {
        case MESSAGE_LOAD: return 4;
        case MESSAGE_EVALUATE: return 1;
        case MESSAGE_ANSWER: return 1;
        default: return -1;
    }
}

static bool read_all(int file, void *target, size_t size) {
    char *at = target;
    while (size) {
        ssize_t got = read(file, at, size);
        if (got < 0 && errno == EINTR) continue;
        if (got <= 0) return false;
        at += got;
        size -= (size_t) got;
    }
    return true;
}

static bool write_all(int file, const void *source, size_t size) {
    const char *at = source;
    while (size) {
        ssize_t done = write(file, at, size);
        if (done < 0 && errno == EINTR) continue;
        if (done <= 0) return false;
        at += done;
        size -= (size_t) done;
    }
    return true;
}

static uint32_t number_at(const uint8_t *at) {
    return (uint32_t) at[0] << 24 | (uint32_t) at[1] << 16 | (uint32_t) at[2] << 8 | at[3];
}

static void put_number(uint8_t *at, uint32_t number) {
    at[0] = (uint8_t) (number >> 24);
    at[1] = (uint8_t) (number >> 16);
    at[2] = (uint8_t) (number >> 8);
    at[3] = (uint8_t) number;
}

ReadResult message_read(int file, Message **result) {
    uint8_t head[6], lengths[4 * MAX_FIELDS];
    *result = NULL;
    if (!read_all(file, head, sizeof head)) return READ_END;
    int count = fields_of(head[0]);
    // Checked before anything that depends on it is read
    if (count < 0 || head[1] != count) return READ_BAD;
    if (!read_all(file, lengths, 4 * (size_t) count)) return READ_END;
    uint64_t total = 0;
    for (int i = 0; i < count; i++) total += number_at(lengths + 4 * i);
    if (total > MAX_MESSAGE_BYTES) return READ_BAD;

    Message *message = malloc(sizeof *message + (size_t) total + (size_t) count);
    if (!message) return READ_NO_MEMORY;
    memset(message, 0, sizeof *message);
    message->type = head[0];
    message->count = (uint8_t) count;
    message->id = number_at(head + 2);
    char *at = (char *) (message + 1);
    for (int i = 0; i < count; i++) {
        uint32_t size = number_at(lengths + 4 * i);
        message->sizes[i] = size;
        message->fields[i] = at;
        if (!read_all(file, at, size)) {
            free(message);
            return READ_END;
        }
        if (!utf8_is_valid((const uint8_t *) at, size)) {
            free(message);
            return READ_BAD;
        }
        at[size] = 0;
        at += size + 1;
    }
    *result = message;
    return READ_DONE;
}

size_t message_size(const Message *message) {
    size_t size = 0;
    for (int i = 0; i < message->count; i++) size += message->sizes[i];
    return size;
}

/** The engine writes half of a surrogate pair as three bytes from ED A0 80 to ED BF BF, as many as U+FFFD has. */
static bool write_text(int file, Text text) {
    const char *at = text.bytes, *end = at + text.size;
    for (const char *from = at;;) {
        const char *found = from < end ? memchr(from, 0xed, (size_t) (end - from)) : NULL;
        if (!found || end - found < 3) return write_all(file, at, (size_t) (end - at));
        if ((uint8_t) found[1] < 0xa0) {
            from = found + 3;
            continue;
        }
        if (!write_all(file, at, (size_t) (found - at)) || !write_all(file, "\xef\xbf\xbd", 3)) return false;
        at = from = found + 3;
    }
}

bool message_write(int file, char type, uint32_t id, int count, const Text *fields) {
    uint8_t head[6 + 4 * MAX_FIELDS];
    head[0] = (uint8_t) type;
    head[1] = (uint8_t) count;
    put_number(head + 2, id);
    for (int i = 0; i < count; i++) put_number(head + 6 + 4 * i, (uint32_t) fields[i].size);
    if (!write_all(file, head, 6 + 4 * (size_t) count)) return false;
    for (int i = 0; i < count; i++) {
        if (!write_text(file, fields[i])) return false;
    }
    return true;
}
