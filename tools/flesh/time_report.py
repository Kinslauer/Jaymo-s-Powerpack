#!/usr/bin/env python3
"""What twenty fighters cost to draw, old against new: reads the runs of one machine (folders named <number>.<side>, each with
the rig's time.tsv) and prints a table. Usage: time_report.py <folder of runs>
A run's figure is its median picture or tick. New is set against old by the middle of their runs; beside it stands how far one
version's own runs lie apart, and a change smaller than that says nothing."""
import collections
import pathlib
import statistics
import sys

SIDES = ("old", "new")
COLUMNS = (("ms of processor", 1, 1e6), ("ms passed", 0, 1e6), ("KB asked for", 2, 1024.0))


def main():
    runs = collections.defaultdict(lambda: collections.defaultdict(list))
    folders = sorted(p for p in pathlib.Path(sys.argv[1]).iterdir() if (p / "time.tsv").exists())
    for folder in folders:
        rows = collections.defaultdict(list)
        for line in (folder / "time.tsv").read_text(encoding="utf-8").splitlines():
            part, what, *numbers = line.split("\t")
            rows[part, what].append([int(n) for n in numbers])
        for key, some in rows.items():
            runs[key][folder.name.split(".")[1]].append(some)
    print("played in this order: " + ", ".join(p.name for p in folders) + "\n")
    print("| scene | what | figure | old | new | new against old | one version against itself |")
    print("|---|---|---|---|---|---|---|")
    for (part, what), sides in runs.items():
        if part == "warm":
            continue
        for label, column, scale in COLUMNS:
            for figure, take in (("median", statistics.median), ("95th", lambda v: sorted(v)[int(len(v) * 0.95)])):
                each = {side: [take([row[column] / scale for row in some]) for some in sides.get(side, [])] for side in SIDES}
                if not all(each.values()):
                    continue
                middle = {side: statistics.median(each[side]) for side in SIDES}
                apart = max((max(v) - min(v)) / middle[side] if middle[side] else 0.0 for side, v in each.items()) if min(map(len, each.values())) > 1 else None
                change = middle["new"] / middle["old"] - 1 if middle["old"] else 0.0
                print(f"| {part} | {what} | {label}, {figure} | " + " | ".join(f"{middle[s]:.3f} ({min(each[s]):.3f} to {max(each[s]):.3f})" for s in SIDES)
                      + f" | {change:+.1%} | " + (f"{apart:.1%}" if apart is not None else "played once") + " |")


main()
