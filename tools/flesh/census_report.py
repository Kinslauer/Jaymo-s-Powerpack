#!/usr/bin/env python3
"""What came of the census cases the rig was given (its census.tsv files, as arguments): how many played, by kind of move, why the
others weren't, and how long one takes."""
import collections
import sys

rows = [line.rstrip("\n").split("\t") for name in sys.argv[1:] for line in open(name, encoding="utf-8")]
kinds = collections.defaultdict(collections.Counter)
whys = collections.Counter()
for case, how, *_ in rows:
    kind = ".".join(case.split("__")[3].split(".")[:2 if "__vanilla_plus." in case else 1])
    kinds[kind][how if how in ("played", "still") else "not"] += 1
    if how not in ("played", "still"):
        whys[kind, how] += 1
took = sorted(float(r[2]) for r in rows)
print(f"{len(rows)} cases; seconds each: mean {sum(took) / max(1, len(took)):.1f}, longest {took[-1] if took else 0:.1f}")
print("\n| move | played | still | not |\n| --- | --- | --- | --- |")
for kind, n in sorted(kinds.items()):
    print(f"| {kind} | {n['played']} | {n['still']} | {n['not']} |")
print()
for (kind, why), n in whys.most_common(80):
    print(f"- {n} {kind}: {why}")
