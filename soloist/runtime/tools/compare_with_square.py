#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Compares Fluidify's Soloist runtime with Square's, file by file.

    python -I compare_with_square.py --ndk-bin <NDK>/toolchains/llvm/prebuilt/<host>/bin
                                     [--ref upstream/master] [--repo .]

For the four C programs it builds Square's sources (read with git show from
[ref]) and Fluidify's (soloist/runtime/c) with the same clang and the flags of
soloist/build.gradle.kts, then compares each with the binary Square ships.
The `.comment` section (the compiler's name) is taken out of both before
comparing: the Windows and Linux builds of the same NDK r28c clang name
themselves differently ("+pgo, -bolt, +lto, -mlgo" is only in the latter),
and nothing else in the file depends on it (no build id). For the eight glibc
libraries it compares the committed files with Square's byte for byte.

Exit status 0 when everything that should be identical is.
"""

import argparse
import hashlib
import os
import subprocess
import sys
import tempfile

SQUARE_JNI = "app/src/soloist/jniLibs/arm64-v8a/"
SQUARE_C = {
    "launch.c": "soloist/launch/launch.c",
    "pulse.c": "soloist/pulse/pulse.c",
    "audit.c": "soloist/seccomp/audit.c",
    "guard.c": "soloist/seccomp/guard.c",
}
GLIBC = ["libsqld.so", "libsqc.so", "libsqm.so", "libsqpthread.so", "libsqdl.so", "libsqrt.so", "libsqgcc.so", "libsqatomic.so"]
# Fluidify's pulse.c (no crossfade, volume to the app) and launch.c
# (MAP_FIXED_NOREPLACE) are meant to differ; the other two are Square's.
SAME_SOURCE = {"audit.c", "guard.c"}


def git_show(repo, ref, path):
    return subprocess.run(["git", "-C", repo, "show", f"{ref}:{path}"], check=True, capture_output=True).stdout


def sha(data):
    return hashlib.sha256(data).hexdigest()


def build(clang, name, source, libc, out):
    glibc = ["--target=aarch64-linux-gnu", "-fPIC", "-shared", "-nostdlib", "-O2", "-fno-stack-protector", "-fuse-ld=lld"]
    if name == "launch.c":
        args = ["--target=aarch64-linux-android26", "-O2", "-o", out, source]
    elif name == "pulse.c":
        args = glibc + ["-fvisibility=hidden", "-Wl,-soname,libpulse.so.0", "-Wl,--no-undefined", "-o", out, source, libc]
    elif name == "audit.c":
        args = glibc + ["-Wl,-soname,libsqaudit.so", "-o", out, source]
    else:
        args = glibc + ["-fvisibility=hidden", "-Wl,-soname,libsqguard.so", "-o", out, source, libc]
    subprocess.run([clang] + args, check=True)


def without_comment(objcopy, path, tmp):
    out = os.path.join(tmp, "nc-" + sha(path.encode())[:12])
    subprocess.run([objcopy, "--remove-section", ".comment", path, out], check=True)
    with open(out, "rb") as f:
        return f.read()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--ndk-bin", required=True)
    parser.add_argument("--ref", default="upstream/master")
    parser.add_argument("--repo", default=".")
    args = parser.parse_args()
    exe = ".exe" if os.name == "nt" else ""
    clang = os.path.join(args.ndk_bin, "clang" + exe)
    objcopy = os.path.join(args.ndk_bin, "llvm-objcopy" + exe)
    ours_dir = os.path.join(args.repo, "soloist", "runtime")
    failures = 0

    with tempfile.TemporaryDirectory() as tmp:
        square_libc = os.path.join(tmp, "square-libsqc.so")
        with open(square_libc, "wb") as f:
            f.write(git_show(args.repo, args.ref, SQUARE_JNI + "libsqc.so"))
        ours_libc = os.path.join(ours_dir, "glibc", "arm64-v8a", "libsqc.so")

        print(f"Square at {args.ref}; clang {subprocess.run([clang, '--version'], capture_output=True, text=True).stdout.splitlines()[0]}")
        print()
        print("glibc (byte for byte):")
        for lib in GLIBC:
            square = git_show(args.repo, args.ref, SQUARE_JNI + lib)
            with open(os.path.join(ours_dir, "glibc", "arm64-v8a", lib), "rb") as f:
                ours = f.read()
            same = square == ours
            failures += 0 if same else 1
            print(f"  {lib:16} {'identical' if same else 'DIFFERENT'}  {sha(ours)}")

        print()
        print("C programs (without .comment):")
        for name, path in SQUARE_C.items():
            lib = {"launch.c": "libsqlaunch.so", "pulse.c": "libsqpulse.so", "audit.c": "libsqaudit.so", "guard.c": "libsqguard.so"}[name]
            shipped_path = os.path.join(tmp, "shipped-" + lib)
            with open(shipped_path, "wb") as f:
                f.write(git_show(args.repo, args.ref, SQUARE_JNI + lib))
            shipped = without_comment(objcopy, shipped_path, tmp)

            # Same file name as Fluidify's: the name (not the path) is kept
            # in the symbol table as the source's STT_FILE symbol.
            os.makedirs(os.path.join(tmp, "square-src"), exist_ok=True)
            square_src = os.path.join(tmp, "square-src", name)
            with open(square_src, "wb") as f:
                f.write(git_show(args.repo, args.ref, path))
            rebuilt_path = os.path.join(tmp, "rebuilt-" + lib)
            build(clang, name, square_src, square_libc, rebuilt_path)
            rebuilt = without_comment(objcopy, rebuilt_path, tmp)
            toolchain_ok = rebuilt == shipped
            failures += 0 if toolchain_ok else 1

            ours_path = os.path.join(tmp, "ours-" + lib)
            build(clang, name, os.path.join(ours_dir, "c", name), ours_libc, ours_path)
            ours = without_comment(objcopy, ours_path, tmp)
            ours_same = ours == shipped
            with open(os.path.join(ours_dir, "c", name), "rb") as f:
                ours_text = f.read().replace(b"\r\n", b"\n")
            source_same = ours_text == git_show(args.repo, args.ref, path)
            if name in SAME_SOURCE and not (ours_same and source_same):
                failures += 1
            print(f"  {lib:16} Square's source rebuilt: {'identical' if toolchain_ok else 'DIFFERENT'};"
                  f" Fluidify's source {'same as' if source_same else 'differs from'} Square's,"
                  f" binary {'identical' if ours_same else 'different'}"
                  f"{'' if name in SAME_SOURCE else ' (meant to differ)'}")

    print()
    print("OK" if failures == 0 else f"{failures} unexpected difference(s)")
    return 0 if failures == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
