/*
 * Phase 0 of the desktop port, throwaway code. Stands in for <android/log.h>: writes to stderr.
 */
#ifndef DESKTOP_ANDROID_LOG_H
#define DESKTOP_ANDROID_LOG_H

#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>

enum { ANDROID_LOG_VERBOSE = 2, ANDROID_LOG_DEBUG, ANDROID_LOG_INFO, ANDROID_LOG_WARN, ANDROID_LOG_ERROR, ANDROID_LOG_FATAL };

static inline int __android_log_write(int prio, const char *tag, const char *text) {
    static const char letters[] = "??VDIWEF";
    return fprintf(stderr, "%c/%s: %s\n", letters[prio & 7], tag, text);
}

__attribute__((format(printf, 3, 4)))
static inline int __android_log_print(int prio, const char *tag, const char *fmt, ...) {
    char text[1024];
    va_list args;
    va_start(args, fmt);
    vsnprintf(text, sizeof(text), fmt, args);
    va_end(args);
    return __android_log_write(prio, tag, text);
}

__attribute__((noreturn, format(printf, 3, 4)))
static inline void __android_log_assert(const char *, const char *tag, const char *fmt, ...) {
    char text[1024];
    va_list args;
    va_start(args, fmt);
    vsnprintf(text, sizeof(text), fmt, args);
    va_end(args);
    __android_log_write(ANDROID_LOG_FATAL, tag, text);
    abort();
}

#endif
