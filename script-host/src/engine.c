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

#define _GNU_SOURCE
#include "engine.h"

#include <malloc.h>
#include <math.h>
#include <poll.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/syscall.h>
#include <time.h>
#include <unistd.h>

#include "quickjs.h"
#include "scripts.h"
#include "utf8.h"

#ifdef TEST_KERNEL_CALLS
#include <errno.h>
#endif

#define STACK_BYTES (1u << 20)
#define FIRST_COLLECTION_BYTES (1u << 20)

// What the app has sent while the script waited for an answer
#define MAX_WAITING_MESSAGES 1024
#define MAX_WAITING_BYTES (64u << 20)

#define MAX_PROBLEM_BYTES 8000
/** For one message of the app. A script could end thousands of promises with an error. */
#define MAX_PROBLEMS 100
#define MAX_REJECTIONS 32

#define IDLE_MS 1000
#define LOOK_FOR_APP_MS 20
#define MAX_RANDOM_BYTES 65536

#define TEXT(literal) ((Text) {(literal), strlen(literal)})

static size_t max_memory;
static JSRuntime *runtime;
static JSContext *context;
/** The function of base.js that runs the timers. */
static JSValue run_timers;
static JSValue set_language;

static Message *waiting, **waiting_end = &waiting;
static size_t waiting_count, waiting_bytes;
static uint32_t last_call;
static int problems_left = MAX_PROBLEMS;

/** Promises that have failed and that nobody has looked at yet. */
static struct {
    JSValue promise, reason;
} rejections[MAX_REJECTIONS];
static int rejection_count;

// ---- Messages ----

static void send(char type, uint32_t id, int count, const Text *fields) {
    if (!message_write(STDOUT_FILENO, type, id, count, fields)) _exit(EXIT_APP_GONE);
}

static Message *receive(void) {
    Message *message;
    switch (message_read(STDIN_FILENO, &message)) {
        case READ_DONE: return message;
        case READ_END: _exit(EXIT_APP_GONE);
        case READ_NO_MEMORY: _exit(EXIT_NO_MEMORY);
        default: _exit(EXIT_BAD_MESSAGE);
    }
}

static void keep_waiting(Message *message) {
    waiting_count++;
    waiting_bytes += message_size(message);
    if (message->type != MESSAGE_EVALUATE || waiting_count > MAX_WAITING_MESSAGES || waiting_bytes > MAX_WAITING_BYTES) {
        _exit(EXIT_BAD_MESSAGE);
    }
    *waiting_end = message;
    waiting_end = &message->next;
}

static Message *take_waiting(void) {
    Message *message = waiting;
    if (!message) return NULL;
    waiting = message->next;
    if (!waiting) waiting_end = &waiting;
    waiting_count--;
    waiting_bytes -= message_size(message);
    return message;
}

static void send_problem(JSValueConst value) {
    if (problems_left <= 0) return;
    problems_left--;
    size_t size;
    const char *text = JS_ToCStringLen(context, &size, value);
    if (!text) {
        JS_FreeValue(context, JS_GetException(context));
        return;
    }
    if (size > MAX_PROBLEM_BYTES) {
        size = MAX_PROBLEM_BYTES;
        // Not in the middle of a character
        while (size && ((uint8_t) text[size] & 0xc0) == 0x80) size--;
    }
    send(MESSAGE_PROBLEM, 0, 1, &(Text) {text, size});
    JS_FreeCString(context, text);
}

/** Ends what the app has asked for. Takes the value, or the error if it is an exception. */
static void send_result(uint32_t id, JSValue value) {
    bool is_done = !JS_IsException(value);
    if (!is_done) value = JS_GetException(context);
    Text fields[] = {TEXT(is_done ? "1" : "0"), TEXT("")};
    const char *text = JS_ToCStringLen(context, &fields[1].size, value);
    if (text) {
        fields[1].bytes = text;
        if (fields[1].size > MAX_MESSAGE_BYTES - 1) {
            fields[0] = TEXT("0");
            fields[1] = TEXT("there is too much data");
        }
    } else {
        // An error whose toString() fails, or no memory
        JS_FreeValue(context, JS_GetException(context));
        fields[0] = TEXT("0");
        fields[1] = TEXT("unknown error");
    }
    send(MESSAGE_RESULT, id, 2, fields);
    if (text) JS_FreeCString(context, text);
    JS_FreeValue(context, value);
}

