// Phase 0, throwaway: runs the script of one extension in a WebKitGTK page that nobody sees.
//
// Frames on stdin and stdout: type (1 byte), number of fields (1 byte), then for each field its length (4 bytes, little
// endian) and that many bytes of UTF-8.
//   app -> host   L code1 code2     a new page: check the sandbox, run code1 (runtime.js), then code2; answer: V "load"
//                 E id code         run code in the page; answer: V id ok text
//                 A id text         the answer to P
//                 K                 end the page's process
//   host -> app   H json            the host is up
//                 S json            the sandbox was checked and is there
//                 V id ok text      result of L or E
//                 P id text         the script waits for an answer: text is JSON [function, name, first, second]
//                 X reason detail   the page is gone; a new L makes another one
//                 N text            note
// Switches that make the host less safe exist only when compiled with -DTEST_HOOKS.
#define _GNU_SOURCE
#include "common.h"
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/close_range.h>
#include <sched.h>
#include <signal.h>
#include <sys/mount.h>
#include <sys/prctl.h>
#include <sys/resource.h>
#include <sys/syscall.h>
#include <sys/wait.h>
#include <glib/gstdio.h>
#include <gtk/gtk.h>
#include <webkit/webkit.h>

#define MAX_FRAME (96u * 1024 * 1024)
#define CHECK_SECONDS 10 // as LOAD_TIMEOUT on Android

static int in_fd = -1, out_fd = -1;
static const char *hooks = "";
static char *program_dir, *private_dir, *canary;
static long memory_limit_mb = 768;

static gboolean hook(const char *name) {
#ifdef TEST_HOOKS
    char **all = g_strsplit(hooks, ",", -1);
    gboolean found = g_strv_contains((const char *const *)all, name);
    g_strfreev(all);
    return found;
#else
    (void)name;
    return FALSE;
#endif
}

// ---- frames ----------------------------------------------------------------------------------------------------

static void write_all(const void *data, size_t n) {
    const char *p = data;
    while (n) {
        ssize_t w = write(out_fd, p, n);
        if (w < 0 && errno == EINTR) continue;
        if (w <= 0) _exit(0); // the app is gone
        p += w;
        n -= w;
    }
}

static void put(char type, int count, ...) {
    va_list ap;
    unsigned char head[2] = {type, count};
    va_start(ap, count);
    write_all(head, 2);
    for (int i = 0; i < count; i++) {
        const char *s = va_arg(ap, const char *);
        guint32 n = strlen(s), le = GUINT32_TO_LE(n);
        write_all(&le, 4);
        write_all(s, n);
    }
    va_end(ap);
}

static gboolean read_all(void *data, size_t n) {
    char *p = data;
    while (n) {
        ssize_t r = read(in_fd, p, n);
        if (r < 0 && errno == EINTR) continue;
        if (r <= 0) return FALSE;
        p += r;
        n -= r;
    }
    return TRUE;
}

typedef struct { char type; int count; char *field[4]; } Frame;
static gboolean on_frame(gpointer data);

static gpointer read_frames(gpointer unused) {
    for (;;) {
        unsigned char head[2];
        if (!read_all(head, 2) || head[1] > 4) break;
        Frame *f = g_new0(Frame, 1);
        f->type = head[0];
        f->count = head[1];
        for (int i = 0; i < f->count; i++) {
            guint32 n;
            if (!read_all(&n, 4)) _exit(0);
            n = GUINT32_FROM_LE(n);
            if (n > MAX_FRAME) _exit(3);
            f->field[i] = g_malloc(n + 1);
            if (!read_all(f->field[i], n)) _exit(0);
            f->field[i][n] = 0;
        }
        g_main_context_invoke_full(NULL, G_PRIORITY_DEFAULT, on_frame, f, NULL);
    }
    // Ends even if the main thread hangs; the page's process dies with this one
    _exit(0);
    return NULL;
}

// ---- before WebKit starts ----------------------------------------------------------------------------------------

G_NORETURN static void refuse(const char *what) {
    fprintf(stderr, "script-host: refused: %s\n", what);
    if (out_fd < 0) out_fd = 1;
    put('X', 2, "refused", what);
    _exit(2);
}

static void write_file(const char *path, const char *text) {
    int fd = open(path, O_WRONLY | O_CLOEXEC);
    if (fd < 0 || write(fd, text, strlen(text)) != (ssize_t)strlen(text)) refuse(path);
    close(fd);
}

static int hold(const char *path) { return path && *path ? open(path, O_PATH | O_CLOEXEC) : -1; }

