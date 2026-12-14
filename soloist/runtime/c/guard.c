/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * From Square (Lelonio, GPL-3.0-or-later): soloist/seccomp/guard.c as of
 * 62633757 (fa0666d7): the SIGSYS part, unchanged. The private control socket
 * (S8) and everything after it are Fluidify's. See LICENSES/Square-Soloist.md.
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


/* ------------------------------------------------------------------------
 * The private control socket (S8, made to work on 14/12).
 *
 * Outside pairing the launcher opens the only listener Soloist may have, a
 * Unix socket in its home, and then forbids listen(2) to the whole process.
 * Soloist asks for its WebSocket on 127.0.0.1:39716 (the marker); here that
 * bind becomes the launcher's listener, put in place of Soloist's socket with
 * dup3, and the calls that follow on it answer as for that address.
 *
 * Why the epoll part. Soloist's WebSocket server is Boost.Asio (Beast), whose
 * reactor adds every socket to its epoll set when the socket is *opened*,
 * before the bind. dup3 then closes the file under that number, and the
 * kernel drops it from the set: the listener in its place was never added.
 * Connections then wait in its queue (eight places), accepted by the kernel
 * and never by Soloist, which waits for an epoll event that cannot come: the
 * WebSocket that "never answered" on the S25 on 14/12. So the registrations
 * of new inet sockets are noted, and at the switch the listener takes its
 * socket's place in the same set, with the same events and data.
 *
 * Every line written here starts with SQGUARD and reaches Fluidify's log: no
 * address but the loopback marker, no name, nothing of the account. */
typedef unsigned int socklen;
struct address {
    unsigned short family;
    unsigned char bytes[126];
};
extern char *getenv(const char *);
extern int unsetenv(const char *);
extern int atoi(const char *);
extern int dup3(int, int, int);
extern int strcmp(const char *, const char *);
extern int strncmp(const char *, const char *, unsigned long);
extern void *memcpy(void *, const void *, unsigned long);
extern void *memset(void *, int, unsigned long);
extern int *__errno_location(void);
extern int fcntl(int, int, ...);

#define AF_UNIX 1
#define AF_INET 2
#define AF_INET6 10
#define O_CLOEXEC 02000000
#define F_SETFD 2
#define FD_CLOEXEC 1
#define EPERM 1
#define EACCES 13
#define SOL_SOCKET 1
#define SO_TYPE 3
#define EPOLL_CTL_ADD 1
#define EPOLL_CTL_DEL 2
#define EPOLL_CTL_MOD 3
#define CONTROL_PORT 39716
#define PORT_HI (CONTROL_PORT >> 8)
#define PORT_LO (CONTROL_PORT & 0xff)

/* glibc's struct epoll_event: packed on x86-64 only (the host the native test
 * runs on); aarch64, the phone, has it naturally aligned, 16 bytes. */
#if defined(__x86_64__)
#define EPOLL_PACKED __attribute__((packed))
#else
#define EPOLL_PACKED
#endif
struct guard_epoll_event {
    unsigned int events;
    unsigned long long data;
} EPOLL_PACKED;

static const struct address marker = {AF_INET, {PORT_HI, PORT_LO, 127, 0, 0, 1}};
static const unsigned int marker_len = 16;

/* The launcher's listener, from SQ_CONTROL_FD; -1 in --pair (no confinement).
 * Kept open for the whole run (close-on-exec): each bind of the marker gets a
 * copy of it, so a WebSocket server that stops and starts again finds it. */
static int control_fd = -1;

/* What Soloist's children must not inherit. glibc's loader has read them at
 * the start and keeps its own copies: the library path, the preloads and the
 * audit libraries do not change for this process. A child started under
 * Android's linker (crashpad re-runs /proc/self/exe, which is our bionic
 * launcher) would otherwise preload this glibc library and die in the
 * relocation of libsqc.so (the four tombstones of 14/12). */
__attribute__((constructor)) static void guard_start(void) {
    const char *fd = getenv("SQ_CONTROL_FD");
    control_fd = fd ? atoi(fd) : -1;
    if (control_fd >= 0) fcntl(control_fd, F_SETFD, FD_CLOEXEC);
    unsetenv("LD_PRELOAD");
    unsetenv("LD_AUDIT");
    unsetenv("LD_LIBRARY_PATH");
}

static int is_control(int fd) {
    int (*real_name)(int, void *, socklen *) = dlsym(RTLD_NEXT, "getsockname");
    struct address address = {0};
    socklen length = sizeof address;
    return real_name(fd, &address, &length) == 0 && address.family == AF_UNIX &&
        length == 15 && strcmp((const char *)address.bytes, "control.sock") == 0;
}

