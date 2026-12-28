// Phase 0, throwaway. Loaded by WebKit into every page process before any page exists. It
//  1. ends the process at once if it isn't in namespaces of its own (so a process that WebKit starts later, for a
//     navigation or after a crash, can't be without sandbox either), and
//  2. tells the host in which namespaces it is, and
//  3. refuses every load of the page once the page itself is there.
#include "common.h"
#include <errno.h>
#include <webkit/webkit-web-process-extension.h>

static char *flags;
static gboolean is_page_ready;

static gboolean has_flag(const char *name) { return flags && strstr(flags, name) != NULL; }

static gboolean on_send_request(WebKitWebPage *page, WebKitURIRequest *request, WebKitURIResponse *redirect, gpointer d) {
    if (!is_page_ready || has_flag("no-request-block")) return FALSE;
    char *text = g_strndup(webkit_uri_request_get_uri(request), 200);
    webkit_web_page_send_message_to_view(page, webkit_user_message_new("refused-request", g_variant_new("(s)", text)), NULL, NULL, NULL);
    g_free(text);
    return TRUE;
}

static void on_document_loaded(WebKitWebPage *page, gpointer d) {
    if (is_page_ready) return;
    is_page_ready = TRUE;
    GVariantBuilder b;
    g_variant_builder_init(&b, G_VARIANT_TYPE("a{ss}"));
    char text[64];
    for (int i = 0; i < NS_COUNT; i++) {
        read_ns("self", i, text);
        g_variant_builder_add(&b, "{ss}", NS_NAMES[i], text);
    }
    snprintf(text, sizeof text, "%d", getpid());
    g_variant_builder_add(&b, "{ss}", "innerPid", text);
    webkit_web_page_send_message_to_view(page, webkit_user_message_new("page-process", g_variant_new("(a{ss})", &b)), NULL, NULL, NULL);
}

static void on_page_created(WebKitWebProcessExtension *e, WebKitWebPage *page, gpointer d) {
    g_signal_connect(page, "send-request", G_CALLBACK(on_send_request), NULL);
    g_signal_connect(page, "document-loaded", G_CALLBACK(on_document_loaded), NULL);
}

// data: (flags, canary path, a{ss} namespaces of the host)
G_MODULE_EXPORT void webkit_web_process_extension_initialize_with_user_data(WebKitWebProcessExtension *extension, GVariant *data) {
    const char *f, *canary;
    GVariantIter *it;
    if (!data || !g_variant_is_of_type(data, G_VARIANT_TYPE("(ssa{ss})"))) _exit(70);
    g_variant_get(data, "(&s&sa{ss})", &f, &canary, &it);
    flags = g_strdup(f);
    if (!has_flag("no-self-check")) {
        char mine[64], v[64];
        const char *k, *hosts;
        int ok = 0;
        while (g_variant_iter_next(it, "{&s&s}", &k, &hosts))
            for (int i = 0; i < NS_REQUIRED; i++)
                if (!strcmp(k, NS_NAMES[i]) && *hosts && read_ns("self", i, mine) && strcmp(mine, hosts)) ok++;
        gboolean sees_canary = access(canary, F_OK) == 0 || errno != ENOENT;
        if (ok != NS_REQUIRED || sees_canary || !read_status("self", "Seccomp", v, sizeof v) || strcmp(v, "2")
            || !read_status("self", "NoNewPrivs", v, sizeof v) || strcmp(v, "1")) {
            fprintf(stderr, "page-guard: no sandbox (%d of %d namespaces, canary %d): this process ends\n", ok, NS_REQUIRED, sees_canary);
            _exit(71);
        }
    }
    g_variant_iter_free(it);
    g_signal_connect(extension, "page-created", G_CALLBACK(on_page_created), NULL);
}
