/* A loadable SQLite extension: LIKE that ignores case for all of Unicode, as Android's ICU LIKE does.
 * No ICU at run time: the folding table is made by gencase.c. */
#include <string.h>
#include <sqlite3ext.h>
SQLITE_EXTENSION_INIT1
#include "fold_table.h"

static unsigned fold(unsigned c) {
    int lo = 0, hi = (int)(sizeof(FOLD) / sizeof(FOLD[0])) - 1;
    if (c < 128) return (c >= 'A' && c <= 'Z') ? c + 32 : c;
    while (lo <= hi) {
        int m = (lo + hi) / 2;
        if (FOLD[m][0] == c) return FOLD[m][1];
        if (FOLD[m][0] < c) lo = m + 1; else hi = m - 1;
    }
    return c;
}

static unsigned next(const unsigned char **p) {
    unsigned c = *(*p)++;
    if (c >= 0xC0) {
        int n = c >= 0xF0 ? 3 : c >= 0xE0 ? 2 : 1;
        c &= 0x3F >> n;
        while (n-- > 0 && (**p & 0xC0) == 0x80) c = (c << 6) | (*(*p)++ & 0x3F);
    }
    return c;
}

/* The same steps as icuLikeCompare() in SQLite's ext/icu/icu.c */
static int compare(const unsigned char *pattern, const unsigned char *string, unsigned escape) {
    int escaped = 0;
    while (*pattern) {
        unsigned p = next(&pattern);
        if (!escaped && p == '%') {
            while (*pattern == '%' || *pattern == '_') {
                if (*pattern == '_') { if (!*string) return 0; next(&string); }
                pattern++;
            }
            if (!*pattern) return 1;
            while (*string) {
                if (compare(pattern, string, escape)) return 1;
                next(&string);
            }
            return 0;
        } else if (!escaped && p == '_') {
            if (!*string) return 0;
            next(&string);
        } else if (!escaped && p == escape) {
            escaped = 1;
        } else {
            if (!*string || fold(next(&string)) != fold(p)) return 0;
            escaped = 0;
        }
    }
    return !*string;
}

static void like(sqlite3_context *ctx, int argc, sqlite3_value **argv) {
    const unsigned char *pattern = sqlite3_value_text(argv[0]);
    const unsigned char *string = sqlite3_value_text(argv[1]);
    unsigned escape = 0;
    if (argc == 3) {
        const unsigned char *e = sqlite3_value_text(argv[2]);
        if (!e) return;
        escape = next(&e);
    }
    if (sqlite3_value_bytes(argv[0]) > 50000) { sqlite3_result_error(ctx, "LIKE pattern too complex", -1); return; }
    if (pattern && string) sqlite3_result_int(ctx, compare(pattern, string, escape));
}

int sqlite3_androidlike_init(sqlite3 *db, char **error, const sqlite3_api_routines *api) {
    (void)error;
    SQLITE_EXTENSION_INIT2(api);
    int rc = sqlite3_create_function(db, "like", 2, SQLITE_UTF8 | SQLITE_DETERMINISTIC, 0, like, 0, 0);
    if (rc == SQLITE_OK) rc = sqlite3_create_function(db, "like", 3, SQLITE_UTF8 | SQLITE_DETERMINISTIC, 0, like, 0, 0);
    return rc;
}
