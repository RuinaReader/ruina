// Phase 0, throwaway: runs the script of one extension in QuickJS. One process for one script; the app ends it by killing it.
// Same frames as script-host.c, except P: id, function, name, first, second (texts can have zeros, so no JSON is needed).
//
// The sandbox doesn't need WebKit, bwrap, user namespaces or a display. Before the first byte from the app is read, the
// process gives up everything but: read from 0, write to 1 and 2, memory that can't be executed, time, random numbers.
#define _GNU_SOURCE
#include <errno.h>
#include <fcntl.h>
#include <linux/audit.h>
#include <linux/capability.h>
#include <linux/close_range.h>
#include <linux/filter.h>
#include <linux/seccomp.h>
#include <malloc.h>
#include <poll.h>
#include <sched.h>
#include <signal.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/prctl.h>
#include <sys/random.h>
#include <sys/resource.h>
#include <sys/socket.h>
#include <sys/syscall.h>
#include <time.h>
#include <unistd.h>
#include "vendor/quickjs/quickjs.h"

#define MAX_FRAME (96u << 20)
#define MAX_FIELDS 5
#ifndef MEMORY_MB
#define MEMORY_MB 256
#endif

extern const char browser_js[], browser_js_end[], dom_js[], dom_js_end[];
#define EMBED(name, file) __asm__(".section .rodata\n.global " #name "\n" #name ":\n.incbin \"" file "\"\n.global " #name "_end\n" #name "_end:\n.byte 0\n.previous\n")
EMBED(browser_js, "small/browser.js");
EMBED(dom_js, "build/dom.js");

// ---- frames ----
static void write_all(const void *data, size_t n) {
    const char *p = data;
    while (n) {
        ssize_t w = write(1, p, n);
        if (w < 0 && errno == EINTR) continue;
        if (w <= 0) _exit(0);
        p += w; n -= w;
    }
}
typedef struct { const char *p; size_t n; } Text;
#define T(s) ((Text){(s), strlen(s)})
static void put(char type, int count, const Text *t) {
    unsigned char head[2] = {type, count};
    write_all(head, 2);
    for (int i = 0; i < count; i++) { uint32_t n = t[i].n; write_all(&n, 4); write_all(t[i].p, n); }
}
#define PUT(type, ...) put(type, sizeof((Text[]){__VA_ARGS__}) / sizeof(Text), (Text[]){__VA_ARGS__})

static void read_all(void *data, size_t n) {
    char *p = data;
    while (n) {
        ssize_t r = read(0, p, n);
        if (r < 0 && errno == EINTR) continue;
        if (r <= 0) _exit(0); // the app is gone
        p += r; n -= r;
    }
}
typedef struct Frame { struct Frame *next; char type; int count; char *field[MAX_FIELDS]; uint32_t size[MAX_FIELDS]; } Frame;
static Frame *waiting; // came while the script waited for an answer
static Frame *read_frame(void) {
    unsigned char head[2];
    read_all(head, 2);
    if (head[1] > MAX_FIELDS) _exit(3);
    Frame *f = calloc(1, sizeof *f);
    if (!f) _exit(4);
    f->type = head[0]; f->count = head[1];
    for (int i = 0; i < f->count; i++) {
        read_all(&f->size[i], 4);
        if (f->size[i] > MAX_FRAME || !(f->field[i] = malloc((size_t)f->size[i] + 1))) _exit(4);
        read_all(f->field[i], f->size[i]);
        f->field[i][f->size[i]] = 0;
    }
    if (f->type == 'K') _exit(0);
    return f;
}
static void drop(Frame *f) { for (int i = 0; i < f->count; i++) free(f->field[i]); free(f); }

// ---- the sandbox ----
static void refuse(const char *why) { PUT('X', T("refused"), T(why)); _exit(2); }

