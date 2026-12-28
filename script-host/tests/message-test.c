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

/*
 * The reader and the writer of messages, built with the address and undefined-behaviour sanitizers: first the rules one by
 * one, then many damaged messages. Any wrong access to memory ends the program with an error.
 */
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "message.h"
#include "utf8.h"

static int failures;

#define CHECK(condition) do { \
    if (!(condition)) { \
        failures++; \
        fprintf(stderr, "line %d: %s\n", __LINE__, #condition); \
    } \
} while (0)

/** Puts the bytes into a file that has no name and reads one message from it. */
static ReadResult read_bytes(const void *bytes, size_t size, Message **message) {
    FILE *file = tmpfile();
    if (!file) abort();
    if (size && fwrite(bytes, 1, size, file) != size) abort();
    fflush(file);
    lseek(fileno(file), 0, SEEK_SET);
    ReadResult result = message_read(fileno(file), message);
    fclose(file);
    CHECK((result == READ_DONE) == (*message != NULL));
    return result;
}

#define READ(literal) read_bytes(literal, sizeof(literal) - 1, &message)

static void test_reader(void) {
    Message *message;
    CHECK(READ("E\1\0\0\1\2\0\0\0\3a\0b") == READ_DONE);
    CHECK(message->type == 'E' && message->id == 258 && message->count == 1 && message->sizes[0] == 3);
    CHECK(!memcmp(message->fields[0], "a\0b", 4) && message_size(message) == 3);
    free(message);
    CHECK(READ("L\4\0\0\0\0\0\0\0\1\0\0\0\0\0\0\0\2\0\0\0\1abcd") == READ_DONE);
    CHECK(!strcmp(message->fields[0], "a") && !strcmp(message->fields[1], "") && !strcmp(message->fields[2], "bc") && !strcmp(message->fields[3], "d"));
    free(message);

    // It ends in the middle
    CHECK(READ("") == READ_END);
    CHECK(READ("E\1\0") == READ_END);
    CHECK(READ("E\1\0\0\0\0\0\0") == READ_END);
    CHECK(READ("E\1\0\0\0\0\0\0\0\2a") == READ_END);
    // Lies
    CHECK(READ("C\4\0\0\0\0") == READ_BAD);
    CHECK(READ("\0\0\0\0\0\0") == READ_BAD);
    CHECK(READ("E\2\0\0\0\0\0\0\0\0\0\0\0\0") == READ_BAD);
    CHECK(READ("E\xff\0\0\0\0") == READ_BAD);
    CHECK(READ("L\0\0\0\0\0") == READ_BAD);
    // Too long, alone and together, also where the sum doesn't fit into 32 bits
    CHECK(READ("E\1\0\0\0\0\2\0\0\1") == READ_BAD);
    CHECK(READ("E\1\0\0\0\0\xff\xff\xff\xff") == READ_BAD);
    CHECK(READ("L\4\0\0\0\0\1\0\0\0\1\0\0\0\0\0\0\1\0\0\0\0") == READ_BAD);
    CHECK(READ("L\4\0\0\0\0\x80\0\0\0\x80\0\0\0\0\0\0\0\0\0\0\0") == READ_BAD);
    // The longest one may come, but here it doesn't
    CHECK(READ("E\1\0\0\0\0\2\0\0\0") == READ_END);
    // Not UTF-8: half of a pair, a needlessly long form, too high, cut off, a lone second byte
    CHECK(READ("E\1\0\0\0\0\0\0\0\3\xed\xa0\x80") == READ_BAD);
    CHECK(READ("E\1\0\0\0\0\0\0\0\2\xc0\x80") == READ_BAD);
    CHECK(READ("E\1\0\0\0\0\0\0\0\4\xf4\x90\x80\x80") == READ_BAD);
    CHECK(READ("E\1\0\0\0\0\0\0\0\2\xe2\x82") == READ_BAD);
    CHECK(READ("L\4\0\0\0\0\0\0\0\2\0\0\0\2\0\0\0\0\0\0\0\0\xc3\xa4\xa4x") == READ_BAD);
}

