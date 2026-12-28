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

/* Runs the script of one extension of Ruina, see README.md. The app starts one process for each and ends it by killing it. */
#include <malloc.h>
#include <time.h>
#include <unistd.h>

#include "engine.h"
#include "sandbox.h"

#define SCRIPT_MEMORY ((size_t) 256 << 20)
/** For messages on their way and the program itself. */
#define MORE_MEMORY ((size_t) 128 << 20)

int main(int count, char **arguments, char **environment) {
    (void) count;
    // Reads the time zone of the system, which is out of reach later
    tzset();
#ifdef __GLIBC__
    // One heap, and large blocks go back to the system at once
    mallopt(M_ARENA_MAX, 1);
    mallopt(M_MMAP_THRESHOLD, 256 << 10);
    mallopt(M_TRIM_THRESHOLD, 256 << 10);
#endif
    Sandbox sandbox = {false};
#ifdef TEST_WITHOUT_SANDBOX
    (void) arguments, (void) environment;
#else
    const char *problem = sandbox_enter(SCRIPT_MEMORY + MORE_MEMORY, arguments, environment, &sandbox);
    if (problem) {
        size_t size = 0;
        while (problem[size]) size++;
        message_write(STDOUT_FILENO, MESSAGE_REFUSED, 0, 1, &(Text) {problem, size});
        _exit(EXIT_REFUSED);
    }
#endif
    engine_run(SCRIPT_MEMORY, sandbox.has_namespaces);
}
