#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Rebuilds Soloist's glibc runtime from Debian's own packages.

The eight libraries in soloist/runtime/glibc/arm64-v8a are Debian 13's glibc,
libgcc_s and libatomic for arm64, six of them as Debian built them and two
(the loader and libc) with a handful of instructions changed so Android's app
seccomp filter does not kill Soloist. This script makes them again from the
.deb files and checks the result against what is committed.

Nothing from the packages is run: they are read as archives (ar, then tar),
the libraries are taken out as bytes, patched in memory and written. Every
patch looks for its instruction by content (the bytes around it must occur
exactly once, at the offset written here) and checks the original bytes
before changing them, so a different Debian build stops the script instead of
producing a broken libc.

Trust: the SHA-256 of each .deb below was read from Debian's arm64 Packages
index, whose own SHA-256 is in the InRelease file signed by the Debian archive
keys 04B54C3CDCA79751B16BC6B5225629DF75B188BD (13/trixie),
B8B80B5B623EAB6AD8775C45B7C5D7D6350947F8 (12/bookworm) and the stable release
key 41587F7DB8C774BCCF131416762F67A0B2C39DE4 (13/trixie): three good
signatures on 2026-12-03, for Debian 13.8 (InRelease dated 2026-11-21).

    python -I rebuild_glibc.py --debs DIR --out DIR [--check DIR]
    python -I rebuild_glibc.py --download DIR --out DIR [--check DIR]

--download fetches the three packages into DIR (which must be new or empty)
from deb.debian.org, or snapshot.debian.org if the version has left the
archive, refusing any redirect to another host and any file whose SHA-256 is
not the pinned one. --check compares the output with a directory of libraries
(normally soloist/runtime/glibc/arm64-v8a) and fails on any difference.

