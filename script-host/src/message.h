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
 * The messages between the app and the host, see PROTOCOL.md. Both directions are hostile: a script that has broken out of
 * the engine writes what it wants, and the host trusts the app no more than it needs to.
 */
#ifndef SCRIPT_HOST_MESSAGE_H
#define SCRIPT_HOST_MESSAGE_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define PROTOCOL_VERSION 1
#define MAX_MESSAGE_BYTES (32u << 20)
#define MAX_FIELDS 4

// From the app
#define MESSAGE_LOAD 'L'
#define MESSAGE_EVALUATE 'E'
#define MESSAGE_ANSWER 'A'
// To the app
#define MESSAGE_HELLO 'H'
#define MESSAGE_REFUSED 'X'
#define MESSAGE_CALL 'C'
#define MESSAGE_RESULT 'R'
#define MESSAGE_PROBLEM 'P'

typedef struct {
    const char *bytes;
    size_t size;
} Text;

typedef struct Message {
    struct Message *next;
    uint32_t id;
    uint8_t type;
    uint8_t count;
    uint32_t sizes[MAX_FIELDS];
    /** Valid UTF-8 with a zero after the end. It can have zeros inside. Lies in the same block as the message. */
    char *fields[MAX_FIELDS];
} Message;

typedef enum {
    READ_DONE,
    /** The other side is gone, also in the middle of a message. */
    READ_END,
    /** It breaks the rules of the protocol. */
    READ_BAD,
    READ_NO_MEMORY
} ReadResult;

/** Waits for a message to the host. The caller frees it with free(). */
ReadResult message_read(int file, Message **message);

/** How many bytes the fields of a message have. */
size_t message_size(const Message *message);

/** Texts are UTF-8, but half surrogate pairs, which JavaScript allows, are written as U+FFFD. @return false if nobody reads. */
bool message_write(int file, char type, uint32_t id, int count, const Text *fields);

#endif
