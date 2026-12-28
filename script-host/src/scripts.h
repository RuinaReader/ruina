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

/* The files in js and vendor that are built into the program. */
#ifndef SCRIPT_HOST_SCRIPTS_H
#define SCRIPT_HOST_SCRIPTS_H

typedef struct {
    const char *name;
    const char *start;
    const char *end;
} Script;

/** @return NULL if there is none with this name. */
const Script *script_find(const char *name);

#endif
