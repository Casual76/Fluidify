/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * The native test of libsqguard (soloist/runtime/c/guard.c), built for the
 * machine the unit tests run on (Linux) by SoloistGuardNativeTest.
 *
 *   guard_harness launch <case> <guard.so>
 *
 * does what libsqlaunch does before Soloist runs: the private listener
 * "control.sock" in the current directory (listen 8, its number in
 * SQ_CONTROL_FD), the kernel filter that refuses every other listen(2), then
 * runs itself again with the guard preloaded:
 *
 *   guard_harness run <case>
 *
 * which does what Boost.Asio does for Soloist's WebSocket: a socket opened
 * and added to an epoll set (edge-triggered) *before* its bind to
 * 127.0.0.1:39716, then the listen, an accept driven by epoll, the TCP
 * option on the connection. Before 14/12 the epoll wait never woke: that is
 * the WebSocket that never answered on the S25. Prints OK or FAIL <why>.
 *
 * The cases after the review of 14/12: a forked child closing its copies,
 * errno, a datagram socket on the marker, an address shorter than its family,
 * the names said in the family bound, Crashpad by spawn and by every exec,
 * and the launcher's own refusal (runtime/c/launch_crashpad.h).
 *
 * After its re-check (NEON-2): errno set to a value no call sets before each
 * call, children forked while other threads are in the guard, execveat and the
 * launcher's bare name, and in every case the loader never asked by the guard
 * once it has started: this program's own dlsym() stands in for the loader's
 * (the guard's calls bind to it) and counts, in memory its children share.
 * Built with -rdynamic, so the guard sees it.
 */
#define _GNU_SOURCE
#include <arpa/inet.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/filter.h>
#include <linux/seccomp.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <pthread.h>
#include <signal.h>
#include <spawn.h>
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/epoll.h>
#include <sys/mman.h>
#include <sys/prctl.h>
#include <sys/socket.h>
#include <sys/syscall.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <unistd.h>

#include "../../../runtime/c/launch_crashpad.h"

extern char **environ;

#define PORT 39716
/* An errno no call sets: still there after a call that succeeded, or the guard wrote it. */
#define SENTINEL 4321

static int fail(const char *why) {
    printf("FAIL %s (errno %d)\n", why, errno);
    fflush(stdout);
    return 1;
}

/* ------------------------------------------------------ the loader, watched */

/* How many times the guard asked the loader for a symbol since this program's
 * main() began: in a shared page, so a forked child's calls count too. The
 * guard resolves what it needs once, when it starts (review of 14/12): asking
 * later is not safe in a child forked from a process with threads. */
static volatile int *loader_calls;
static int counting;

void *dlsym(void *handle, const char *name) {
    static void *(*real)(void *, const char *);
    static void *libc;
    if (!real) {
        libc = dlopen("libc.so.6", RTLD_NOW | RTLD_NOLOAD);
        real = (void *(*)(void *, const char *))dlvsym(libc, "dlsym", "GLIBC_2.34");
        if (!real) real = (void *(*)(void *, const char *))dlvsym(libc, "dlsym", "GLIBC_2.17");
        if (!real) real = (void *(*)(void *, const char *))dlvsym(libc, "dlsym", "GLIBC_2.2.5");
    }
    if (counting && loader_calls) __atomic_fetch_add(loader_calls, 1, __ATOMIC_RELAXED);
    /* The guard asks for the next definition: libc's, as the loader would give it. */
    return real(handle == RTLD_NEXT ? libc : handle, name);
}

/* ------------------------------------------------------------ the launcher */

static int launch(const char *which, const char *guard, char *self) {
    struct sockaddr_un address = { .sun_family = AF_UNIX, .sun_path = "control.sock" };
    int listener = socket(AF_UNIX, SOCK_STREAM | SOCK_NONBLOCK, 0);
    unlink(address.sun_path);
    if (listener < 0 || bind(listener, (struct sockaddr *)&address, sizeof address) != 0 || listen(listener, 8) != 0) {
        return fail("launcher listener");
    }
    char fd[16];
    snprintf(fd, sizeof fd, "%d", listener);
    setenv("SQ_CONTROL_FD", fd, 1);
    struct sock_filter rules[] = {
        BPF_STMT(BPF_LD | BPF_W | BPF_ABS, offsetof(struct seccomp_data, nr)),
        BPF_JUMP(BPF_JMP | BPF_JEQ | BPF_K, __NR_listen, 0, 1),
        BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_ERRNO | EACCES),
        BPF_STMT(BPF_RET | BPF_K, SECCOMP_RET_ALLOW),
    };
    struct sock_fprog filter = { .len = sizeof rules / sizeof *rules, .filter = rules };
    if (prctl(PR_SET_NO_NEW_PRIVS, 1, 0, 0, 0) != 0 || prctl(PR_SET_SECCOMP, SECCOMP_MODE_FILTER, &filter) != 0) {
        printf("NOTE seccomp unavailable\n");
        setenv("SQ_TEST_NO_SECCOMP", "1", 1);
    }
    setenv("LD_PRELOAD", guard, 1);
    /* Empty: the loader takes no audit library, but the name is in the environment, as on the phone. */
    setenv("LD_AUDIT", "", 1);
    setenv("LD_LIBRARY_PATH", "/nonexistent-soloist-lib", 1);
    fflush(stdout);
    char *argv[] = { self, "run", (char *)which, NULL };
    execv(self, argv);
    return fail("exec");
}