// ---- What the script can call ----

/** One of the three calls of the bridge. The script stands still until the app answers. */
static JSValue call_app(JSContext *ctx, JSValueConst this_value, int count, JSValueConst *arguments, int kind) {
    (void) this_value;
    static const char *const kinds[] = {"send", "data", "start"};
    Text fields[4] = {TEXT(kinds[kind])};
    const char *texts[3] = {NULL, NULL, NULL};
    size_t total = fields[0].size;
    bool is_ready = true;
    // This can run code of the script, which can call the app itself. So nothing is sent before all of it is done.
    for (int i = 0; i < 3 && is_ready; i++) {
        fields[i + 1] = TEXT("");
        if (i >= count || JS_IsNull(arguments[i]) || JS_IsUndefined(arguments[i])) continue;
        texts[i] = JS_ToCStringLen(ctx, &fields[i + 1].size, arguments[i]);
        if (texts[i]) fields[i + 1].bytes = texts[i];
        else is_ready = false;
        total += fields[i + 1].size;
    }
    JSValue result = JS_EXCEPTION;
    uint32_t id = 0;
    if (is_ready && total > MAX_MESSAGE_BYTES) {
        JS_ThrowPlainError(ctx, "there is too much data");
        is_ready = false;
    }
    if (is_ready) {
        id = ++last_call;
        send(MESSAGE_CALL, id, 4, fields);
    }
    for (int i = 0; i < 3; i++) {
        if (texts[i]) JS_FreeCString(ctx, texts[i]);
    }
    if (!is_ready) return result;
    for (;;) {
        Message *message = receive();
        if (message->type != MESSAGE_ANSWER) {
            keep_waiting(message);
            continue;
        }
        if (message->id != id) _exit(EXIT_BAD_MESSAGE);
        result = JS_NewStringLen(ctx, message->fields[0], message->sizes[0]);
        free(message);
        return result;
    }
}

// ---- What base.js can call ----

static double now(void) {
    struct timespec time;
    clock_gettime(CLOCK_MONOTONIC, &time);
    return (double) time.tv_sec * 1e3 + (double) time.tv_nsec / 1e6;
}

static JSValue host_now(JSContext *ctx, JSValueConst this_value, int count, JSValueConst *arguments) {
    (void) this_value, (void) count, (void) arguments;
    return JS_NewFloat64(ctx, now());
}

static JSValue host_problem(JSContext *ctx, JSValueConst this_value, int count, JSValueConst *arguments) {
    (void) ctx, (void) this_value, (void) count;
    send_problem(arguments[0]);
    return JS_UNDEFINED;
}

static JSValue host_random(JSContext *ctx, JSValueConst this_value, int count, JSValueConst *arguments) {
    (void) this_value, (void) count;
    int32_t size;
    if (JS_ToInt32(ctx, &size, arguments[0])) return JS_EXCEPTION;
    if (size < 0 || size > MAX_RANDOM_BYTES) return JS_ThrowRangeError(ctx, "at most %d bytes", MAX_RANDOM_BYTES);
    static uint8_t bytes[MAX_RANDOM_BYTES];
    for (int32_t done = 0; done < size;) {
        // Not getrandom(): newer C libraries do more there than make this one call
        long got = syscall(SYS_getrandom, bytes + done, (size_t) (size - done), 0);
        if (got <= 0) return JS_ThrowInternalError(ctx, "there are no random numbers");
        done += (int32_t) got;
    }
    return JS_NewArrayBufferCopy(ctx, bytes, (size_t) size);
}