static void bind_back(int fd, const char *path, gboolean read_only) {
    struct stat st;
    char from[64];
    if (fd < 0 || fstat(fd, &st)) return;
    if (S_ISDIR(st.st_mode)) g_mkdir_with_parents(path, 0700);
    else {
        char *dir = g_path_get_dirname(path);
        g_mkdir_with_parents(dir, 0700);
        close(open(path, O_CREAT | O_WRONLY | O_CLOEXEC, 0600));
        g_free(dir);
    }
    snprintf(from, sizeof from, "/proc/self/fd/%d", fd);
    if (mount(from, path, NULL, MS_BIND, NULL)) { fprintf(stderr, "bind %s: %m\n", path); refuse("a mount failed"); }
    if (read_only) {
        // Flags that the mount has can't be taken away in a user namespace, so they are kept
        unsigned long keep = MS_NOSUID | MS_NODEV;
        if (mount(NULL, path, NULL, MS_BIND | MS_REMOUNT | MS_RDONLY | keep, NULL)
            && mount(NULL, path, NULL, MS_BIND | MS_REMOUNT | MS_RDONLY | keep | MS_RELATIME, NULL)
            && mount(NULL, path, NULL, MS_BIND | MS_REMOUNT | MS_RDONLY | keep | MS_NOATIME, NULL)) refuse("a mount can't be read-only");
    }
}

// The host and everything that it starts, also WebKit's network process, which WebKit itself never puts into a sandbox,
// get no network and don't see the files of the user.
static void isolate(void) {
    uid_t uid = getuid();
    gid_t gid = getgid();
    char map[64];
    const char *runtime = getenv("XDG_RUNTIME_DIR"), *home = getenv("HOME");
    const char *wayland = getenv("WAYLAND_DISPLAY"), *xauthority = getenv("XAUTHORITY");
    if (hook("no-isolation")) return;
    // An own process namespace: when its first process ends, the kernel ends all others. Without it a page in an endless
    // loop lives on for a while after the host has been killed, as WebKit doesn't start bwrap with --die-with-parent.
    if (unshare(CLONE_NEWUSER | CLONE_NEWNET | CLONE_NEWNS | (hook("no-pid-namespace") ? 0 : CLONE_NEWPID))) refuse("the host can't get namespaces of its own");
    write_file("/proc/self/setgroups", "deny");
    snprintf(map, sizeof map, "%d %d 1", uid, uid);
    write_file("/proc/self/uid_map", map);
    snprintf(map, sizeof map, "%d %d 1", gid, gid);
    write_file("/proc/self/gid_map", map);
    if (!hook("no-pid-namespace")) {
        pid_t child = fork();
        if (child < 0) refuse("the host can't start itself");
        if (child) {
            int status = 0;
            while (waitpid(child, &status, 0) < 0 && errno == EINTR) {}
            _exit(WIFEXITED(status) ? WEXITSTATUS(status) : 128 + WTERMSIG(status));
        }
        prctl(PR_SET_PDEATHSIG, SIGKILL);
        if (mount(NULL, "/", NULL, MS_REC | MS_PRIVATE, NULL) || mount("proc", "/proc", "proc", MS_NOSUID | MS_NODEV | MS_NOEXEC, NULL)) refuse("no /proc of its own");
    }
    if (hook("keep-files")) return;

    char *wayland_path = !wayland || !*wayland ? NULL : *wayland == '/' ? g_strdup(wayland) : g_build_filename(runtime ? runtime : "/", wayland, NULL);
    int wayland_fd = hold(wayland_path), xauthority_fd = hold(xauthority), x11_fd = hold("/tmp/.X11-unix"), program_fd = hold(program_dir);
    if (mount(NULL, "/", NULL, MS_REC | MS_PRIVATE, NULL)) refuse("mounts can't be made private");
    const char *hide[] = {"/home", "/root", "/tmp", "/var/tmp", "/mnt", "/media", "/run", "/srv", "/boot", home, NULL};
    for (int i = 0; hide[i]; i++) {
        if (access(hide[i], F_OK)) continue;
        if (mount("tmpfs", hide[i], "tmpfs", MS_NOSUID | MS_NODEV, "mode=0755,size=64m")) { fprintf(stderr, "hide %s: %m\n", hide[i]); refuse("files can't be hidden"); }
    }
    // Without cameras, microphones, sound, graphics card and input devices, which WebKit would show to the page's process
    if (!hook("all-devices")) {
        const char *const devices[] = {"null", "zero", "full", "random", "urandom", "tty"};
        int fd[6];
        char path[32];
        for (int i = 0; i < 6; i++) { snprintf(path, sizeof path, "/dev/%s", devices[i]); fd[i] = hold(path); if (fd[i] < 0) refuse(path); }
        if (mount("tmpfs", "/dev", "tmpfs", MS_NOSUID, "mode=0755,size=64m")) refuse("devices can't be hidden");
        for (int i = 0; i < 6; i++) { snprintf(path, sizeof path, "/dev/%s", devices[i]); bind_back(fd[i], path, FALSE); }
        if (g_mkdir("/dev/shm", 0700) || symlink("/proc/self/fd", "/dev/fd")) refuse("devices can't be hidden");
    }
    if (runtime) { g_mkdir_with_parents(runtime, 0700); chmod(runtime, 0700); }
    bind_back(wayland_fd, wayland_path, FALSE);
    bind_back(xauthority_fd, xauthority, TRUE);
    bind_back(x11_fd, "/tmp/.X11-unix", FALSE);
    bind_back(program_fd, program_dir, TRUE);
}