#if defined(__x86_64__)
#define ARCH AUDIT_ARCH_X86_64
#elif defined(__aarch64__)
#define ARCH AUDIT_ARCH_AARCH64
#else
#error "no filter for this processor"
#endif
#define ARG(n) (offsetof(struct seccomp_data, args) + 8 * (n)) // the lower half: both processors are little endian
#define LOAD(off) BPF_STMT(BPF_LD | BPF_W | BPF_ABS, (off))
#define RET(x) BPF_STMT(BPF_RET | BPF_K, (x))
#define ALLOW(nr) BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, (nr), 0, 1), RET(SECCOMP_RET_ALLOW)
#define DENY(nr) BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, (nr), 0, 1), RET(SECCOMP_RET_ERRNO | EPERM)
// Only when argument n has none of the bits
#define ALLOW_WITHOUT(nr, n, bits) BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, (nr), 0, 4), LOAD(ARG(n)), \
    BPF_JUMP(BPF_JMP | BPF_JSET | BPF_K, (bits), 0, 1), RET(SECCOMP_RET_ERRNO | EPERM), RET(SECCOMP_RET_ALLOW)
// Only when argument 0, a file, is at most max
#define ALLOW_FILE(nr, op, k) BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, (nr), 0, 4), LOAD(ARG(0)), \
    BPF_JUMP(BPF_JMP | (op) | BPF_K, (k), 0, 1), RET(SECCOMP_RET_KILL_PROCESS), RET(SECCOMP_RET_ALLOW)

__attribute__((unused)) static void close_the_door(void) {
    // Extra walls where the system has them; the filter below doesn't need them
    int has_namespaces = unshare(CLONE_NEWUSER | CLONE_NEWNET | CLONE_NEWIPC | CLONE_NEWUTS | CLONE_NEWNS) == 0;
    // A new user namespace gives capabilities inside of it. None is needed.
    struct __user_cap_header_struct cap = {_LINUX_CAPABILITY_VERSION_3, 0};
    struct __user_cap_data_struct no_caps[2] = {{0}};
    if (syscall(__NR_capset, &cap, no_caps)) refuse("capabilities can't be dropped");
    if (prctl(PR_SET_NO_NEW_PRIVS, 1, 0, 0, 0) 
#ifndef TEST_SYSCALL // the test build can be measured
        || prctl(PR_SET_DUMPABLE, 0)
#endif
         || prctl(PR_SET_PDEATHSIG, SIGKILL)) refuse("prctl");
    if (close_range(3, ~0u, 0)) refuse("files are open");
    struct rlimit one = {1, 1}, // files: only 0 can be opened anew, which is in use; poll() wants at least 1
         none = {0, 0}, memory = {(rlim_t)(MEMORY_MB + 128) << 20, (rlim_t)(MEMORY_MB + 128) << 20}, stack = {8 << 20, 8 << 20};
    if (setrlimit(RLIMIT_CORE, &one) || setrlimit(RLIMIT_NOFILE, &one) || setrlimit(RLIMIT_FSIZE, &none) || setrlimit(RLIMIT_NPROC, &none)
        || setrlimit(RLIMIT_STACK, &stack) || setrlimit(RLIMIT_AS, &memory)) refuse("limits");
    struct sock_filter code[] = {
        LOAD(offsetof(struct seccomp_data, arch)), BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, ARCH, 1, 0), RET(SECCOMP_RET_KILL_PROCESS),
        LOAD(offsetof(struct seccomp_data, nr)),
        BPF_JUMP(BPF_JMP | BPF_JGE | BPF_K, 0x40000000, 0, 1), RET(SECCOMP_RET_KILL_PROCESS), // x32
        ALLOW_FILE(__NR_read, BPF_JGT, 0), ALLOW_FILE(__NR_write, BPF_JGT, 2),
        ALLOW_WITHOUT(__NR_mmap, 2, PROT_EXEC), ALLOW_WITHOUT(__NR_mprotect, 2, PROT_EXEC),
        ALLOW(__NR_munmap), ALLOW(__NR_mremap), ALLOW(__NR_brk), ALLOW(__NR_madvise), ALLOW(__NR_ppoll),
#ifdef __NR_poll
        ALLOW(__NR_poll),
#endif
        ALLOW(__NR_futex), ALLOW(__NR_clock_gettime), ALLOW(__NR_getrandom), ALLOW(__NR_exit_group), ALLOW(__NR_exit), ALLOW(__NR_rt_sigreturn),
        // Refused without killing: tried below as a proof, or by the C library where it can live without
        DENY(__NR_openat), DENY(__NR_socket), DENY(__NR_newfstatat), DENY(__NR_fstat),
        RET(SECCOMP_RET_KILL_PROCESS),
    };
    struct sock_fprog program = {sizeof code / sizeof *code, code};
    if (syscall(__NR_seccomp, SECCOMP_SET_MODE_FILTER, 0, &program)) refuse("there is no seccomp filter");

    // Proof, not trust: these work in every process without the filter
    errno = 0; if (syscall(__NR_openat, AT_FDCWD, "/", O_RDONLY | O_DIRECTORY) != -1 || errno != EPERM) refuse("files can be opened");
    errno = 0; if (syscall(__NR_socket, AF_UNIX, SOCK_STREAM, 0) != -1 || errno != EPERM) refuse("sockets can be opened");
    errno = 0; if (mmap(NULL, 4096, PROT_READ | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0) != MAP_FAILED || errno != EPERM) refuse("memory can be executed");
    PUT('S', T(has_namespaces ? "{\"filter\":true,\"namespaces\":true}" : "{\"filter\":true,\"namespaces\":false}"), T("0"));
}

