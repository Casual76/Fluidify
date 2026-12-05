/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * From Square (Lelonio, GPL-3.0-or-later): soloist/seccomp/guard.c as of
 * 62633757 (fa0666d7), unchanged. See LICENSES/Square-Soloist.md.
 */
/* LD_PRELOAD for Soloist on Android: keeps libsqaudit's SIGSYS handler in
 * place. Everything else about signals is Soloist's own. */
typedef void (*fn_sigaction)(void);
extern void *dlsym(void *, const char *);
extern int dprintf(int, const char *, ...);
#define RTLD_NEXT ((void *)-1l)
#define SIGSYS 31
#define EXPORT __attribute__((visibility("default")))
static int (*real_sigaction)(int, const void *, void *);
EXPORT int sigaction(int sig, const void *act, void *old) {
    if (!real_sigaction) real_sigaction = (int (*)(int, const void *, void *))dlsym(RTLD_NEXT, "sigaction");
    if (sig == SIGSYS && act) {
        dprintf(2, "SQSECCOMP kept the SIGSYS handler\n");
        return real_sigaction(sig, (const void *)0, old);
    }
    return real_sigaction(sig, act, old);
}
EXPORT void *signal(int sig, void *handler) {
    if (sig == SIGSYS) return (void *)0;
    static void *(*real_signal)(int, void *);
    if (!real_signal) real_signal = (void *(*)(int, void *))dlsym(RTLD_NEXT, "signal");
    return real_signal(sig, handler);
}

/* A thread with SIGSYS blocked is killed by the kernel when the filter
 * refuses one of its calls, handler or not; so SIGSYS is never blocked. */
typedef struct { unsigned long w[16]; } sigset128;
static const sigset128 *unblock_sys(const sigset128 *set, sigset128 *copy) {
    if (!set) return set;
    *copy = *set;
    copy->w[0] &= ~(1ul << (SIGSYS - 1));
    return copy;
}
EXPORT int sigprocmask(int how, const void *set, void *old) {
    static int (*real)(int, const void *, void *);
    if (!real) real = (int (*)(int, const void *, void *))dlsym(RTLD_NEXT, "sigprocmask");
    sigset128 c;
    return real(how, how == 2 /* SIG_SETMASK */ || how == 0 /* SIG_BLOCK */ ? unblock_sys(set, &c) : set, old);
}
EXPORT int pthread_sigmask(int how, const void *set, void *old) {
    static int (*real)(int, const void *, void *);
    if (!real) real = (int (*)(int, const void *, void *))dlsym(RTLD_NEXT, "pthread_sigmask");
    sigset128 c;
    return real(how, how == 2 || how == 0 ? unblock_sys(set, &c) : set, old);
}


/* Present the launcher's private Unix listener as Soloist's requested IPv4
 * endpoint. Outside pairing the kernel refuses successful inet listen calls,
 * even if a future Soloist no longer calls these glibc symbols. */
typedef unsigned int socklen;
struct address {
    unsigned short family;
    unsigned char bytes[126];
};
extern char *getenv(const char *);
extern int atoi(const char *);
extern int dup3(int, int, int);
extern int close(int);
extern int strcmp(const char *, const char *);
extern void *memcpy(void *, const void *, unsigned long);

#define AF_UNIX 1
#define AF_INET 2
#define O_CLOEXEC 02000000
static const struct address marker = {AF_INET, {0x9b, 0x24, 127, 0, 0, 1}};
static const unsigned int marker_len = 16;

static int is_control(int fd) {
    int (*real_name)(int, void *, socklen *) = dlsym(RTLD_NEXT, "getsockname");
    struct address address = {0};
    socklen length = sizeof address;
    return real_name(fd, &address, &length) == 0 && address.family == AF_UNIX &&
        length == 15 && strcmp((const char *)address.bytes, "control.sock") == 0;
}

EXPORT int bind(int fd, const struct address *address, socklen length) {
    const char *inherited = getenv("SQ_CONTROL_FD");
    if (inherited && address && length == marker_len && address->family == AF_INET &&
        address->bytes[0] == marker.bytes[0] && address->bytes[1] == marker.bytes[1] &&
        address->bytes[2] == 127 && address->bytes[3] == 0 &&
        address->bytes[4] == 0 && address->bytes[5] == 1) {
        int listener = atoi(inherited);
        if (!is_control(listener) || dup3(listener, fd, O_CLOEXEC) < 0) return -1;
        close(listener);
        return 0;
    }
    int (*real_bind)(int, const void *, socklen) = dlsym(RTLD_NEXT, "bind");
    return real_bind(fd, address, length);
}

EXPORT int listen(int fd, int backlog) {
    if (getenv("SQ_CONTROL_FD") && is_control(fd)) return 0;
    int (*real_listen)(int, int) = dlsym(RTLD_NEXT, "listen");
    return real_listen(fd, backlog);
}

EXPORT int getsockname(int fd, struct address *address, socklen *length) {
    if (getenv("SQ_CONTROL_FD") && address && length && is_control(fd)) {
        memcpy(address, &marker, *length < marker_len ? *length : marker_len);
        *length = marker_len;
        return 0;
    }
    int (*real_name)(int, void *, socklen *) = dlsym(RTLD_NEXT, "getsockname");
    return real_name(fd, address, length);
}

static void peer_address(struct address *address, socklen *length, socklen capacity) {
    if (!address || !length) return;
    struct address peer = marker;
    peer.bytes[0] = 0;
    peer.bytes[1] = 0;
    memcpy(address, &peer, capacity < marker_len ? capacity : marker_len);
    *length = marker_len;
}

EXPORT int accept4(int fd, struct address *address, socklen *length, int flags) {
    int (*real)(int, void *, socklen *, int) = dlsym(RTLD_NEXT, "accept4");
    if (!getenv("SQ_CONTROL_FD") || !is_control(fd)) return real(fd, address, length, flags);
    int peer = real(fd, 0, 0, flags);
    if (peer >= 0) peer_address(address, length, length ? *length : 0);
    return peer;
}

EXPORT int accept(int fd, struct address *address, socklen *length) {
    return accept4(fd, address, length, 0);
}
