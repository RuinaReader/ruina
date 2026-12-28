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
 * Takes all rights away from this process. What is left: read from 0, write to 1, memory that can't be executed, the clock
 * and random numbers.
 */
#ifndef SCRIPT_HOST_SANDBOX_H
#define SCRIPT_HOST_SANDBOX_H

#include <stdbool.h>
#include <stddef.h>

typedef struct {
    /** Whether the process also has empty namespaces. The filter is enough without them. */
    bool has_namespaces;
} Sandbox;

/**
 * There is no way back. If it fails, the process may have some rights left and has to end.
 *
 * @param memory the most address space that the process may use, in bytes.
 * @return what is wrong, or NULL when the sandbox has been tried out and holds.
 */
const char *sandbox_enter(size_t memory, char **arguments, char **environment, Sandbox *sandbox);

#endif
