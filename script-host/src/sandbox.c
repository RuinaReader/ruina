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
#include "sandbox.h"

#include <errno.h>
#include <fcntl.h>
#include <linux/audit.h>
#include <linux/capability.h>
#include <linux/filter.h>
#include <linux/futex.h>
#include <linux/seccomp.h>
#include <sched.h>
#include <signal.h>
#include <stdint.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/personality.h>
#include <sys/prctl.h>
#include <sys/resource.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/wait.h>
#include <unistd.h>

#if defined(__x86_64__)
#define THIS_ARCHITECTURE AUDIT_ARCH_X86_64
#elif defined(__aarch64__) && defined(__AARCH64EL__)
#define THIS_ARCHITECTURE AUDIT_ARCH_AARCH64
#else
#error "There is no filter for this processor. Its numbers of kernel calls and the order of arguments have to be checked."
#endif

#define STACK_BYTES (8u << 20)

/** Each area of memory in /proc/self/maps: one that can be written and executed would defeat the filter. */
static const char *check_memory(void) {
    char buffer[4096];
    int file = open("/proc/self/maps", O_RDONLY | O_CLOEXEC);
    if (file < 0) return "/proc can't be read";
    // "from-to rwxp ...": the flags come after the first space of a line
    enum { ADDRESS, FLAGS, REST } part = ADDRESS;
    int flag = 0;
    bool can_write = false, is_bad = false, is_read = false;
    for (;;) {
        ssize_t got = read(file, buffer, sizeof buffer);
        if (got < 0 && errno == EINTR) continue;
        if (got <= 0) {
            if (got < 0) is_bad = true;
            break;
        }
        is_read = true;
        for (ssize_t i = 0; i < got; i++) {
            char c = buffer[i];
            if (c == '\n') {
                part = ADDRESS;
            } else if (part == ADDRESS && c == ' ') {
                part = FLAGS;
                flag = 0;
            } else if (part == FLAGS) {
                if (flag == 1) can_write = c == 'w';
                if (flag == 2 && c == 'x' && can_write) is_bad = true;
                if (++flag == 4) part = REST;
            }
        }
    }
    close(file);
    return is_bad || !is_read ? "there is memory that can be written and executed" : NULL;
}

/** Texts of the app's surroundings, such as the name of the user, are no business of a script that has broken out. */
static void wipe(char **texts) {
    for (; *texts; texts++) {
        memset(*texts, 0, strlen(*texts));
        *texts = NULL;
    }
}

/**
 * Extra walls where the system allows them: a user without rights, no network interfaces, no other processes' memory and an
 * empty root directory.
 */
static bool enter_namespaces(void) {
    if (unshare(CLONE_NEWUSER | CLONE_NEWNET | CLONE_NEWIPC | CLONE_NEWUTS | CLONE_NEWNS)) return false;
    // The directory in /proc of a process that has ended is empty for good. The child shares its root with this process.
    pid_t child = (pid_t) syscall(SYS_clone, CLONE_FS | SIGCHLD, 0, 0, 0, 0);
    if (child == 0) _exit(chroot("/proc/self/fdinfo") || chdir("/") ? 1 : 0);
    int status = 1;
    if (child < 0) return false;
    while (waitpid(child, &status, 0) < 0) {
        if (errno != EINTR) return false;
    }
    return status == 0;
}

static const char *drop_rights(size_t memory) {
    // A new user namespace gives capabilities inside of it
    struct __user_cap_header_struct header = {_LINUX_CAPABILITY_VERSION_3, 0};
    struct __user_cap_data_struct none[2];
    memset(none, 0, sizeof none);
    if (syscall(SYS_capset, &header, none)) return "the capabilities can't be given up";
    if (prctl(PR_SET_NO_NEW_PRIVS, 1, 0, 0, 0)) return "new rights can't be ruled out";
    if (prctl(PR_SET_DUMPABLE, 0, 0, 0, 0)) return "the memory can't be hidden from other processes";
    // No PR_SET_PDEATHSIG: it fires when the thread ends that has started this process, and threads of the app come and go.
    // The host notices the end of the app by its closed input.

    const struct { int resource; rlim_t limit; } limits[] = {
        {RLIMIT_CORE, 0},
        {RLIMIT_FSIZE, 0},
        {RLIMIT_NPROC, 0},
        // ppoll() refuses to look at more files than may be open
        {RLIMIT_NOFILE, 1},
        {RLIMIT_STACK, STACK_BYTES},
        {RLIMIT_AS, memory},
    };
    for (size_t i = 0; i < sizeof limits / sizeof *limits; i++) {
        struct rlimit limit = {limits[i].limit, limits[i].limit};
        if (setrlimit(limits[i].resource, &limit)) return "the limits can't be set";
    }
    return NULL;
}

// The lower half of an argument. Both processors are little endian, and the kernel only looks at this half of files and flags.
#define ARGUMENT(n) ((uint32_t) (offsetof(struct seccomp_data, args) + 8 * (n)))
#define LOAD(offset) BPF_STMT(BPF_LD | BPF_W | BPF_ABS, (offset))
#define RETURN(action) BPF_STMT(BPF_RET | BPF_K, (action))
#define REFUSE (SECCOMP_RET_ERRNO | EPERM)
#define SKIP_UNLESS_EQUAL(value, count) BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, (uint32_t) (value), 0, (count))

#define ON(call, action) SKIP_UNLESS_EQUAL(call, 1), RETURN(action)
// Any other file ends the process
#define ALLOW_ONLY_FILE(call, file) \
    SKIP_UNLESS_EQUAL(call, 4), LOAD(ARGUMENT(0)), SKIP_UNLESS_EQUAL(file, 1), RETURN(SECCOMP_RET_ALLOW), RETURN(SECCOMP_RET_KILL_PROCESS)

