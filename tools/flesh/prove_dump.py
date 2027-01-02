#!/usr/bin/env python3
"""Checks the dump against the pictures. For each still the rig drew the same moment twice more, shadows off: with the bodies
and without. What differs is exactly the bodies. Every box of that frame is projected through the very matrices the frame was
drawn with and filled in, less what the ground hides. Prints how much of what was drawn the boxes cover, and how much of the
boxes was drawn; writes both over the picture as <still>.proof.png (green both, yellow drawn with no box, red box with nothing
drawn), and fails if a view is under the bar.

    python prove_dump.py <folder of a film job>

A box is taken as far as its texture shows ("d"). "Boxes, drawn" still can't reach 100 %: a robe may have holes inside that."""
import gzip
import json
import pathlib
import re
import sys

import numpy as np
from PIL import Image, ImageDraw

LEAST_COVERED, LEAST_DRAWN = 0.97, 0.80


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
    b, m = cube.get("d", cube["b"]), np.array(cube["m"]).reshape(3, 4)
    corners = np.array([[b[i], b[j], b[k], 1] for i in (0, 3) for j in (1, 4) for k in (2, 5)]).T
    world = m @ corners - np.array(look["camera"])[:, None]
    clip = np.array(look["vp"]).reshape(4, 4) @ np.vstack([world, np.ones(8)])
    if (clip[3] <= 0.01).any():
        return []
    return [((x + 1) / 2 * w, (1 - y) / 2 * h) for x, y in (clip[:2] / clip[3]).T]


def hidden(boxes, cubes, ground, look, w, h):
    """Which of the filled pixels the ground covers: a ray through each, whichever of ground and boxes it meets first."""
    ys, xs = np.nonzero(boxes)
    ndc = np.stack([(xs + 0.5) / w * 2 - 1, 1 - (ys + 0.5) / h * 2, np.ones(len(xs))])
    way = np.linalg.inv(np.array(look["vp"]).reshape(4, 4)[[0, 1, 3], :3]) @ ndc
    way /= np.linalg.norm(way, axis=0)
    eye = np.array(look["camera"])

    def meet(lo, hi, start, ray):
        with np.errstate(divide="ignore", invalid="ignore"):
            a, b = (lo[:, None] - start[:, None]) / ray, (hi[:, None] - start[:, None]) / ray
        enter, leave = np.nanmax(np.minimum(a, b), axis=0), np.nanmin(np.maximum(a, b), axis=0)
        return np.where((leave >= enter) & (leave > 0), np.maximum(enter, 0), np.inf)
    land, body = np.full(len(xs), np.inf), np.full(len(xs), np.inf)
    for g in ground:
        land = np.minimum(land, meet(np.array(g[:3]), np.array(g[3:]), eye, way))
    for c in cubes:
        m = np.array(c["m"]).reshape(3, 4)
        inv = np.linalg.pinv(m[:, :3])
        body = np.minimum(body, meet(np.array(c.get("d", c["b"])[:3]) - 1e-3, np.array(c.get("d", c["b"])[3:]) + 1e-3, inv @ (eye - m[:, 3]), inv @ way))
    out = np.zeros_like(boxes)
    out[ys, xs] = land < body - 0.02
    return out


def main(folder):
    folder = pathlib.Path(folder)
    bad, checked = [], 0
    for views in sorted(folder.glob("*.views.jsonl.gz")):
        case = views.name[:-len(".views.jsonl.gz")]
        looks = {(v["f"], v["view"]): v for v in rows(views)}
        head, *frames = rows(folder / f"{case}.jsonl.gz")
        body = {r["f"]: r for r in frames}
        second = folder / f"{case}.shover.jsonl.gz"
        other = {r["f"]: r for r in rows(second)[1:]} if second.exists() else {}
        # (the boxes of the very drawing the picture is of, in rigs that keep them)
        kept = folder / f"{case}.stills.jsonl.gz"
        own = {(r["body"]["f"], r["view"]): r for r in rows(kept)} if kept.exists() else {}
        print(f"{case}: {len(body)} frames, {min(len(r['cubes']) for r in body.values())}-{max(len(r['cubes']) for r in body.values())} boxes a frame, states "
              + " ".join(dict.fromkeys(r["state"] for r in body.values())))
        for still in sorted(folder.glob(f"{case}.*.png")):
            found = re.fullmatch(re.escape(case) + r"\.(\w+)\.(\d{3})\.png", still.name)
            if not found:
                continue
            checked += 1
            if found[1] == "eyes":
                # (in first person the body can't be left out of a picture, and some of it is behind the eye: nothing to hold it against)
                continue
            view, f = found[1], int(found[2])
            look = looks[(f, view)]
            shown = np.asarray(Image.open(still.with_suffix(".with.png")).convert("RGB")).astype(int)
            empty = np.asarray(Image.open(still.with_suffix(".without.png")).convert("RGB")).astype(int)
            h, w = shown.shape[:2]
            drawn = np.abs(shown - empty).max(axis=2) > 2
            mask = Image.new("1", (w, h))
            pen = ImageDraw.Draw(mask)
            mine = own.get((f, view), {"body": body[f], "shover": other.get(f)})
            cubes = mine["body"]["cubes"] + ([] if look["without_shover"] or not mine.get("shover") else mine["shover"]["cubes"])
            cubes = [c for c in cubes if not (c["l"] == "other" and min(c["b"][i + 3] - c["b"][i] for i in range(3)) < 1e-4)]
            for cube in cubes:
                points = hull(project(cube, look, w, h))
                if len(points) > 2:
                    pen.polygon(points, fill=1)
            boxes = np.array(mask)
            boxes &= ~hidden(boxes, cubes, head["ground"], look, w, h)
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