// ---- the script ----
static JSRuntime *rt;
static JSContext *ctx;
static JSValue run_timers;
static unsigned last_ask;

static double now_ms(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1e3 + t.tv_nsec / 1e6; }
static JSValue host_now(JSContext *c, JSValueConst t, int n, JSValueConst *a) { return JS_NewFloat64(c, now_ms()); }
static JSValue host_problem(JSContext *c, JSValueConst t, int n, JSValueConst *a) {
    size_t len; const char *s = JS_ToCStringLen(c, &len, a[0]);
    if (s) { PUT('N', ((Text){s, len > 2000 ? 2000 : len})); JS_FreeCString(c, s); }
    return JS_UNDEFINED;
}
static JSValue host_random(JSContext *c, JSValueConst t, int n, JSValueConst *a) {
    int32_t count; uint8_t b[65536];
    if (JS_ToInt32(c, &count, a[0]) || count < 0 || count > 65536) return JS_ThrowRangeError(c, "at most 65536 bytes");
    for (int i = 0; i < count; i += 256) if (getrandom(b + i, count - i < 256 ? count - i : 256, 0) < 0) return JS_ThrowInternalError(c, "no random numbers");
    return JS_NewArrayBufferCopy(c, b, count);
}
static JSValue host_utf8(JSContext *c, JSValueConst t, int n, JSValueConst *a) {
    size_t len; const char *s = JS_ToCStringLen(c, &len, a[0]);
    if (!s) return JS_EXCEPTION;
    JSValue r = JS_NewArrayBufferCopy(c, (const uint8_t *)s, len);
    JS_FreeCString(c, s);
    return r;
}
static int is_utf8(const uint8_t *s, size_t n) {
    for (size_t i = 0; i < n;) {
        uint8_t b = s[i]; int more = b < 0x80 ? 0 : b >= 0xc2 && b < 0xe0 ? 1 : b >= 0xe0 && b < 0xf0 ? 2 : b >= 0xf0 && b < 0xf5 ? 3 : -1;
        if (more < 0 || i + more >= n) return 0;
        for (int k = 1; k <= more; k++) if ((s[i + k] & 0xc0) != 0x80) return 0;
        if ((b == 0xe0 && s[i + 1] < 0xa0) || (b == 0xed && s[i + 1] > 0x9f) || (b == 0xf0 && s[i + 1] < 0x90) || (b == 0xf4 && s[i + 1] > 0x8f)) return 0;
        i += more + 1;
    }
    return 1;
}
static JSValue host_from_utf8(JSContext *c, JSValueConst t, int n, JSValueConst *a) {
    size_t size, off, len; JSValue buffer = JS_GetTypedArrayBuffer(c, a[0], &off, &len, NULL);
    if (JS_IsException(buffer)) return buffer;
    uint8_t *p = JS_GetArrayBuffer(c, &size, buffer);
    JSValue r = JS_ToBool(c, a[1]) && !is_utf8(p + off, len) ? JS_NULL : JS_NewStringLen(c, p ? (char *)p + off : "", len);
    JS_FreeValue(c, buffer);
    return r;
}

