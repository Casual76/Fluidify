/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * From Square (Lelonio, GPL-3.0-or-later): soloist/seccomp/guard.c as of
 * 62633757 (fa0666d7): the SIGSYS part, as it was but for how it finds the C
 * library's functions and writes its line (once at the start, and write(2):
 * the re-check of 14/12). The private control socket (S8) and everything
 * after it are Fluidify's. See LICENSES/Square-Soloist.md.
 */
/* LD_PRELOAD for Soloist on Android: keeps libsqaudit's SIGSYS handler in
 * place. Everything else about signals is Soloist's own. */
typedef void (*fn_sigaction)(void);
extern void *dlsym(void *, const char *);
extern long write(int, const void *, unsigned long);
extern unsigned long strlen(const char *);
extern int *__errno_location(void);
#define RTLD_NEXT ((void *)-1l)
#define SIGSYS 31
#define EXPORT __attribute__((visibility("default")))
#define ERRNO (*__errno_location())

/* ---------------------------------------------- the C library's functions
 *
 * Each function the guard stands for is found in the C library once, when
 * the guard starts (guard_start, below): the process has one thread then.
 * Never afterwards: dlsym() takes the loader's lock, and a child forked from
 * a process with threads may find it held for ever (re-check of 14/12). One
 * asked for before the start (another library's constructor) is looked up
 * then, still on that single thread; stored atomically either way. */
static int started;
static void *found(void **slot, const char *name) {
    void *f = __atomic_load_n(slot, __ATOMIC_ACQUIRE);
    if (!f && !__atomic_load_n(&started, __ATOMIC_ACQUIRE)) {
        f = dlsym(RTLD_NEXT, name);
        __atomic_store_n(slot, f, __ATOMIC_RELEASE);
    }
    return f;
}
#define REAL(name) ((__typeof__(&name))found(&real_##name, #name))
#define REAL_SLOT(name) static void *real_##name

/* A line, errno left as it was: write(2) only, which a forked child may call
 * (no stdio, no lock, no memory taken). */
static void say(const char *line) {
    int saved = ERRNO;
    if (write(2, line, strlen(line)) < 0) { /* nowhere else to say it */ }
    ERRNO = saved;
}

REAL_SLOT(sigaction);
REAL_SLOT(signal);
REAL_SLOT(sigprocmask);
REAL_SLOT(pthread_sigmask);