// Many variables make holes into the sandbox of WebKit or load code (WEBKIT_*, GST_*, LD_*, GTK_*, PULSE_*, JSC_*), so
// only what is known to be needed stays.
static void clean_environment(void) {
    static const char *const keep[] = {"DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY", "XDG_RUNTIME_DIR", "LANG", "LC_ALL", "LC_CTYPE", NULL};
    char *values[8] = {0};
    if (hook("keep-env")) return;
    for (int i = 0; keep[i]; i++) values[i] = g_strdup(getenv(keep[i]));
#ifdef TEST_HOOKS
    char *extra = g_strdup(getenv("SCRIPT_HOST_EXTRA_ENV"));
#endif
    clearenv();
    for (int i = 0; keep[i]; i++) if (values[i]) setenv(keep[i], values[i], 1);
#ifdef TEST_HOOKS
    if (extra) {
        char **all = g_strsplit(extra, ";", -1);
        for (char **e = all; *e; e++) { char **kv = g_strsplit(*e, "=", 2); if (kv[0] && kv[1]) setenv(kv[0], kv[1], 1); }
    }
#endif
    setenv("PATH", "/usr/bin:/bin", 1);
    setenv("GTK_A11Y", "none", 1);
    setenv("GSETTINGS_BACKEND", "memory", 1);
    setenv("GIO_USE_VFS", "local", 1);
    setenv("GIO_USE_VOLUME_MONITOR", "unix", 1);
    if (hook("no-jit")) setenv("JSC_useJIT", "0", 1);
}

// ---- the page ----------------------------------------------------------------------------------------------------

static const char PAGE[] = "<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
    "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'unsafe-eval'; base-uri 'none'; form-action 'none'\">"
    "</head><body></body></html>";
static const char CSP[] = "default-src 'none'; script-src 'unsafe-eval'; base-uri 'none'; form-action 'none'";

// yareaderBridge, which on Android is given by addJavascriptInterface. JSON, because texts end at a zero in GLib.
static const char PRELUDE[] =
    "(function () {'use strict';"
    // A script can't reach prompt() itself, so it can't send more than this, which would fill the memory of the host and the app
    "var ask = Function.prototype.call.bind(window.prompt, window), stringify = JSON.stringify, text = String, limit = 24 * 1024 * 1024, Problem = Error;"
    "function call(kind) { return function (name, first, second) {"
    "  name = text(name); first = text(first); second = text(second);"
    "  if (name.length + first.length + second.length > limit) throw new Problem('there is too much data');"
    "  var answer = ask(stringify([kind, name, first, second]), '');"
    "  if (answer === null) throw new Problem('the extension has ended');"
    "  return answer; }; }"
    "['prompt', 'alert', 'confirm', 'print'].forEach(function (name) { delete window[name]; });"
    "Object.defineProperty(window, 'yareaderBridge', {value: Object.freeze({send: call('send'), data: call('data'), start: call('start')})});"
    "})()";

static WebKitWebContext *context;
static WebKitNetworkSession *session;
static WebKitWebView *view;
static GtkWindow *test_window;
static enum { NONE, LOADING, READY, GONE } state = NONE;
static gboolean is_loaded, is_reported;
static char *code1, *code2;
static GVariant *report;
static guint check_timer, generation, processes_started;
static pid_t page_pid;
static WebKitScriptDialog *dialog;
static guint dialog_id;
static gint64 load_time;

static void leave(const char *reason, const char *detail) {
    if (state == GONE || state == NONE) return;
    state = GONE;
    if (check_timer) g_source_remove(check_timer);
    check_timer = 0;
    webkit_web_view_terminate_web_process(view);
    // The answer comes too late for the script, but the dialog must be closed
    if (dialog) { webkit_script_dialog_close(dialog); webkit_script_dialog_unref(dialog); dialog = NULL; }
    put('X', 2, reason, detail);
}

static gboolean differs(const char *what, const char *a, const char *b, GString *problems) {
    if (*a && *b && strcmp(a, b)) return TRUE;
    g_string_append_printf(problems, "%s: %s; ", what, *a && *b ? "the same as the host's" : "can't be read");
    return FALSE;
}

static pid_t parent_of(pid_t pid) {
    char name[16], v[32];
    snprintf(name, sizeof name, "%d", pid);
    return read_status(name, "PPid", v, sizeof v) ? atoi(v) : 0;
}

