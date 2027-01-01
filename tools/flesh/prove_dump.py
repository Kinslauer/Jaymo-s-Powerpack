#!/usr/bin/env python3
"""Checks the dump against the pictures: every box of a still frame is projected through the very matrices that frame was drawn
with and filled in; the pixels that differ from the empty set are the bodies drawn. Says how much of what was drawn the boxes
cover (and the other way round), writes the two over each other as <still>.proof.png, and fails if a view is under the bar.

    python prove_dump.py <folder of a film job>

A body's shadow, blood, sparks and rings are drawn but aren't boxes, so "drawn, covered" can't reach 100 %. "Boxes, drawn"
is nearly free of that: a box where nothing was drawn is a wrong box (or a see-through texel)."""
import gzip
import json
import pathlib
import re
import sys

import numpy as np
from PIL import Image, ImageDraw

LEAST_COVERED, LEAST_DRAWN = 0.85, 0.85


def rows(path):
    with gzip.open(path, "rt", encoding="utf-8") as f:
        return [json.loads(line) for line in f]


def hull(points):
    points = sorted(set(points))
    if len(points) < 3:
        return points

    def half(seq):
        out = []
        for p in seq:
            while len(out) > 1 and (out[-1][0] - out[-2][0]) * (p[1] - out[-2][1]) - (out[-1][1] - out[-2][1]) * (p[0] - out[-2][0]) <= 0:
                out.pop()
            out.append(p)
        return out[:-1]
    return half(points) + half(points[::-1])


def project(cube, look, w, h):
    b, m = cube["b"], np.array(cube["m"]).reshape(3, 4)
    corners = np.array([[b[i], b[j], b[k], 1] for i in (0, 3) for j in (1, 4) for k in (2, 5)]).T
    world = m @ corners - np.array(look["camera"])[:, None]
    clip = np.array(look["vp"]).reshape(4, 4) @ np.vstack([world, np.ones(8)])
    if (clip[3] <= 0.01).any():
        return []
    return [((x + 1) / 2 * w, (1 - y) / 2 * h) for x, y in (clip[:2] / clip[3]).T]


def main(folder):
    folder = pathlib.Path(folder)
    bad, checked = [], 0
    for views in sorted(folder.glob("*.views.jsonl.gz")):
        case = views.name[:-len(".views.jsonl.gz")]
        looks = {(v["f"], v["view"]): v for v in rows(views)}
        body = {r["f"]: r for r in rows(folder / f"{case}.jsonl.gz")[1:]}
        second = folder / f"{case}.shover.jsonl.gz"
        other = {r["f"]: r for r in rows(second)[1:]} if second.exists() else {}
        print(f"{case}: {len(body)} frames, {min(len(r['cubes']) for r in body.values())}-{max(len(r['cubes']) for r in body.values())} boxes a frame, states "
              + " ".join(dict.fromkeys(r["state"] for r in body.values())))
        for still in sorted(folder.glob(f"{case}.*.png")):
            found = re.fullmatch(re.escape(case) + r"\.(\w+)\.(\d{3})\.png", still.name)
            if not found:
                continue
            checked += 1
            view, f = found[1], int(found[2])
            look = looks[(f, view)]
            shown = np.asarray(Image.open(still).convert("RGB")).astype(int)
            empty = np.asarray(Image.open(folder / f"{case}.{view}.empty.png").convert("RGB")).astype(int)
            h, w = shown.shape[:2]
            drawn = np.abs(shown - empty).max(axis=2) > 12
            mask = Image.new("1", (w, h))
            pen = ImageDraw.Draw(mask)
            cubes = body[f]["cubes"] + ([] if look["without_shover"] or f not in other else other[f]["cubes"])
            for cube in cubes:
                points = hull(project(cube, look, w, h))
                if len(points) > 2:
                    pen.polygon(points, fill=1)
            boxes = np.asarray(mask)
            both = (boxes & drawn).sum()
            covered, real = both / max(1, drawn.sum()), both / max(1, boxes.sum())
            ok = covered >= LEAST_COVERED and real >= LEAST_DRAWN
            print(f"  {view:>5} frame {f:3}: drawn, covered {covered:6.1%}   boxes, drawn {real:6.1%}   ({boxes.sum()} px){'' if ok else '   LOW'}")
            if not ok:
                bad.append(f"{case} {view} {f}")
            over = shown.copy()
            over[boxes & drawn] = over[boxes & drawn] // 2 + [0, 90, 0]
            over[boxes & ~drawn] = [255, 0, 0]
            over[drawn & ~boxes] = [255, 200, 0]
            Image.fromarray(over.clip(0, 255).astype(np.uint8)).save(still.with_suffix(".proof.png"))
    print(f"{checked} pictures checked, {len(bad)} under the bar" + (": " + ", ".join(bad) if bad else ""))
    return 1 if bad or not checked else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