/** A text as UTF-8, in an ArrayBuffer. */
static JSValue host_to_utf8(JSContext *ctx, JSValueConst this_value, int count, JSValueConst *arguments) {
    (void) this_value, (void) count;
    size_t size;
    const char *text = JS_ToCStringLen(ctx, &size, arguments[0]);
    if (!text) return JS_EXCEPTION;
    JSValue result = JS_NewArrayBufferCopy(ctx, (const uint8_t *) text, size);
    JS_FreeCString(ctx, text);
    return result;
}

/** The bytes of a Uint8Array or Uint16Array. @return false with an exception. */
static bool bytes_of(JSContext *ctx, JSValueConst value, const uint8_t **bytes, size_t *size) {
    size_t offset, whole;
    JSValue buffer = JS_GetTypedArrayBuffer(ctx, value, &offset, size, NULL);
    if (JS_IsException(buffer)) return false;
    const uint8_t *start = JS_GetArrayBuffer(ctx, &whole, buffer);
    // The array of the script keeps its buffer
    JS_FreeValue(ctx, buffer);
    if (*size == 0) {
        *bytes = (const uint8_t *) "";
        // An empty buffer has no address, which isn't an error here
        if (!start) JS_FreeValue(ctx, JS_GetException(ctx));
        return true;
    }
    if (!start) return false;
    if (offset > whole || *size > whole - offset) {
        JS_ThrowRangeError(ctx, "the array is too long");
        return false;
    }
    *bytes = start + offset;
    return true;
}

/** (bytes, isStrict): the text, or null if it is strict and the bytes aren't UTF-8. */
static JSValue host_from_utf8(JSContext *ctx, JSValueConst this_value, int count, JSValueConst *arguments) {
    (void) this_value, (void) count;
    const uint8_t *bytes;
    size_t size;
    if (!bytes_of(ctx, arguments[0], &bytes, &size)) return JS_EXCEPTION;
    if (utf8_is_valid(bytes, size)) return JS_NewStringLen(ctx, (const char *) bytes, size);
    if (JS_ToBool(ctx, arguments[1])) return JS_NULL;
    uint16_t *units = js_malloc(ctx, size * sizeof *units);
    if (!units) return JS_EXCEPTION;
    JSValue result = JS_NewStringUTF16(ctx, units, utf8_to_utf16(bytes, size, units));
    js_free(ctx, units);
    return result;
}

/** The text of the units in a Uint16Array. */
static JSValue host_from_utf16(JSContext *ctx, JSValueConst this_value, int count, JSValueConst *arguments) {
    (void) this_value, (void) count;
    const uint8_t *bytes;
    size_t size;
    if (JS_GetTypedArrayType(arguments[0]) != JS_TYPED_ARRAY_UINT16) return JS_ThrowTypeError(ctx, "not a Uint16Array");
    if (!bytes_of(ctx, arguments[0], &bytes, &size)) return JS_EXCEPTION;
    if (size == 0) return JS_NewString(ctx, "");
    return JS_NewStringUTF16(ctx, (const uint16_t *) (const void *) bytes, size / 2);
}

/** Runs one of the files in js or vendor, which most scripts never need. @return the function that is the file. */
static JSValue host_open_module(JSContext *ctx, JSValueConst this_value, int count, JSValueConst *arguments) {
    (void) this_value, (void) count;
    static const char start[] = "(function (require, exports, module, host) {", end[] = "\n})";
    const char *name = JS_ToCString(ctx, arguments[0]);
    if (!name) return JS_EXCEPTION;
    const Script *script = script_find(name);
    JSValue result = JS_EXCEPTION;
    char *code = NULL;
    if (!script) {
        JS_ThrowInternalError(ctx, "there is no \"%s\"", name);
    } else {
        size_t size = (size_t) (script->end - script->start), total = sizeof start - 1 + size + sizeof end - 1;
        code = js_malloc(ctx, total + 1);
        if (code) {
            memcpy(code, start, sizeof start - 1);
            memcpy(code + sizeof start - 1, script->start, size);
            memcpy(code + sizeof start - 1 + size, end, sizeof end);
            result = JS_Eval(ctx, code, total, name, JS_EVAL_TYPE_GLOBAL);
        }
    }
    js_free(ctx, code);
    JS_FreeCString(ctx, name);
    return result;
}