// Finds the page's process: the only WebKitWebProcess below this one. Everything that isn't as expected is a problem.
static pid_t find_page_process(GString *problems) {
    DIR *d = opendir("/proc");
    struct dirent *e;
    pid_t found = 0;
    int count = 0;
    if (!d) { g_string_append(problems, "/proc can't be read; "); return 0; }
    while ((e = readdir(d))) {
        char v[64];
        pid_t pid = atoi(e->d_name);
        if (pid <= 0 || !read_status(e->d_name, "Name", v, sizeof v) || strncmp(v, "WebKitWebProces", 15)) continue;
        for (pid_t p = pid; p > 0; p = parent_of(p))
            if (p == getpid()) { found = pid; count++; break; }
    }
    closedir(d);
    if (count == 1) return found;
    g_string_append_printf(problems, "%d page processes found instead of 1; ", count);
    return 0;
}

static gboolean is_sandboxed(GString *json, GString *problems) {
    char pid[16], own[64], page[64], v[256];
    page_pid = find_page_process(problems);
    if (!page_pid) return FALSE;
    if (hook("wrong-pid")) page_pid = 999999; // its namespaces can't be read
    snprintf(pid, sizeof pid, "%d", page_pid);
    g_string_append_printf(json, "{\"hostPid\":%d,\"pagePid\":%d", getpid(), page_pid);
    for (int i = 0; i < NS_COUNT; i++) {
        const char *said = "";
        read_ns("self", i, own);
        read_ns(pid, i, page);
        g_variant_lookup(report, NS_NAMES[i], "&s", &said);
        g_string_append_printf(json, ",\"%s\":[\"%s\",\"%s\",\"%s\"]", NS_NAMES[i], own, page, said);
        if (i >= NS_REQUIRED) continue;
        differs(NS_NAMES[i], own, page, problems);
        // What the page's process says of itself has to be the process that was found
        if (strcmp(said, page)) g_string_append_printf(problems, "%s: the page's process says something else; ", NS_NAMES[i]);
    }
    const char *const status[][2] = {{"Seccomp", "2"}, {"NoNewPrivs", "1"}, {"CapEff", "0000000000000000"}, {"CapPrm", "0000000000000000"}, {"CapBnd", "0000000000000000"}};
    for (int i = 0; i < 5; i++) {
        gboolean ok = read_status(pid, status[i][0], v, sizeof v) && !strcmp(v, status[i][1]);
        g_string_append_printf(json, ",\"%s\":\"%s\"", status[i][0], v);
        if (!ok) g_string_append_printf(problems, "%s is '%s'; ", status[i][0], v);
    }
    const char *inner = "?";
    g_variant_lookup(report, "innerPid", "&s", &inner);
    if (!read_status(pid, "NSpid", v, sizeof v)) g_string_append(problems, "NSpid can't be read; ");
    char *last = strrchr(v, '\t');
    if (!last || strcmp(last + 1, inner)) g_string_append_printf(problems, "NSpid '%s' doesn't fit %s; ", v, inner);
    // The file is there for the host. In the page's process it must not be. "Not there" is the only good answer.
    char *seen = g_strdup_printf("/proc/%d/root%s", page_pid, canary);
    if (access(canary, F_OK)) g_string_append(problems, "the host doesn't see its own file; ");
    if (access(seen, F_OK) == 0) g_string_append(problems, "the page's process sees the files of the host; ");
    else if (errno != ENOENT) g_string_append_printf(problems, "the files of the page's process can't be checked: %s; ", g_strerror(errno));
    g_free(seen);
    g_string_append(json, "}");
    return problems->len == 0;
}

static void on_evaluated(GObject *o, GAsyncResult *r, gpointer data) {
    char *id = data, *name = strchr(id, '/') + 1;
    GError *error = NULL;
    JSCValue *value = webkit_web_view_evaluate_javascript_finish(WEBKIT_WEB_VIEW(o), r, &error);
    if ((guint)atoi(id) == generation && state == READY) {
        if (value) { char *t = jsc_value_to_string(value); put('V', 3, name, "1", t); g_free(t); }
        else put('V', 3, name, "0", error->message);
    }
    g_clear_error(&error);
    g_clear_object(&value);
    g_free(id);
}

static void evaluate(const char *id, const char *code) {
    webkit_web_view_evaluate_javascript(view, code, -1, NULL, NULL, NULL, id ? on_evaluated : NULL, id ? g_strdup_printf("%u/%s", generation, id) : NULL);
}

