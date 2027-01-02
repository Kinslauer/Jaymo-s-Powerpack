#!/usr/bin/env python3
"""Did the film run its clips at their true speed? A warning about a film, never a fault of a body.

    python tools/flesh/clock.py DUMPS [DUMPS ...]

A case whose move is a GeckoLib clip by name (geo.<file>.<clip>) is held against the keyframes of that clip in the mod's own
files: how far each part is turned from the neutral film, frame by frame, for every speed from 0 to 2. The speed that fits is
the speed the film was made at. A rig that draws each clip at 0.7 of its speed shows as 0.7 in every film of that job.
Clips worked out by formulas in the game, and clips that hardly turn anything, can't be judged and are left out.
"""
import functools
import json
import re
import sys
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
import measure as ms  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
OFF = 0.15  # one film: this far from the true speed
OFF_ALL = 0.07  # the middle of a folder's films
ENOUGH = 3  # films for a word on the whole folder


@functools.lru_cache(1)
def clip_files():
    """{file name: paths} of every GeckoLib animation file in the mods."""
    out = {}
    for p in ROOT.glob("**/src/main/resources/assets/*/geckolib/animations/**/*.json"):
        out.setdefault(p.name.split(".")[0], []).append(p)
    return out


def clip_of(move, files=None):
    """The clip a case's move names, or None."""
    if not move.startswith("geo."):
        return None
    name, _, clip = move[4:].partition(".")
    for p in (files or clip_files()).get(name, ()):
        try:
            found = json.loads(p.read_text(encoding="utf-8")).get("animations", {}).get(clip)
        except ValueError:
            continue
        if found:
            return found
    return None


def _vector(v):
    while isinstance(v, dict):
        v = v.get("post", v.get("vector", v.get("pre")))
    v = v if isinstance(v, list) else [v] * 3
    try:
        return [float(x) for x in v] if len(v) == 3 else None
    except (TypeError, ValueError):
        return None  # a formula


def _track(channel):
    """(times, turns) of a rotation channel, or None if a formula is in it."""
    try:
        times = sorted(channel, key=float) if isinstance(channel, dict) and channel else None
    except ValueError:
        times = None
    got = [_vector(channel[t]) for t in times] if times else [_vector(channel)]
    return None if None in got else (np.array([float(t) for t in times or [0]]), np.array(got))


def _turned(deg):
    """Matrices of GeckoLib's own turns (z, then y, then x; x and y count the other way)."""
    a = np.radians(deg * [-1, -1, 1])
    c, s, o, z = np.cos(a), np.sin(a), np.ones(len(a)), np.zeros(len(a))
    m = lambda *v: np.stack(v, 1).reshape(-1, 3, 3)
    return (m(c[:, 2], -s[:, 2], z, s[:, 2], c[:, 2], z, z, z, o) @ m(c[:, 1], z, s[:, 1], z, o, z, -s[:, 1], z, c[:, 1])
            @ m(o, z, z, z, c[:, 0], -s[:, 0], z, s[:, 0], c[:, 0]))


def _angle(R):
    return np.degrees(np.arccos(np.clip((np.trace(R, axis1=-2, axis2=-1) - 1) / 2, -1, 1)))


def _clean(M):
    return M / np.linalg.norm(M, axis=-2, keepdims=True)


