// Phase 0, throwaway. Shared by the host and the library in the page's process.
#pragma once
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

// The kinds of namespaces that are looked at. The first four must differ.
static const char *const NS_NAMES[] = {"user", "pid", "mnt", "net", "ipc", "uts"};
enum { NS_COUNT = 6, NS_REQUIRED = 4 };

// Fills in dev:inode of a namespace. false if anything can't be read.
static inline int read_ns(const char *pid, int which, char out[64]) {
    char path[96];
    struct stat st;
    snprintf(path, sizeof path, "/proc/%s/ns/%s", pid, NS_NAMES[which]);
    out[0] = 0;
    if (stat(path, &st) != 0 || st.st_ino == 0) return 0;
    snprintf(out, 64, "%lu:%lu", (unsigned long)st.st_dev, (unsigned long)st.st_ino);
    return 1;
}

// A "Name:\tvalue" line of /proc/<pid>/status. false if it isn't there.
static inline int read_status(const char *pid, const char *name, char *out, size_t size) {
    char path[64], line[512];
    snprintf(path, sizeof path, "/proc/%s/status", pid);
    FILE *f = fopen(path, "re");
    int found = 0;
    size_t n = strlen(name);
    out[0] = 0;
    if (!f) return 0;
    while (fgets(line, sizeof line, f)) {
        if (strncmp(line, name, n) == 0 && line[n] == ':') {
            char *v = line + n + 1;
            while (*v == ' ' || *v == '\t') v++;
            v[strcspn(v, "\n")] = 0;
            snprintf(out, size, "%s", v);
            found = 1;
            break;
        }
    }
    fclose(f);
    return found;
}
