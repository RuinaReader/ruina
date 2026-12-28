// Test: starts a program in a system where no process can get a filter of its own (as an old kernel or a strict container)
#include <errno.h>
#include <seccomp.h>
#include <sys/prctl.h>
#include <unistd.h>
int main(int c, char **v) {
    scmp_filter_ctx f = seccomp_init(SCMP_ACT_ALLOW);
    if (seccomp_rule_add(f, SCMP_ACT_ERRNO(EINVAL), SCMP_SYS(seccomp), 0) || seccomp_load(f)) return 1;
    execv(v[1], v + 1);
    return 1;
}