/* A few lines, not one every two seconds for ten minutes. */
static int said_listen, said_option, said_bind;
#define SAY_AT_MOST 5

/* --------------------------------------------------- epoll registrations */

#define WATCHED 4096
enum { NOTHING, INET, CONTROL };
struct watch {
    int epfd;
    unsigned int events;
    unsigned long long data;
    unsigned char kind;
};
static struct watch watches[WATCHED];
static char watch_lock;

static void lock(void) {
    while (__atomic_test_and_set(&watch_lock, __ATOMIC_ACQUIRE)) {
    }
}
static void unlock(void) { __atomic_clear(&watch_lock, __ATOMIC_RELEASE); }

static int (*real_epoll(void))(int, int, int, struct guard_epoll_event *) {
    static int (*real)(int, int, int, struct guard_epoll_event *);
    if (!real) real = (int (*)(int, int, int, struct guard_epoll_event *))dlsym(RTLD_NEXT, "epoll_ctl");
    return real;
}

/* A new socket starts with nothing noted: what an older one under the same
 * number had is gone with it. */
EXPORT int socket(int domain, int type, int protocol) {
    static int (*real)(int, int, int);
    if (!real) real = (int (*)(int, int, int))dlsym(RTLD_NEXT, "socket");
    int fd = real(domain, type, protocol);
    if (control_fd >= 0 && fd >= 0 && fd < WATCHED) {
        lock();
        watches[fd].epfd = -1;
        watches[fd].kind = domain == AF_INET || domain == AF_INET6 ? INET : NOTHING;
        unlock();
    }
    return fd;
}

EXPORT int epoll_ctl(int epfd, int op, int fd, struct guard_epoll_event *event) {
    int result = real_epoll()(epfd, op, fd, event);
    if (result == 0 && control_fd >= 0 && fd >= 0 && fd < WATCHED) {
        lock();
        if (op == EPOLL_CTL_DEL) {
            if (watches[fd].epfd == epfd) watches[fd].epfd = -1;
        } else if (watches[fd].kind != NOTHING && event && (op == EPOLL_CTL_ADD || watches[fd].epfd == epfd)) {
            watches[fd].epfd = epfd;
            watches[fd].events = event->events;
            watches[fd].data = event->data;
        }
        unlock();
    }
    return result;
}

/* ------------------------------------------------------------------ bind */

/* The marker as Soloist may write it: IPv4 127.0.0.1, or IPv6 ::1 or
 * ::ffff:127.0.0.1, port 39716, with the exact length or a larger one (a
 * sockaddr_storage). Returns 4 or 6, or 0 for anything else. */
static int marker_family(const struct address *a, socklen length) {
    if (!a) return 0;
    const unsigned char *b = a->bytes;
    if (a->family == AF_INET && length >= marker_len)
        return b[0] == PORT_HI && b[1] == PORT_LO && b[2] == 127 && b[3] == 0 && b[4] == 0 && b[5] == 1 ? 4 : 0;
    if (a->family != AF_INET6 || length < 28 || b[0] != PORT_HI || b[1] != PORT_LO) return 0;
    /* sin6_flowinfo is bytes 2..5, the address bytes 6..21. */
    const unsigned char *ip = b + 6;
    int loopback = 1, mapped = 1;
    for (int i = 0; i < 16; i++) {
        if (ip[i] != (i == 15 ? 1 : 0)) loopback = 0;
        unsigned char want = i < 10 ? 0 : i < 12 ? 0xff : i == 12 ? 127 : i == 15 ? 1 : 0;
        if (ip[i] != want) mapped = 0;
    }
    return loopback || mapped ? 6 : 0;
}

static int port_of(const struct address *a) {
    return a && (a->family == AF_INET || a->family == AF_INET6) ? a->bytes[0] << 8 | a->bytes[1] : -1;
}

static const char *where_of(const struct address *a) {
    if (!a) return "none";
    if (a->family == AF_INET) {
        const unsigned char *ip = a->bytes + 2;
        if (ip[0] == 127) return "loopback";
        if (!ip[0] && !ip[1] && !ip[2] && !ip[3]) return "any";
        return "other";
    }
    if (a->family == AF_INET6) {
        const unsigned char *ip = a->bytes + 6;
        int zero = 1;
        for (int i = 0; i < 16; i++) zero &= ip[i] == 0;
        if (zero) return "any";
        return marker_family(a, 28) ? "loopback" : "other";
    }
    return "other";
}