#ifdef TEST_KERNEL_CALLS
/** Plays a script that has taken over the process: kernel(number, arguments...). A text becomes the address of a path. */
static JSValue test_kernel(JSContext *ctx, JSValueConst this_value, int count, JSValueConst *arguments) {
    (void) this_value;
    static char path[] = "/etc/passwd";
    int64_t values[7] = {0};
    for (int i = 0; i < count && i < 7; i++) {
        if (JS_IsString(arguments[i])) values[i] = (int64_t) (intptr_t) path;
        else if (JS_ToInt64(ctx, &values[i], arguments[i])) return JS_EXCEPTION;
    }
    long result = syscall(values[0], values[1], values[2], values[3], values[4], values[5], values[6]);
    return JS_NewInt64(ctx, result < 0 ? -errno : result);
}
#endif

// ---- The engine ----

/**
 * The engine looks for objects that only hold each other when there is half as much again as the last time has left. With
 * much in use that is past the limit, so it would never look, and the script would have no memory although there is garbage.
 */
static void collect_before_limit(void) {
    size_t threshold = JS_GetGCThreshold(runtime);
    if (threshold < max_memory) return;
    size_t used = threshold / 3 * 2;
    JS_SetGCThreshold(runtime, used < max_memory ? used + (max_memory - used) / 2 : max_memory - 1);
}

/** After a message. What a script has left behind that ran out of memory must not stop the next one. */
static void collect_if_much(void) {
#ifdef __GLIBC__
    struct mallinfo2 memory = mallinfo2();
    if (memory.uordblks + memory.hblkhd > max_memory / 2) JS_RunGC(runtime);
#endif
}

/** Called every few thousand steps. A script that hangs can't hear that the app has ended, so this looks for it. */
static int on_steps(JSContext *ctx, void *data) {
    (void) ctx, (void) data;
    collect_before_limit();
    static double last;
    double time = now();
    if (time - last < LOOK_FOR_APP_MS) return 0;
    last = time;
    struct pollfd input = {STDIN_FILENO, 0, 0};
    struct timespec none = {0, 0};
    if (ppoll(&input, 1, &none, NULL) > 0 && (input.revents & (POLLHUP | POLLERR))) _exit(EXIT_APP_GONE);
    return 0;
}

static void drop_rejection(int index) {
    JS_FreeValue(context, rejections[index].promise);
    JS_FreeValue(context, rejections[index].reason);
    rejections[index] = rejections[--rejection_count];
}

static void on_rejection(JSContext *ctx, JSValueConst promise, JSValueConst reason, bool is_handled, void *data) {
    (void) data;
    if (!is_handled) {
        if (rejection_count == MAX_REJECTIONS) return;
        rejections[rejection_count].promise = JS_DupValue(ctx, promise);
        rejections[rejection_count++].reason = JS_DupValue(ctx, reason);
        return;
    }
    for (int i = 0; i < rejection_count; i++) {
        if (JS_IsStrictEqual(ctx, rejections[i].promise, promise)) {
            drop_rejection(i);
            return;
        }
    }
}

static void run_jobs(void) {
    JSContext *ctx;
    int result;
    // Below 0: the job has failed. Its error belongs to a promise or to nobody.
    while ((result = JS_ExecutePendingJob(runtime, &ctx)) != 0) {
        if (!JS_HasException(context)) continue;
        JSValue error = JS_GetException(context);
        // The engine lets no script catch that it has run out of memory. What waits for this job would wait forever.
        // Without memory for the error either, it is null.
        if (JS_IsUncatchableError(error) || (result < 0 && JS_IsNull(error))) _exit(EXIT_NO_MEMORY);
        JS_FreeValue(context, error);
    }
    while (rejection_count) {
        // Taken out first: the text of the reason can be code of the script, and that can change the list
        JSValue reason = JS_DupValue(context, rejections[0].reason);
        drop_rejection(0);
        send_problem(reason);
        JS_FreeValue(context, reason);
    }
}

