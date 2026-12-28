/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

#ifndef PLATFORM_H
#define PLATFORM_H

/*
 * The few things that Android and a computer with a normal Java do differently.
 *
 * __ANDROID__ is set by the compiler of the NDK only. ANDROID is no help here: the engine is built with it on the
 * computer too, so that it treats the settings of a book the same way.
 */

#include <jni.h>

#include <crlog.h>

/// Into the log of Android; on the computer to stderr.
void platformLog(CRLog::log_level level, const char *text);

/// For errors after which the engine can't go on: logs, then ends the program with a report of the crash.
[[noreturn]] void platformAbort(const char *text);

inline jint attachCurrentThread(JavaVM *vm, JNIEnv **env) {
#ifdef __ANDROID__
    return vm->AttachCurrentThread(env, nullptr);
#else
    return vm->AttachCurrentThread(reinterpret_cast<void **>(env), nullptr);
#endif
}

#endif // PLATFORM_H