static int type_of(int fd) {
    int (*real)(int, int, int, void *, socklen *) = dlsym(RTLD_NEXT, "getsockopt");
    int type = 0;
    socklen length = sizeof type;
    return real(fd, SOL_SOCKET, SO_TYPE, &type, &length) == 0 ? type & 0xf : -1;
}

EXPORT int bind(int fd, const struct address *address, socklen length) {
    int (*real_bind)(int, const void *, socklen) = dlsym(RTLD_NEXT, "bind");
    if (control_fd < 0) return real_bind(fd, address, length);
    int family = marker_family(address, length);
    if (!family) {
        /* Not the marker. Said when it may be the WebSocket meant another
         * way (its port), so the next log shows what Soloist asked for. */
        if (port_of(address) == CONTROL_PORT && said_bind++ < SAY_AT_MOST) {
            dprintf(2, "SQGUARD bind unmatched family=%d len=%u port=%d where=%s type=%d\n",
                address->family, length, CONTROL_PORT, where_of(address), type_of(fd));
        }
        return real_bind(fd, address, length);
    }
    int listener = control_fd;
    if (listener < 0 || !is_control(listener)) {
        dprintf(2, "SQGUARD bind matched but the control socket is gone\n");
        *__errno_location() = EACCES;
        return -1;
    }

    struct watch seen;
    lock();
    seen = fd >= 0 && fd < WATCHED ? watches[fd] : (struct watch){-1, 0, 0, NOTHING};
    if (fd >= 0 && fd < WATCHED) {
        watches[fd].epfd = -1;
        watches[fd].kind = CONTROL;
    }
    unlock();
    /* Still in that set, under this number and this file? Asked with the
     * same events and data, which changes nothing if so. */
    struct guard_epoll_event event = {seen.events, seen.data};
    int registered = seen.epfd >= 0 && real_epoll()(seen.epfd, EPOLL_CTL_MOD, fd, &event) == 0;

    if (dup3(listener, fd, O_CLOEXEC) < 0) {
        dprintf(2, "SQGUARD bind matched but dup3 failed errno=%d\n", *__errno_location());
        return -1;
    }

    /* The old socket's file went with dup3, and its entry with it. */
    const char *epoll = "none";
    if (registered) {
        event.events = seen.events;
        event.data = seen.data;
        if (real_epoll()(seen.epfd, EPOLL_CTL_ADD, fd, &event) == 0) {
            epoll = "moved";
            if (fd < WATCHED) {
                lock();
                watches[fd] = (struct watch){seen.epfd, seen.events, seen.data, CONTROL};
                unlock();
            }
        } else {
            epoll = "failed";
        }
    }
    dprintf(2, "SQGUARD control bind matched family=ipv%d len=%u epoll=%s\n", family, length, epoll);
    return 0;
}

/* ---------------------------------------------------------------- listen */

EXPORT int listen(int fd, int backlog) {
    if (control_fd >= 0 && is_control(fd)) {
        dprintf(2, "SQGUARD control listening\n");
        return 0;
    }
    int (*real_listen)(int, int) = dlsym(RTLD_NEXT, "listen");
    int result = real_listen(fd, backlog);
    if (result != 0 && control_fd >= 0 && *__errno_location() == EACCES && said_listen++ < SAY_AT_MOST) {
        int errno_was = *__errno_location();
        int (*real_name)(int, void *, socklen *) = dlsym(RTLD_NEXT, "getsockname");
        struct address address = {0};
        socklen length = sizeof address;
        int named = real_name(fd, &address, &length) == 0;
        dprintf(2, "SQGUARD listen refused family=%d port=%d where=%s type=%d\n",
            named ? address.family : -1, named ? port_of(&address) : -1, named ? where_of(&address) : "none", type_of(fd));
        *__errno_location() = errno_was;
    }
    return result;
}

/* A copy of the listener closed by Soloist (its WebSocket server stopped)
 * leaves the listener alive in the launcher's copy, and with it the epoll
 * entry under that number, which a close does not take away while the file
 * lives on: events for a server that is gone, and a new server refused under
 * the same number. Taken out of its set first. Nothing to do, and no system
 * call, for every other descriptor. */
EXPORT int close(int fd) {
    static int (*real)(int);
    if (!real) real = (int (*)(int))dlsym(RTLD_NEXT, "close");
    if (control_fd >= 0 && fd >= 0 && fd < WATCHED && fd != control_fd &&
        __atomic_load_n(&watches[fd].kind, __ATOMIC_RELAXED) == CONTROL) {
        lock();
        struct watch was = watches[fd];
        watches[fd].kind = NOTHING;
        watches[fd].epfd = -1;
        unlock();
        if (was.kind == CONTROL && was.epfd >= 0) {
            struct guard_epoll_event none = {0, 0};
            real_epoll()(was.epfd, EPOLL_CTL_DEL, fd, &none);
        }
    }
    return real(fd);
}