static const char *set_filter(void) {
    struct sock_filter code[] = {
        LOAD(offsetof(struct seccomp_data, arch)),
        BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, THIS_ARCHITECTURE, 1, 0),
        RETURN(SECCOMP_RET_KILL_PROCESS),
        LOAD(offsetof(struct seccomp_data, nr)),
#ifdef __x86_64__
        // The calls of the x32 interface have numbers of their own from here on
        BPF_JUMP(BPF_JMP | BPF_JGE | BPF_K, 0x40000000, 0, 1),
        RETURN(SECCOMP_RET_KILL_PROCESS),
#endif
        ALLOW_ONLY_FILE(SYS_read, STDIN_FILENO),
        ALLOW_ONLY_FILE(SYS_write, STDOUT_FILENO),

        // Memory that belongs to no file and can't be executed
        SKIP_UNLESS_EQUAL(SYS_mmap, 7),
        LOAD(ARGUMENT(2)),
        BPF_JUMP(BPF_JMP | BPF_JSET | BPF_K, PROT_EXEC, 3, 0),
        LOAD(ARGUMENT(3)),
        BPF_JUMP(BPF_JMP | BPF_JSET | BPF_K, MAP_ANONYMOUS, 0, 1),
        RETURN(SECCOMP_RET_ALLOW),
        RETURN(REFUSE),
        RETURN(REFUSE),
        ON(SYS_munmap, SECCOMP_RET_ALLOW),
        ON(SYS_mremap, SECCOMP_RET_ALLOW),
        ON(SYS_brk, SECCOMP_RET_ALLOW),
        SKIP_UNLESS_EQUAL(SYS_madvise, 4),
        LOAD(ARGUMENT(2)),
        SKIP_UNLESS_EQUAL(MADV_DONTNEED, 1),
        RETURN(SECCOMP_RET_ALLOW),
        RETURN(REFUSE),

        // The C library wakes the threads that wait for something that is done once. There are none, so it is only this.
        SKIP_UNLESS_EQUAL(SYS_futex, 4),
        LOAD(ARGUMENT(1)),
        SKIP_UNLESS_EQUAL(FUTEX_WAKE_PRIVATE, 1),
        RETURN(SECCOMP_RET_ALLOW),
        RETURN(REFUSE),

        ON(SYS_ppoll, SECCOMP_RET_ALLOW),
        // How the kernel goes on waiting after the process, or the computer, has been paused
        ON(SYS_restart_syscall, SECCOMP_RET_ALLOW),
        // Mostly answered without the kernel, but not with every clock
        ON(SYS_clock_gettime, SECCOMP_RET_ALLOW),
        ON(SYS_gettimeofday, SECCOMP_RET_ALLOW),
#ifdef SYS_time
        ON(SYS_time, SECCOMP_RET_ALLOW),
#endif
        ON(SYS_getrandom, SECCOMP_RET_ALLOW),
        ON(SYS_exit_group, SECCOMP_RET_ALLOW),

        // Not worth ending for: try_out() does them
        ON(SYS_openat, REFUSE),
        ON(SYS_socket, REFUSE),
        ON(SYS_mprotect, REFUSE),
        RETURN(SECCOMP_RET_KILL_PROCESS),
    };
    struct sock_fprog program = {sizeof code / sizeof *code, code};
    return syscall(SYS_seccomp, SECCOMP_SET_MODE_FILTER, 0, &program) ? "the kernel gives no filter" : NULL;
}

/** Doesn't believe the kernel: without the filter each of these works in every process. */
static const char *try_out(void) {
    errno = 0;
    if (syscall(SYS_openat, AT_FDCWD, "/", O_RDONLY | O_DIRECTORY) != -1 || errno != EPERM) return "files can be opened";
    errno = 0;
    if (syscall(SYS_socket, AF_UNIX, SOCK_STREAM, 0) != -1 || errno != EPERM) return "sockets can be opened";
    errno = 0;
    if (mmap(NULL, 4096, PROT_READ | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0) != MAP_FAILED || errno != EPERM) {
        return "memory can be executed";
    }
    void *page = mmap(NULL, 4096, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (page == MAP_FAILED) return "there is no memory";
    errno = 0;
    if (mprotect(page, 4096, PROT_READ | PROT_EXEC) != -1 || errno != EPERM) return "memory can be made executable";
    munmap(page, 4096);
    return NULL;
}

const char *sandbox_enter(size_t memory, char **arguments, char **environment, Sandbox *sandbox) {
    struct stat file;
    if (fstat(STDIN_FILENO, &file) || !S_ISFIFO(file.st_mode) || fstat(STDOUT_FILENO, &file) || !S_ISFIFO(file.st_mode)) {
        return "the input and the output have to be pipes";
    }
    // With this flag, which a process inherits, all memory that can be read can be executed
    int personality_now = personality(0xffffffff);
    if (personality_now == -1 || (personality_now & READ_IMPLIES_EXEC)) return "memory is executable by default";
    const char *problem = check_memory();
    if (problem) return problem;

    wipe(arguments);
    wipe(environment);
    sandbox->has_namespaces = enter_namespaces();
    // Also the error output, so nothing goes past the messages. After the namespaces, which could open something.
    if (syscall(SYS_close_range, 2u, ~0u, 0u)) return "the open files can't be closed";
    problem = drop_rights(memory);
    if (!problem) problem = set_filter();
    if (!problem) problem = try_out();
    return problem;
}