def speed(case, rest, clip):
    """{"speed", "off": mean degrees beside the clip at that speed, "true_off": at the true speed} or None if it can't be told."""
    bones, loop = clip.get("bones", {}), clip.get("loop") is True
    tracks = {b: _track(v["rotation"]) for b, v in bones.items() if v.get("rotation") is not None}
    length = clip.get("animation_length") or max((t[0][-1] for t in tracks.values() if t), default=0)
    if length < 0.2 or len(case.M) < 8:
        return None
    at = np.linspace(0, length, max(8, int(length * 40) + 1))
    there = {k[1]: q for q, k in reversed(list(enumerate(rest.keys))) if rest.on[rest.still, q]}
    drawn = {}
    for q, k in enumerate(case.keys):
        if k[0] in ("body", "wing") and case.on[:, q].all() and k[1] in there:
            drawn.setdefault(k[1], q)
    seen, want = [], []
    for path, q in drawn.items():
        up = path.rpartition("/")[0]
        while up and up not in drawn:
            up = up.rpartition("/")[0]
        between = path[len(up) + 1:].split("/")
        if not up or not any(tracks.get(b) for b in between) or any(b in tracks and tracks[b] is None for b in between):
            continue
        m = np.tile(np.eye(3), (len(at), 1, 1))
        for b in between:
            if b in tracks:
                t, v = tracks[b]
                m = m @ _turned(np.stack([np.interp(at, t, v[:, i]) for i in range(3)], 1))
        now = _clean(case.M[:, drawn[up], :, :3]).transpose(0, 2, 1) @ _clean(case.M[:, q, :, :3])
        was = _clean(rest.M[rest.still, there[up], :, :3]).T @ _clean(rest.M[rest.still, there[path], :, :3])
        seen.append(_angle(was.T @ now))
        want.append(_angle(m))
    if not seen:
        return None
    seen, want = np.array(seen).T, np.array(want).T
    use = np.ptp(want, axis=0) > 5
    if use.sum() < 2:
        return None
    seen, want = seen[:, use], want[:, use]
    sec, skip = (case.f - case.f[0]) / case.fps, min(4, len(case.M) // 4)  # the first frames blend in from the stance
    starts = np.linspace(0, length, 24, endpoint=False) if loop else np.linspace(-0.3, 0.2, 11)

    def off(s):
        t = starts[:, None] + s * sec[None]
        i = np.round((t % length if loop else t.clip(0, length)) / length * (len(at) - 1)).astype(int)
        return np.abs(seen[None, skip:] - want[i[:, skip:]]).mean((1, 2)).min()
    speeds = np.arange(0, 201, 5) / 100
    miss = np.array([off(s) for s in speeds])
    fine = speeds[miss.argmin()] + np.arange(-4, 5) / 100
    best = min(((off(s), s) for s in fine if s >= 0))
    true, swing = off(1.0), np.ptp(want, axis=0).mean()
    # Other things move a body too. Only a clip that is plainly there, and plainly at one speed, says anything.
    if best[0] > 0.12 * swing or np.median(miss) < 2 * best[0] + 1:
        return None
    return {"speed": round(float(best[1]), 2), "off": round(float(best[0]), 1), "true_off": round(float(true), 1)}


def wrong(found):
    """Is this film plainly not at the true speed?"""
    return abs(found["speed"] - 1) > OFF and found["true_off"] > 1.5 * found["off"] + 1


def warnings(speeds, where="these films"):
    """speeds: {case: speed()}. What to say about the folder, loudest first."""
    got = {c: s for c, s in speeds.items() if s}
    out = []
    if len(got) >= ENOUGH:
        mid = float(np.median([s["speed"] for s in got.values()]))
        if abs(mid - 1) > OFF_ALL:
            out.append(f"THE FILMS ARE WRONG, not the bodies: {where} run GeckoLib clips at {mid:.2f} of their true speed ({len(got)} clips held against "
                       "their keyframes). Slides, jumps, floating and peak poses in them mean nothing.")
    out += [f"{c}: the film runs its clip at {s['speed']:.2f} of the true speed ({s['true_off']:g} degrees beside it, {s['off']:g} at that speed)" for c, s in sorted(got.items()) if wrong(s)]
    return out


def main(args=None):
    args = args or sys.argv[1:]
    if not args or args[0].startswith("-"):
        print(__doc__)
        return 2
    bad = False
    for folder in args:
        files, got = ms.files_in(folder), {}
        rests = {h["body"]: p for p in files for h in [ms._header(p)] if h.get("move") == "rest"}
        for p in files:
            h = ms._header(p)
            clip = clip_of(str(h.get("move", "")))
            if clip and h["body"] in rests:
                got[h["case"]] = speed(ms.Case(p), ms.Case(rests[h["body"]]), clip)
        said = warnings(got, str(folder))
        bad |= bool(said)
        told = [s["speed"] for s in got.values() if s]
        print(f"{folder}: {len(told)} of {len(got)} clips could be held against their keyframes" + (f", speeds {min(told)} to {max(told)}, middle {np.median(told):.2f}" if told else ""))
        print("\n".join("  " + w for w in said[:12]) + (f"\n  and {len(said) - 12} more" if len(said) > 12 else ""))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