// The script waits here until the app answers
static JSValue host_ask(JSContext *c, JSValueConst t, int n, JSValueConst *a) {
    Text f[5]; char id[16]; int ok = 1;
    snprintf(id, sizeof id, "%u", ++last_ask);
    f[0] = T(id);
    for (int i = 0; i < 4; i++) if (!(f[i + 1].p = JS_ToCStringLen(c, &f[i + 1].n, a[i]))) ok = 0;
    if (ok) put('P', 5, f);
    for (int i = 0; i < 4; i++) if (f[i + 1].p) JS_FreeCString(c, f[i + 1].p);
    if (!ok) return JS_EXCEPTION;
    for (;;) {
        Frame *r = read_frame();
        if (r->type == 'A' && r->count == 2 && !strcmp(r->field[0], id)) {
            JSValue v = JS_NewStringLen(c, r->field[1], r->size[1]);
            drop(r);
            return v;
        }
        Frame **end = &waiting; while (*end) end = &(*end)->next; *end = r;
    }
}
#ifdef TEST_SYSCALL
// Plays a script that has broken out of the engine and can call the kernel: host.syscall(number, a, b, c, d, e, f)
static JSValue host_syscall(JSContext *c, JSValueConst t, int n, JSValueConst *a) {
    static char text[] = "/etc/passwd"; int64_t v[7] = {0};
    for (int i = 0; i < n && i < 7; i++) { if (JS_IsString(a[i])) v[i] = (int64_t)text; else JS_ToInt64(c, &v[i], a[i]); }
    long r = syscall(v[0], v[1], v[2], v[3], v[4], v[5], v[6]);
    return JS_NewInt64(c, r < 0 ? -errno : r);
}
#endif
static JSValue eval(const char *code, size_t n, const char *name) { return JS_Eval(ctx, code, n, name, JS_EVAL_TYPE_GLOBAL); }
static JSValue load_dom(JSContext *c, JSValueConst t, int n, JSValueConst *a) { return eval(dom_js, dom_js_end - dom_js, "dom.js"); }

static void run_jobs(void) { JSContext *c; while (JS_ExecutePendingJob(rt, &c) != 0) {} }
static void answer(const char *id, JSValue v) {
    int ok = !JS_IsException(v);
    JSValue e = ok ? v : JS_GetException(ctx);
    size_t n; const char *s = JS_ToCStringLen(ctx, &n, e);
    if (!s) { JS_FreeValue(ctx, JS_GetException(ctx)); PUT('V', T(id), T("0"), T("no text")); }
    else { PUT('V', T(id), T(ok ? "1" : "0"), ((Text){s, n})); JS_FreeCString(ctx, s); }
    JS_FreeValue(ctx, e);
}
static void function(JSValue o, const char *name, JSCFunction *f, int n) { JS_SetPropertyStr(ctx, o, name, JS_NewCFunction(ctx, f, name, n)); }

// Calls come one after the other, so a hanging script can't hear the app. It looks here whether the app is still there.
static int on_interrupt(JSContext *c, void *d) {
    static double last; double t = now_ms();
    if (t - last < 20) return 0;
    last = t;
    struct pollfd p = {0, 0, 0};
    if (poll(&p, 1, 0) > 0 && (p.revents & (POLLHUP | POLLERR))) _exit(0);
    return 0;
}

