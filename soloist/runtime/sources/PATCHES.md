# What Fluidify changed in the libraries

Eight libraries travel in the APK with Soloist's runtime (`lib/arm64-v8a/libsq*.so`). **Six are
Debian's files as they are** (the two GCC libraries and four glibc ones). **Two are Debian's files
with a handful of bytes changed**: the dynamic loader (`libsqld.so`, Debian's `ld-linux-aarch64.so.1`)
and the C library (`libsqc.so`, Debian's `libc.so.6`). Nothing else is changed: no source file of
glibc or GCC is edited, and no library is built by us.

The changes are made on the compiled files, so the corresponding "source form" of our changes is the
script that makes them, `fluidify/tools/rebuild_glibc.py` (it is in this archive). It looks for every
instruction by its surrounding bytes, which must occur exactly once and at the expected offset, and
checks the original bytes before changing them: with a different Debian build it stops instead of
producing a broken library. This page says in words what each change does and which glibc source it
corresponds to (glibc 2.41, `debian-sources/glibc_2.41.orig.tar.xz`, paths below are inside it).

Why: the sandbox Android puts around an app (a `seccomp` filter) kills the process the moment it
makes one of four system calls: `set_robust_list`, `rseq`, `clone3` or `accept`. glibc knows how to
live without the first three (it falls back when the kernel says "not implemented", `ENOSYS`), so the
changes make those calls answer `ENOSYS` without ever reaching the kernel. `rseq` needs no change: it
is turned off with the environment variable `GLIBC_TUNABLES=glibc.pthread.rseq=0`, set by the app.
`accept` has an equivalent that the filter lets through (`accept4`), and the DNS resolver is pointed at
a file the app can write.

The ARM64 instructions involved (little-endian, as stored):

| Bytes | Instruction | Meaning here |
|---|---|---|
| `01 00 00 d4` | `svc #0` | enter the kernel: make the system call |
| `a0 04 80 92` | `movn x0, #37` | set `x0` to `-38` (that is `-ENOSYS`) and carry on |
| `46 19 80 d2` | `mov x6, #0xca` | system call number 202, `accept` |
| `46 1e 80 d2` | `mov x6, #0xf2` | system call number 242, `accept4` |

## The six changes

| # | Library in the APK | Debian file | Offset | Change | glibc source it corresponds to |
|---|---|---|---|---|---|
| 1 | `libsqld.so` | `ld-linux-aarch64.so.1` | `0x106f4` | `svc #0` → `movn x0, #37` | `sysdeps/nptl/dl-tls_init_tp.c`, `__tls_init_tp`: the `set_robust_list` call (system call 99) when the first thread is set up. glibc does not need the call to succeed: without it the kernel just does not release "robust" mutexes held by a thread that dies. |
| 2 | `libsqc.so` | `libc.so.6` | `0x85f4c` | `svc #0` → `movn x0, #37` | `nptl/pthread_create.c`, `start_thread`: the `set_robust_list` call at the start of every new thread. |
| 3 | `libsqc.so` | `libc.so.6` | `0xbfbc8` | `svc #0` → `movn x0, #37` | `sysdeps/nptl/_Fork.c`, `_Fork`: the `set_robust_list` call in the child after a fork. |
| 4 | `libsqc.so` | `libc.so.6` | `0xee2f0` | `svc #0` → `movn x0, #37` | `sysdeps/unix/sysv/linux/aarch64/clone3.S`, `__clone3`: the `clone3` call (system call 435). `__clone3_internal` in `sysdeps/unix/sysv/linux/clone-internal.c` then falls back to the older `clone`. |
| 5 | `libsqc.so` | `libc.so.6` | `0xf0368` | `mov x6, #0xca` → `mov x6, #0xf2` | `sysdeps/unix/sysv/linux/accept.c`, `__libc_accept`: the `accept` call (202) is made as `accept4` (242). The extra argument of `accept4` (its flags) is the zero that `SYSCALL_CANCEL` in `sysdeps/unix/sysdep.h` passes for every argument not given, so the behaviour is the same as `accept`. |
| 6 | `libsqc.so` | `libc.so.6` | `0x166a80` | the string `/etc/resolv.conf` → `/proc/self/cwd/r` (both 16 bytes) | `resolv/resolv.h`: `_PATH_RESCONF`. The resolver reads the file `r` in the working directory, which the app writes with the DNS servers of the active network (an Android app cannot read `/etc/resolv.conf`). |

Bytes around each change (the script requires them exactly), as the script holds them:

| # | Before | Original | New | After |
|---|---|---|---|---|
| 1 | `84461039 834a1039` | `010000d4` | `a0048092` | `40038052` |
| 2 | `00645ff9 00800391` | `010000d4` | `a0048092` | `a0c304d1` |
| 3 | `680c80d2 c0800da9` | `010000d4` | `a0048092` | `cdebfd97` |
| 4 | `e0030aaa 683680d2` | `010000d4` | `a0048092` | `1f0000f1` |
| 5 | `3f2303d5 fd7bbfa9` | `461980d2` | `461e80d2` | `050080d2` |
| 6 | `3a000000 00000000` | `/etc/resolv.conf` | `/proc/self/cwd/r` | `00` |

## What these changes come from

The list of four system calls, the offsets and the approach are Square's (Lelonio, GPL-3.0-or-later,
`soloist/README.md`, "glibc patches", at commit `62633757`); Fluidify checked, byte for byte, that
Debian's `libc6 2.41-12+deb13u5` with exactly these six changes gives Square's files, and that Square's
files differ from Debian's in nothing else. The details are in `LICENSES/Square-Soloist.md`.

## Check

`python -I fluidify/tools/rebuild_glibc.py --download NEW_EMPTY_FOLDER --out FOLDER --check FOLDER_WITH_THE_APK_LIBRARIES`
rebuilds the eight files from Debian's three binary packages (checking their pinned SHA-256) and fails if
a single byte differs from the libraries taken out of the APK. See `README.md`.