static JSValue evaluate(const char *code, size_t size, const char *name) {
    return JS_Eval(context, code, size, name, JS_EVAL_TYPE_GLOBAL);
}

/** runtime.js is one function that gets its configuration. Then __yareader loads the script. */
static void load(const Message *message) {
    enum { LANGUAGE, RUNTIME, CONFIG, SCRIPT };
#define FIELD(i) JS_NewStringLen(context, message->fields[i], message->sizes[i])
    JSValue text = FIELD(LANGUAGE);
    JSValue result = JS_IsException(text) ? text : JS_Call(context, set_language, JS_UNDEFINED, 1, &text);
    JS_FreeValue(context, text);
    if (!JS_IsException(result)) {
        JS_FreeValue(context, result);
        JSValue start = evaluate(message->fields[RUNTIME], message->sizes[RUNTIME], "runtime.js");
        text = FIELD(CONFIG);
        result = JS_IsException(start) || JS_IsException(text) ? JS_EXCEPTION : JS_Call(context, start, JS_UNDEFINED, 1, &text);
        JS_FreeValue(context, text);
        JS_FreeValue(context, start);
    }
    if (!JS_IsException(result)) {
        JS_FreeValue(context, result);
        JSValue global = JS_GetGlobalObject(context);
        JSValue command = JS_GetPropertyStr(context, global, "__yareader");
        JSValue arguments[] = {JS_NewString(context, "load"), FIELD(SCRIPT)};
        result = JS_IsException(arguments[1]) ? JS_EXCEPTION : JS_Call(context, command, JS_UNDEFINED, 2, arguments);
        JS_FreeValue(context, arguments[0]);
        JS_FreeValue(context, arguments[1]);
        JS_FreeValue(context, command);
        JS_FreeValue(context, global);
    }
#undef FIELD
    if (!JS_IsException(result) && !JS_IsString(result)) {
        JS_FreeValue(context, result);
        result = JS_ThrowTypeError(context, "runtime.js gives no text");
    }
    // An error must not be lost while the jobs run
    JSValue error = JS_IsException(result) ? JS_GetException(context) : JS_UNDEFINED;
    run_jobs();
    if (JS_IsException(result)) JS_Throw(context, error);
    send_result(message->id, result);
}

/** The answer is JSON, as evaluateJavascript() of a WebView gives it. It comes after all that the code has set off. */
static void run(const Message *message) {
    JSValue value = evaluate(message->fields[0], message->sizes[0], "call");
    JSValue result = value;
    if (!JS_IsException(value)) {
        result = JS_JSONStringify(context, value, JS_UNDEFINED, JS_UNDEFINED);
        JS_FreeValue(context, value);
        if (JS_IsUndefined(result)) result = JS_NewString(context, "null");
    }
    JSValue error = JS_IsException(result) ? JS_GetException(context) : JS_UNDEFINED;
    run_jobs();
    if (JS_IsException(result)) JS_Throw(context, error);
    send_result(message->id, result);
}

/** @return how many ms until the next timer, or below 0 if there is none. */
static double run_due_timers(void) {
    double next = -1;
    JSValue value = JS_Call(context, run_timers, JS_UNDEFINED, 0, NULL);
    if (JS_IsException(value)) JS_FreeValue(context, JS_GetException(context));
    else JS_ToFloat64(context, &next, value);
    JS_FreeValue(context, value);
    run_jobs();
    // Also if it is no number at all
    return next >= 0 ? next : -1;
}

/** Waits for the next message. @return NULL if a timer is due before. */
static Message *wait_for_message(double next_timer, bool *is_tidy) {
    Message *message = take_waiting();
    if (message) return message;
    double wait = next_timer;
    bool is_idle_wait = !*is_tidy && (wait < 0 || wait > IDLE_MS);
    if (is_idle_wait) wait = IDLE_MS;
    if (wait > 1e6) wait = 1e6;
    struct pollfd input = {STDIN_FILENO, POLLIN, 0};
    struct timespec time = {(time_t) (wait / 1e3), (long) (fmod(wait, 1e3) * 1e6)};
    int found = ppoll(&input, 1, wait < 0 ? NULL : &time, NULL);
    if (found > 0) return receive();
    if (found == 0 && is_idle_wait) {
        // Most scripts do nothing most of the time, so they give back what the last work took
        JS_RunGC(runtime);
#ifdef __GLIBC__
        malloc_trim(0);
#endif
        *is_tidy = true;
    }
    return NULL;
}

