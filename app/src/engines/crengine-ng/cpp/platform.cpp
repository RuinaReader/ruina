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

#include "platform.h"

#define LOG_TAG "cre-ng"

#ifdef __ANDROID__

#include <android/log.h>

void platformLog(CRLog::log_level level, const char *text) {
    int priority;
    switch (level) {
        case CRLog::LL_FATAL:
            priority = ANDROID_LOG_FATAL;
            break;
        case CRLog::LL_ERROR:
            priority = ANDROID_LOG_ERROR;
            break;
        case CRLog::LL_WARN:
            priority = ANDROID_LOG_WARN;
            break;
        case CRLog::LL_INFO:
            priority = ANDROID_LOG_INFO;
            break;
        case CRLog::LL_TRACE:
            priority = ANDROID_LOG_VERBOSE;
            break;
        default:
            priority = ANDROID_LOG_DEBUG;
    }
    __android_log_write(priority, LOG_TAG, text);
}

void platformAbort(const char *text) {
    __android_log_write(ANDROID_LOG_ERROR, LOG_TAG, text);
    __android_log_assert("Fatal Error", LOG_TAG, "%s", text);
}

#else

#include <stdio.h>
#include <stdlib.h>

void platformLog(CRLog::log_level level, const char *text) {
    char letter;
    switch (level) {
        case CRLog::LL_FATAL:
            letter = 'F';
            break;
        case CRLog::LL_ERROR:
            letter = 'E';
            break;
        case CRLog::LL_WARN:
            letter = 'W';
            break;
        case CRLog::LL_INFO:
            letter = 'I';
            break;
        case CRLog::LL_TRACE:
            letter = 'V';
            break;
        default:
            letter = 'D';
    }
    fprintf(stderr, "%c/" LOG_TAG ": %s\n", letter, text);
}

void platformAbort(const char *text) {
    platformLog(CRLog::LL_FATAL, text);
    abort();
}

#endif
