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

/* The engine with the one script that this process runs. */
#ifndef SCRIPT_HOST_ENGINE_H
#define SCRIPT_HOST_ENGINE_H

#include <stdnoreturn.h>

#include "message.h"

/** What the process says to who has started it when it ends by itself. See PROTOCOL.md. */
enum {
    EXIT_APP_GONE = 0,
    EXIT_REFUSED = 2,
    EXIT_BAD_MESSAGE = 3,
    EXIT_NO_MEMORY = 4,
    EXIT_ENGINE = 5
};

/** Sets the engine up, says hello to the app and does what it asks for, until it is gone. */
noreturn void engine_run(size_t memory, bool has_namespaces);

#endif
