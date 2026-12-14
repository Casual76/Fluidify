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
 */
#define _GNU_SOURCE
#include <arpa/inet.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/filter.h>
#include <linux/seccomp.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <spawn.h>
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/epoll.h>
#include <sys/prctl.h>
#include <sys/socket.h>
#include <sys/syscall.h>
#include <sys/un.h>
#include <sys/wait.h>
#include <unistd.h>

extern char **environ;

#define PORT 39716

static int fail(const char *why) {
    printf("FAIL %s (errno %d)\n", why, errno);
    fflush(stdout);
    return 1;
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
    setenv("LD_LIBRARY_PATH", "/nonexistent-soloist-lib", 1);
    fflush(stdout);
    char *argv[] = { self, "run", (char *)which, NULL };
    execv(self, argv);
    return fail("exec");
}

/* --------------------------------------------------------- Soloist's side */

/* The WebSocket as Asio opens it: socket, epoll, options, bind, listen. */
static int open_server(int epoll, int family, socklen_t length, unsigned long long data) {
    int server = socket(family, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (server < 0) return -1;
    struct epoll_event event = { .events = EPOLLIN | EPOLLERR | EPOLLHUP | EPOLLPRI | EPOLLET, .data.u64 = data };
    if (epoll_ctl(epoll, EPOLL_CTL_ADD, server, &event) != 0) return -2;
    int one = 1;
    setsockopt(server, SOL_SOCKET, SO_REUSEADDR, &one, sizeof one);
    struct sockaddr_storage at;
    memset(&at, 0, sizeof at);
    if (family == AF_INET) {
        struct sockaddr_in *v4 = (struct sockaddr_in *)&at;
        v4->sin_family = AF_INET;
        v4->sin_port = htons(PORT);
        v4->sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    } else {
        struct sockaddr_in6 *v6 = (struct sockaddr_in6 *)&at;
        v6->sin6_family = AF_INET6;
        v6->sin6_port = htons(PORT);
        if (length == 29) {
            v6->sin6_addr = in6addr_loopback;
            length = sizeof *v6;
        } else {
            inet_pton(AF_INET6, "::ffff:127.0.0.1", &v6->sin6_addr);
        }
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

/* One connection served as Asio serves it: woken by epoll, accepted, its option set, a byte each way. */
static int serve_one(int epoll, int server, unsigned long long data) {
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
    struct sockaddr_in *v4 = (struct sockaddr_in *)&peer;
    if (peer_length != sizeof(struct sockaddr_in) || v4->sin_family != AF_INET || v4->sin_addr.s_addr != htonl(INADDR_LOOPBACK)) {
        return fail("accepted peer not 127.0.0.1");
    }
    int one = 1;
    if (setsockopt(connection, IPPROTO_TCP, TCP_NODELAY, &one, sizeof one) != 0) return fail("TCP_NODELAY refused");
    memset(&peer, 0, sizeof peer);
    peer_length = sizeof peer;
    if (getpeername(connection, (struct sockaddr *)&peer, &peer_length) != 0 || v4->sin_family != AF_INET) {
        return fail("getpeername not 127.0.0.1");
    }
    char byte = 'q';
    if (write(client, &byte, 1) != 1 || read(connection, &byte, 1) != 1 || byte != 'q') return fail("app to Soloist");
    byte = 'a';
    if (write(connection, &byte, 1) != 1 || read(client, &byte, 1) != 1 || byte != 'a') return fail("Soloist to app");
    close(connection);
    close(client);
    return 0;
}

static int check_name(int server) {
    struct sockaddr_storage name;
    socklen_t length = sizeof name;
    struct sockaddr_in *v4 = (struct sockaddr_in *)&name;
    if (getsockname(server, (struct sockaddr *)&name, &length) != 0 || v4->sin_family != AF_INET ||
        ntohs(v4->sin_port) != PORT || v4->sin_addr.s_addr != htonl(INADDR_LOOPBACK)) {
        return fail("getsockname not the marker");
    }
    return 0;
}

static int spawns(void) {
    pid_t pid;
    char *crashpad[] = { "/proc/self/exe", "--type=crashpad-handler", "--database=/nowhere", NULL };
    if (posix_spawn(&pid, "/proc/self/exe", NULL, NULL, crashpad, environ) != EPERM) return fail("crashpad handler spawned");
    char *other[] = { "true", "--type=crashpad-handler", NULL };
    if (posix_spawnp(&pid, "true", NULL, NULL, other, environ) != EPERM) return fail("crashpad by name spawned");
    char *fine[] = { "true", NULL };
    int status;
    if (posix_spawnp(&pid, "true", NULL, NULL, fine, environ) != 0 || waitpid(pid, &status, 0) != pid) {
        return fail("an ordinary spawn refused");
    }
    return 0;
}

static int run(const char *which) {
    int seccomp = getenv("SQ_TEST_NO_SECCOMP") == NULL;
    if (!getenv("SQ_CONTROL_FD")) return fail("SQ_CONTROL_FD lost");
    int epoll = epoll_create1(EPOLL_CLOEXEC);
    if (epoll < 0) return fail("epoll");
    unsigned long long data = 0xabcdef0123ull;

    if (strcmp(which, "v4") == 0 || strcmp(which, "v4storage") == 0 || strcmp(which, "v6mapped") == 0 ||
        strcmp(which, "v6loopback") == 0) {
        int family = which[1] == '4' ? AF_INET : AF_INET6;
        socklen_t length = strcmp(which, "v4") == 0 ? sizeof(struct sockaddr_in)
            : strcmp(which, "v4storage") == 0 ? sizeof(struct sockaddr_storage)
            : strcmp(which, "v6loopback") == 0 ? 29 /* ::1, see open_server */ : sizeof(struct sockaddr_in6);
        int server = open_server(epoll, family, length, data);
        if (server < 0) {
            printf("open_server step %d\n", -server);
            return fail("open the server");
        }
        if (check_name(server) || serve_one(epoll, server, data)) return 1;
        /* A second connection, as after a reconnection of the app. */
        if (serve_one(epoll, server, data)) return 1;
        if (strcmp(which, "v4") == 0) {
            /* What crashpad's handler, run under Android's linker, died of. */
            if (getenv("LD_PRELOAD") || getenv("LD_LIBRARY_PATH")) return fail("loader variables left for children");
            if (spawns()) return 1;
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
        int first = open_server(epoll, AF_INET, sizeof(struct sockaddr_in), data);
        if (first < 0 || serve_one(epoll, first, data)) return fail("first server");
        close(first);
        int second = open_server(epoll, AF_INET, sizeof(struct sockaddr_in), data + 1);
        if (second < 0) return fail("second server");
        if (serve_one(epoll, second, data + 1)) return 1;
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
    } else {
        return fail("unknown case");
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
