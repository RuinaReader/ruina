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

#ifndef SCRIPT_HOST_UTF8_H
#define SCRIPT_HOST_UTF8_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

/** Whether it is UTF-8 without half surrogate pairs and needlessly long forms. */
bool utf8_is_valid(const uint8_t *bytes, size_t size);

/**
 * Decodes as browsers do: each longest beginning of a character that isn't one becomes one U+FFFD.
 *
 * @param target has room for as many units as there are bytes.
 * @return the number of units.
 */
size_t utf8_to_utf16(const uint8_t *bytes, size_t size, uint16_t *target);

#endif