/* ------------------------------------------------- names, options, accept */

EXPORT int getsockname(int fd, struct address *address, socklen *length) {
    if (control_fd >= 0 && address && length && is_control(fd)) {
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

/* The other end of a control connection is the app, on this phone: said as
 * 127.0.0.1, as the accept below says it, for a server that checks. */
EXPORT int getpeername(int fd, struct address *address, socklen *length) {
    int (*real)(int, void *, socklen *) = dlsym(RTLD_NEXT, "getpeername");
    socklen capacity = length ? *length : 0;
    int result = real(fd, address, length);
    if (result == 0 && control_fd >= 0 && address && address->family == AF_UNIX && is_control(fd)) {
        peer_address(address, length, capacity);
    }
    return result;
}

/* TCP and IP options (no delay, keepalive times, the type of service) mean
 * nothing on a Unix socket, which refuses them: taken as done, so a server
 * that sets them on its connections does not drop them. */
EXPORT int setsockopt(int fd, int level, int name, const void *value, socklen length) {
    int (*real)(int, int, int, const void *, socklen) = dlsym(RTLD_NEXT, "setsockopt");
    int result = real(fd, level, name, value, length);
    if (result != 0 && control_fd >= 0 && is_control(fd)) {
        if (said_option++ < SAY_AT_MOST) dprintf(2, "SQGUARD control option level=%d name=%d taken as set\n", level, name);
        return 0;
    }
    return result;
}

EXPORT int getsockopt(int fd, int level, int name, void *value, socklen *length) {
    int (*real)(int, int, int, void *, socklen *) = dlsym(RTLD_NEXT, "getsockopt");
    int result = real(fd, level, name, value, length);
    if (result != 0 && control_fd >= 0 && value && length && is_control(fd)) {
        memset(value, 0, *length);
        return 0;
    }
    return result;
}

EXPORT int accept4(int fd, struct address *address, socklen *length, int flags) {
    int (*real)(int, void *, socklen *, int) = dlsym(RTLD_NEXT, "accept4");
    if (control_fd < 0 || !is_control(fd)) return real(fd, address, length, flags);
    int peer = real(fd, 0, 0, flags);
    if (peer >= 0) {
        peer_address(address, length, length ? *length : 0);
        dprintf(2, "SQGUARD control connection accepted\n");
    }
    return peer;
}

EXPORT int accept(int fd, struct address *address, socklen *length) {
    return accept4(fd, address, length, 0);
}

/* ---------------------------------------------------------------- spawns */

/* Soloist starts Crashpad's handler by running itself again (/proc/self/exe,
 * that is our launcher) with --type=crashpad-handler. It would send Spotify
 * crash reports from this phone: never started. The same for any other run
 * of itself, which could not work under the launcher anyway. */
static int forbidden_spawn(const char *path, char *const argv[]) {
    if (path && strcmp(path, "/proc/self/exe") == 0) return 1;
    for (int i = 0; argv && argv[i]; i++) {
        if (strncmp(argv[i], "--type=crashpad-handler", 23) == 0) return 2;
    }
    return 0;
}

EXPORT int posix_spawn(int *pid, const char *path, const void *actions, const void *attributes,
                       char *const argv[], char *const envp[]) {
    int why = forbidden_spawn(path, argv);
    if (why) {
        dprintf(2, why == 2 ? "SQGUARD crashpad blocked\n" : "SQGUARD self run blocked\n");
        return EPERM;
    }
    int (*real)(int *, const char *, const void *, const void *, char *const[], char *const[]) =
        dlsym(RTLD_NEXT, "posix_spawn");
    return real(pid, path, actions, attributes, argv, envp);
}

EXPORT int posix_spawnp(int *pid, const char *file, const void *actions, const void *attributes,
                        char *const argv[], char *const envp[]) {
    int why = forbidden_spawn(file, argv);
    if (why) {
        dprintf(2, why == 2 ? "SQGUARD crashpad blocked\n" : "SQGUARD self run blocked\n");
        return EPERM;
    }
    int (*real)(int *, const char *, const void *, const void *, char *const[], char *const[]) =
        dlsym(RTLD_NEXT, "posix_spawnp");
    return real(pid, file, actions, attributes, argv, envp);
}
