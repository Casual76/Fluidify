/* SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Fluidify's (14/12): whether libsqlaunch is being run as Crashpad's handler.
 * Soloist starts it by running /proc/self/exe, which is this launcher, with
 * --type=crashpad-handler; libsqguard blocks that spawn, and should one get
 * here anyway the launcher ends before reading anything. A first argument
 * "--type=…" (a launcher's own run starts with the binary's path) or the
 * crashpad flag anywhere among the arguments (Soloist's own never have it).
 * Kept apart from launch.c so the native test can build it for the host. */
#ifndef SQ_LAUNCH_CRASHPAD_H
#define SQ_LAUNCH_CRASHPAD_H
#include <string.h>

static int launched_as_crashpad(int argc, char **argv) {
    if (argc > 1 && argv[1] && strncmp(argv[1], "--type=", 7) == 0) return 1;
    for (int i = 1; i < argc; i++) {
        if (argv[i] && strncmp(argv[i], "--type=crashpad-handler", 23) == 0) return 1;
    }
    return 0;
}

#endif
