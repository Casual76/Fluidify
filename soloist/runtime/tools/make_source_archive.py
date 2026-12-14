#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Fetches the Debian source packages behind Soloist's glibc runtime and builds
the source archive that travels with every release carrying that runtime.

The eight libraries in soloist/runtime/glibc/arm64-v8a come from three Debian 13
binary packages (see rebuild_glibc.py). Their corresponding source, which the
LGPL-2.1 (glibc) and the GPL-3.0 with the GCC Runtime Library Exception
(libgcc_s, libatomic) ask us to hand over with the binaries, is two Debian source
packages:

    glibc  2.41-12+deb13u5   libc6 (libsqld, libsqc, libsqm, libsqpthread, libsqdl, libsqrt)
    gcc-14 14.2.0-19         libgcc-s1 (libsqgcc), libatomic1 (libsqatomic)

(The `Source:` and `Version:` fields of the three .deb files say so.) This
script downloads exactly those files from snapshot.debian.org, checks them
against the SHA-256 pinned below, and packs them with our own pieces (the patch
script and a readable list of the patches, the C sources of the runtime, the
licence texts and a README) into one .tar, byte for byte the same every time it
is made from the same inputs.

    python -I make_source_archive.py --download DIR --archive FILE
    python -I make_source_archive.py --sources DIR --archive FILE
    python -I make_source_archive.py --verify-archive FILE
    python -I make_source_archive.py --print-sha256sums

--download fetches into DIR (new or empty), refusing any redirect to another
host and any file whose size or SHA-256 is not the pinned one. --sources takes
a directory that already holds the six files and checks them again. --archive
FILE is where the .tar is written; keep it OUTSIDE git (about 117 MB: it is
attached to the release, not committed). --verify-archive reads a finished
archive (ours, or one downloaded from a release) and checks every file against
the pins and against its own MANIFEST.sha256. --repo points at the checkout the
extra files are read from (default: the one this script is in). --label TEXT
(optional) is written into ARCHIVE-INFO.txt, for the Fluidify version or tag
the archive goes with.

Trust (read on 5 December 2026; the same chain can be walked again):
  1. https://snapshot.debian.org/archive/debian/20261122T000000Z/dists/trixie/InRelease
     (Debian 13.8, dated 2026-11-21) carries three good signatures, from the
     archive keys 04B54C3CDCA79751B16BC6B5225629DF75B188BD (13/trixie) and
     B8B80B5B623EAB6AD8775C45B7C5D7D6350947F8 (12/bookworm) and the stable
     release key 41587F7DB8C774BCCF131416762F67A0B2C39DE4 (13/trixie), the keys
     published by ftp-master.debian.org/keys/.
  2. It lists main/source/Sources.xz with SHA-256
     b449439c113900c8607c1005f7a1ec0704d0f3b7376ba312b2150c79e4e4e06c.
  3. That index gives, for glibc 2.41-12+deb13u5 and gcc-14 14.2.0-19, the
     SHA-256 of each .dsc and of the tarballs it lists: the values below.
  4. Each .dsc repeats the tarballs' SHA-256 (checked again here).