static void check_written(const char *text, size_t size, const char *expected) {
    FILE *file = tmpfile();
    if (!file) abort();
    Text fields[] = {{text, size}};
    CHECK(message_write(fileno(file), 'P', 0x01020304, 1, fields));
    lseek(fileno(file), 0, SEEK_SET);
    char bytes[64];
    ssize_t got = read(fileno(file), bytes, sizeof bytes);
    fclose(file);
    CHECK(got == (ssize_t) (10 + size) && !memcmp(bytes, "P\1\1\2\3\4\0\0\0", 9) && bytes[9] == (char) size);
    CHECK(got == (ssize_t) (10 + size) && !memcmp(bytes + 10, expected, size));
}

static void test_writer(void) {
    check_written("", 0, "");
    check_written("a\0b", 3, "a\0b");
    check_written("\xed\x9f\xbf\xee\x80\x80", 6, "\xed\x9f\xbf\xee\x80\x80");
    check_written("a\xed\xa0\xbd\xed\xb8\x80z", 8, "a\xef\xbf\xbd\xef\xbf\xbdz");
    check_written("\xed\xa0", 2, "\xed\xa0");
    int full = open("/dev/full", O_WRONLY);
    CHECK(!message_write(full, 'P', 0, 0, NULL));
    close(full);
}

static uint32_t next_random(void) {
    static uint32_t state = 2463534242u;
    state ^= state << 13;
    state ^= state >> 17;
    state ^= state << 5;
    return state;
}

/** The two readers of UTF-8 have to agree on what is valid, and nobody may read past the end. */
static void check_text(const uint8_t *bytes, size_t size) {
    uint8_t *copy = malloc(size ? size : 1);
    uint16_t *units = malloc((size ? size : 1) * sizeof *units);
    if (!copy || !units) abort();
    memcpy(copy, bytes, size);
    size_t length = utf8_to_utf16(copy, size, units);
    CHECK(length <= size);
    bool has_mark = false;
    for (size_t i = 0; i < length; i++) has_mark |= units[i] == 0xfffd;
    if (!utf8_is_valid(copy, size)) CHECK(has_mark);
    free(copy);
    free(units);
}

static void test_damaged(int rounds) {
    static const char *const seeds[] = {"E\1\0\0\0\7\0\0\0\5hello", "L\4\0\0\0\0\0\0\0\2\0\0\0\3\0\0\0\2\0\0\0\4enrun{}main", "A\1\0\0\0\1\0\0\0\6\xe2\x82\xac\xc3\xa4!"};
    static const size_t sizes[] = {15, 33, 16};
    int counts[4] = {0};
    for (int round = 0; round < rounds; round++) {
        uint8_t bytes[80];
        uint32_t seed = next_random() % 3;
        size_t size = sizes[seed];
        memcpy(bytes, seeds[seed], size);
        for (uint32_t change = next_random() % 4; change > 0; change--) {
            uint32_t at = next_random() % (uint32_t) size;
            switch (next_random() % 3) {
                case 0: bytes[at] = (uint8_t) next_random(); break;
                case 1: bytes[at] ^= (uint8_t) (1u << next_random() % 8); break;
                default: size = at ? at : 1;
            }
        }
        Message *message;
        counts[read_bytes(bytes, size, &message)]++;
        if (message) {
            for (int i = 0; i < message->count; i++) CHECK(message->fields[i][message->sizes[i]] == 0);
        }
        free(message);
        check_text(bytes, size);
    }
    // Otherwise it hasn't tried much
    CHECK(counts[READ_DONE] && counts[READ_END] && counts[READ_BAD]);
}

int main(void) {
    test_reader();
    test_writer();
    test_damaged(30000);
    if (failures) return 1;
    puts("ok");
    return 0;
}