static void add_function(JSValueConst object, const char *name, JSCFunction *function, int count) {
    JS_SetPropertyStr(context, object, name, JS_NewCFunction(context, function, name, count));
}

static JSValue make_bridge(void) {
    static const char *const names[] = {"send", "data", "start"};
    JSValue bridge = JS_NewObject(context);
    for (int i = 0; i < 3; i++) {
        JSCFunctionType function = {.generic_magic = call_app};
        JS_SetPropertyStr(context, bridge, names[i],
                          JS_NewCFunction2(context, function.generic, names[i], 3, JS_CFUNC_generic_magic, i));
    }
    JS_FreezeObject(context, bridge);
    return bridge;
}

static bool set_up(size_t memory) {
    max_memory = memory;
    runtime = JS_NewRuntime();
    if (!runtime) return false;
    JS_SetMemoryLimit(runtime, memory);
    JS_SetMaxStackSize(runtime, STACK_BYTES);
    JS_SetGCThreshold(runtime, FIRST_COLLECTION_BYTES);
    JS_SetCanBlock(runtime, false);
    JS_SetInterruptHandler(runtime, on_steps, NULL);
    JS_SetHostPromiseRejectionTracker(runtime, on_rejection, NULL);
    context = JS_NewContext(runtime);
    if (!context) return false;

    JSValue host = JS_NewObject(context);
    add_function(host, "now", host_now, 0);
    add_function(host, "problem", host_problem, 1);
    add_function(host, "random", host_random, 1);
    add_function(host, "toUtf8", host_to_utf8, 1);
    add_function(host, "fromUtf8", host_from_utf8, 2);
    add_function(host, "fromUtf16", host_from_utf16, 1);
    add_function(host, "openModule", host_open_module, 1);
    JS_SetPropertyStr(context, host, "bridge", make_bridge());
#ifdef TEST_KERNEL_CALLS
    JSValue global = JS_GetGlobalObject(context);
    add_function(global, "kernel", test_kernel, 7);
    JS_FreeValue(context, global);
#endif

    const Script *base = script_find("base");
    JSValue start = evaluate(base->start, (size_t) (base->end - base->start), "base.js");
    JSValue functions = JS_IsException(start) ? start : JS_Call(context, start, JS_UNDEFINED, 1, &host);
    JS_FreeValue(context, start);
    JS_FreeValue(context, host);
    if (JS_IsException(functions)) {
        send_problem(JS_GetException(context));
        return false;
    }
    run_timers = JS_GetPropertyStr(context, functions, "runTimers");
    set_language = JS_GetPropertyStr(context, functions, "setLanguage");
    JS_FreeValue(context, functions);
    return JS_IsFunction(context, run_timers) && JS_IsFunction(context, set_language);
}

void engine_run(size_t memory, bool has_namespaces) {
    if (!set_up(memory)) _exit(EXIT_ENGINE);
    Text hello[] = {TEXT(JS_GetVersion()), TEXT(has_namespaces ? "1" : "0")};
    send(MESSAGE_HELLO, PROTOCOL_VERSION, 2, hello);

    bool is_loaded = false, is_tidy = false;
    for (;;) {
        Message *message = wait_for_message(run_due_timers(), &is_tidy);
        if (!message) continue;
        is_tidy = false;
        problems_left = MAX_PROBLEMS;
        if (!is_loaded && message->type == MESSAGE_LOAD) {
            is_loaded = true;
            load(message);
        } else if (is_loaded && message->type == MESSAGE_EVALUATE) {
            run(message);
        } else {
            _exit(EXIT_BAD_MESSAGE);
        }
        free(message);
        collect_if_much();
    }
}