Standard library only; Python 3.8 or later. Run it with -I and keep the
download directory away from this script's.
"""

import argparse
import hashlib
import io
import os
import posixpath
import re
import sys
import tarfile
import urllib.parse
import urllib.request

# ---------------------------------------------------------------- the pins

SNAPSHOT = "https://snapshot.debian.org/archive/debian/20261122T000000Z/"

GLIBC = "glibc_2.41-12+deb13u5"
GCC = "gcc-14_14.2.0-19"

# name -> where in the archive, size, SHA-256. Names are Debian's.
SOURCES = {
    f"{GLIBC}.dsc": {
        "pool": "pool/main/g/glibc/",
        "size": 7576,
        "sha256": "eba607a62d96947f8b7dbef8606d2e0c87f115393105bcf0f5bc1cee882a1e63",
    },
    "glibc_2.41.orig.tar.xz": {
        "pool": "pool/main/g/glibc/",
        "size": 20323540,
        "sha256": "f24aa441021121a79266f0d75242706cab8843a47901fefe74527491807f1998",
    },
    f"{GLIBC}.debian.tar.xz": {
        "pool": "pool/main/g/glibc/",
        "size": 522972,
        "sha256": "9f2cc9eaafec40954c7120e593376d6c964f531d596005529409dbaffdba16a6",
    },
    f"{GCC}.dsc": {
        "pool": "pool/main/g/gcc-14/",
        "size": 47347,
        "sha256": "7db1e202cce66617e9134a662c877a3a773de5b612fd52179815877e0ecfb847",
    },
    "gcc-14_14.2.0.orig.tar.gz": {
        "pool": "pool/main/g/gcc-14/",
        "size": 94299633,
        "sha256": "e162a5ef3f0077ecae598c6556908d2ab80841532df3398072a96a6df6e6aa29",
    },
    f"{GCC}.debian.tar.xz": {
        "pool": "pool/main/g/gcc-14/",
        "size": 2577016,
        "sha256": "31cbab4bafa48aa1c540497bd8098cbcf98e673778f927651ed944709f687781",
    },
}

# What each .dsc must say about itself.
DSC_FIELDS = {
    f"{GLIBC}.dsc": {"Source": "glibc", "Version": "2.41-12+deb13u5"},
    f"{GCC}.dsc": {"Source": "gcc-14", "Version": "14.2.0-19"},
}

ARCHIVE_NAME = "fluidify-soloist-runtime-sources-glibc-2.41-12-deb13u5-gcc-14-14.2.0-19.tar"
TOP = "fluidify-soloist-runtime-sources"
# 2026-11-22T00:00:00Z, the snapshot's date: every entry gets it, so the archive does not depend on when it is made.
MTIME = 1795305600

# (path in the repository, path in the archive). Text files are stored with LF.
REPO_FILES = [
    ("soloist/runtime/sources/LEGGIMI.md", "LEGGIMI.md"),
    ("soloist/runtime/sources/README.md", "README.md"),
    ("soloist/runtime/sources/PATCHES.md", "PATCHES.md"),
    ("soloist/runtime/sources/SOURCES.sha256", "SOURCES.sha256"),
    ("soloist/runtime/tools/rebuild_glibc.py", "fluidify/tools/rebuild_glibc.py"),
    ("soloist/runtime/tools/make_source_archive.py", "fluidify/tools/make_source_archive.py"),
    ("soloist/runtime/glibc/SHA256SUMS", "fluidify/glibc/SHA256SUMS"),
    ("soloist/runtime/c/launch.c", "fluidify/c/launch.c"),
    # Included by launch.c: without it the launcher does not build from the archive (re-check of 14/12).
    ("soloist/runtime/c/launch_crashpad.h", "fluidify/c/launch_crashpad.h"),
    ("soloist/runtime/c/pulse.c", "fluidify/c/pulse.c"),
    ("soloist/runtime/c/audit.c", "fluidify/c/audit.c"),
    ("soloist/runtime/c/guard.c", "fluidify/c/guard.c"),
    ("LICENSE", "fluidify/LICENSE"),
    ("LICENSES/Square-Soloist.md", "fluidify/LICENSES/Square-Soloist.md"),
]

# What --verify-archive wants in every archive besides the Debian sources: the guides, the tools,
# the pinned list of the libraries, and every C file of the runtime (all of them, so each builds).
REQUIRED = (
    "LEGGIMI.md",
    "README.md",
    "PATCHES.md",
    "fluidify/tools/rebuild_glibc.py",
    "fluidify/glibc/SHA256SUMS",
    "fluidify/c/launch.c",
    "fluidify/c/launch_crashpad.h",
    "fluidify/c/pulse.c",
    "fluidify/c/audit.c",
    "fluidify/c/guard.c",
)

MAX_FILE = 128 * 1024 * 1024
CHUNK = 1024 * 1024

# ------------------------------------------------------------------- code


def sha256_bytes(data):
    return hashlib.sha256(data).hexdigest()


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while True:
            block = f.read(CHUNK)
            if not block:
                return h.hexdigest()
            h.update(block)


def sha256sums_text():
    lines = [f"{info['sha256']}  {name}" for name, info in sorted(SOURCES.items())]
    return "\n".join(lines) + "\n"


class SameHost(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        old, new = urllib.parse.urlsplit(req.full_url), urllib.parse.urlsplit(newurl)
        if new.scheme != "https" or new.hostname != old.hostname:
            raise SystemExit(f"refused a redirect from {old.hostname} to {newurl}")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def check_dsc(name, data):
    """The .dsc says what package it is and lists the tarballs with the pinned SHA-256."""
    text = data.decode("utf-8", "replace")
    for field, wanted in DSC_FIELDS[name].items():
        m = re.search(rf"^{field}: (.+)$", text, re.M)
        if not m or m.group(1).strip() != wanted:
            raise SystemExit(f"{name}: {field} is not {wanted!r}")
    block = re.search(r"^Checksums-Sha256:\n((?: .+\n)+)", text, re.M)
    if not block:
        raise SystemExit(f"{name}: no Checksums-Sha256")
    listed = {}
    for line in block.group(1).splitlines():
        digest, size, member = line.split()
        listed[member] = (digest, int(size))
    prefix = "glibc_" if name.startswith("glibc_") else "gcc-14_"
    mine = {n: i for n, i in SOURCES.items() if n.startswith(prefix) and not n.endswith(".dsc")}
    if set(listed) != set(mine):
        raise SystemExit(f"{name}: lists {sorted(listed)}, expected {sorted(mine)}")
    for member, info in mine.items():
        if listed[member] != (info["sha256"], info["size"]):
            raise SystemExit(f"{name}: its own SHA-256 or size for {member} is not the pinned one")


def check_file(path, name):
    info = SOURCES[name]
    size = os.path.getsize(path)
    if size != info["size"]:
        raise SystemExit(f"{name}: {size} bytes, pinned {info['size']}")
    digest = sha256_file(path)
    if digest != info["sha256"]:
        raise SystemExit(f"{name}: SHA-256 {digest}, pinned {info['sha256']}")
    if name.endswith(".dsc"):
        with open(path, "rb") as f:
            check_dsc(name, f.read())


def download(directory):
    os.makedirs(directory, exist_ok=True)
    if os.listdir(directory):
        raise SystemExit(f"{directory} is not empty: give a new directory")
    opener = urllib.request.build_opener(SameHost)
    for name, info in SOURCES.items():
        url = SNAPSHOT + info["pool"] + urllib.parse.quote(name)
        part = os.path.join(directory, name + ".part")
        h = hashlib.sha256()
        total = 0
        try:
            with opener.open(url, timeout=120) as response, open(part, "wb") as out:
                while True:
                    block = response.read(CHUNK)
                    if not block:
                        break
                    total += len(block)
                    if total > info["size"]:
                        raise SystemExit(f"{name}: more than the pinned {info['size']} bytes")
                    h.update(block)
                    out.write(block)
        except OSError as error:
            raise SystemExit(f"{name}: {url}: {error}")
        if total != info["size"] or h.hexdigest() != info["sha256"]:
            os.remove(part)
            raise SystemExit(f"{name}: not the pinned file ({total} bytes, SHA-256 {h.hexdigest()})")
        os.replace(part, os.path.join(directory, name))
        print(f"downloaded {name} ({total} bytes)")


def check_sources(directory):
    names = set(os.listdir(directory))
    missing = set(SOURCES) - names
    if missing:
        raise SystemExit(f"missing in {directory}: {sorted(missing)}")
    for name in SOURCES:
        check_file(os.path.join(directory, name), name)
    print(f"checked {len(SOURCES)} source files against the pins")


def repo_bytes(repo, rel):
    path = os.path.join(repo, *rel.split("/"))
    if not os.path.isfile(path):
        raise SystemExit(f"missing in the checkout: {rel}")
    with open(path, "rb") as f:
        data = f.read()
    return data.replace(b"\r\n", b"\n")


def build_archive(sources_dir, repo, out, label):
    if os.path.exists(out):
        raise SystemExit(f"{out} exists: give a new file name")
    entries = {}  # path in the archive -> bytes, or ("file", path on disk)
    for name in SOURCES:
        entries[f"{TOP}/debian-sources/{name}"] = ("file", os.path.join(sources_dir, name))
    for rel, arc in REPO_FILES:
        entries[f"{TOP}/{arc}"] = repo_bytes(repo, rel)
    entries[f"{TOP}/ARCHIVE-INFO.txt"] = info_text(label).encode("utf-8")

    manifest = []
    for arc in sorted(entries):
        item = entries[arc]
        if isinstance(item, tuple):
            digest, size = sha256_file(item[1]), os.path.getsize(item[1])
        else:
            digest, size = sha256_bytes(item), len(item)
        manifest.append(f"{digest}  {arc[len(TOP) + 1:]}")
    entries[f"{TOP}/MANIFEST.sha256"] = ("\n".join(manifest) + "\n").encode("utf-8")

    dirs = set()
    for arc in entries:
        parts = arc.split("/")[:-1]
        for i in range(1, len(parts) + 1):
            dirs.add("/".join(parts[:i]))
    everything = sorted(set(entries) | dirs)

    part = out + ".part"
    with tarfile.open(part, "w", format=tarfile.GNU_FORMAT) as tar:
        for arc in everything:
            info = tarfile.TarInfo(arc)
            info.mtime = MTIME
            info.uid = info.gid = 0
            info.uname = info.gname = ""
            if arc in dirs:
                info.type = tarfile.DIRTYPE
                info.mode = 0o755
                tar.addfile(info)
                continue
            item = entries[arc]
            info.mode = 0o644
            if isinstance(item, tuple):
                info.size = os.path.getsize(item[1])
                with open(item[1], "rb") as f:
                    tar.addfile(info, f)
            else:
                info.size = len(item)
                tar.addfile(info, io.BytesIO(item))
    os.replace(part, out)
    print(f"wrote {out}")
    print(f"  {os.path.getsize(out)} bytes, SHA-256 {sha256_file(out)}")


def info_text(label):
    lines = [
        "Fluidify: source code of the glibc and GCC runtime libraries inside Soloist's runtime",
        "",
        "These are the Debian 13 source packages that the libraries in Fluidify's APK",
        "(libsqld, libsqc, libsqm, libsqpthread, libsqdl, libsqrt, libsqgcc, libsqatomic) were",
        "built from, with the pieces Fluidify added. Start with LEGGIMI.md (Italian) or README.md.",
        "",
    ]
    if label:
        lines += [f"For: {label}", ""]
    lines += ["Source files (SHA-256, as pinned in make_source_archive.py):", ""]
    lines += [f"  {info['sha256']}  {info['size']:>9}  {name}" for name, info in sorted(SOURCES.items())]
    lines += ["", f"Downloaded from {SNAPSHOT}", ""]
    return "\n".join(lines)


def verify_archive(path):
    problems = []
    members = {}
    with tarfile.open(path, "r:") as tar:
        for m in tar:
            name = m.name
            if name.startswith("/") or ".." in name.split("/") or not (name == TOP or name.startswith(TOP + "/")):
                problems.append(f"unexpected path: {name}")
                continue
            if m.isdir():
                continue
            if not m.isfile():
                problems.append(f"not a regular file: {name}")
                continue
            if m.size > MAX_FILE:
                problems.append(f"too big: {name}")
                continue
            h = hashlib.sha256()
            body = tar.extractfile(m)
            keep = io.BytesIO() if name.endswith(("MANIFEST.sha256", ".dsc")) else None
            while True:
                block = body.read(CHUNK)
                if not block:
                    break
                h.update(block)
                if keep is not None:
                    keep.write(block)
            members[name[len(TOP) + 1:]] = (h.hexdigest(), m.size, keep.getvalue() if keep is not None else None)
    for name, info in SOURCES.items():
        got = members.get(f"debian-sources/{name}")
        if not got:
            problems.append(f"missing: debian-sources/{name}")
        elif got[0] != info["sha256"] or got[1] != info["size"]:
            problems.append(f"not the pinned file: debian-sources/{name}")
        elif name.endswith(".dsc"):
            try:
                check_dsc(name, got[2])
            except SystemExit as error:
                problems.append(str(error))
    manifest = members.get("MANIFEST.sha256")
    if not manifest:
        problems.append("missing: MANIFEST.sha256")
    else:
        listed = {}
        for line in manifest[2].decode("utf-8").splitlines():
            digest, _, rel = line.partition("  ")
            listed[rel] = digest
        for rel, (digest, _, _) in members.items():
            if rel != "MANIFEST.sha256" and listed.get(rel) != digest:
                problems.append(f"MANIFEST.sha256 does not match: {rel}")
        for rel in listed:
            if rel not in members:
                problems.append(f"MANIFEST.sha256 lists a file that is not there: {rel}")
    for rel in REQUIRED:
        if rel not in members:
            problems.append(f"missing: {rel}")
    if problems:
        raise SystemExit("the archive is not right:\n  " + "\n  ".join(problems))
    print(f"the archive is right: {len(members)} files, the six Debian source files are the pinned ones")
    print(f"  {os.path.getsize(path)} bytes, SHA-256 {sha256_file(path)}")


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    what = parser.add_mutually_exclusive_group(required=True)
    what.add_argument("--download", help="new, empty directory to download the six source files into")
    what.add_argument("--sources", help="directory that already holds the six source files")
    what.add_argument("--verify-archive", help="a finished archive to check")
    what.add_argument("--print-sha256sums", action="store_true", help="print the pinned SHA-256 (soloist/runtime/sources/SOURCES.sha256)")
    parser.add_argument("--archive", help=f"where to write the archive (a new file; suggested name {ARCHIVE_NAME})")
    parser.add_argument("--repo", default=os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "..")),
                        help="the Fluidify checkout the extra files are read from")
    parser.add_argument("--label", default="", help="text for ARCHIVE-INFO.txt, e.g. the release tag")
    args = parser.parse_args()
    if args.print_sha256sums:
        # Bytes, so Windows does not turn the line ends into CR LF.
        sys.stdout.buffer.write(sha256sums_text().encode("ascii"))
        return
    if args.verify_archive:
        verify_archive(args.verify_archive)
        return
    if args.download:
        download(args.download)
        directory = args.download
    else:
        directory = args.sources
    check_sources(directory)
    if args.archive:
        build_archive(directory, args.repo, args.archive, args.label)


if __name__ == "__main__":
    main()
