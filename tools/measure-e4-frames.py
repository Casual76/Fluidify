"""Compare saved *E4 only* Android gfxinfo snapshots, without resetting device counters.

Pass one or more independent before/after pairs for the same exercise on one
build. Counts are added across windows, percentiles are never averaged.
"""
import csv
import math
import re
import sys
from collections import Counter
from pathlib import Path


def snapshot(path):
    raw = Path(path).read_bytes()
    text = raw.decode("utf-16" if raw.startswith((b"\xff\xfe", b"\xfe\xff")) else "utf-8-sig")

    def field(pattern):
        hits = re.findall(pattern, text, re.MULTILINE)
        if len(hits) != 1:
            raise ValueError(f"{path}: missing or ambiguous {pattern}")
        return hits[0]

    pid = field(r"(\d+) \[dev\.pampa\.fluidify\.e4\] \*\*")
    epoch = field(r"^Stats since:\s*(\d+)ns")
    frames = int(field(r"^Total frames rendered:\s*(\d+)"))
    slow = int(field(r"^Janky frames:\s*(\d+)"))
    histogram = field(r"^HISTOGRAM:\s*(.+)")
    bins = {int(ms): int(n) for ms, n in re.findall(r"(\d+)ms=(\d+)", histogram)}
    if not bins:
        raise ValueError(f"{path}: missing timing bins")
    return (pid, epoch), frames, slow, bins


def measure(paths):
    if not paths or len(paths) % 2:
        raise ValueError("Expected pairs of before and after gfxinfo snapshots")
    total = slow = 0
    timing = Counter()
    intervals = {}
    for before, after in zip(paths[::2], paths[1::2]):
        key, start, j0, a = snapshot(before)
        end_key, end, j1, b = snapshot(after)
        if key != end_key or end <= start or not 0 <= j1 - j0 <= end - start:
            raise ValueError(f"{after}: process changed, counters reset or empty window")
        previous = intervals.setdefault(key, [])
        if any(start < high and end > low for low, high in previous):
            raise ValueError(f"{after}: overlapping windows")
        previous.append((start, end))
        if a.keys() != b.keys() or any(b[k] < a[k] for k in a):
            raise ValueError(f"{after}: inconsistent histogram")
        delta = {k: b[k] - a[k] for k in a}
        if sum(delta.values()) != end - start:
            raise ValueError(f"{after}: incomplete histogram")
        total += end - start
        slow += j1 - j0
        timing.update(delta)

    def rank(index):
        for ms in sorted(timing):
            index -= timing[ms]
            if index <= 0:
                return ms
        raise ValueError("Missing percentile")

    median = (rank((total + 1) // 2) + rank((total + 2) // 2)) / 2
    return total, slow, median, rank(math.ceil(total * 0.95))


def peak(before, after):
    """Peak frame time in the new part of two overlapping E4 framestats rings."""
    def frames(path):
        with Path(path).open(encoding="utf-8-sig", newline="") as stream:
            return {(int(row["IntendedVsync"]), int(row["FrameTimelineVsyncId"])): row
                    for row in csv.DictReader(stream)}

    start, end = frames(before), frames(after)
    if not start.keys() & end.keys():
        raise ValueError(f"{after}: no shared frame, opening may be missing")
    cutoff = max(t for t, _ in start)
    elapsed = [(int(row["FrameCompleted"]) - t) / 1_000_000
               for (t, _), row in end.items() if t > cutoff and row["Flags"] == "0"]
    valid = [ms for ms in elapsed if 0 < ms < 5_000]
    if not valid:
        raise ValueError(f"{after}: no complete new frames")
    return len(valid), max(valid)


if __name__ == "__main__":
    try:
        if sys.argv[1:2] == ["--peak"]:
            if len(sys.argv) != 4:
                raise ValueError("Expected --peak before.csv after.csv")
            count, ms = peak(sys.argv[2], sys.argv[3])
            print(f"valid={count} peak={ms:.2f}ms")
        else:
            frames, jank, median, p95 = measure(sys.argv[1:])
            print(f"frames={frames} janky={jank} ({jank / frames:.2%}) median={median:g}ms p95={p95}ms")
    except (OSError, KeyError, ValueError) as error:
        sys.exit(str(error))
