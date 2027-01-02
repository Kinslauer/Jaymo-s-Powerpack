"""Films that run a clip at a known speed, for clock.py. Run: python -B tools/flesh/test_clock.py"""
import gzip
import json
import sys
import tempfile
import unittest
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).parent))
import clock  # noqa: E402
import measure as ms  # noqa: E402

CLIP = {"animation_length": 1.5, "loop": "hold_on_last_frame", "bones": {
    "body": {"rotation": {"0.0": {"vector": [0, 0, 0]}, "0.5": {"vector": [-30, 10, 0]}, "1.5": {"vector": [5, 0, 0]}}},
    "arm": {"rotation": {"0.0": {"vector": [0, 0, 0]}, "0.6": {"vector": [-120, 0, 20]}, "0.9": {"post": {"vector": [40, 15, 0]}}, "1.5": {"vector": [0, 0, 0]}}},
    "hand": {"rotation": {"0.0": [0, 0, 0], "0.75": [60, 0, 0], "1.5": [0, 0, 30]}},
    "head": {"rotation": ["math.sin(query.anim_time)", 0, 0]}}}
BONES = {"geo/root": (0, 0, 0), "geo/root/body": (0, 12, 0), "geo/root/body/arm": (5, 10, 0), "geo/root/body/arm/hand": (0, -8, 0), "geo/root/body/head": (0, 12, 0)}


def film(folder, name, pace, clip=CLIP, frames=36, still=False, noise=0.0):
    """One film of the made-up body, its clip run at pace times its speed."""
    rng, lines = np.random.default_rng(3), [{"v": 1, "case": name, "body": "test:beast", "armour": "", "held": "", "move": "rest" if still else "geo.beast.swing", "fps": 20, "ground": [[-9, -1, -9, 9, 0, 9]]}]
    for f in range(frames):
        t, place, cubes = pace * f / 20, {}, []
        length = clip["animation_length"]
        t = t % length if clip["loop"] is True else min(t, length)
        for path, at in BONES.items():
            up, _, bone = path.rpartition("/")
            R0, p0 = place.get(up, (np.eye(3), np.zeros(3)))
            track = clock._track(clip["bones"].get(bone, {}).get("rotation", [0, 0, 0]))
            deg = np.zeros(3) if track is None or still else np.array([np.interp(t, track[0], track[1][:, i]) for i in range(3)])
            R, p = R0 @ clock._turned((deg + rng.normal(0, noise or 1e-9, 3))[None])[0], p0 + R0 @ np.array(at) / 16
            place[path] = R, p
            cubes.append({"p": path, "l": "body", "k": "skin", "n": 0, "b": [-.1, -.1, -.1, .1, .1, .1], "m": np.concatenate([R, p[:, None]], 1).round(6).ravel().tolist()})
        lines.append({"f": f, "t": f, "state": "standing", "on_ground": True, "root": [0, 0, 0], "yaw": 0, "cubes": cubes})
    path = Path(folder) / f"{name}.jsonl.gz"
    with gzip.open(path, "wt", encoding="utf-8") as fh:
        fh.writelines(json.dumps(x) + "\n" for x in lines)
    return ms.Case(path)


class Clock(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.d = tmp.name
        ms.use_limits("checker")
        self.rest = film(self.d, "rest", 1, still=True, frames=6)

    def run_at(self, pace, **how):
        return clock.speed(film(self.d, "x", pace, **how), self.rest, how.get("clip", CLIP))

    def test_finds_the_speed(self):
        for pace in (0, .1, .4, .7, .92, 1, 1.3):
            self.assertAlmostEqual(self.run_at(pace)["speed"], pace, delta=0.03)

    def test_a_little_else_on_top(self):
        for pace in (.5, 1):
            self.assertAlmostEqual(self.run_at(pace, noise=2.0)["speed"], pace, delta=0.05)

    def test_loops(self):
        loop = {**CLIP, "loop": True, "bones": {**CLIP["bones"], "hand": {"rotation": {"0.0": [0, 0, 0], "0.4": [60, 0, 0], "1.5": [0, 0, 0]}}}}
        for pace in (.6, 1):
            self.assertAlmostEqual(self.run_at(pace, clip=loop, frames=70)["speed"], pace, delta=0.03)

    def test_another_move_says_nothing(self):
        other = {"animation_length": 1.5, "loop": "x", "bones": {"arm": {"rotation": {"0.0": [0, 0, 0], "1.5": [0, 90, 0]}}, "body": {"rotation": {"0.0": [0, 0, 0], "0.2": [0, 0, 45], "1.5": [0, 0, 45]}}}}
        got = clock.speed(film(self.d, "x", 1, clip=other), self.rest, CLIP)
        self.assertIsNone(got)

    def test_warnings(self):
        at = lambda *v: {f"c{i}": {"speed": x, "off": .5, "true_off": .5 if abs(x - 1) < .1 else 12} for i, x in enumerate(v)}
        self.assertEqual(clock.warnings(at(1, .99, 1.02, 1)), [])
        self.assertIn("THE FILMS ARE WRONG", clock.warnings(at(.92, .91, .93))[0])
        self.assertEqual(len(clock.warnings(at(1, 1, 1, .4))), 1)
        self.assertEqual(clock.warnings({"a": None}), [])

    def test_the_packs_own_clip_is_found(self):
        self.assertIsNotNone(clock.clip_of("geo.nehemoth.animation.nehemoth.left_melee"))
        self.assertIsNone(clock.clip_of("state.idle"))


if __name__ == "__main__":
    unittest.main()