// Ends the page's process when it has too much memory. In a thread of its own, so that nothing that the page does to the
// main thread can delay it. Not exact: between two looks a script can take some 100 MB more.
static gpointer watch_memory(gpointer data) {
    int pidfd = GPOINTER_TO_INT(data);
    char path[64], text[128];
    snprintf(path, sizeof path, "/proc/%d/statm", page_pid);
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    for (;; g_usleep(10000)) {
        ssize_t n = fd < 0 ? -1 : pread(fd, text, sizeof text - 1, 0);
        long pages = 0;
        if (n > 0) { text[n] = 0; sscanf(text, "%*d %ld", &pages); }
        if (n <= 0 || pages == 0 || pages / 256 > memory_limit_mb) { // also if it can't be read any more
            syscall(SYS_pidfd_send_signal, pidfd, SIGKILL, NULL, 0);
            break;
        }
    }
    if (fd >= 0) close(fd);
    close(pidfd);
    return NULL;
}

static gboolean run_codes(gpointer data) {
    if (GPOINTER_TO_UINT(data) != generation || state != LOADING) return G_SOURCE_REMOVE;
    state = READY;
    evaluate(NULL, PRELUDE);
    evaluate(NULL, code1);
    evaluate("load", code2);
    return G_SOURCE_REMOVE;
}

static void check_and_start(void) {
    if (state != LOADING || !is_loaded || !is_reported) return;
    GString *json = g_string_new(NULL), *problems = g_string_new(NULL);
    gboolean ok = is_sandboxed(json, problems);
    g_source_remove(check_timer);
    check_timer = 0;
    if (!ok) {
        put('N', 1, json->str);
        leave("noSandbox", problems->str);
    } else {
        if (memory_limit_mb > 0 && hook("rlimit")) {
            struct rlimit l = {memory_limit_mb << 20, memory_limit_mb << 20};
            if (prlimit(page_pid, RLIMIT_DATA, &l, NULL)) { leave("noLimit", g_strerror(errno)); return; }
        }
        if (!hook("rlimit") && !hook("webkit-limit") && !hook("no-watch")) {
            int pidfd = syscall(SYS_pidfd_open, page_pid, 0);
            if (pidfd < 0) { leave("noLimit", g_strerror(errno)); return; }
            fcntl(pidfd, F_SETFD, FD_CLOEXEC);
            g_thread_unref(g_thread_new("memory", watch_memory, GINT_TO_POINTER(pidfd)));
        }
        char *ms = g_strdup_printf("%.1f", (g_get_monotonic_time() - load_time) / 1000.0);
        put('S', 2, json->str, ms);
        g_free(ms);
        if (hook("pause")) g_timeout_add(1500, run_codes, GUINT_TO_POINTER(generation));
        else run_codes(GUINT_TO_POINTER(generation));
    }
    g_string_free(json, TRUE);
    g_string_free(problems, TRUE);
}

static gboolean on_check_timeout(gpointer d) {
    check_timer = 0;
    leave("noSandbox", is_loaded ? "the page's process has not said where it runs" : "the page has not been loaded");
    return G_SOURCE_REMOVE;
}

static void on_load_changed(WebKitWebView *v, WebKitLoadEvent event, gpointer d) {
    if (v != view) return;
    if (state == READY && !hook("allow-navigation")) { leave("leftPage", webkit_web_view_get_uri(v) ?: ""); return; }
    if (event == WEBKIT_LOAD_FINISHED && state == LOADING) { is_loaded = TRUE; check_and_start(); }
}

static gboolean on_decide_policy(WebKitWebView *v, WebKitPolicyDecision *decision, WebKitPolicyDecisionType type, gpointer d) {
    const char *uri = "";
    if (type != WEBKIT_POLICY_DECISION_TYPE_RESPONSE)
        uri = webkit_uri_request_get_uri(webkit_navigation_action_get_request(webkit_navigation_policy_decision_get_navigation_action(WEBKIT_NAVIGATION_POLICY_DECISION(decision))));
    if (v == view && ((state == LOADING && !is_loaded && !strcmp(uri, "about:blank")) || hook("allow-navigation"))) {
        webkit_policy_decision_use(decision);
        return TRUE;
    }
    webkit_policy_decision_ignore(decision);
    char *text = g_strndup(uri, 200);
    if (v == view) leave("leftPage", text);
    g_free(text);
    return TRUE;
}

static gboolean on_message(WebKitWebView *v, WebKitUserMessage *message, gpointer d) {
    const char *name = webkit_user_message_get_name(message);
    GVariant *p = webkit_user_message_get_parameters(message);
    if (v != view) return TRUE;
    if (!strcmp(name, "page-process") && state == LOADING && !is_reported && g_variant_is_of_type(p, G_VARIANT_TYPE("(a{ss})"))) {
        g_clear_pointer(&report, g_variant_unref);
        report = g_variant_get_child_value(p, 0);
        is_reported = TRUE;
        check_and_start();
    } else if (!strcmp(name, "refused-request")) {
        char *t = g_variant_print(p, FALSE);
        put('N', 1, t);
        g_free(t);
    }
    return TRUE;
}

