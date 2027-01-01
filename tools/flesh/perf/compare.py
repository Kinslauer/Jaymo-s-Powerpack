#!/usr/bin/env python3
"""Compares what two versions' grids worked out (folders written by the rig, FLESH_JOB=grid). Usage: compare.py was is [--expect-same]
Every group's checksum is over the raw bits, so one last digit anywhere shows. Ends with an error if --expect-same and not."""
import pathlib
import sys


def read(folder, name):
    file = pathlib.Path(folder) / name
    return file.read_text(encoding="utf-8").splitlines() if file.exists() else None


def main():
    was, now = sys.argv[1], sys.argv[2]
    bad = 0
    for kind in ("powers", "kitchen"):
        one, two = read(was, kind + ".sums.tsv"), read(now, kind + ".sums.tsv")
        if one is None and two is None:
            continue
        if not one or not two:
            print(f"{kind}: one side has nothing")
            bad += 1
            continue
        a, b = ({line.split("\t")[0]: line for line in side} for side in (one, two))
        off = [key for key in sorted(a.keys() | b.keys()) if a.get(key) != b.get(key)]
        print(f"{kind}: {len(a)} groups of numbers, {sum(int(line.rsplit(chr(9), 1)[1]) for line in one):,} numbers; groups that differ: {len(off)}")
        for key in off[:40]:
            print(f"  {key}")
        print("  tried: " + "; ".join(line.replace("\t", " ") for line in read(was, kind + ".cases.tsv")))
        bad += len(off)
        one, two = read(was, kind + ".lines.txt"), read(now, kind + ".lines.txt")
        a, b = ({line.split(":", 1)[0]: line for line in side if line} for side in (one, two))
        off = [key for key in sorted(a.keys() | b.keys()) if a.get(key) != b.get(key)]
        print(f"{kind}: {len(a)} whole lines (bouts, breaks, shoves), that differ: {len(off)}")
        for key in off[:60]:
            print(f"  was {a.get(key)}\n  is  {b.get(key)}")
        bad += len(off)
    if "--expect-same" in sys.argv and bad:
        sys.exit(f"{bad} differences where there should be none")
    if "--expect-different" in sys.argv and not bad:
        sys.exit("No difference seen where one was put in")


main()