EXPORT int sigaction(int sig, const void *act, void *old) {
    if (sig == SIGSYS && act) {
        say("SQSECCOMP kept the SIGSYS handler\n");
        return REAL(sigaction)(sig, (const void *)0, old);
    }
    return REAL(sigaction)(sig, act, old);
}
EXPORT void *signal(int sig, void *handler) {
    if (sig == SIGSYS) return (void *)0;
    return REAL(signal)(sig, handler);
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
    sigset128 c;
    return REAL(sigprocmask)(how, how == 2 /* SIG_SETMASK */ || how == 0 /* SIG_BLOCK */ ? unblock_sys(set, &c) : set, old);
}
EXPORT int pthread_sigmask(int how, const void *set, void *old) {
    sigset128 c;
    return REAL(pthread_sigmask)(how, how == 2 || how == 0 ? unblock_sys(set, &c) : set, old);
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
 * Only the process the launcher started keeps these notes (owner_pid). A
 * child made by fork() shares the parent's epoll sets: a close there must not
 * take the listener out of them, and the lock may have been held by another
 * thread when it was copied. In a child every call here goes straight on.
 *
 * Every call here leaves errno as the call it stands for would: what is done
 * around it (a name asked, a line written, an epoll entry moved) does not
 * show. And none asks the loader for anything once the guard has started.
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
extern int getpid(void);
extern int strcmp(const char *, const char *);
extern int strncmp(const char *, const char *, unsigned long);
extern void *memcpy(void *, const void *, unsigned long);
extern void *memset(void *, int, unsigned long);
extern int fcntl(int, int, ...);
extern int sched_yield(void);

#define AF_UNIX 1
#define AF_INET 2
#define AF_INET6 10
#define SOCK_STREAM 1
#define O_CLOEXEC 02000000
#define F_SETFD 2
#define FD_CLOEXEC 1
#define EPERM 1
#define EACCES 13
#define E2BIG 7
#define ENOSYS 38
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

/* The marker's forms, as bind gave them: the names said back use the same. */
enum { FAMILY_NONE = 0, FAMILY_V4 = 4, FAMILY_V6 = 6 /* ::1 */, FAMILY_V6_MAPPED = 7 /* ::ffff:127.0.0.1 */ };

REAL_SLOT(socket);
REAL_SLOT(epoll_ctl);
REAL_SLOT(bind);
REAL_SLOT(listen);
REAL_SLOT(close);
REAL_SLOT(getsockname);
REAL_SLOT(getpeername);
REAL_SLOT(setsockopt);
REAL_SLOT(getsockopt);
REAL_SLOT(accept4);
REAL_SLOT(posix_spawn);
REAL_SLOT(posix_spawnp);
REAL_SLOT(execve);
REAL_SLOT(execv);
REAL_SLOT(execvp);
REAL_SLOT(execvpe);
REAL_SLOT(fexecve);
REAL_SLOT(execveat);
/* Stood for below, and asked by the helpers before. */
EXPORT int getsockname(int fd, struct address *address, socklen *length);
EXPORT int getsockopt(int fd, int level, int name, void *value, socklen *length);

/* The launcher's listener, from SQ_CONTROL_FD; -1 in --pair (no confinement).
 * Kept open for the whole run (close-on-exec): each bind of the marker gets a
 * copy of it, so a WebSocket server that stops and starts again finds it. */
static int control_fd = -1;
static int owner_pid = -1;

/* What Soloist's children must not inherit. glibc's loader has read them at
 * the start and keeps its own copies: the library path, the preloads and the
 * audit libraries do not change for this process. A child started under
 * Android's linker (crashpad re-runs /proc/self/exe, which is our bionic
 * launcher) would otherwise preload this glibc library and die in the
 * relocation of libsqc.so (the four tombstones of 14/12).
 *
 * And every C library function the guard stands for is found here, once. */
static void find_them_all(void);
__attribute__((constructor)) static void guard_start(void) {
    find_them_all();
    const char *fd = getenv("SQ_CONTROL_FD");
    control_fd = fd ? atoi(fd) : -1;
    owner_pid = getpid();
    if (control_fd >= 0) fcntl(control_fd, F_SETFD, FD_CLOEXEC);
    unsetenv("LD_PRELOAD");
    unsetenv("LD_AUDIT");
    unsetenv("LD_LIBRARY_PATH");
}

/* The process the launcher started, not a child of it made by fork(). */
static int in_owner(void) { return getpid() == owner_pid; }

/* A line with numbers and words in it, as say(): %d, %u and %s only, at most
 * 255 characters, put together here (no stdio: dprintf may take a lock a fork
 * copied held, and is no safer in a signal handler). */
static void sayf(const char *format, ...) {
    int saved = ERRNO;
    char line[256];
    unsigned long n = 0;
    __builtin_va_list args;
    __builtin_va_start(args, format);
    for (const char *f = format; *f && n < sizeof line - 1; f++) {
        if (f[0] != '%' || !f[1]) {
            line[n++] = *f;
            continue;
        }
        f++;
        if (*f == 's') {
            const char *text = __builtin_va_arg(args, const char *);
            for (; text && *text && n < sizeof line - 1; text++) line[n++] = *text;
            continue;
        }
        long long v = *f == 'u' ? (long long)__builtin_va_arg(args, unsigned) : (long long)__builtin_va_arg(args, int);
        unsigned long long u = v < 0 ? 0ull - (unsigned long long)v : (unsigned long long)v;
        char digits[24];
        int k = 0;
        do {
            digits[k++] = (char)('0' + u % 10);
            u /= 10;
        } while (u);
        if (v < 0) digits[k++] = '-';
        while (k && n < sizeof line - 1) line[n++] = digits[--k];
    }
    __builtin_va_end(args);
    if (write(2, line, n) < 0) { /* nowhere else to say it */ }
    ERRNO = saved;
}

static int is_control(int fd) {
    int saved = ERRNO;
    struct address address = {0};
    socklen length = sizeof address;
    int control = REAL(getsockname)(fd, &address, &length) == 0 && address.family == AF_UNIX &&
        length == 15 && strcmp((const char *)address.bytes, "control.sock") == 0;
    ERRNO = saved;
    return control;
}

static int type_of(int fd) {
    int saved = ERRNO;
    int type = 0;
    socklen length = sizeof type;
    int known = REAL(getsockopt)(fd, SOL_SOCKET, SO_TYPE, &type, &length) == 0;
    ERRNO = saved;
    return known ? type & 0xf : -1;
}

/* A few lines, not one every two seconds for ten minutes: counted atomically,
 * from any thread, and never past SAY_AT_MOST + the threads asking at once. */
static unsigned said_listen, said_option, said_bind;
#define SAY_AT_MOST 5
static int may_say(unsigned *said) {
    return __atomic_load_n(said, __ATOMIC_RELAXED) < SAY_AT_MOST && __atomic_fetch_add(said, 1, __ATOMIC_RELAXED) < SAY_AT_MOST;
}

/* --------------------------------------------------- epoll registrations */

#define WATCHED 4096
enum { NOTHING, INET, CONTROL };
struct watch {
    int epfd;
    unsigned int events;
    unsigned long long data;
    unsigned char kind; /* read without the lock by close(): always stored atomically */
};
static struct watch watches[WATCHED];
/* The marker's form each control descriptor stands for (listener copies and their connections). */
static unsigned char family_of[WATCHED];
static char watch_lock;

/* Taken for a few instructions only. Test and test-and-set: a waiting thread
 * reads the lock until it looks free, and only then tries to take it, so the
 * waiters do not pull its cache line from one core to another; between two
 * reads the core is told it may rest (yield on ARM, pause on x86), and every
 * 64 the thread gives its turn away, for a holder that was descheduled.
 * close() asks with [patient] 0: a signal handler that closes a descriptor
 * while its own thread holds the lock gives up on the notes instead of
 * spinning for ever (the epoll entry of a listener copy then stays, as before
 * 14/12). The others wait as long as it takes. */
static void relax(unsigned spins) {
    if (spins % 64 == 63) {
        sched_yield();
        return;
    }
#if defined(__aarch64__) || defined(__arm__)
    __asm__ __volatile__("yield" ::: "memory");
#elif defined(__x86_64__) || defined(__i386__)
    __builtin_ia32_pause();
#endif
}
static int lock(int patient) {
    for (unsigned spins = 0; patient || spins < (1u << 14); spins++) {
        if (!__atomic_load_n(&watch_lock, __ATOMIC_RELAXED) && !__atomic_test_and_set(&watch_lock, __ATOMIC_ACQUIRE)) return 1;
        relax(spins);
    }
    return 0;
}
static void unlock(void) { __atomic_clear(&watch_lock, __ATOMIC_RELEASE); }

static void set_kind(int fd, unsigned char kind) { __atomic_store_n(&watches[fd].kind, kind, __ATOMIC_RELEASE); }

static int family_at(int fd) {
    return fd >= 0 && fd < WATCHED ? __atomic_load_n(&family_of[fd], __ATOMIC_RELAXED) : FAMILY_NONE;
}
static void set_family(int fd, int family) {
    if (fd >= 0 && fd < WATCHED) __atomic_store_n(&family_of[fd], (unsigned char)family, __ATOMIC_RELAXED);
}

/* A new socket starts with nothing noted: what an older one under the same
 * number had is gone with it. */
EXPORT int socket(int domain, int type, int protocol) {
    int fd = REAL(socket)(domain, type, protocol);
    if (control_fd >= 0 && fd >= 0 && fd < WATCHED) {
        int saved = ERRNO;
        if (in_owner() && lock(1)) {
            watches[fd].epfd = -1;
            set_kind(fd, domain == AF_INET || domain == AF_INET6 ? INET : NOTHING);
            unlock();
        }
        ERRNO = saved;
    }
    return fd;
}

EXPORT int epoll_ctl(int epfd, int op, int fd, struct guard_epoll_event *event) {
    int result = REAL(epoll_ctl)(epfd, op, fd, event);
    if (result == 0 && control_fd >= 0 && fd >= 0 && fd < WATCHED) {
        int saved = ERRNO;
        if (in_owner() && lock(1)) {
            if (op == EPOLL_CTL_DEL) {
                if (watches[fd].epfd == epfd) watches[fd].epfd = -1;
            } else if (watches[fd].kind != NOTHING && event && (op == EPOLL_CTL_ADD || watches[fd].epfd == epfd)) {
                watches[fd].epfd = epfd;
                watches[fd].events = event->events;
                watches[fd].data = event->data;
            }
            unlock();
        }
        ERRNO = saved;
    }
    return result;
}

/* ------------------------------------------------------------------ bind */

/* The marker as Soloist may write it: IPv4 127.0.0.1, or IPv6 ::1 or
 * ::ffff:127.0.0.1, port 39716, with the exact length or a larger one (a
 * sockaddr_storage). Returns its FAMILY_ form, or FAMILY_NONE. */
static int v6_loopback(const unsigned char *ip) {
    for (int i = 0; i < 10; i++) if (ip[i]) return FAMILY_NONE;
    if (ip[10] == 0xff && ip[11] == 0xff) return ip[12] == 127 ? FAMILY_V6_MAPPED : FAMILY_NONE;
    if (ip[10] || ip[11] || ip[12] || ip[13] || ip[14]) return FAMILY_NONE;
    return ip[15] == 1 ? FAMILY_V6 : FAMILY_NONE;
}

static int marker_family(const struct address *a, socklen length) {
    if (!a || length < sizeof a->family) return FAMILY_NONE;
    const unsigned char *b = a->bytes;
    if (a->family == AF_INET && length >= 16)
        return b[0] == PORT_HI && b[1] == PORT_LO && b[2] == 127 && b[3] == 0 && b[4] == 0 && b[5] == 1 ? FAMILY_V4 : FAMILY_NONE;
    if (a->family != AF_INET6 || length < 28 || b[0] != PORT_HI || b[1] != PORT_LO) return FAMILY_NONE;
    /* sin6_flowinfo is bytes 2..5, the address bytes 6..21. */
    const unsigned char *ip = b + 6;
    int form = v6_loopback(ip);
    /* ::ffff:127.0.0.1 exactly, as Asio writes the mapped loopback. */
    if (form == FAMILY_V6_MAPPED && !(ip[13] == 0 && ip[14] == 0 && ip[15] == 1)) return FAMILY_NONE;
    return form;
}

/* What is read of an address is only what its length covers. */
static int port_of(const struct address *a, socklen length) {
    if (!a || length < 4 || (a->family != AF_INET && a->family != AF_INET6)) return -1;
    return a->bytes[0] << 8 | a->bytes[1];
}

static const char *where_of(const struct address *a, socklen length) {
    if (!a || length < sizeof a->family) return "none";
    if (a->family == AF_INET) {
        if (length < 8) return "short";
        const unsigned char *ip = a->bytes + 2;
        if (ip[0] == 127) return "loopback";
        if (!ip[0] && !ip[1] && !ip[2] && !ip[3]) return "any";
        return "other";
    }
    if (a->family == AF_INET6) {
        if (length < 24) return "short";
        const unsigned char *ip = a->bytes + 6;
        int zero = 1;
        for (int i = 0; i < 16; i++) zero &= ip[i] == 0;
        if (zero) return "any";
        return v6_loopback(ip) ? "loopback" : "other";
    }
    return "other";
}

static int family_number(const struct address *a, socklen length) {
    return a && length >= sizeof a->family ? a->family : -1;
}

EXPORT int bind(int fd, const struct address *address, socklen length) {
    if (control_fd < 0) return REAL(bind)(fd, address, length);
    int saved = ERRNO;
    int family = marker_family(address, length);
    int type = family ? type_of(fd) : -1;
    if (!family || type != SOCK_STREAM) {
        /* Not the marker, or not a stream (a datagram socket there is not the
         * WebSocket). Said when it may be the WebSocket meant another way (its
         * port), so the next log shows what Soloist asked for. */
        if (port_of(address, length) == CONTROL_PORT && may_say(&said_bind)) {
            sayf("SQGUARD bind unmatched family=%d len=%u port=%d where=%s type=%d\n",
                family_number(address, length), length, CONTROL_PORT, where_of(address, length), type_of(fd));
        }
        ERRNO = saved;
        return REAL(bind)(fd, address, length);
    }
    if (!in_owner()) {
        /* A child of Soloist's: the listener belongs to the process the launcher started. */
        say("SQGUARD bind matched in a child: refused\n");
        ERRNO = EACCES;
        return -1;
    }
    int listener = control_fd;
    if (listener < 0 || !is_control(listener)) {
        say("SQGUARD bind matched but the control socket is gone\n");
        ERRNO = EACCES;
        return -1;
    }

    struct watch seen = {-1, 0, 0, NOTHING};
    if (fd >= 0 && fd < WATCHED && lock(1)) {
        seen = watches[fd];
        watches[fd].epfd = -1;
        set_kind(fd, CONTROL);
        unlock();
    }
    /* Still in that set, under this number and this file? Asked with the
     * same events and data, which changes nothing if so. */
    struct guard_epoll_event event = {seen.events, seen.data};
    int registered = seen.epfd >= 0 && REAL(epoll_ctl)(seen.epfd, EPOLL_CTL_MOD, fd, &event) == 0;

    if (dup3(listener, fd, O_CLOEXEC) < 0) {
        int failed = ERRNO;
        sayf("SQGUARD bind matched but dup3 failed errno=%d\n", failed);
        ERRNO = failed;
        return -1;
    }
    set_family(fd, family);

    /* The old socket's file went with dup3, and its entry with it. */
    const char *epoll = "none";
    if (registered) {
        event.events = seen.events;
        event.data = seen.data;
        if (REAL(epoll_ctl)(seen.epfd, EPOLL_CTL_ADD, fd, &event) == 0) {
            epoll = "moved";
            if (fd < WATCHED && lock(1)) {
                watches[fd].epfd = seen.epfd;
                watches[fd].events = seen.events;
                watches[fd].data = seen.data;
                set_kind(fd, CONTROL);
                unlock();
            }
        } else {
            epoll = "failed";
        }
    }
    sayf("SQGUARD control bind matched family=ipv%d len=%u epoll=%s\n", family == FAMILY_V4 ? 4 : 6, length, epoll);
    ERRNO = saved;
    return 0;
}

/* ---------------------------------------------------------------- listen */

EXPORT int listen(int fd, int backlog) {
    if (control_fd >= 0 && is_control(fd)) {
        say("SQGUARD control listening\n");
        return 0;
    }
    int result = REAL(listen)(fd, backlog);
    if (result != 0 && control_fd >= 0 && ERRNO == EACCES && may_say(&said_listen)) {
        int errno_was = ERRNO;
        struct address address = {0};
        socklen length = sizeof address;
        int named = REAL(getsockname)(fd, &address, &length) == 0;
        if (length > sizeof address) length = sizeof address;
        sayf("SQGUARD listen refused family=%d port=%d where=%s type=%d\n",
            named ? family_number(&address, length) : -1, named ? port_of(&address, length) : -1,
            named ? where_of(&address, length) : "none", type_of(fd));
        ERRNO = errno_was;
    }
    return result;
}

/* A copy of the listener closed by Soloist (its WebSocket server stopped)
 * leaves the listener alive in the launcher's copy, and with it the epoll
 * entry under that number, which a close does not take away while the file
 * lives on: events for a server that is gone, and a new server refused under
 * the same number. Taken out of its set first, in the process the launcher
 * started only (a forked child's close must not touch the sets it shares).
 * Nothing to do, and no system call, for every other descriptor. */
EXPORT int close(int fd) {
    if (control_fd >= 0 && fd >= 0 && fd < WATCHED && fd != control_fd &&
        __atomic_load_n(&watches[fd].kind, __ATOMIC_ACQUIRE) == CONTROL) {
        int saved = ERRNO;
        if (in_owner() && lock(0)) {
            struct watch was = watches[fd];
            set_kind(fd, NOTHING);
            watches[fd].epfd = -1;
            unlock();
            if (was.kind == CONTROL && was.epfd >= 0) {
                struct guard_epoll_event none = {0, 0};
                REAL(epoll_ctl)(was.epfd, EPOLL_CTL_DEL, fd, &none);
            }
            set_family(fd, FAMILY_NONE);
        }
        ERRNO = saved;
    }
    return REAL(close)(fd);
}

/* ------------------------------------------------- names, options, accept */

/* The marker in the form bind was given, with its port (the server's own
 * name) or without (the app at the other end, as 127.0.0.1 or ::1). Copies
 * what fits and returns the whole length, as the kernel does. */
static socklen name_for(struct address *out, socklen capacity, int family, int with_port) {
    struct address a;
    memset(&a, 0, sizeof a);
    socklen length;
    if (family == FAMILY_V6 || family == FAMILY_V6_MAPPED) {
        a.family = AF_INET6;
        unsigned char *ip = a.bytes + 6;
        if (family == FAMILY_V6_MAPPED) {
            ip[10] = 0xff;
            ip[11] = 0xff;
            ip[12] = 127;
        }
        ip[15] = 1;
        length = 28;
    } else {
        a.family = AF_INET;
        a.bytes[2] = 127;
        a.bytes[5] = 1;
        length = 16;
    }
    if (with_port) {
        a.bytes[0] = PORT_HI;
        a.bytes[1] = PORT_LO;
    }
    if (out) memcpy(out, &a, capacity < length ? capacity : length);
    return length;
}

EXPORT int getsockname(int fd, struct address *address, socklen *length) {
    if (control_fd >= 0 && address && length && is_control(fd)) {
        *length = name_for(address, *length, family_at(fd), 1);
        return 0;
    }
    return REAL(getsockname)(fd, address, length);
}

/* The other end of a control connection is the app, on this phone: said as
 * the loopback, in the family the server bound, as the accept below says it,
 * for a server that checks. */
EXPORT int getpeername(int fd, struct address *address, socklen *length) {
    socklen capacity = length ? *length : 0;
    int result = REAL(getpeername)(fd, address, length);
    if (result == 0 && control_fd >= 0 && address && capacity >= sizeof address->family &&
        address->family == AF_UNIX && is_control(fd)) {
        *length = name_for(address, capacity, family_at(fd), 0);
    }
    return result;
}

/* TCP and IP options (no delay, keepalive times, the type of service) mean
 * nothing on a Unix socket, which refuses them: taken as done, so a server
 * that sets them on its connections does not drop them. */
EXPORT int setsockopt(int fd, int level, int name, const void *value, socklen length) {
    int saved = ERRNO;
    int result = REAL(setsockopt)(fd, level, name, value, length);
    if (result != 0 && control_fd >= 0 && is_control(fd)) {
        if (may_say(&said_option)) sayf("SQGUARD control option level=%d opt=%d taken as set\n", level, name);
        ERRNO = saved;
        return 0;
    }
    return result;
}

EXPORT int getsockopt(int fd, int level, int name, void *value, socklen *length) {
    int saved = ERRNO;
    int result = REAL(getsockopt)(fd, level, name, value, length);
    if (result != 0 && control_fd >= 0 && value && length && is_control(fd)) {
        memset(value, 0, *length);
        ERRNO = saved;
        return 0;
    }
    return result;
}

EXPORT int accept4(int fd, struct address *address, socklen *length, int flags) {
    if (control_fd < 0 || !is_control(fd)) return REAL(accept4)(fd, address, length, flags);
    int peer = REAL(accept4)(fd, 0, 0, flags);
    if (peer >= 0) {
        int family = family_at(fd);
        /* A connection: nothing of an older descriptor under its number is its own. */
        if (peer < WATCHED && in_owner() && lock(1)) {
            watches[peer].epfd = -1;
            set_kind(peer, NOTHING);
            unlock();
        }
        set_family(peer, family);
        if (address && length) *length = name_for(address, *length, family, 0);
        say("SQGUARD control connection accepted\n");
    }
    return peer;
}

EXPORT int accept(int fd, struct address *address, socklen *length) {
    return accept4(fd, address, length, 0);
}

/* --------------------------------------------------- spawns and execs */

/* Soloist starts Crashpad's handler by running itself again (/proc/self/exe,
 * that is our launcher, libsqlaunch.so) with --type=crashpad-handler. It would
 * send Spotify crash reports from this phone: never started, whichever way it
 * is asked for (posix_spawn, or fork and any exec, execveat too), and with the
 * flag anywhere among the arguments. Any other run of itself is refused too,
 * the launcher by its path or by its bare name (looked for in PATH): it could
 * not work under the launcher anyway. Crashpad is looked for first, so the
 * line says what it was. */
static int ends_with(const char *text, const char *tail) {
    unsigned long n = strlen(text), m = strlen(tail);
    return n >= m && strcmp(text + n - m, tail) == 0;
}

static int forbidden_spawn(const char *path, char *const argv[]) {
    for (int i = 0; argv && argv[i]; i++) {
        if (strncmp(argv[i], "--type=crashpad-handler", 23) == 0) return 2;
    }
    if (path && ((strncmp(path, "/proc/", 6) == 0 && ends_with(path, "/exe")) || strcmp(path, "libsqlaunch.so") == 0 ||
                 ends_with(path, "/libsqlaunch.so"))) return 1;
    return 0;
}

static int refused(int why) {
    say(why == 2 ? "SQGUARD crashpad blocked\n" : "SQGUARD self run blocked\n");
    return EPERM;
}

/* What a missing function (a C library without it) answers: as the kernel does for an unknown call. */
static int missing(void) {
    ERRNO = ENOSYS;
    return -1;
}

EXPORT int posix_spawn(int *pid, const char *path, const void *actions, const void *attributes,
                       char *const argv[], char *const envp[]) {
    int why = forbidden_spawn(path, argv);
    if (why) return refused(why);
    if (!REAL(posix_spawn)) return ENOSYS;
    return REAL(posix_spawn)(pid, path, actions, attributes, argv, envp);
}

EXPORT int posix_spawnp(int *pid, const char *file, const void *actions, const void *attributes,
                        char *const argv[], char *const envp[]) {
    int why = forbidden_spawn(file, argv);
    if (why) return refused(why);
    if (!REAL(posix_spawnp)) return ENOSYS;
    return REAL(posix_spawnp)(pid, file, actions, attributes, argv, envp);
}

EXPORT int execve(const char *path, char *const argv[], char *const envp[]) {
    int why = forbidden_spawn(path, argv);
    if (why) {
        ERRNO = refused(why);
        return -1;
    }
    return REAL(execve) ? REAL(execve)(path, argv, envp) : missing();
}

EXPORT int execv(const char *path, char *const argv[]) {
    int why = forbidden_spawn(path, argv);
    if (why) {
        ERRNO = refused(why);
        return -1;
    }
    return REAL(execv) ? REAL(execv)(path, argv) : missing();
}

EXPORT int execvp(const char *file, char *const argv[]) {
    int why = forbidden_spawn(file, argv);
    if (why) {
        ERRNO = refused(why);
        return -1;
    }
    return REAL(execvp) ? REAL(execvp)(file, argv) : missing();
}

EXPORT int execvpe(const char *file, char *const argv[], char *const envp[]) {
    int why = forbidden_spawn(file, argv);
    if (why) {
        ERRNO = refused(why);
        return -1;
    }
    return REAL(execvpe) ? REAL(execvpe)(file, argv, envp) : missing();
}

EXPORT int fexecve(int fd, char *const argv[], char *const envp[]) {
    int why = forbidden_spawn(0, argv);
    if (why) {
        ERRNO = refused(why);
        return -1;
    }
    return REAL(fexecve) ? REAL(fexecve)(fd, argv, envp) : missing();
}

/* A path relative to a directory, or none with AT_EMPTY_PATH (then as fexecve: the arguments). */
EXPORT int execveat(int dirfd, const char *path, char *const argv[], char *const envp[], int flags) {
    int why = forbidden_spawn(path, argv);
    if (why) {
        ERRNO = refused(why);
        return -1;
    }
    return REAL(execveat) ? REAL(execveat)(dirfd, path, argv, envp, flags) : missing();
}

/* The list forms, gathered into an array and checked as the others. */
#define LISTED 256
static int gather(const char *first, __builtin_va_list *list, char **args) {
    int n = 0;
    for (const char *a = first; a; a = __builtin_va_arg(*list, const char *)) {
        if (n == LISTED) return -1;
        args[n++] = (char *)a;
    }
    args[n] = 0;
    return n;
}

EXPORT int execl(const char *path, const char *arg, ...) {
    char *args[LISTED + 1];
    __builtin_va_list list;
    __builtin_va_start(list, arg);
    int n = gather(arg, &list, args);
    __builtin_va_end(list);
    if (n < 0) {
        ERRNO = E2BIG;
        return -1;
    }
    return execv(path, args);
}

EXPORT int execlp(const char *file, const char *arg, ...) {
    char *args[LISTED + 1];
    __builtin_va_list list;
    __builtin_va_start(list, arg);
    int n = gather(arg, &list, args);
    __builtin_va_end(list);
    if (n < 0) {
        ERRNO = E2BIG;
        return -1;
    }
    return execvp(file, args);
}

EXPORT int execle(const char *path, const char *arg, ...) {
    char *args[LISTED + 1];
    __builtin_va_list list;
    __builtin_va_start(list, arg);
    int n = gather(arg, &list, args);
    char *const *envp = n < 0 ? 0 : __builtin_va_arg(list, char *const *);
    __builtin_va_end(list);
    if (n < 0) {
        ERRNO = E2BIG;
        return -1;
    }
    return execve(path, args, envp);
}

/* ------------------------------------------------- found once, at the start */

static void find_them_all(void) {
    (void)REAL(sigaction);
    (void)REAL(signal);
    (void)REAL(sigprocmask);
    (void)REAL(pthread_sigmask);
    (void)REAL(socket);
    (void)REAL(epoll_ctl);
    (void)REAL(bind);
    (void)REAL(listen);
    (void)REAL(close);
    (void)REAL(getsockname);
    (void)REAL(getpeername);
    (void)REAL(setsockopt);
    (void)REAL(getsockopt);
    (void)REAL(accept4);
    (void)REAL(posix_spawn);
    (void)REAL(posix_spawnp);
    (void)REAL(execve);
    (void)REAL(execv);
    (void)REAL(execvp);
    (void)REAL(execvpe);
    (void)REAL(fexecve);
    (void)REAL(execveat);
    __atomic_store_n(&started, 1, __ATOMIC_RELEASE);
}