static gboolean on_script_dialog(WebKitWebView *v, WebKitScriptDialog *dlg, gpointer d) {
    if (v != view || state != READY || dialog || webkit_script_dialog_get_dialog_type(dlg) != WEBKIT_SCRIPT_DIALOG_PROMPT) return TRUE;
    char id[16];
    dialog = webkit_script_dialog_ref(dlg);
    snprintf(id, sizeof id, "%u", ++dialog_id);
    put('P', 2, id, webkit_script_dialog_get_message(dlg));
    return TRUE;
}

static void on_process_terminated(WebKitWebView *v, WebKitWebProcessTerminationReason reason, gpointer d) {
    if (v != view) return;
    const char *names[] = {"crashed", "exceededMemory", "terminatedByApi"};
    leave(state == LOADING ? "noSandbox" : "ended", names[MIN(reason, 2)]);
}

static gboolean refuse_true(void) { return TRUE; }
static GtkWidget *refuse_view(WebKitWebView *v, WebKitNavigationAction *a, gpointer d) { put('N', 1, "refused a new window"); return NULL; }
static gboolean refuse_permission(WebKitWebView *v, WebKitPermissionRequest *r, gpointer d) { webkit_permission_request_deny(r); return TRUE; }
static void on_download(WebKitNetworkSession *s, WebKitDownload *download, gpointer d) { webkit_download_cancel(download); put('N', 1, "refused a download"); }

static void on_new_process(WebKitWebContext *c, gpointer d) {
    GVariantBuilder b;
    g_variant_builder_init(&b, G_VARIANT_TYPE("a{ss}"));
    for (int i = 0; i < NS_COUNT; i++) {
        char text[64];
        read_ns("self", i, text);
        g_variant_builder_add(&b, "{ss}", NS_NAMES[i], text);
    }
    processes_started++;
    webkit_web_context_set_web_process_extensions_initialization_user_data(c, g_variant_new("(ssa{ss})", hooks, canary, &b));
    if (hook("count-processes")) { char t[64]; snprintf(t, sizeof t, "process %u is started", processes_started); put('N', 1, t); }
}

static WebKitSettings *make_settings(void) {
    WebKitSettings *s = webkit_settings_new();
    static const char *const off[] = {"allow-file-access-from-file-urls", "allow-universal-access-from-file-urls", "allow-top-navigation-to-data-urls",
        "auto-load-images", "enable-back-forward-navigation-gestures", "enable-developer-extras", "enable-dns-prefetching", "enable-encrypted-media",
        "enable-fullscreen", "enable-html5-database", "enable-html5-local-storage", "enable-javascript-markup", "enable-media",
        "enable-media-stream", "enable-mediasource", "enable-page-cache", "enable-site-specific-quirks", "enable-webaudio", "enable-webgl", "enable-webrtc",
        "enable-write-console-messages-to-stdout", "javascript-can-access-clipboard", "javascript-can-open-windows-automatically", NULL};
    if (hook("browser-settings")) { g_object_set(s, "enable-webrtc", TRUE, "enable-media-stream", TRUE, "enable-dns-prefetching", TRUE, NULL); return s; }
    for (int i = 0; off[i]; i++) g_object_set(s, off[i], FALSE, NULL);
    webkit_settings_set_hardware_acceleration_policy(s, WEBKIT_HARDWARE_ACCELERATION_POLICY_NEVER);
    // Names as webkit_feature_get_identifier() gives them in 2.54. One that this WebKit doesn't know is reported, not ignored
    static const char *const features[] = {"ServiceWorkers", "SharedWorker", "WebSocket", "WebTransport", "PeerConnection", "LinkPreconnect", "LinkPreconnectEarlyHints", "LinkPrefetch", "SpeculationRulesPrefetch", "BeaconAPI", "BroadcastChannel", "FileSystem", "Gamepads", "GeolocationAPI", "MediaDevices", "Notifications", "OffscreenCanvas", "PushAPI", "SpeechRecognition", "SpeechSynthesisAPI", "WebCodecsAudio", "WebCodecsVideo", "WebGPU", "WebLocksAPI",
        // The page is never visible, and WebKit would let its timers run only about 5 times a second
        "HiddenPageDOMTimerThrottling", "DOMTimersThrottling"};
    WebKitFeatureList *list = webkit_settings_get_all_features();
    for (gsize k = 0; k < G_N_ELEMENTS(features); k++) {
        gboolean found = FALSE;
        for (gsize i = 0; i < webkit_feature_list_get_length(list); i++) {
            WebKitFeature *f = webkit_feature_list_get(list, i);
            if (strcmp(features[k], webkit_feature_get_identifier(f))) continue;
            webkit_settings_set_feature_enabled(s, f, FALSE);
            found = TRUE;
        }
        if (!found) fprintf(stderr, "script-host: this WebKit has no feature %s\n", features[k]);
    }
    webkit_feature_list_unref(list);
    return s;
}

