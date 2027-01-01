#!/usr/bin/env python3
"""Reads the benches' numbers (a folder of runs, each named <machine>.<order>.<side>) and tells how the versions compare.
A run's figure is its median (or 95th percentile) tick or frame. Versions are compared within one machine, run by run in the
order they were played, and the noise is what the very same version differs by from itself on that machine."""
import collections
import pathlib
import random
import statistics
import sys

SIDES = ("old", "base", "new")
METRICS = (("ms passed", 2, 1e6), ("ms of processor", 3, 1e6), ("KB asked for", 4, 1024.0))


def p95(values):
    values = sorted(values)
    return values[min(len(values) - 1, int(len(values) * 0.95))]


def spread(values):
    return f"{statistics.median(values):.3f} ({min(values):.3f} to {max(values):.3f})"


def main():
    root = pathlib.Path(sys.argv[1])
    data = collections.defaultdict(lambda: collections.defaultdict(list))  # (file, phase) -> (machine, side) -> [rows a run]
    told, sent = [], collections.defaultdict(list)
    for run in sorted(p for p in root.rglob("*.*.*") if p.is_dir()):
        machine, _, side = run.name.split(".", 2)
        for name in ("server.tsv", "frames.tsv", "client-ticks.tsv"):
            file = run / name
            if not file.exists():
                continue
            phases = collections.defaultdict(list)
            for line in file.read_text().splitlines():
                row = line.split("\t")
                phases[row[0]].append([float(x) if i else 0 for i, x in enumerate(row)])
            for phase, rows in phases.items():
                data[name, phase][machine, side].append(rows)
        if (run / "told.txt").exists():
            told += [f"{run.name}: {line}" for line in (run / "told.txt").read_text().splitlines()]
        if (run / "sent.tsv").exists():
            for line in (run / "sent.tsv").read_text().splitlines():
                when, kind, count, size, per = line.split("\t")
                sent[machine.split("-")[0], when, kind, side].append((int(count) / int(per), int(size) / int(per)))
    draw = random.Random(4619)
    for (name, phase), runs in sorted(data.items()):
        if phase in ("warm", "counted"):
            continue
        for group in sorted({machine.split("-")[0] for machine, _ in runs}):
            print(f"\n### {group}: {name.removesuffix('.tsv')}, {phase}\n")
            print("| | figure | " + " | ".join(SIDES) + " | new against base | new against old | the same version against itself |")
            print("|---|---|" + "---|" * (len(SIDES) + 3))
            for label, column, scale in METRICS:
                for figure, take in (("median", statistics.median), ("95th", p95)):
                    each = {key: [take([row[column] / scale for row in rows]) for rows in all_runs] for key, all_runs in runs.items() if key[0].split("-")[0] == group}
                    cells = [spread([v for (_, s), values in each.items() if s == side for v in values]) if any(s == side for _, s in each) else "-" for side in SIDES]
                    machines = sorted({m for m, _ in each})
                    print(f"| {label} | {figure} | " + " | ".join(cells) + f" | {against(each, machines, 'base', draw)} | {against(each, machines, 'old', draw)} | {itself(each)} |")
    print("\n### What was sent to one player\n\n| set | when | kind | " + " | ".join(f"{s}: packets, bytes" for s in SIDES) + " |\n|---|---|---|---|---|---|")
    keys = sorted({key[:3] for key in sent})
    totals = collections.defaultdict(float)
    for group, when, kind in keys:
        cells = []
        for side in SIDES:
            values = sent.get((group, when, kind, side), [])
            runs = max((len(v) for k, v in sent.items() if (k[0], k[1], k[3]) == (group, when, side)), default=1)
            count, size = sum(v[0] for v in values) / runs, sum(v[1] for v in values) / runs
            totals[group, when, side, 0] += count
            totals[group, when, side, 1] += size
            cells.append(f"{count:.2f}, {size:.1f}")
        print(f"| {group} | {when} | {kind} | " + " | ".join(cells) + " |")
    for group, when in sorted({key[:2] for key in keys}):
        print(f"| {group} | {when} | **all** | " + " | ".join(f"{totals[group, when, side, 0]:.2f}, {totals[group, when, side, 1]:.1f}" for side in SIDES) + " |")
    print("\n### What each run said of itself\n\n```\n" + "\n".join(told) + "\n```")


def against(each, machines, side, draw):
    """New's figure over the other's on the same machine, all pairs of runs; drawn again 2000 times by machine and run."""
    pairs = [(each[m, "new"], each[m, side]) for m in machines if each.get((m, "new")) and each.get((m, side))]
    if not pairs:
        return "-"
    def ratio(a, b):
        return statistics.median(a) / statistics.median(b) - 1
    middle = statistics.median(ratio(a, b) for a, b in pairs)
    again = sorted(statistics.median(ratio(draw.choices(a, k=len(a)), draw.choices(b, k=len(b))) for a, b in draw.choices(pairs, k=len(pairs))) for _ in range(2000))
    return f"{middle:+.1%} ({again[50]:+.1%} to {again[1949]:+.1%})"


def itself(each):
    """How far one run is from its own version's middle on that machine, at the most and as a rule."""
    off = [abs(v / statistics.median(values) - 1) for values in each.values() if len(values) > 1 for v in values]
    return f"±{statistics.mean(off):.1%}, at most {max(off):.1%}" if off else "-"


main()