Standard library only; Python 3.8 or later. Run it with -I and keep the
download directory away from this script's.
"""

import argparse
import hashlib
import io
import os
import sys
import tarfile
import urllib.parse
import urllib.request

# --------------------------------------------------------------- packages

GLIBC_VERSION = "2.41-12+deb13u5"
GCC_VERSION = "14.2.0-19"

PACKAGES = {
    f"libc6_{GLIBC_VERSION}_arm64.deb": {
        "pool": "pool/main/g/glibc/",
        "sha256": "0966fc3da1a26cc57647c68b5736f791b6e7eb498173a7993f63b6c89b4ed4f5",
        "size": 2488872,
    },
    f"libgcc-s1_{GCC_VERSION}_arm64.deb": {
        "pool": "pool/main/g/gcc-14/",
        "sha256": "1108bc87879833d6d9a145f22a4a15cddb34e065b4b5f4b97bee586adbac2851",
        "size": 54104,
    },
    f"libatomic1_{GCC_VERSION}_arm64.deb": {
        "pool": "pool/main/g/gcc-14/",
        "sha256": "7ccff90234484bf21ae5ecb79d25b6a84b2f4038f65dd139085b2e3a937cd8dc",
        "size": 10128,
    },
}

MIRRORS = [
    "https://deb.debian.org/debian/",
    # The archive as it was the day the hashes above were read: the same files
    # once Debian has moved on to a newer point release.
    "https://snapshot.debian.org/archive/debian/20261122T000000Z/",
]

LIB = "./usr/lib/aarch64-linux-gnu/"

# --------------------------------------------------------------- patches

SVC_0 = "010000d4"          # svc #0
MOVN_X0_37 = "a0048092"     # movn x0, #37: x0 = -38 = -ENOSYS, glibc falls back


class Patch:
    """One change: [new] in place of [orig] at [offset], where the bytes
    [before] + [orig] + [after] occur exactly once in the whole file."""

    def __init__(self, offset, before, orig, new, after, why):
        self.offset = offset
        self.before = bytes.fromhex(before)
        self.orig = bytes.fromhex(orig)
        self.new = bytes.fromhex(new)
        self.after = bytes.fromhex(after)
        self.why = why
        assert len(self.orig) == len(self.new), why

    def apply(self, data, name):
        pattern = self.before + self.orig + self.after
        found = []
        start = 0
        while True:
            i = data.find(pattern, start)
            if i < 0:
                break
            found.append(i)
            start = i + 1
        where = self.offset - len(self.before)
        if found != [where]:
            raise SystemExit(
                f"{name}: {self.why}: expected the original bytes once at 0x{self.offset:x}, "
                f"found them at {[hex(i + len(self.before)) for i in found]}. Not the Debian build "
                f"these patches were written for: stop."
            )
        if bytes(data[self.offset:self.offset + len(self.orig)]) != self.orig:
            raise SystemExit(f"{name}: {self.why}: original bytes differ at 0x{self.offset:x}")
        data[self.offset:self.offset + len(self.new)] = self.new


# Output name -> (package, path in the package, patches). The names are
# Square's: the sonames of the libraries built from C (libsqaudit.so,
# libsqguard.so) are written into them, and keeping all twelve names the same
# keeps the runtime comparable file for file with Square's.
OUTPUTS = {
    "libsqld.so": (f"libc6_{GLIBC_VERSION}_arm64.deb", LIB + "ld-linux-aarch64.so.1", [
        Patch(0x106f4, "84461039834a1039", SVC_0, MOVN_X0_37, "40038052",
              "set_robust_list (99) in the loader's start"),
    ]),
    "libsqc.so": (f"libc6_{GLIBC_VERSION}_arm64.deb", LIB + "libc.so.6", [
        Patch(0x85f4c, "00645ff900800391", SVC_0, MOVN_X0_37, "a0c304d1",
              "set_robust_list (99) in a new thread's start"),
        Patch(0xbfbc8, "680c80d2c0800da9", SVC_0, MOVN_X0_37, "cdebfd97",
              "set_robust_list (99) in _Fork"),
        Patch(0xee2f0, "e0030aaa683680d2", SVC_0, MOVN_X0_37, "1f0000f1",
              "clone3 (435) in clone"),
        Patch(0xf0368, "3f2303d5fd7bbfa9", "461980d2", "461e80d2", "050080d2",
              "accept (202) made accept4 (242): mov x6, #0xca -> #0xf2"),
        Patch(0x166a80, "3a00000000000000", b"/etc/resolv.conf".hex(), b"/proc/self/cwd/r".hex(), "00",
              "resolver configuration read from the working directory's file r"),
    ]),
    "libsqm.so": (f"libc6_{GLIBC_VERSION}_arm64.deb", LIB + "libm.so.6", []),
    "libsqpthread.so": (f"libc6_{GLIBC_VERSION}_arm64.deb", LIB + "libpthread.so.0", []),
    "libsqdl.so": (f"libc6_{GLIBC_VERSION}_arm64.deb", LIB + "libdl.so.2", []),
    "libsqrt.so": (f"libc6_{GLIBC_VERSION}_arm64.deb", LIB + "librt.so.1", []),
    "libsqgcc.so": (f"libgcc-s1_{GCC_VERSION}_arm64.deb", LIB + "libgcc_s.so.1", []),
    "libsqatomic.so": (f"libatomic1_{GCC_VERSION}_arm64.deb", LIB + "libatomic.so.1.2.0", []),
}

# What the script must produce: the same bytes Square ships in
# app/src/soloist/jniLibs/arm64-v8a at 62633757 (2.12.0), checked 2026-12-03.
EXPECTED = {
    "libsqld.so": "97a18c8e2e08769a40107c2457a2d608e590d1de579df89ba2e311df9bb90b1f",
    "libsqc.so": "c56d90fb403146ec0a7302572fbc8a0f187f31ea5db1245803b458f4974cab26",
    "libsqm.so": "a8afb2d1f4a0c5e14c0fc82f794ec839eafe29738907aa92895410f57630bbe2",
    "libsqpthread.so": "b4f0bcbb029e42861545757592356a490d87ef42cfa8a7f2d4295846e42698b5",
    "libsqdl.so": "8023ba7cb6ecabb57d1910ecd24ce347cba5653d1b547d9c7950301ed59716ca",
    "libsqrt.so": "a4b07c4b8bf45da4ec97170e6cd15097c42af1f94124a9ab251551a9a0a79556",
    "libsqgcc.so": "9a146967dc38c3820c5dc21c3209812655f66b6551264072b187bd0e787947e0",
    "libsqatomic.so": "6465c95aef505776652e9caf582d54c67b8e6314ae5a26973bd188b8f5d56c8e",
}

MAX_DEB = 8 * 1024 * 1024
MAX_MEMBER = 4 * 1024 * 1024

# ------------------------------------------------------------------ code


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def ar_members(data):
    if data[:8] != b"!<arch>\n":
        raise SystemExit("not an ar archive")
    off = 8
    while off + 60 <= len(data):
        header = data[off:off + 60]
        name = header[:16].decode("ascii").strip().rstrip("/")
        size = int(header[48:58].decode("ascii").strip())
        off += 60
        yield name, data[off:off + size]
        off += size + (size & 1)


def package_files(deb_bytes, wanted):
    """The regular files [wanted] from the package's data archive, as bytes."""
    out = {}
    for name, body in ar_members(deb_bytes):
        if not name.startswith("data.tar"):
            continue
        with tarfile.open(fileobj=io.BytesIO(body), mode="r:*") as tar:
            for member in tar.getmembers():
                if member.name in wanted:
                    if not member.isfile() or member.size > MAX_MEMBER:
                        raise SystemExit(f"{member.name}: not a regular file of a sane size")
                    out[member.name] = tar.extractfile(member).read()
    missing = set(wanted) - set(out)
    if missing:
        raise SystemExit(f"missing from the package: {sorted(missing)}")
    return out