static void make_context(void) {
    WebKitMemoryPressureSettings *m = NULL;
    if (memory_limit_mb > 0 && hook("webkit-limit")) {
        m = webkit_memory_pressure_settings_new();
        webkit_memory_pressure_settings_set_memory_limit(m, memory_limit_mb);
        webkit_memory_pressure_settings_set_poll_interval(m, 0.5);
        webkit_memory_pressure_settings_set_kill_threshold(m, 1.0);
    }
    context = g_object_new(WEBKIT_TYPE_WEB_CONTEXT, "memory-pressure-settings", m, NULL);
    webkit_web_context_set_cache_model(context, WEBKIT_CACHE_MODEL_DOCUMENT_VIEWER);
    // Not in the signal, as the documentation says: the folder has to be known before the sandbox is made
    if (!hook("no-guard")) webkit_web_context_set_web_process_extensions_directory(context, program_dir);
    g_signal_connect(context, "initialize-web-process-extensions", G_CALLBACK(on_new_process), NULL);
    session = webkit_network_session_new_ephemeral();
    if (!hook("no-proxy")) {
        // Should the network ever be there: everything goes to a proxy that doesn't exist, and no name is looked up
        WebKitNetworkProxySettings *p = webkit_network_proxy_settings_new("http://127.0.0.1:1", NULL);
        webkit_network_session_set_proxy_settings(session, WEBKIT_NETWORK_PROXY_MODE_CUSTOM, p);
        webkit_network_proxy_settings_free(p);
    }
    g_signal_connect(session, "download-started", G_CALLBACK(on_download), NULL);
}

static void new_page(const char *a, const char *b) {
    if (state == LOADING || state == READY) leave("replaced", "");
    if (view) { WebKitWebView *old = view; view = NULL; g_object_unref(old); }
    generation++;
    g_free(code1); g_free(code2);
    code1 = g_strdup(a); code2 = g_strdup(b);
    is_loaded = is_reported = FALSE;
    load_time = g_get_monotonic_time();
    state = LOADING;
    check_timer = g_timeout_add_seconds(CHECK_SECONDS, on_check_timeout, NULL);
    WebKitSettings *s = make_settings();
    gboolean csp = !hook("no-csp");
    // The policy of the view holds for every document that it ever shows, not only for this one
    view = g_object_ref_sink(g_object_new(WEBKIT_TYPE_WEB_VIEW, "web-context", context, "network-session", session, "settings", s,
        "default-content-security-policy", csp ? CSP : NULL, NULL));
    g_object_unref(s);
    g_signal_connect(view, "decide-policy", G_CALLBACK(on_decide_policy), NULL);
    g_signal_connect(view, "load-changed", G_CALLBACK(on_load_changed), NULL);
    g_signal_connect(view, "user-message-received", G_CALLBACK(on_message), NULL);
    g_signal_connect(view, "script-dialog", G_CALLBACK(on_script_dialog), NULL);
    g_signal_connect(view, "web-process-terminated", G_CALLBACK(on_process_terminated), NULL);
    g_signal_connect(view, "create", G_CALLBACK(refuse_view), NULL);
    g_signal_connect(view, "permission-request", G_CALLBACK(refuse_permission), NULL);
    static const char *const refused[] = {"print", "run-file-chooser", "run-color-chooser", "show-notification", "enter-fullscreen", "context-menu",
        "show-option-menu", "authenticate", NULL};
    for (int i = 0; refused[i]; i++) g_signal_connect(view, refused[i], G_CALLBACK(refuse_true), NULL);
    webkit_web_view_load_html(view, csp ? PAGE : "<!DOCTYPE html><html><head></head><body></body></html>", NULL);
}

static gboolean on_frame(gpointer data) {
    Frame *f = data;
    if (f->type == 'L' && f->count == 2) new_page(f->field[0], f->field[1]);
    else if (f->type == 'E' && f->count == 2 && state == READY) evaluate(f->field[0], f->field[1]);
    else if (f->type == 'A' && f->count == 2 && dialog && (guint)atoi(f->field[0]) == dialog_id) {
        WebKitScriptDialog *d = dialog;
        dialog = NULL;
        webkit_script_dialog_prompt_set_text(d, f->field[1]);
        webkit_script_dialog_close(d);
        webkit_script_dialog_unref(d);
    } else if (f->type == 'K') leave("killed", "");
    for (int i = 0; i < f->count; i++) g_free(f->field[i]);
    g_free(f);
    return G_SOURCE_REMOVE;
}