/* --------------------------------------------------------- Soloist's side */

/* The marker in the form a case binds it: 4 (127.0.0.1), 6 (::1), 7 (::ffff:127.0.0.1). */
static int form_of(const char *which) {
    if (strcmp(which, "v6loopback") == 0) return 6;
    if (strcmp(which, "v6mapped") == 0) return 7;
    return 4;
}

/* The WebSocket as Asio opens it: socket, epoll, options, bind, listen. */
static int open_server(int epoll, int form, socklen_t length, unsigned long long data) {
    int server = socket(form == 4 ? AF_INET : AF_INET6, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (server < 0) return -1;
    struct epoll_event event = { .events = EPOLLIN | EPOLLERR | EPOLLHUP | EPOLLPRI | EPOLLET, .data.u64 = data };
    if (epoll_ctl(epoll, EPOLL_CTL_ADD, server, &event) != 0) return -2;
    int one = 1;
    setsockopt(server, SOL_SOCKET, SO_REUSEADDR, &one, sizeof one);
    struct sockaddr_storage at;
    memset(&at, 0, sizeof at);
    if (form == 4) {
        struct sockaddr_in *v4 = (struct sockaddr_in *)&at;
        v4->sin_family = AF_INET;
        v4->sin_port = htons(PORT);
        v4->sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    } else {
        struct sockaddr_in6 *v6 = (struct sockaddr_in6 *)&at;
        v6->sin6_family = AF_INET6;
        v6->sin6_port = htons(PORT);
        if (form == 6) v6->sin6_addr = in6addr_loopback;
        else inet_pton(AF_INET6, "::ffff:127.0.0.1", &v6->sin6_addr);
    }
    if (bind(server, (struct sockaddr *)&at, length) != 0) return -3;
    if (listen(server, 4096) != 0) return -4;
    int flags = fcntl(server, F_GETFL);
    fcntl(server, F_SETFL, flags | O_NONBLOCK);
    return server;
}

/* The app's side: the private socket, as SoloistSocket's UnixSocket. */
static int connect_app(void) {
    struct sockaddr_un address = { .sun_family = AF_UNIX, .sun_path = "control.sock" };
    int client = socket(AF_UNIX, SOCK_STREAM, 0);
    if (client < 0 || connect(client, (struct sockaddr *)&address, sizeof address) != 0) return -1;
    return client;
}

/* The loopback in the form bound, with [port] (or 0 for the app's end). */
static int is_loopback(const struct sockaddr_storage *at, socklen_t length, int form, int port) {
    if (form == 4) {
        const struct sockaddr_in *v4 = (const struct sockaddr_in *)at;
        return length == sizeof *v4 && v4->sin_family == AF_INET && ntohs(v4->sin_port) == port &&
            v4->sin_addr.s_addr == htonl(INADDR_LOOPBACK);
    }
    const struct sockaddr_in6 *v6 = (const struct sockaddr_in6 *)at;
    struct in6_addr want = in6addr_loopback;
    if (form == 7) inet_pton(AF_INET6, "::ffff:127.0.0.1", &want);
    return length == sizeof *v6 && v6->sin6_family == AF_INET6 && ntohs(v6->sin6_port) == port &&
        memcmp(&v6->sin6_addr, &want, sizeof want) == 0;
}

/* One connection served as Asio serves it: woken by epoll, accepted, its option set, a byte each way. */
static int serve_one(int epoll, int server, unsigned long long data, int form) {
    int client = connect_app();
    if (client < 0) return fail("app connect");
    struct epoll_event got;
    int n = epoll_wait(epoll, &got, 1, 2000);
    if (n != 1) return fail("no epoll event for the waiting connection");
    if (got.data.u64 != data || !(got.events & EPOLLIN)) return fail("epoll event not the server's");
    struct sockaddr_storage peer;
    socklen_t peer_length = sizeof peer;
    int connection = accept(server, (struct sockaddr *)&peer, &peer_length);
    if (connection < 0) return fail("accept");
    if (!is_loopback(&peer, peer_length, form, 0)) return fail("accepted peer not the loopback of the family bound");
    int one = 1;
    if (setsockopt(connection, IPPROTO_TCP, TCP_NODELAY, &one, sizeof one) != 0) return fail("TCP_NODELAY refused");
    memset(&peer, 0, sizeof peer);
    peer_length = sizeof peer;
    if (getpeername(connection, (struct sockaddr *)&peer, &peer_length) != 0 || !is_loopback(&peer, peer_length, form, 0)) {
        return fail("getpeername not the loopback of the family bound");
    }
    char byte = 'q';
    if (write(client, &byte, 1) != 1 || read(connection, &byte, 1) != 1 || byte != 'q') return fail("app to Soloist");
    byte = 'a';
    if (write(connection, &byte, 1) != 1 || read(client, &byte, 1) != 1 || byte != 'a') return fail("Soloist to app");
    close(connection);
    close(client);
    return 0;
}

static int check_name(int server, int form) {
    struct sockaddr_storage name;
    socklen_t length = sizeof name;
    if (getsockname(server, (struct sockaddr *)&name, &length) != 0 || !is_loopback(&name, length, form, PORT)) {
        return fail("getsockname not the marker as bound");
    }
    return 0;
}

/* ------------------------------------------------------------- Crashpad */

/* A forked child runs [exec]: refused with EPERM, it exits 42; anything else is a failure. */
static int refused_in_child(const char *what, void (*exec)(void)) {
    fflush(stdout);
    pid_t child = fork();
    if (child < 0) return fail("fork");
    if (child == 0) {
        errno = 0;
        exec();
        _exit(errno == EPERM ? 42 : 1);
    }
    int status;
    if (waitpid(child, &status, 0) != child || !WIFEXITED(status) || WEXITSTATUS(status) != 42) {
        printf("FAIL %s was not refused (status %d)\n", what, status);
        return 1;
    }
    return 0;
}

static char *crash_self[] = { "/proc/self/exe", "--type=crashpad-handler", "--database=/nowhere", NULL };
static char *crash_late[] = { "true", "x", "--type=crashpad-handler", NULL };
static char *self_only[] = { "/proc/self/exe", NULL };
static void by_execv(void) { execv("/proc/self/exe", crash_self); }
static void by_execve(void) { execve("/bin/true", crash_late, environ); }
static void by_execvp(void) { execvp("true", crash_late); }
static void by_execvpe(void) { execvpe("true", crash_late, environ); }
static void by_execl(void) { execl("/bin/true", "true", "--type=crashpad-handler", (char *)NULL); }
static void by_execlp(void) { execlp("true", "true", "x", "--type=crashpad-handler", (char *)NULL); }
static void by_execle(void) { execle("/bin/true", "true", "--type=crashpad-handler", (char *)NULL, environ); }
static void by_fexecve(void) {
    int fd = open("/bin/true", O_RDONLY | O_CLOEXEC);
    fexecve(fd, crash_late, environ);
}
static void self_by_execv(void) { execv("/proc/self/exe", self_only); }
static void by_execveat(void) { execveat(AT_FDCWD, "/bin/true", crash_late, environ, 0); }
static void self_by_execveat(void) { execveat(AT_FDCWD, "/proc/self/exe", self_only, environ, 0); }
static char *bare_launcher[] = { "libsqlaunch.so", "/data/soloist", NULL };
static void bare_by_execvp(void) { execvp("libsqlaunch.so", bare_launcher); }

static int ordinary_in_child(void) {
    fflush(stdout);
    pid_t child = fork();
    if (child == 0) {
        char *argv[] = { "true", NULL };
        execv("/bin/true", argv);
        _exit(1);
    }
    int status;
    return child > 0 && waitpid(child, &status, 0) == child && WIFEXITED(status) && WEXITSTATUS(status) == 0;
}

/* Crashpad's handler, however it is asked for, and any run of Soloist again: 12 «crashpad blocked», 6 «self run blocked». */
static int spawns(void) {
    pid_t pid;
    /* The flag wins over the path: this is Crashpad, and the line says so. */
    if (posix_spawn(&pid, "/proc/self/exe", NULL, NULL, crash_self, environ) != EPERM) return fail("crashpad handler spawned");
    if (posix_spawn(&pid, "/proc/self/exe", NULL, NULL, self_only, environ) != EPERM) return fail("self run spawned");
    char *other[] = { "true", "--type=crashpad-handler", NULL };
    if (posix_spawnp(&pid, "true", NULL, NULL, other, environ) != EPERM) return fail("crashpad by name spawned");
    char *launcher[] = { "libsqlaunch.so", "/data/soloist", "--type=crashpad-handler", NULL };
    if (posix_spawn(&pid, "/data/app/x/lib/arm64/libsqlaunch.so", NULL, NULL, launcher, environ) != EPERM) {
        return fail("crashpad through the launcher spawned");
    }
    char *launcher_again[] = { "libsqlaunch.so", NULL };
    if (posix_spawn(&pid, "/data/app/x/lib/arm64/libsqlaunch.so", NULL, NULL, launcher_again, environ) != EPERM) {
        return fail("the launcher run again");
    }
    /* Its bare name, looked for in PATH. */
    if (posix_spawnp(&pid, "libsqlaunch.so", NULL, NULL, bare_launcher, environ) != EPERM) return fail("the launcher by its bare name spawned");
    if (refused_in_child("execv", by_execv) || refused_in_child("execve", by_execve) ||
        refused_in_child("execvp", by_execvp) || refused_in_child("execvpe", by_execvpe) ||
        refused_in_child("execl", by_execl) || refused_in_child("execlp", by_execlp) ||
        refused_in_child("execle", by_execle) || refused_in_child("fexecve", by_fexecve) ||
        refused_in_child("self run by execv", self_by_execv) || refused_in_child("execveat", by_execveat) ||
        refused_in_child("self run by execveat", self_by_execveat) || refused_in_child("the bare name by execvp", bare_by_execvp)) {
        return 1;
    }
    char *fine[] = { "true", NULL };
    int status;
    if (posix_spawnp(&pid, "true", NULL, NULL, fine, environ) != 0 || waitpid(pid, &status, 0) != pid) {
        return fail("an ordinary spawn refused");
    }
    if (!ordinary_in_child()) return fail("an ordinary exec refused");
    return 0;
}

/* The launcher's own rule (launch_crashpad.h): the flag anywhere, a first «--type=». */
static int launcher_rule(void) {
    char *first[] = { "libsqlaunch.so", "--type=crashpad-handler", NULL };
    char *later[] = { "libsqlaunch.so", "/data/soloist", "--type=crashpad-handler", "--database=/x", NULL };
    char *renderer[] = { "libsqlaunch.so", "--type=renderer", NULL };
    char *own[] = { "libsqlaunch.so", "/data/soloist", "/lib/ld-linux-aarch64.so.1", "--library-path", "/lib", "@BIN",
                    "-n", "Galaxy S25 · Soloist", "-k", "sk-x", "-w", "127.0.0.1:39716", NULL };
    if (!launched_as_crashpad(2, first) || !launched_as_crashpad(4, later) || !launched_as_crashpad(2, renderer)) {
        return fail("the launcher would run as Crashpad's handler");
    }
    if (launched_as_crashpad(12, own)) return fail("the launcher refuses its own run");
    return 0;
}

/* ------------------------------------------------ fork among threads */

static volatile int hammering = 1;

/* What Asio's threads do all the time: sockets opened, put in an epoll set and
 * closed (each a turn of the guard's lock), and the server's name asked. */
static void *hammer(void *arg) {
    int epoll = *(int *)arg;
    while (__atomic_load_n(&hammering, __ATOMIC_RELAXED)) {
        int fd = socket(AF_INET, SOCK_STREAM | SOCK_CLOEXEC, 0);
        struct epoll_event event = { .events = EPOLLIN, .data.u64 = 1 };
        if (fd >= 0) {
            epoll_ctl(epoll, EPOLL_CTL_ADD, fd, &event);
            close(fd);
        }
    }
    return NULL;
}

static void *naming(void *arg) {
    int server = *(int *)arg;
    while (__atomic_load_n(&hammering, __ATOMIC_RELAXED)) {
        struct sockaddr_storage name;
        socklen_t length = sizeof name;
        getsockname(server, (struct sockaddr *)&name, &length);
    }
    return NULL;
}

/* Waits up to [ms] for [child]; 1 with its status, 0 if it is still there. */
static int exited_within(pid_t child, int ms, int *status) {
    for (int waited = 0; waited <= ms; waited++) {
        pid_t got = waitpid(child, status, WNOHANG);
        if (got == child) return 1;
        if (got < 0) return 0;
        usleep(1000);
    }
    return 0;
}

/* Children forked while three other threads are inside the guard, each doing what a
 * child does before its exec (a socket of its own, its copies closed, the marker asked
 * for) and then an exec: none may hang on a lock the fork copied held, nor touch the
 * parent's epoll set. */
static int fork_among_threads(int epoll, unsigned long long data) {
    int server = open_server(epoll, 4, sizeof(struct sockaddr_in), data);
    if (server < 0) return fail("open the server");
    int other = epoll_create1(EPOLL_CLOEXEC);
    pthread_t threads[3];
    if (pthread_create(&threads[0], NULL, hammer, &other) || pthread_create(&threads[1], NULL, hammer, &other) ||
        pthread_create(&threads[2], NULL, naming, &server)) {
        return fail("threads");
    }
    int failed = 0;
    for (int i = 0; i < 64 && !failed; i++) {
        fflush(stdout);
        pid_t child = fork();
        if (child < 0) {
            failed = fail("fork");
            break;
        }
        if (child == 0) {
            int own = socket(AF_INET, SOCK_STREAM, 0);
            close(own);
            close(server);
            int again = socket(AF_INET, SOCK_STREAM, 0);
            struct sockaddr_in at = { .sin_family = AF_INET, .sin_port = htons(PORT), .sin_addr.s_addr = htonl(INADDR_LOOPBACK) };
            if (bind(again, (struct sockaddr *)&at, sizeof at) == 0) _exit(4);
            char *argv[] = { "true", NULL };
            execv("/bin/true", argv);
            _exit(3);
        }
        int status = 0;
        if (!exited_within(child, 5000, &status)) {
            kill(child, SIGKILL);
            waitpid(child, &status, 0);
            printf("FAIL a child forked among threads hung (fork %d)\n", i);
            failed = 1;
        } else if (!WIFEXITED(status) || WEXITSTATUS(status) != 0) {
            printf("FAIL a child forked among threads ended with status %d (fork %d)\n", status, i);
            failed = 1;
        }
    }
    __atomic_store_n(&hammering, 0, __ATOMIC_RELAXED);
    for (int i = 0; i < 3; i++) pthread_join(threads[i], NULL);
    if (failed) return 1;
    /* The children's closes left the server in the parent's set. */
    return serve_one(epoll, server, data, 4);
}

/* --------------------------------------------------------------- the cases */

static int run(const char *which) {
    loader_calls = mmap(NULL, sizeof *loader_calls, PROT_READ | PROT_WRITE, MAP_SHARED | MAP_ANONYMOUS, -1, 0);
    if (loader_calls == MAP_FAILED) return fail("shared page");
    counting = 1;
    int seccomp = getenv("SQ_TEST_NO_SECCOMP") == NULL;
    if (!getenv("SQ_CONTROL_FD")) return fail("SQ_CONTROL_FD lost");
    int epoll = epoll_create1(EPOLL_CLOEXEC);
    if (epoll < 0) return fail("epoll");
    unsigned long long data = 0xabcdef0123ull;

    if (strcmp(which, "v4") == 0 || strcmp(which, "v4storage") == 0 || strcmp(which, "v6mapped") == 0 ||
        strcmp(which, "v6loopback") == 0) {
        int form = form_of(which);
        socklen_t length = strcmp(which, "v4") == 0 ? sizeof(struct sockaddr_in)
            : strcmp(which, "v4storage") == 0 ? sizeof(struct sockaddr_storage) : sizeof(struct sockaddr_in6);
        int server = open_server(epoll, form, length, data);
        if (server < 0) {
            printf("open_server step %d\n", -server);
            return fail("open the server");
        }
        if (check_name(server, form) || serve_one(epoll, server, data, form)) return 1;
        /* A second connection, as after a reconnection of the app. */
        if (serve_one(epoll, server, data, form)) return 1;
        if (strcmp(which, "v4") == 0) {
            /* What crashpad's handler, run under Android's linker, died of. */
            if (getenv("LD_PRELOAD") || getenv("LD_AUDIT") || getenv("LD_LIBRARY_PATH")) return fail("loader variables left for children");
            if (seccomp) {
                /* Any other listener stays refused: nothing listens on the network. */
                int other = socket(AF_INET, SOCK_STREAM, 0);
                struct sockaddr_in any = { .sin_family = AF_INET, .sin_port = 0, .sin_addr.s_addr = htonl(INADDR_ANY) };
                if (bind(other, (struct sockaddr *)&any, sizeof any) != 0) return fail("other bind");
                if (listen(other, 8) == 0 || errno != EACCES) return fail("another listener was allowed");
            }
        }
    } else if (strcmp(which, "restart") == 0) {
        /* The WebSocket server stopped and started again in the same process. */
        int first = open_server(epoll, 4, sizeof(struct sockaddr_in), data);
        if (first < 0 || serve_one(epoll, first, data, 4)) return fail("first server");
        close(first);
        int second = open_server(epoll, 4, sizeof(struct sockaddr_in), data + 1);
        if (second < 0) return fail("second server");
        if (serve_one(epoll, second, data + 1, 4)) return 1;
    } else if (strcmp(which, "fork") == 0) {
        /* A child made by fork() closes what it inherited, as a child does before its work:
         * the parent's server must stay in the epoll set they share. Nor may the child take the marker. */
        int server = open_server(epoll, 4, sizeof(struct sockaddr_in), data);
        if (server < 0) return fail("open the server");
        fflush(stdout);
        pid_t child = fork();
        if (child < 0) return fail("fork");
        if (child == 0) {
            close(server);
            int again = socket(AF_INET, SOCK_STREAM, 0);
            struct sockaddr_in at = { .sin_family = AF_INET, .sin_port = htons(PORT), .sin_addr.s_addr = htonl(INADDR_LOOPBACK) };
            int took = bind(again, (struct sockaddr *)&at, sizeof at) == 0 || errno != EACCES;
            _exit(took ? 1 : 0);
        }
        int status;
        if (waitpid(child, &status, 0) != child || !WIFEXITED(status) || WEXITSTATUS(status) != 0) {
            return fail("the child took the marker");
        }
        if (serve_one(epoll, server, data, 4)) return 1;
    } else if (strcmp(which, "errno") == 0) {
        /* What the guard does around a call never shows in errno: set to a value no call
         * sets before each call that succeeds, it is still that value after. */
        errno = SENTINEL;
        int server = socket(AF_INET, SOCK_STREAM | SOCK_CLOEXEC, 0);
        if (server < 0 || errno != SENTINEL) return fail("socket left errno");
        struct epoll_event event = { .events = EPOLLIN | EPOLLET, .data.u64 = data };
        errno = SENTINEL;
        if (epoll_ctl(epoll, EPOLL_CTL_ADD, server, &event) != 0 || errno != SENTINEL) return fail("epoll_ctl left errno");
        struct sockaddr_in at = { .sin_family = AF_INET, .sin_port = htons(PORT), .sin_addr.s_addr = htonl(INADDR_LOOPBACK) };
        errno = SENTINEL;
        if (bind(server, (struct sockaddr *)&at, sizeof at) != 0 || errno != SENTINEL) return fail("bind left errno");
        errno = SENTINEL;
        if (listen(server, 16) != 0 || errno != SENTINEL) return fail("listen left errno");
        int client = connect_app();
        struct epoll_event got;
        if (client < 0 || epoll_wait(epoll, &got, 1, 2000) != 1) return fail("no connection");
        struct sockaddr_storage peer;
        socklen_t peer_length = sizeof peer;
        errno = SENTINEL;
        int connection = accept(server, (struct sockaddr *)&peer, &peer_length);
        if (connection < 0 || errno != SENTINEL) return fail("accept left errno");
        int one = 1;
        errno = SENTINEL;
        if (setsockopt(connection, IPPROTO_TCP, TCP_NODELAY, &one, sizeof one) != 0 || errno != SENTINEL) return fail("setsockopt left errno");
        socklen_t size = sizeof one;
        errno = SENTINEL;
        if (getsockopt(connection, IPPROTO_TCP, TCP_NODELAY, &one, &size) != 0 || errno != SENTINEL) return fail("getsockopt left errno");
        struct sockaddr_storage name;
        socklen_t length = sizeof name;
        errno = SENTINEL;
        if (getsockname(server, (struct sockaddr *)&name, &length) != 0 || errno != SENTINEL) return fail("getsockname left errno");
        length = sizeof name;
        errno = SENTINEL;
        if (getpeername(connection, (struct sockaddr *)&name, &length) != 0 || errno != SENTINEL) return fail("getpeername left errno");
        /* A listener copy whose epoll set is gone: taking it out fails, the close does not. */
        int other_epoll = epoll_create1(EPOLL_CLOEXEC);
        int second = open_server(other_epoll, 4, sizeof(struct sockaddr_in), data + 1);
        if (second < 0) return fail("second server");
        close(other_epoll);
        errno = SENTINEL;
        if (close(second) != 0 || errno != SENTINEL) return fail("close left errno");
        errno = SENTINEL;
        if (close(connection) != 0 || errno != SENTINEL) return fail("close of a connection left errno");
        /* A plain socket, not the guard's: its close, untouched. */
        int plain = socket(AF_INET, SOCK_STREAM, 0);
        errno = SENTINEL;
        if (close(plain) != 0 || errno != SENTINEL) return fail("close of a plain socket left errno");
        close(client);
    } else if (strcmp(which, "dgram") == 0) {
        /* A datagram socket on the marker's address is not the WebSocket: bound for real. */
        int udp = socket(AF_INET, SOCK_DGRAM, 0);
        struct sockaddr_in at = { .sin_family = AF_INET, .sin_port = htons(PORT), .sin_addr.s_addr = htonl(INADDR_LOOPBACK) };
        if (bind(udp, (struct sockaddr *)&at, sizeof at) != 0) return fail("datagram bind");
        int type = 0;
        socklen_t size = sizeof type;
        if (getsockopt(udp, SOL_SOCKET, SO_TYPE, &type, &size) != 0 || type != SOCK_DGRAM) return fail("datagram socket replaced");
        int server = open_server(epoll, 4, sizeof(struct sockaddr_in), data);
        if (server < 0 || serve_one(epoll, server, data, 4)) return fail("the WebSocket after a datagram bind");
    } else if (strcmp(which, "forkthreads") == 0) {
        if (fork_among_threads(epoll, data)) return 1;
    } else if (strcmp(which, "short") == 0) {
        /* An address shorter than its family's, at the very end of readable memory: read no further than its length. */
        long page = sysconf(_SC_PAGESIZE);
        unsigned char *pages = mmap(NULL, (size_t)page * 2, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
        if (pages == MAP_FAILED || mprotect(pages + page, (size_t)page, PROT_NONE) != 0) return fail("guard page");
        unsigned char *end = pages + page - 4;
        for (int family = AF_INET; family <= AF_INET6; family += AF_INET6 - AF_INET) {
            unsigned short f = (unsigned short)family;
            memcpy(end, &f, 2);
            end[2] = PORT >> 8;
            end[3] = PORT & 0xff;
            int s = socket(family, SOCK_STREAM, 0);
            if (bind(s, (struct sockaddr *)end, 4) == 0) return fail("a short address bound");
            close(s);
        }
    } else if (strcmp(which, "unmatched") == 0) {
        /* Not the marker (another loopback address): the real bind, and the listen refused. */
        if (!seccomp) {
            printf("OK unmatched (no seccomp here)\n");
            return 0;
        }
        int server = socket(AF_INET, SOCK_STREAM, 0);
        struct sockaddr_in at = { .sin_family = AF_INET, .sin_port = htons(PORT) };
        inet_pton(AF_INET, "127.0.0.2", &at.sin_addr);
        if (bind(server, (struct sockaddr *)&at, sizeof at) != 0) return fail("bind 127.0.0.2");
        if (listen(server, 8) == 0 || errno != EACCES) return fail("unmatched listener allowed");
        /* ::1 on another port is the loopback too, and is said so. */
        int v6 = socket(AF_INET6, SOCK_STREAM, 0);
        struct sockaddr_in6 at6 = { .sin6_family = AF_INET6, .sin6_port = 0, .sin6_addr = IN6ADDR_LOOPBACK_INIT };
        if (v6 >= 0 && bind(v6, (struct sockaddr *)&at6, sizeof at6) == 0) {
            if (listen(v6, 8) == 0 || errno != EACCES) return fail("IPv6 listener allowed");
        } else {
            printf("NOTE no IPv6 loopback here\n");
        }
    } else if (strcmp(which, "spawns") == 0) {
        if (spawns()) return 1;
    } else if (strcmp(which, "launcher") == 0) {
        if (launcher_rule()) return 1;
    } else {
        return fail("unknown case");
    }
    int asked = __atomic_load_n(loader_calls, __ATOMIC_RELAXED);
    if (asked) {
        printf("FAIL the guard asked the loader %d times after it started\n", asked);
        return 1;
    }
    printf("OK %s\n", which);
    fflush(stdout);
    return 0;
}

int main(int argc, char **argv) {
    setvbuf(stdout, NULL, _IONBF, 0);
    if (argc >= 4 && strcmp(argv[1], "launch") == 0) return launch(argv[2], argv[3], argv[0]);
    if (argc >= 3 && strcmp(argv[1], "run") == 0) return run(argv[2]);
    fprintf(stderr, "usage: %s launch <case> <guard.so> | run <case>\n", argv[0]);
    return 2;
}