class SameHost(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        old, new = urllib.parse.urlsplit(req.full_url), urllib.parse.urlsplit(newurl)
        if new.scheme != "https" or new.hostname != old.hostname:
            raise SystemExit(f"refused a redirect from {old.hostname} to {newurl}")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def download(directory):
    os.makedirs(directory, exist_ok=True)
    if os.listdir(directory):
        raise SystemExit(f"{directory} is not empty: give a new directory")
    opener = urllib.request.build_opener(SameHost)
    for name, info in PACKAGES.items():
        for mirror in MIRRORS:
            url = mirror + info["pool"] + urllib.parse.quote(name)
            try:
                with opener.open(url, timeout=60) as response:
                    body = response.read(MAX_DEB + 1)
            except Exception as error:  # the next mirror
                print(f"  {url}: {error}", file=sys.stderr)
                continue
            if len(body) > MAX_DEB or sha256(body) != info["sha256"]:
                print(f"  {url}: not the pinned file", file=sys.stderr)
                continue
            with open(os.path.join(directory, name), "wb") as f:
                f.write(body)
            print(f"downloaded {name} from {mirror}")
            break
        else:
            raise SystemExit(f"{name}: no mirror gave the pinned file")


def rebuild(debs, out):
    os.makedirs(out, exist_ok=True)
    loaded = {}
    for name, info in PACKAGES.items():
        path = os.path.join(debs, name)
        with open(path, "rb") as f:
            body = f.read(MAX_DEB + 1)
        if sha256(body) != info["sha256"]:
            raise SystemExit(f"{name}: SHA-256 is not the pinned one")
        loaded[name] = body
    by_package = {}
    for output, (package, member, _) in OUTPUTS.items():
        by_package.setdefault(package, set()).add(member)
    files = {}
    for package, members in by_package.items():
        files.update(package_files(loaded[package], members))
    for output, (package, member, patches) in OUTPUTS.items():
        data = bytearray(files[member])
        for patch in patches:
            patch.apply(data, output)
        digest = sha256(data)
        if digest != EXPECTED[output]:
            raise SystemExit(f"{output}: got {digest}, expected {EXPECTED[output]}")
        with open(os.path.join(out, output), "wb") as f:
            f.write(data)
        print(f"{digest}  {output}  ({len(patches)} patches)")


def check(out, against):
    bad = []
    for output in OUTPUTS:
        with open(os.path.join(out, output), "rb") as a, open(os.path.join(against, output), "rb") as b:
            if a.read() != b.read():
                bad.append(output)
    if bad:
        raise SystemExit(f"differ from {against}: {bad}")
    print(f"identical to {against}: {len(OUTPUTS)} files")


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--debs", help="directory holding the three .deb files")
    source.add_argument("--download", help="new, empty directory to download them into")
    parser.add_argument("--out", required=True, help="where to write the libraries")
    parser.add_argument("--check", help="directory to compare the libraries with")
    args = parser.parse_args()
    debs = args.debs
    if args.download:
        download(args.download)
        debs = args.download
    rebuild(debs, args.out)
    if args.check:
        check(args.out, args.check)


if __name__ == "__main__":
    main()