int main(int argc, char **argv) {
    // First of all, before any thread and before WebKit reads it
#ifdef TEST_HOOKS
    if (argc > 1) hooks = argv[1];
    if (getenv("SCRIPT_HOST_MB")) memory_limit_mb = atol(getenv("SCRIPT_HOST_MB"));
#endif
    if (!hook("keep-dangerous")) unsetenv("WEBKIT_DISABLE_SANDBOX_THIS_IS_DANGEROUS");
    char *exe = g_file_read_link("/proc/self/exe", NULL);
    if (!exe) refuse("/proc can't be read");
    program_dir = g_path_get_dirname(exe);

    if (argc < 3 || strcmp(argv[argc - 1], "--isolated")) {
        // Where the sandbox of WebKit is known to be missing or can't be checked. The check later would find it as well.
        if (!hook("no-early-refusal")) {
            if (getenv("SNAP") || getenv("SNAP_NAME")) refuse("Snap isn't supported");
            if (!access("/.flatpak-info", F_OK) || errno != ENOENT) refuse("Flatpak isn't supported");
        }
        if (!hook("no-parent-link")) prctl(PR_SET_PDEATHSIG, SIGKILL);
        close_range(3, ~0u, CLOSE_RANGE_CLOEXEC);
        clean_environment();
        isolate();
        // Runs itself again: this drops the capabilities that the new user namespace has given
        char *mode = g_strdup(hooks), *again[] = {exe, mode, "--isolated", NULL};
        execv(exe, again);
        refuse("the host can't start itself");
    }
    if (!hook("no-parent-link")) prctl(PR_SET_PDEATHSIG, SIGKILL);
    // No PR_SET_NO_NEW_PRIVS here: Ubuntu may have to change the AppArmor profile when bwrap starts. bwrap sets it itself.
    // No core dumps: they would hold books and keys, and writing one delays the news of the crash. With a program in
    // core_pattern, 0 doesn't turn them off, but 1 does (see core(5)).
    struct rlimit no_core = {1, 1};
    setrlimit(RLIMIT_CORE, &no_core);

    // The processes of WebKit get the standard streams. The frames of the app must not be among them.
    in_fd = fcntl(0, F_DUPFD_CLOEXEC, 10);
    out_fd = fcntl(1, F_DUPFD_CLOEXEC, 10);
    int null = open("/dev/null", O_RDWR | O_CLOEXEC);
    dup2(null, 0);
    dup2(null, 1);

    private_dir = g_dir_make_tmp("script-host-XXXXXX", NULL);
    if (!private_dir) refuse("no folder for temporary files");
    if (!hook("keep-env")) {
        // WebKit lets the page's process write in the cache folder, so that is an empty one, away from the canary
        const char *const folders[][2] = {{"HOME", "home"}, {"XDG_CONFIG_HOME", "config"}, {"XDG_DATA_HOME", "data"}, {"XDG_CACHE_HOME", "cache"}, {"XDG_STATE_HOME", "state"}};
        for (int i = 0; i < 5; i++) {
            char *f = g_build_filename(private_dir, folders[i][1], NULL);
            if (g_mkdir(f, 0700)) refuse("no private folders");
            setenv(folders[i][0], f, 1);
            g_free(f);
        }
    }
    if (!hook("system-fonts") && !hook("keep-env")) {
        // The page shows no text. Without this GTK reads all fonts of the system, which takes long when there is no cache.
        // In fontconfig below the config folder, which WebKit shows to the page's process
        char *dir = g_build_filename(private_dir, "config", "fontconfig", NULL), *file = g_build_filename(dir, "fonts.conf", NULL);
        if (g_mkdir(dir, 0700) || !g_file_set_contents(file, "<?xml version=\"1.0\"?><!DOCTYPE fontconfig SYSTEM \"fonts.dtd\"><fontconfig></fontconfig>", -1, NULL)) refuse("no font configuration");
        setenv("FONTCONFIG_FILE", file, 1);
    }
    canary = g_build_filename(private_dir, "canary", NULL);
    if (!g_file_set_contents(canary, "x", 1, NULL)) refuse("no canary");

    if (!gtk_init_check()) refuse("there is no display");
    if (!hook("keep-display")) {
        // GTK is connected. WebKit looks at these variables when it starts a page's process, and would let it talk to the
        // display server as well: with X11 that is enough to read the keyboard and to press keys in other programs.
        setenv("WAYLAND_DISPLAY", "none", 1);
        setenv("XAUTHORITY", "/nonexistent", 1);
        unsetenv("DISPLAY");
    }
    make_context();
    char *hello = g_strdup_printf("{\"webkit\":\"%u.%u.%u\",\"display\":\"%s\",\"pid\":%d}", webkit_get_major_version(), webkit_get_minor_version(),
        webkit_get_micro_version(), G_OBJECT_TYPE_NAME(gdk_display_get_default()), getpid());
    put('H', 1, hello);
    g_thread_new("frames", read_frames, NULL);
    g_main_loop_run(g_main_loop_new(NULL, FALSE));
    return 0;
}