int main(int argc, char **argv) {
    tzset(); // reads files
    mallopt(M_ARENA_MAX, 1); mallopt(M_MMAP_THRESHOLD, 256 << 10); mallopt(M_TRIM_THRESHOLD, 256 << 10);
    char language[64];
    snprintf(language, sizeof language, "%s", argc > 1 ? argv[1] : "en-US");
#ifdef TEST_NO_FILTER
    PUT('S', T("{\"filter\":false}"), T("0"));
#else
    close_the_door();
#endif
    if (!(rt = JS_NewRuntime())) _exit(4);
    JS_SetMemoryLimit(rt, (size_t)MEMORY_MB << 20);
    JS_SetMaxStackSize(rt, 1 << 20);
    JS_SetGCThreshold(rt, 1 << 20);
    JS_SetInterruptHandler(rt, on_interrupt, NULL);
    if (!(ctx = JS_NewContext(rt))) _exit(4);
    JS_AddPerformance(ctx);
    PUT('H', T("{\"engine\":\"QuickJS\"}"));

    JSValue host = JS_NewObject(ctx);
    function(host, "now", host_now, 0); function(host, "problem", host_problem, 1); function(host, "random", host_random, 1);
    function(host, "utf8", host_utf8, 1); function(host, "fromUtf8", host_from_utf8, 2); function(host, "ask", host_ask, 4);
    JS_SetPropertyStr(ctx, host, "language", JS_NewString(ctx, language));
#ifdef TEST_SYSCALL
    JSValue g = JS_GetGlobalObject(ctx); function(g, "kernel", host_syscall, 7); JS_FreeValue(ctx, g);
#endif
    JSValue f = eval(browser_js, browser_js_end - browser_js, "browser.js"), arg[2] = {host, JS_NewCFunction(ctx, load_dom, "loadDom", 0)};
    run_timers = JS_IsException(f) ? f : JS_Call(ctx, f, JS_UNDEFINED, 2, arg);
    if (JS_IsException(run_timers)) { answer("load", run_timers); _exit(5); }
    JS_FreeValue(ctx, f); JS_FreeValue(ctx, arg[0]); JS_FreeValue(ctx, arg[1]);

    int is_loaded = 0, is_trimmed = 0;
    for (;;) {
        double next = -1;
        JSValue v = JS_Call(ctx, run_timers, JS_UNDEFINED, 0, NULL);
        if (JS_IsException(v)) JS_FreeValue(ctx, JS_GetException(ctx)); else JS_ToFloat64(ctx, &next, v);
        run_jobs();
        Frame *r = waiting;
        if (r) waiting = r->next;
        else {
            struct pollfd p = {0, POLLIN, 0};
            int wait = next < 0 ? -1 : next > 1e6 ? 1000000 : (int)next + (next > (int)next);
            if (!is_trimmed && (wait < 0 || wait > 1000)) wait = 1000; // give memory back after a second without work
            int got = poll(&p, 1, wait);
            if (got == 0 && !is_trimmed && wait == 1000) { JS_RunGC(rt); malloc_trim(0); is_trimmed = 1; }
            if (got <= 0) continue;
            r = read_frame();
        }
        is_trimmed = 0;
        if (r->type == 'L' && r->count == 2 && !is_loaded) {
            is_loaded = 1;
            JSValue x = eval(r->field[0], r->size[0], "runtime.js");
            if (JS_IsException(x)) answer("load", x);
            else { JS_FreeValue(ctx, x); x = eval(r->field[1], r->size[1], "load"); run_jobs(); answer("load", x); }
        } else if (r->type == 'E' && r->count == 2 && is_loaded) {
            JSValue x = eval(r->field[1], r->size[1], "call");
            answer(r->field[0], x);
            run_jobs();
        }
        drop(r);
    }
}
