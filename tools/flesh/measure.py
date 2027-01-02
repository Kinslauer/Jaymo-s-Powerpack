"""Reads what a client really drew (the dumps described in README.md) and counts visible faults:
parts passing through each other, feet that slide, sink or float, poses that jump, and shoves that end in a fall.

    python tools/flesh/measure.py DUMPS [--out report.json]
    python tools/flesh/measure.py --compare OLD NEW [--out compare.json]
    python tools/flesh/measure.py DUMPS --save-baseline baseline.json
    python tools/flesh/measure.py DUMPS --gate baseline.json

OLD, NEW are dump folders or saved reports. Two sets of limits: --limits fine (default, for working: every frame and
small snaps count) and --limits checker (the frozen ones in CHECKING.md). --set name=value changes a single one. Exit codes: 0 fine, 1 the gate found new faults, 2 bad input.
"""

import argparse
import gzip
import json
import re
import sys
from collections import defaultdict
from pathlib import Path

import numpy as np

PX = 16.0  # pixels per block. Every length below is in pixels unless it says otherwise.

# ---- thresholds, each with its reason ----
T = {
    # Half a pixel is half a texel: less cannot be told from two touching faces, and covers breathing and rounding.
    "clip_px": 0.5,
    # Cloth is what covers a limb at rest for this many of its widths. A robe covers 2 of a leg, a hip or a horn's root 1.
    "cover_widths": 1.75,
    # Frames running before an overlap or a sunk part counts, unless it is over the second limit. 1: every frame counts.
    "clip_run": 1,
    "clip_once_px": 2.0,
    "ground_run": 1,
    # A joint, worn piece or held item this much further from its place than at rest has come apart: a gap of one texel.
    "apart_px": 1.0,
    # 1: a pixel grows with the body, so a giant may sink deeper than a child. 0: a pixel is always 1/16 block.
    "scale_with_body": 0,
    # How far an overlap may wander from where it is at rest before it loses the rest allowance. One texel.
    "place_px": 1.0,
    # A joint is a ball as thick as the thinner part: sqrt(2) x its half width is how far the corner of a square limb
    # reaches when it turns in its socket, plus the depth of the pivot under the other
    # part's skin. Overlap inside that ball is the joint, beyond it is a clip. A limb pulled further out of its socket than
    # the ball is thick has no joint left to excuse it.
    "joint_ball": 1.4143,
    # A pivot belongs to a joint when it lies this close to the other part, in half widths of the thinner one. A player's
    # shoulder is 0.5 away from the torso. A hip is 0.9 away from the OTHER leg, which is not its joint.
    "joint_reach": 0.65,
    # Turning needed before a pivot can be worked out from motion, and how well it must then fit.
    "fit_deg": 15.0,
    "fit_px": 0.5,
    # The hand is the last stretch of the arm, in arm widths. A 4 px arm gives 5 px: a fist and its thumb.
    "hand_widths": 1.25,
    # A second hand may hold the handle this far from the first. Long two-handed grips are about 10 px.
    "grip_px": 10.0,
    # Vanilla armour sits 1 px under the floor at rest. That goes to the rest list; deeper by this much is a fault.
    "ground_px": 0.5,
    # A foot this close to its rest height touches the floor. Above it, the foot is being lifted.
    "touch_px": 0.5,
    # Slip within one second of contact. One texel is the least a viewer can see against the floor's own texels.
    "slide_px": 1.0,
    "slide_window_s": 1.0,
    "spin_deg": 90.0,  # so far round on one spot, a limp body isn't swinging to rest: it spins
    "spin_window_s": 1.5,
    "spin_move_px": 8.0,
    # A low foot going forwards clearly faster than the body is a swinging foot, not a planted one.
    "swing_ratio": 1.25,
    "swing_px": 0.5,
    # Daylight under a planted foot, and for how long: runs have real moments with no foot down, a quarter second is not.
    "float_px": 1.0,
    "float_s": 0.25,
    # An entity stands on the ground while its body is drawn this far above where it stands at rest, and no part reaches the
    # floor. 2 px is more than a breath or a bob. Two frames, because the drawn body may lag one behind the entity.
    "hang_px": 2.0,
    "hang_s": 0.1,
    # With the hips no higher than straight legs hold them, only the feet are up: a fast run does that for 2 or 3 frames.
    "hang_legs_s": 0.2,
    # Higher than this, or with its sole tipped more than this, a still foot is a raised leg, not one that misses the floor.
    "raised_px": 4.0,
    "raised_deg": 15.0,
    # A foot that its leg, not the body, moves this shortly before it lifts or after it lands is taking a step.
    # Stiff legs turn at the hip, so the foot goes forward before it goes up.
    "step_s": 0.25,
    # Moving slower than this (px per second) a foot is standing still.
    "still_px_s": 4.0,
    # A jump is a step bigger than slack + ratio x the bigger of its two neighbouring steps. A swing speeds up over
    # several frames, so a neighbour is always large too. Slack is per 1/20 s: mobs turn their heads 10 degrees a tick.
    "jump_turn_deg": 15.0,
    "jump_move_px": 3.0,
    "jump_ratio": 2.5,
    # Above 0: a turn is a jump only when both neighbouring steps are under this many degrees, and the ratio is not used.
    "jump_calm_deg": 0.0,
    # Above 0: any shift at a joint over this in one frame is a jump, whatever the frames around it do.
    "jump_joint_px": 0.0,
    # There and back within two frames: both steps big, and the net change under this share of the smaller.
    "pop_ratio": 0.35,
    # Top speeds whatever the neighbours do. 2400 deg/s is 120 degrees in a frame at 20 fps: the eye sees two poses.
    # 1600 px/s is the tip of a 40 px blade at that speed.
    "top_turn_deg_s": 2400.0,
    "top_move_px_s": 1600.0,
    # When this share of the free parts jumps at once the whole body jumped: one fault, not one per part.
    "whole_body": 0.6,
    # Above 0: a shoved body must be standing again within the first, and still be standing the second later.
    "shove_up_s": 0.0,
    "shove_hold_s": 0.0,
    # Gate: a known fault may get this much worse, or last this many more frames, before it
    # counts as new. Films of the same seed differ by partial ticks.
    "gate_worse_px": 0.5,
    "gate_worse_deg": 10.0,
    "gate_more_frames": 4,
    "gate_allowed": 0,
}

LIMITS = {
    "fine": {},
    # Frozen in CHECKING.md, "What counts as a fault" and "Shoves". Change them only when that file changes.
    "checker": {
        "clip_px": 0.5, "clip_run": 2, "clip_once_px": 2.0, "ground_px": 0.5, "ground_run": 2, "apart_px": 1.0,
        "scale_with_body": 1, "slide_px": 1.0, "slide_window_s": 1e9, "jump_turn_deg": 40.0, "jump_calm_deg": 10.0,
        "jump_joint_px": 3.0, "pop_ratio": 0.0, "top_turn_deg_s": 1e9, "top_move_px_s": 1e9,
        "shove_up_s": 3.0, "shove_hold_s": 2.0,
    },
}
_FINE = dict(T)


def use_limits(name="fine", **changes):
    """Picks a set of limits for everything measured from now on."""
    unknown = changes.keys() - T.keys()
    if unknown:
        raise BadDump("no such limit: " + ", ".join(sorted(unknown)))
    T.update(_FINE)
    T.update(LIMITS[name])
    T.update(changes)


REST_MOVES = ("rest", "bind", "stand", "standing", "idle", "still", "none")
SOLID = ("body", "armour")
# The dump gives whole boxes, but a texture can leave part of one empty. Texture, bone, cube number, axis, and the drawn
# stretch as shares of the box, read from the vanilla 26.3 textures: a vindicator's coat ends at the hip though its box
# goes on to the shins. A cube may also carry its drawn box itself, as "d" beside "b": that wins over this list.
DRAWN = (
    (re.compile(r"illager/vindicator\.png$"), "root/body", 1, 1, 0.0, 13 / 20),
    (re.compile(r"illager/pillager\.png$"), "root/body", 1, 1, 9 / 20, 17 / 20),
)
# The player's second skin is mostly see-through, so it hides nothing.
SKIN = re.compile(r"hat|jacket|sleeve|pants|overlay|cloak|glow|emissive|eyes", re.I)
ARM = re.compile(r"arm|hand|fist|palm|wrist|claw|paw|finger|sleeve", re.I)
PLAYER = re.compile(r"^root/(head|body|(left|right)_(arm|leg))(/(hat|jacket|(left|right)_(sleeve|pants)))?(/shin)*$")  # the parts of a player's own model
FOOT = re.compile(r"leg|foot|feet|hoof|paw|toe|talon|shin|ankle|boot|pants", re.I)
LIMB = re.compile(r"arm|hand|fist|tendril|strand|frag|leg|foot|feet|thigh|knee|ankle|toe|thumb|finger|claw|wing|bone|flap|tail|horn|ear|feather|whisker|sword|spine", re.I)
NOT_FOOT = re.compile(r"body|torso|tail|robe|cape|head|arm|wing|skirt|root$", re.I)
UPRIGHT = ("standing", "staggering")
FELL = ("limp", "down", "dead")
SHOVE = re.compile(r"shove|push|stagger", re.I)
UNITS = {"jump_turn": "deg", "shove": "falls", "undrawn": "frames"}
# The film rig writes a limb drawn bent as its upper box and, below the knee or elbow, a box named path + this.
BENT = "/shin"
SPLIT = "/jaymoskitchen_upper", "/jaymoskitchen_lower"
# Kept in the reports but not counted as visible: overlap inside other parts, a limb inside its robe, and parts a model is
# built of (a skull in its crest, a wing's skins one over the other), which share their place at rest and in motion.
UNSEEN = ("clip_hidden", "enclosed", "built")


class BadDump(Exception):
    pass


# ---- reading ----
class Case:
    """One film: matrices (frames, cubes, 3, 4) and boxes (frames, cubes, 2, 3), NaN where a cube was not drawn."""

    def __init__(self, path):
        opener = gzip.open if str(path).endswith(".gz") else open
        self.path, self.bad = str(path), 0
        index, rows, self.state, roots, yaws, fs, ts, landed, wide = {}, [], [], [], [], [], [], [], []
        try:
            with opener(path, "rt", encoding="utf-8") as fh:
                self.head = json.loads(fh.readline())
                if self.head.get("v") != 1 or "case" not in self.head:
                    raise BadDump(f"{path}: first line is not a version 1 case")
                origin = None
                for line in fh:
                    if not line.strip():
                        continue
                    fr = json.loads(line)
                    root = np.array(fr["root"], float)
                    if origin is None:
                        origin = root.copy()
                    ids, vals, seen = [], [], defaultdict(int)
                    # A player whose own skin isn't loaded yet is drawn with another, which the recorder takes for something worn.
                    bare = str(self.head.get("body")) == "player" and not any(c["l"] == "body" and PLAYER.search(c["p"]) for c in fr["cubes"])
                    for c in fr["cubes"]:
                        if bare and c["l"] == "other" and PLAYER.search(c["p"]):
                            c["l"] = "body"
                        # A body keeps its identity when its skin changes (players' skins load late). Armour needs the
                        # texture: leggings and boots are both on the leg.
                        key = (c["l"], c["p"], "" if c["l"] == "body" else c.get("k", ""), c["n"])
                        seen[key] += 1
                        key += (seen[key],)
                        v = _drawn(c) + c["m"]
                        if len(v) != 18:
                            raise BadDump(f"{path}: a cube has {len(v)} numbers, not 18")
                        ids.append(index.setdefault(key, len(index)))
                        vals.append(v)
                    rows.append((np.array(ids, int), np.array(vals, float).reshape(-1, 18)))
                    self.state.append(fr.get("state", "standing"))
                    roots.append(root - origin)
                    yaws.append(fr.get("yaw", 0.0))
                    landed.append(fr.get("on_ground"))
                    wide.append(fr.get("width") or np.nan)
                    fs.append(fr["f"])
                    ts.append(fr.get("t", fr["f"]))
        except BadDump:
            raise
        except (OSError, EOFError, ValueError, KeyError, TypeError) as e:
            raise BadDump(f"{path}: {type(e).__name__}: {e}") from e
        if not rows or not index:
            raise BadDump(f"{path}: no drawn frames")
        # Someone else in the same film (case.shover.jsonl.gz) is a body of its own.
        self.id = str(self.head["case"])
        self.role = re.sub(r"\.jsonl(\.gz)?$", "", Path(path).name)[len(self.id) + 1:] if Path(path).name.startswith(self.id + ".") else ""
        self.role = "" if self.role in ("jsonl", "jsonl.gz", "gz") else self.role
        self.id += "." + self.role if self.role else ""
        self.keys = list(index)
        n, c = len(rows), len(index)
        raw = np.full((n, c, 18), np.nan)
        for i, (ids, vals) in enumerate(rows):
            raw[i, ids] = vals
        raw[~np.isfinite(raw).all(2)] = np.nan
        self.M = raw[:, :, 6:].reshape(n, c, 3, 4)
        self.M[..., 3] -= origin
        lo, hi = np.minimum(raw[..., :3], raw[..., 3:6]), np.maximum(raw[..., :3], raw[..., 3:6])
        # Flat planes get a hair of thickness so that they still have a normal.
        flat = hi - lo < 2e-4
        self.B = np.stack([np.where(flat, lo - 1e-4, lo), np.where(flat, hi + 1e-4, hi)], 2)
        size = np.linalg.norm(self.M[..., :3], axis=2)
        dead = (size < 1e-6).any(2) | (np.abs(np.linalg.det(np.nan_to_num(self.M[..., :3]))) < 1e-12)
        self.bad = int((dead & np.isfinite(raw[..., 0])).sum())
        self.M[dead] = np.nan
        self.on = np.isfinite(self.M[..., 0, 0])
        self.root, self.yaw = np.array(roots), np.unwrap(np.radians(np.array(yaws, float)))
        self.f, self.fps = np.array(fs), float(self.head.get("fps") or 20)
        t = np.diff(np.array(ts, float))
        typical = np.median(t) if len(t) else 1.0
        # Seconds between drawn frames. The unit of t is not relied on, only its evenness.
        self.dt = np.maximum(t / typical, 0.25) / self.fps if typical > 0 else np.full(len(t), 1 / self.fps)
        g = np.array(self.head.get("ground") or [], float).reshape(-1, 6)
        self.ground = np.concatenate([np.minimum(g[:, :3], g[:, 3:]), np.maximum(g[:, :3], g[:, 3:])], 1) - np.tile(origin, 2)
        self.origin = origin
        # Is the entity itself on the ground? What the game says if the dump has it, else its feet against the floor.
        self.on_ground = np.array([np.nan if x is None else float(x) for x in landed])
        # How wide the game takes the entity to be, in blocks. A frame without an entity (width 0) keeps the film's own.
        self.width = np.array(wide, float)
        self.width[~np.isfinite(self.width)] = np.nanmedian(self.width) if np.isfinite(self.width).any() else np.nan
        self.layer = np.array([k[0] for k in self.keys])
        self.limb = {}  # lower box of a bent limb: the limb it is part of
        where = {k: c for c, k in enumerate(self.keys)}
        for c, k in enumerate(self.keys):
            if k[1].endswith(BENT):
                whole = where.get((k[0], k[1][:-len(BENT)], *k[2:]))
                # A model may have a shin bone of its own: that one is there in every frame.
                if whole is not None and not (self.on[:, c] == self.on[:, whole]).all():
                    self.limb[c] = whole
        self.scale = 1.0
        if T["scale_with_body"]:
            sizes = size[self.on & (self.layer == "body")]
            if len(sizes):
                self.scale = float(np.median(sizes))
                # Shrink the whole scene to the model's own size: every limit then grows with the body.
                self.M, self.root, self.ground = self.M / self.scale, self.root / self.scale, self.ground / self.scale
                self.width = self.width / self.scale
        self._bones()

    def _bones(self):
        """Numbers every bone. Armour (and glow layers) share the number of the body bone they are drawn around."""
        self.still = self._stillest()
        where = np.einsum("fcij,fcj->fci", self.M[..., :3], self.B.mean(2)) + self.M[..., 3]
        first = np.nanmean(np.where(self.on[..., None], where, np.nan), 0) if self.on.any(0).all() else np.array(
            [where[self.on[:, c], c].mean(0) if self.on[:, c].any() else [np.nan] * 3 for c in range(len(self.keys))])
        body = defaultdict(list)
        for c, k in enumerate(self.keys):
            if k[0] == "body":
                body[k[1]].append(c)
        tails = defaultdict(list)
        for p in body:
            tails[_tail(p)].append(p)
        ids, self.own = {}, np.zeros(len(self.keys), int)
        self.bone_name = []
        mapped = {}
        for c, k in enumerate(self.keys):
            layer, p = k[0], k[1]
            if layer in ("armour", "other"):
                if (layer, p) not in mapped:
                    here = tails.get(_tail(p), [])
                    if p in body:
                        mapped[layer, p] = p
                    elif here:
                        mapped[layer, p] = min(here, key=lambda q: _gap(first[c], first[body[q]].mean(0)))
                    else:
                        mapped[layer, p] = None
                owner = ("body", mapped[layer, p]) if mapped[layer, p] else (layer, p)
            else:
                owner = ("body" if layer == "body" else layer, p)
            if owner not in ids:
                ids[owner] = len(ids)
                self.bone_name.append(owner)
            self.own[c] = ids[owner]
        self.path_of = [n[1] for n in self.bone_name]
        # The player's second skin: the same box a little bigger, mostly see-through. It goes where its limb goes, and
        # counting it too would report every fault four times.
        M, B = self.view(self.still)
        self.skin = np.zeros(len(self.keys), bool)
        for c, k in enumerate(self.keys):
            if k[0] == "body" and SKIN.search(k[1].rsplit("/", 1)[-1]):
                for q in body.get(k[1].rpartition("/")[0], ()):
                    M, B = self.view(self.still)
                    if not (self.on[self.still, c] and self.on[self.still, q]):
                        # With its limb bent, a second skin that only covers the lower half isn't there as a whole.
                        both = np.flatnonzero(self.on[:, c] & self.on[:, q])
                        if len(both):
                            M, B = self.view(both[0])
                    if np.isfinite(M[c, 0, 0]) and np.isfinite(M[q, 0, 0]):
                        # Out of its limb by under a pixel on every side. The rig cuts the box to what its texture shows,
                        # so it may end short of the limb's own end.
                        p = to_local(M[q:q + 1], corners(M[c:c + 1], B[c:c + 1]))[0]
                        out = np.maximum(B[q, 0] - p.min(0), p.max(0) - B[q, 1]) * np.linalg.norm(M[q, :, :3], axis=0)
                        self.skin[c] |= out.max() * PX / max(np.linalg.norm(M[q, :, 0]), 1e-6) <= 0.9
        for c, whole in self.limb.items():
            self.skin[c] = self.skin[whole]

    def _stillest(self):
        """The calmest of the first ten standing frames: the pose to fall back on when there is no rest film."""
        up = [i for i, s in enumerate(self.state) if s == "standing"][:10] or [0]
        # Most parts drawn, and of those the fewest bent limbs.
        half = np.array([c in self.limb for c in range(len(self.keys))])
        count = [(self.on[i][~half].sum(), -self.on[i][half].sum()) for i in up]
        up = [i for i, n in zip(up, count) if n == max(count)]
        if len(up) < 2:
            return up[0]
        move = [np.nansum(np.abs(self.M[i] - self.M[j])) for i, j in zip(up, up[1:])]
        return up[int(np.argmin(move))]

    def straight(self):
        """Matrices with the lower half of every limb in place also when it is drawn in one piece, and one box per cube."""
        M = self.M.copy()
        for c, whole in self.limb.items():
            gap = ~self.on[:, c]
            M[gap, c] = self.M[gap, whole]
        first = np.argmax(self.on, 0)
        box = self.B[first, np.arange(len(self.keys))]
        box = np.where(np.isfinite(self.B[self.still]), self.B[self.still], box)
        return M, box

    def view(self, frame):
        return self.M[frame], self.B[frame]


def _drawn(cube):
    if "d" in cube:
        return cube["d"]
    b = cube["b"]
    for tex, path, n, ax, lo, hi in DRAWN:
        if cube["p"] == path and cube["n"] == n and tex.search(cube.get("k", "")):
            b, size = list(b), b[ax + 3] - b[ax]
            b[ax], b[ax + 3] = b[ax] + lo * size, b[ax] + hi * size
    return b


def _tail(path):
    return re.sub(r"armou?r|outer|inner|bone|[_\-\s]", "", path.rsplit("/", 1)[-1].lower()) or path


def _gap(a, b):
    d = np.linalg.norm(a - b)
    return d if np.isfinite(d) else 1e9


def _kin(a, b):
    return a.startswith(b + "/") or b.startswith(a + "/")


def _side(path):
    """left, right or neither, by the outermost bone that says so."""
    m = re.search("left|right", path, re.I) or re.search(r"(?:_|^|/)([lr])(?=_|/|$)", path)
    return m[0].strip("_/").lower()[0] if m else ""


def _limb(path):
    """Which kind of part a bone's own name says it is: arm, leg, head or nothing of those."""
    found = re.search(r"(arm|leg|head)(?!our|s\b)", path.replace(BENT, "").rsplit("/", 1)[-1], re.I)
    return found[1].lower() if found else ""


def _mirrored(a, b):
    swap = lambda s: re.sub(r"left|right", lambda m: "right" if m[0] == "left" else "left", s.lower())
    a, b = a.removesuffix(BENT), b.removesuffix(BENT)
    return a.lower() != b.lower() and swap(a) == b.lower()


# ---- box geometry, all batched ----
def boxes(M, B):
    """Centre, and the three half edges as rows, in world blocks."""
    mid, half = B.mean(-2), (B[..., 1, :] - B[..., 0, :]) / 2
    c = np.einsum("...ij,...j->...i", M[..., :3], mid) + M[..., 3]
    return c, np.swapaxes(M[..., :3] * half[..., None, :], -1, -2)


_X, _Y = [1, 2, 0], [2, 0, 1]


def sat(ca, ea, cb, eb):
    """How far, in pixels, two boxes must be pushed apart to part. Negative: a lower bound on the gap between them.
    Uses true face normals, so boxes sheared by uneven scaling are exact too."""
    d = cb - ca
    na, nb = np.cross(ea[:, _X], ea[:, _Y]), np.cross(eb[:, _X], eb[:, _Y])
    edge = np.cross(ea[:, :, None, :], eb[:, None, :, :]).reshape(-1, 9, 3)
    best = np.full(len(ca), np.inf)
    for ax, floor in ((na, 0), (nb, 0), (edge, 1e-3)):
        ln = np.linalg.norm(ax, axis=2)
        ref = 1.0
        if floor:  # parallel edges give no axis
            ref = np.repeat(np.linalg.norm(ea, axis=2), 3, 1) * np.tile(np.linalg.norm(eb, axis=2), 3)
        ok = ln > floor * ref
        n = ax / np.where(ok, ln, 1)[..., None]
        reach = np.abs(np.einsum("nij,nkj->nki", ea, n)).sum(2) + np.abs(np.einsum("nij,nkj->nki", eb, n)).sum(2)
        over = np.where(ok, reach - np.abs(np.einsum("nj,nkj->nk", d, n)), np.inf)
        best = np.minimum(best, over.min(1))
    return best * PX


_CORNER = np.array([[x, y, z] for x in (0, 1) for y in (0, 1) for z in (0, 1)])
_EDGE = np.array([(a, b) for a in range(8) for b in range(a + 1, 8) if np.abs(_CORNER[a] - _CORNER[b]).sum() == 1])


def corners(M, B):
    p = np.where(_CORNER == 0, B[..., 0:1, :], B[..., 1:2, :])
    return np.einsum("...ij,...kj->...ki", M[..., :3], p) + M[..., None, :, 3]


def to_local(M, p):
    """World points (n, k, 3) into the boxes' own spaces (n, 3, 4)."""
    return np.linalg.solve(M[:, :, :3], np.swapaxes(p - M[:, None, :, 3], 1, 2)).swapaxes(1, 2)


def overlap(Ma, Ba, Mb, Bb):
    """Every corner of the solid two boxes share: (n, 48, 3) world points, NaN for unused ones."""
    out = []
    for M, B, N, C in ((Ma, Ba, Mb, Bb), (Mb, Bb, Ma, Ba)):
        w = corners(M, B)
        q = to_local(N, w)
        p0, d = q[:, _EDGE[:, 0]], q[:, _EDGE[:, 1]] - q[:, _EDGE[:, 0]]
        flat = np.abs(d) < 1e-9
        safe = np.where(flat, 1, d)
        t0, t1 = (C[:, None, 0] - p0) / safe, (C[:, None, 1] - p0) / safe
        inside = (p0 >= C[:, None, 0] - 1e-9) & (p0 <= C[:, None, 1] + 1e-9)
        near = np.where(flat, np.where(inside, -np.inf, np.inf), np.minimum(t0, t1)).max(2).clip(0)
        far = np.where(flat, np.where(inside, np.inf, -np.inf), np.maximum(t0, t1)).min(2).clip(max=1)
        ok = near <= far
        a, e = w[:, _EDGE[:, 0]], w[:, _EDGE[:, 1]] - w[:, _EDGE[:, 0]]
        for s in (near, far):
            out.append(np.where(ok[..., None], a + e * np.where(ok, s, 0)[..., None], np.nan))
    return np.concatenate(out, 1)


def _bounds(p):
    lo, hi = np.where(np.isnan(p), np.inf, p).min(1), np.where(np.isnan(p), -np.inf, p).max(1)
    return lo, hi


def _patch(Ma, Ba, Mb, Bb):
    """Where two boxes come within a pixel of each other, as bounds in the first one's space."""
    M, B = np.stack([Ma, Mb]), np.stack([Ba, Bb])
    grow = 0.5 / PX / np.linalg.norm(M[:, :, :3], axis=1)
    wide = B + np.stack([-grow, grow], 1)
    p = overlap(M[:1], wide[:1], M[1:], wide[1:])
    lo, hi = _bounds(to_local(M[:1], p))
    return bool(np.isfinite(lo).all()), lo[0], hi[0]


def point_gap(p, M, B):
    """Distance in pixels from a world point to a box (rigid or evenly scaled)."""
    q = np.linalg.solve(M[:, :3], p - M[:, 3])
    return np.linalg.norm(M[:, :3] @ (q - q.clip(B[0], B[1]))) * PX


# ---- what may overlap ----
class Rules:
    """For one film: which cube pairs to test, the joint and hand cuts, and every pair's rest overlap."""

    def __init__(self, case, rest):
        self.case = case
        self.views = []
        if rest is not None and rest is not case:
            full = {k: i for i, k in enumerate(rest.keys)}
            loose = {}
            for k, i in full.items():
                loose.setdefault((k[0], k[1], k[3], k[4]), i)
            m = np.array([full.get(k, loose.get((k[0], k[1], k[3], k[4]), -1)) for k in case.keys])
            M, B = rest.view(rest.still)
            self.views.append((np.where((m >= 0)[:, None, None], M[m], np.nan), np.where((m >= 0)[:, None, None], B[m], np.nan), "rest film " + rest.id, rest))
        M, B = case.view(case.still)
        M, B = M.copy(), B.copy()
        self.views.append((M, B, "rest film " + case.id if rest is case else "own first still frame", case))
        for M, B, *_ in self.views:  # at rest the lower half of a limb is simply the lower half of the straight limb
            for c, whole in case.limb.items():
                if not np.isfinite(M[c, 0, 0]):
                    M[c], B[c] = M[whole], self._any(c)
        n = len(case.keys)
        i, j = np.triu_indices(n, 1)
        keep = case.own[i] != case.own[j]
        held = case.layer == "held"
        k = np.unique([k[2] for k in case.keys], return_inverse=True)[1]
        keep &= ~(held[i] & held[j] & (k[i] == k[j]))  # one weapon
        keep &= ~case.skin[i] & ~case.skin[j]
        # The two halves of a bent limb are drawn mitred together, and the dump leaves their corners square.
        halves = np.zeros((n, n), bool)
        for c, whole in case.limb.items():
            halves[c, case.own == case.own[whole]] = True
        # (a limp body's limb is split another way: two boxes inside the limb's own bone)
        upper = {(k[0], k[1][:-len(SPLIT[0])], *k[2:]): q for q, k in enumerate(case.keys) if k[1].endswith(SPLIT[0])}
        for q, k in enumerate(case.keys):
            if k[1].endswith(SPLIT[1]) and (k[0], k[1][:-len(SPLIT[1])], *k[2:]) in upper:
                halves[q, upper[k[0], k[1][:-len(SPLIT[1])], *k[2:]]] = True
        keep &= ~halves[i, j] & ~halves[j, i]
        self.i, self.j = i[keep], j[keep]
        self.cuts = {}
        self._hands()
        self._tree()
        self._joints()
        self._built()
        self._covers()
        self._rest()

    def _view_for(self, a, b):
        for v, (M, *_rest) in enumerate(self.views):
            if np.isfinite(M[a, 0, 0]) and np.isfinite(M[b, 0, 0]):
                return v
        return -1

    def _covers(self):
        """A robe, skirt or coat around a limb at rest. There depth means nothing (further in is better hidden): what counts
        is the limb coming out through a wall. Each entry: cover, limb, which of its six walls are closed."""
        c = self.case
        self.cover, self.enclosed = [], []
        wearable = np.isin(c.layer, SOLID)
        ok = wearable[self.i] & wearable[self.j]
        done = np.zeros(len(self.i), bool)
        for M, B, name, src in self.views:
            idx = np.flatnonzero(ok & ~done & np.isfinite(M[self.i, 0, 0]) & np.isfinite(M[self.j, 0, 0]))
            if not len(idx):
                continue
            deep = sat(*boxes(M[self.i[idx]], B[self.i[idx]]), *boxes(M[self.j[idx]], B[self.j[idx]])) > T["clip_px"]
            idx = idx[deep]
            for x in idx:
                for q, l in ((self.i[x], self.j[x]), (self.j[x], self.i[x])):
                    wall = walls(M[q:q + 1], B[q:q + 1], M[l:l + 1], B[l:l + 1])[0]
                    roomy = walls(M[q:q + 1], B[q:q + 1], M[l:l + 1], B[l:l + 1], -0.1)[0]
                    if (roomy[:3] & roomy[3:]).sum() < 2 or _kin(c.path_of[c.own[q]], c.path_of[c.own[l]]):
                        continue
                    # Only the top of a leg inside a belly is a joint. Cloth covers a longer stretch, measured towards the open end.
                    p = to_local(M[q:q + 1], corners(M[l:l + 1], B[l:l + 1]))[0]
                    inside = (np.minimum(p.max(0), B[q, 1]) - np.maximum(p.min(0), B[q, 0])) * np.linalg.norm(M[q, :, :3], axis=0)
                    wide = np.median((B[l, 1] - B[l, 0]) * np.linalg.norm(M[l, :, :3], axis=0))
                    if np.where(wall[:3] & wall[3:], np.inf, inside).min() > T["cover_widths"] * wide:
                        self.cover.append((q, l, wall))
                        self.enclosed.append((q, l, M[l, :, 3] * src.scale + src.origin, name))
                        done[x] = True
                        break
        self.i, self.j = self.i[~done], self.j[~done]

    def _tree(self):
        """Nested models (GeckoLib, Blockbench) say in the path what hangs from what: {bone number: paths of its nearest drawn
        ancestor}. A flat model (vanilla's) has none, and its joints are worked out from where its parts touch."""
        c = self.case
        drawn = {c.path_of[b] for b in set(c.own[c.layer != "held"].tolist())}
        self.up = {}
        for b, path in enumerate(c.path_of):
            while "/" in path:
                path = path.rpartition("/")[0]
                if path in drawn:
                    self.up[b] = path
                    break

    def _hangs(self, x, y):
        """Is bone y the one that bone x hangs from, by the model's own tree?"""
        return self.up.get(x) is not None and self.up[x] == self.case.path_of[y]

    def _under(self, x, y):
        """Does bone x hang from bone y, straight or by way of others?"""
        return x in self.up and self.case.path_of[x].startswith(self.case.path_of[y] + "/")

    def _built(self):
        """Takes out the pairs of boxes a nested model is built of, which share their place on purpose: a part and the one it
        hangs from, straight or by way of others, with half of the smaller one inside the other at rest, and the sheets of one
        wing with each other and with its bones. They are listed as "built", so that someone can still look."""
        c = self.case
        out = np.zeros(len(self.i), bool)
        self.built = []
        flat = lambda M, B, q: ((B[q, 1] - B[q, 0]) * np.linalg.norm(M[q, :, :3], axis=0) * PX).min() < 0.6
        body = c.layer == "body"
        pairs = np.flatnonzero(body[self.i] & body[self.j])
        for M, B, name, src in self.views:
            idx = pairs[~out[pairs] & np.isfinite(M[self.i[pairs], 0, 0]) & np.isfinite(M[self.j[pairs], 0, 0])]
            if not len(idx):
                continue
            ce, e = boxes(M, B)
            d = np.full(len(idx), -np.inf)
            for s in range(0, len(idx), 40000):
                w = idx[s:s + 40000]
                d[s:s + 40000] = sat(ce[self.i[w]], e[self.i[w]], ce[self.j[w]], e[self.j[w]])
            for x, deep in zip(idx, d):
                a, b = self.i[x], self.j[x]
                x0, y0 = c.own[a], c.own[b]
                wing = re.match(r"(.*?wing[^/]*)/", c.path_of[x0] + "/", re.I)
                wing = bool(wing and (c.path_of[y0] + "/").startswith(wing[1] + "/"))
                thin = int(flat(M, B, a)) + int(flat(M, B, b))
                if (deep > -1 and thin == 2 and x0 in self.up and y0 in self.up or wing and thin) and not _mirrored(c.path_of[x0], c.path_of[y0]) \
                        and _side(c.path_of[x0]) == _side(c.path_of[y0]):
                    out[x] = True
                elif deep > 0.02 and (self._under(x0, y0) or self._under(y0, x0) or self._trunk(x0) and self._trunk(y0)):
                    p = overlap(M[a:a + 1], B[a:a + 1], M[b:b + 1], B[b:b + 1])
                    share = [np.prod((hi - lo)[0] / np.maximum(B[q, 1] - B[q, 0], 1e-9)) for q in (a, b) for lo, hi in [_bounds(to_local(M[q:q + 1], p))]]
                    out[x] = np.nanmax(share) >= 0.5
                    if not out[x] and self._trunk(x0) and self._trunk(y0) and not (self._hangs(x0, y0) or self._hangs(y0, x0)):
                        self._seat_trunk(a, b, M, B, p)
                if out[x] and deep > T["clip_px"]:
                    self.built.append((a, b, deep, (ce[a] + ce[b]) / 2 * src.scale + src.origin, name))
        self.i, self.j = self.i[~out], self.j[~out]

    def _trunk(self, x):
        """A piece of a nested model's trunk: chest, belly, neck, head or jaw, but no limb, wing or tail, nor anything on one."""
        path = self.case.path_of[x]
        return path.count("/") >= 2 and not LIMB.search(path)

    def _seat_trunk(self, a, b, M, B, p):
        """Two pieces of a trunk set end to end into each other (chest and belly, neck and jaw) bend there like a joint."""
        c = self.case
        if (a, b) in self.cuts or (b, a) in self.cuts:
            return
        for q, o in sorted(((a, b), (b, a)), key=lambda k: np.prod((B[k[0], 1] - B[k[0], 0]) * np.linalg.norm(M[k[0], :, :3], axis=0))):
            lo, hi = (x[0] for x in _bounds(to_local(M[q:q + 1], p)))
            s = np.linalg.norm(M[q, :, :3], axis=0) * PX
            size, got = (B[q, 1] - B[q, 0]) * s, (hi - lo) * s
            ax = int(np.argmin(got / size))
            if (np.delete(got / size, ax) < 0.6).any():
                continue
            sign = 1 if (lo[ax] + hi[ax]) / 2 < B[q].mean(0)[ax] else -1
            pivot = (lo + hi) / 2
            world = M[q, :, :3] @ pivot + M[q, :, 3]
            there = np.linalg.solve(M[o, :, :3], world - M[o, :, 3])
            bend = (T["joint_ball"] - 1) * np.delete(size, ax).max() / 2 / s[ax]
            self.cuts[q, o] = (ax, 1, hi[ax] + bend) if sign > 0 else (ax, -1, lo[ax] - bend)
            self.socket[q, o] = (q, pivot, o, there, max(np.delete(size, ax).min() / 2, T["place_px"]))
            return

    def _joints(self):
        """Finds the limb and pivot of each pair of bones that meet, and cuts the joint ball off the limb."""
        c = self.case
        vol = np.zeros(len(c.bone_name))
        big = {}
        M, B = self.views[-1][:2]
        for M, B, *_ in self.views[::-1]:
            s = np.linalg.norm(M[..., :3], axis=1) * (B[:, 1] - B[:, 0])
            v = np.nan_to_num(s.prod(1))
            for q in range(len(c.keys)):
                if v[q] > 0:
                    b = (c.own[q], c.layer[q])
                    if b not in big or v[q] > big[b][0]:
                        big[b] = (v[q], q)
        for (b, layer), (v, q) in big.items():
            if c.layer[q] != "armour" or vol[b] == 0:
                vol[b] = max(vol[b], v)
        self.socket = {}  # cube of a limb: its joint (cube, pivot, other cube, pivot there) and how far it may be pulled
        self.ball = {}  # cube of a limb: where its joint ball ends
        self.joints = {}  # child (bone, layer): its cube, the pivot in it, the other cube, the pivot there, view, all near pairs
        todo = defaultdict(list)
        for v, (M, B, *_) in enumerate(self.views):
            ok = np.isfinite(M[self.i, 0, 0]) & np.isfinite(M[self.j, 0, 0])
            idx = np.flatnonzero(ok)
            ce, e = boxes(M, B)
            r = np.abs(e).sum(1)
            idx = idx[(np.abs(ce[self.i[idx]] - ce[self.j[idx]]) <= r[self.i[idx]] + r[self.j[idx]] + 2 / PX).all(1)]
            d = sat(ce[self.i[idx]], e[self.i[idx]], ce[self.j[idx]], e[self.j[idx]]) if len(idx) else np.zeros(0)
            for x, close in zip(idx[d > -2], d[d > -2]):
                a, b = self.i[x], self.j[x]
                todo[tuple(sorted(((c.own[a], c.layer[a]), (c.own[b], c.layer[b]))))].append((a, b, v, close))
        # First the joints whose pivot is sure, then a guess for parts that hang from nothing yet, where they touch most.
        def weight(k):
            best = 0
            for a, b, v, _d in todo[k]:
                _w, lo, hi = _patch(*(x[q] for q in (a, b) for x in self.views[v][:2]))
                if _w:
                    size = np.sort((hi - lo) * np.linalg.norm(self.views[v][0][a, :, :3], axis=0))
                    best = min(best, -size[1] * size[2])
            return best

        # The body's own joints come first: armour is thicker and touches more, so it only follows the limbs it is on.
        bare = {k for k in todo if k[0][1] == k[1][1] == "body"}
        by_touch = sorted(todo, key=weight)
        order_of = [(g, k, todo[k]) for own in (True, False) for g, ks in ((0, todo), (1, by_touch)) for k in ks if (k in bare) == own]
        settled, joined = set(), set()
        near_kin = {a[0] for k in todo for a, b in (k, k[::-1]) if self._hangs(a[0], b[0])}
        for guess, (x, y), near in order_of:
            if "held" in (x[1], y[1]) or x not in big or y not in big:
                continue
            px, py = c.path_of[x[0]], c.path_of[y[0]]
            # A part whose own parent is right there hangs from that, not from whatever else it touches at rest.
            if any(k[0] in near_kin and not self._hangs(k[0], o[0]) for k, o in ((x, y), (y, x))) and not (self._hangs(x[0], y[0]) or self._hangs(y[0], x[0])):
                continue
            if _mirrored(px, py) or (x, y) in self.joints or (y, x) in self.joints:
                continue
            # An arm that hangs against a leg, or a forearm on a face, touches it: nobody grows together there.
            if not (self._hangs(x[0], y[0]) or self._hangs(y[0], x[0])) and {_limb(px), _limb(py)} in ({"arm"}, {"leg"}, {"arm", "leg"}, {"arm", "head"}):
                continue
            if (x, y) not in bare and (x[0], "body") in big and (y[0], "body") in big and frozenset((x[0], y[0])) not in joined:
                continue
            order, kin = ((x, y), (y, x)), False
            if px.startswith(py + "/"):
                order, kin = ((x, y),), True
            elif py.startswith(px + "/"):
                order, kin = ((y, x),), True
            elif vol[x[0]] > vol[y[0]] or (vol[x[0]] == vol[y[0]] and x[1] == "body" and y[1] != "body"):
                order = ((y, x), (x, y))
            for child, other in order[:1] if guess else order:
                if child[1] == "body" and other[1] == "other":
                    continue  # the body carries what's drawn loose around it (a wing's skin), and doesn't hang from that
                if guess and child in settled:
                    continue  # it already hangs from something: touching another part is no joint
                if self._joint(child, other, big[child][1], big[other][1], kin, near, guess):
                    settled.add(child)
                    joined.add(frozenset((x[0], y[0])))
                    break
        # A shoulder sits under the head as well as beside the chest: the same ball may turn against any part it touches
        # at rest, but never against its own twin on the other side.
        for (x, y), near in todo.items():
            if "held" in (x[1], y[1]) or _mirrored(c.path_of[x[0]], c.path_of[y[0]]):
                continue
            for a, b, _v, close in near:
                if close > -T["clip_px"] and (a, b) not in self.cuts and (b, a) not in self.cuts:
                    if a in self.ball:
                        self.cuts[a, b] = self.ball[a]
                    elif b in self.ball:
                        self.cuts[b, a] = self.ball[b]

    def _joint(self, child, other, a, b, kin, near, guess):
        c = self.case
        v = self._view_for(a, b)
        if v < 0:
            return False
        M, B = self.views[v][:2]
        scale = np.linalg.norm(M[a, :, :3], axis=0)
        half = (B[a, 1] - B[a, 0]) / 2 * scale * PX
        thin = np.sort(half)[1 if half.min() < 0.6 else 0]  # a flat cape or wing: judge reach by its width
        pivot = self._pivot(a, b, v, thin, guess)
        if pivot is None:
            return False
        world = M[a, :, :3] @ pivot + M[a, :, 3]
        hb = (B[b, 1] - B[b, 0]) / 2 * np.linalg.norm(M[b, :, :3], axis=0) * PX
        ho = hb.min()
        sure = self._hangs(child[0], other[0]) and min(np.sort(half)[0], ho) >= 0.6  # of two solid parts, by the model's own tree
        reach = 1.5 * thin if kin else T["joint_reach"] * min(thin, np.sort(hb)[1 if ho < 0.6 else 0])
        others = np.flatnonzero((c.own == other[0]) & (c.layer == other[1]) & np.isfinite(M[:, 0, 0]))
        if max(min(point_gap(world, M[q], B[q]) for q in others), point_gap(world, M[a], B[a])) > reach + 1e-6:
            return False
        there = np.linalg.solve(M[b, :, :3], world - M[b, :, 3])
        # A hip set inside the belly comes out of it further down the thigh: the ball reaches as far as the skin.
        buried = 0.0
        for q in others:
            p = np.linalg.solve(M[q, :, :3], world - M[q, :, 3])
            d = np.minimum(p - B[q, 0], B[q, 1] - p) * np.linalg.norm(M[q, :, :3], axis=0) * PX
            buried = max(buried, d.min())
        for q in np.flatnonzero((c.own == child[0]) & (c.layer == child[1]) & np.isfinite(M[:, 0, 0])):
            p = np.linalg.solve(M[q, :, :3], world - M[q, :, 3])
            s = np.linalg.norm(M[q, :, :3], axis=0)
            mid, hf = B[q].mean(0), (B[q, 1] - B[q, 0]) / 2
            off = (mid - p) / hf
            # The way the limb goes from its joint. A hinge at the edge of a long bone is off to a thin side too.
            end = np.abs(off).clip(0, 1)
            ax = int(np.argmax(np.where(end >= 0.8 * end.max(), hf * s, 0) if sure else np.abs(off)))
            if abs(off[ax]) < 0.4:
                continue
            across = np.delete(hf * s * PX, ax)
            # A limb broader than it is thick turns its broad side in when it bends the other way. Known for sure to hang
            # here, it gets room for that; a guessed joint does not.
            upto = lambda bend: (lambda r: (ax, 1, p[ax] + r) if off[ax] > 0 else (ax, -1, p[ax] - r))((T["joint_ball"] * bend + buried) / PX / s[ax])
            narrow = upto(min(across.min(), ho))
            cut = upto(min(across.max(), np.sort(hb)[1])) if sure else narrow
            self.ball.setdefault(q, narrow)  # the room is for the part it hangs from, not for whatever else is near
            self.socket.setdefault(q, None)
            socket = (a, pivot, b, there, T["joint_ball"] * min(thin, max(ho, T["place_px"])))
            for o in np.flatnonzero((c.own == other[0]) & (c.layer == other[1])):
                self.cuts[q, o] = self._seated(q, o, v, cut) if kin else cut
                self.socket[q, o] = socket
            self.socket[q] = self.socket[q] or socket
        self.joints[child, other] = (a, pivot, b, there, v, [(x, y) for x, y, _v, _d in near])
        return True

    def _seated(self, q, o, v, cut):
        """A limb set into the part it hangs from: all that is inside at rest is the joint. Only for a limb that goes in with
        its whole end, not for one that merely lies along the other."""
        M, B = self.views[v][:2]
        if not np.isfinite(M[o, 0, 0]):
            return cut
        p = overlap(M[q:q + 1], B[q:q + 1], M[o:o + 1], B[o:o + 1])
        lo, hi = (x[0] for x in _bounds(to_local(M[q:q + 1], p)))
        if not np.isfinite(lo).all():
            return cut
        ax, sign, edge = cut
        s = np.linalg.norm(M[q, :, :3], axis=0) * PX
        size = np.delete((B[q, 1] - B[q, 0]) * s, ax)
        across = np.delete((hi - lo) * s, ax)
        if (across < 0.6 * size).any():
            return cut
        bend = (T["joint_ball"] - 1) * size.min() / 2 / s[ax]  # the corner that turns in when the joint bends
        return (ax, 1, max(edge, hi[ax] + bend)) if sign > 0 else (ax, -1, min(edge, lo[ax] - bend))

    def _pivot(self, a, b, v, thin, guess):
        """The point that stays put in both parts, in a's own space: from how they turned, else a's own origin if that lies
        in the part (as the game's own models have it), else worked out from where the two parts touch at rest."""
        c = self.case
        M, B = self.views[v][:2]
        origin = np.zeros(3) if point_gap(M[a, :, 3], M[a], B[a]) <= 1.5 * thin else None
        if origin is not None and point_gap(M[a, :, 3], M[b], B[b]) > 1.5 * thin:
            origin = None  # GeckoLib keeps its origin between the feet, which is near a leg but is not its hip
        fr = np.flatnonzero(c.on[:, a] & c.on[:, b])
        if len(fr) > 2 and not guess:
            fr = fr[np.linspace(0, len(fr) - 1, min(len(fr), 60)).astype(int)]
            Rb = np.linalg.inv(c.M[fr, b, :, :3])
            R = Rb @ c.M[fr, a, :, :3]
            t = np.einsum("fij,fj->fi", Rb, c.M[fr, a, :, 3] - c.M[fr, b, :, 3])
            if turn(R[:1].repeat(len(R), 0), R).max() >= T["fit_deg"]:
                x0 = origin if origin is not None else B[a].mean(0)
                q0 = np.median(np.einsum("fij,j->fi", R, x0) + t, 0)
                lhs = np.concatenate([R, -np.eye(3)[None].repeat(len(fr), 0)], 2)
                rhs = q0 - t - np.einsum("fij,j->fi", R, x0)
                size = np.linalg.norm(M[b, :, :3], axis=0).max() * PX
                w = np.ones(len(fr))
                for _ in range(12):  # frames where the joint itself is pulled about lose their say
                    sol = np.linalg.lstsq((lhs * w[:, None, None]).reshape(-1, 6), (rhs * w[:, None]).reshape(-1), rcond=1e-3)[0]
                    err = np.linalg.norm(np.einsum("fij,j->fi", lhs, sol) - rhs, axis=1) * size
                    w = 1 / np.sqrt(err.clip(0.05))
                good = err <= T["fit_px"]
                x = x0 + sol[:3]
                if (good.mean() >= 0.4 and turn(R[good][:1].repeat(good.sum(), 0), R[good]).max() >= T["fit_deg"]
                        and point_gap(M[a, :, :3] @ x + M[a, :, 3], M[a], B[a]) <= 1.5 * thin):
                    return x
        if not guess:
            return origin
        touch, lo, hi = _patch(M[a], B[a], M[b], B[b])
        if not touch or np.sort((hi - lo) * np.linalg.norm(M[a, :, :3], axis=0) * PX)[1] < 1 + thin / 2:
            return None  # an edge or a corner holds nothing
        x, half = ((lo + hi) / 2).clip(B[a, 0], B[a, 1]), (B[a, 1] - B[a, 0]) / 2
        s = np.linalg.norm(M[a, :, :3], axis=0) * PX
        ax = int(np.argmax(half * s))
        if (hi - lo)[ax] * s[ax] > 3 * thin:
            # They lie side by side, like an arm along the chest. Limbs hang: the joint is at the upper end, half a width in.
            x = (x + B[a].mean(0)) / 2
            up = np.sign(M[a, 1, ax]) or 1.0
            x[ax] = (B[a, 1, ax] if up > 0 else B[a, 0, ax]) - up * thin / s[ax]
        return x

    def _hands(self):
        """Cuts the hand off an arm for the test against what it holds."""
        c = self.case
        self.grip = None
        held = np.flatnonzero(c.layer == "held")
        arms = {}
        for q in np.flatnonzero((c.layer == "body") | (c.layer == "armour")):
            if ARM.search(c.keys[q][1].rsplit("/", 1)[-1]):
                arms.setdefault((c.own[q], c.layer[q]), []).append(q)
        # Each arm's lower half, if it is ever bent (in some films it is in every frame). Both are boxed around one pivot.
        where = {k: q for q, k in enumerate(c.keys)}
        self.forearm = {q: where[k[0], k[1] + BENT, *k[2:]] for (_own, layer), cubes in arms.items() if layer == "body"
                        for q in cubes for k in (c.keys[q],) if (k[0], k[1] + BENT, *k[2:]) in where}
        self.hand_cut, self.holders = {}, {}
        if not len(held) or not arms:
            return
        f = next((v for v in self.views if np.isfinite(v[0][held, 0, 0]).any()), None)
        if f is None:
            i = int(np.argmax(c.on[:, held].any(1)))
            f = c.view(i)
        M, B = f[:2]
        found = []
        for key, cubes in arms.items():
            cubes = [q for q in cubes if np.isfinite(M[q, 0, 0])]
            if not cubes:
                continue
            boxed = {q: self._any(q) if q in self.forearm else B[q] for q in cubes}
            q = max(cubes, key=lambda q: np.prod((boxed[q][1] - boxed[q][0])))
            Mq, Bq = M[q], boxed[q]
            if q in self.forearm and np.isfinite(M[self.forearm[q], 0, 0]):
                Mq = M[self.forearm[q]]
            s = np.linalg.norm(Mq[:, :3], axis=0)
            size = (Bq[1] - Bq[0]) * s
            ax = int(np.argmax(size))
            depth = T["hand_widths"] * np.sort(size)[1] / s[ax]
            for sign in (-1, 1):
                end = Bq.mean(0)
                end[ax] = Bq[1 if sign > 0 else 0, ax] - sign * min(depth, size[ax] / s[ax]) / 2
                w = Mq[:, :3] @ end + Mq[:, 3]
                for h in held:
                    if np.isfinite(M[h, 0, 0]):
                        found.append((point_gap(w, M[h], B[h]), key, q, ax, sign, depth, end, h, np.sort(size)[1] * PX))
        by_item = {}
        for x in sorted(found, key=lambda x: x[0]):
            by_item.setdefault((c.keys[x[7]][2]), x)
        for item, (gap, key, q, ax, sign, depth, end, _h, width) in by_item.items():
            if gap > width:
                continue
            self.holders[item] = (q, end)
            hs = [h for h in held if c.keys[h][2] == item]
            for (own, layer), cubes in arms.items():
                main = max(cubes, key=lambda x: np.prod((self._any(x)[1] - self._any(x)[0])))
                size = self._any(main)
                if int(np.argmax(size[1] - size[0])) != ax:
                    continue
                edge = size[1 if sign > 0 else 0, ax] - sign * depth
                for x in cubes + [self.forearm[q] for q in cubes if q in self.forearm]:
                    for h in hs:
                        self.hand_cut[x, h] = (ax, -sign, edge)

    def _any(self, q):
        """A cube's box as it is first drawn. An arm with a lower half: the box of the whole arm."""
        c = self.case
        box = c.B[int(np.argmax(c.on[:, q])), q]
        low = getattr(self, "forearm", {}).get(q)
        if low is None:
            return box
        other = c.B[int(np.argmax(c.on[:, low])), low]
        return np.stack([np.minimum(box[0], other[0]), np.maximum(box[1], other[1])])

    def trimmed(self, M, f, a, b, Ba, Bb, grip_ok=None):
        """Boxes of pairs (a, b) with the joint or hand taken off. Third result: pairs with nothing left."""
        Ba, Bb = Ba.copy(), Bb.copy()
        gone = np.zeros(len(a), bool)
        table = defaultdict(list)
        for n, k in enumerate(zip(a.tolist(), b.tolist())):
            table[k].append(n)
        for (x, y), rows in table.items():
            rows = np.array(rows)
            for box, cut, hand in ((Ba, self.cuts.get((x, y)), 0), (Bb, self.cuts.get((y, x)), 0),
                                   (Ba, self.hand_cut.get((x, y)), 1), (Bb, self.hand_cut.get((y, x)), 1)):
                if cut is None:
                    continue
                if hand:
                    r = rows if grip_ok is None else rows[grip_ok[rows]]
                else:
                    q, p, o, there, far = self.socket.get((x, y) if box is Ba else (y, x)) or self.socket[x if box is Ba else y]
                    F = f[rows]
                    gap = M[F, q, :, :3] @ p + M[F, q, :, 3] - M[F, o, :, :3] @ there - M[F, o, :, 3]
                    r = rows[~(np.linalg.norm(gap, axis=1) * PX > far)]
                ax, sign, edge = cut
                if sign > 0:
                    box[r, 0, ax] = np.maximum(box[r, 0, ax], edge)
                else:
                    box[r, 1, ax] = np.minimum(box[r, 1, ax], edge)
                gone[r] |= box[r, 1, ax] - box[r, 0, ax] < 1e-5
        return Ba, Bb, gone

    def _rest(self):
        """Depth and place of every overlap in the rest pose."""
        c = self.case
        n = len(c.keys)
        self.rest_depth = np.zeros((n, n), np.float32)
        self.rest_box = {}
        self.inside = set()  # one part wholly inside the other at rest: nothing of it shows, and nothing passes through
        self.rest_faults = []
        done = np.zeros(len(self.i), bool)
        for M, B, name, src in self.views:
            ok = np.isfinite(M[self.i, 0, 0]) & np.isfinite(M[self.j, 0, 0]) & ~done
            done |= ok
            idx = np.flatnonzero(ok)
            hits = narrow(self, M[None], B[None], np.zeros(len(idx), int), self.i[idx], self.j[idx])
            if hits is None:
                continue
            _f, a, b, depth, pts, centre, boxa, boxb = hits
            inside = swallowed(M[a], B[a], M[b], B[b])
            self.inside |= {(x, y) for x, y, z in zip(a.tolist(), b.tolist(), inside) if z}
            hid = hidden(c, M[None], B[None], _f, a, b, pts) | inside
            for x in range(len(a)):
                self.rest_depth[a[x], b[x]] = depth[x]
                self.rest_box[a[x], b[x]] = (boxa[0][x], boxa[1][x], boxb[0][x], boxb[1][x])
                if depth[x] > T["clip_px"]:
                    self.rest_faults.append((a[x], b[x], depth[x], bool(hid[x]), centre[x] * src.scale + src.origin, name))


def narrow(rules, M, B, f, a, b):
    """Exact test of candidate pairs (frame, cube, cube). Keeps those that still overlap with joints and hands removed."""
    keep = []
    for s in range(0, len(f), 40000):
        F, A, C = f[s:s + 40000], a[s:s + 40000], b[s:s + 40000]
        d = sat(*boxes(M[F, A], B[F, A]), *boxes(M[F, C], B[F, C]))
        keep.append(s + np.flatnonzero(d > 0.02))
    keep = np.concatenate(keep) if keep else np.zeros(0, int)
    if not len(keep):
        return None
    f, a, b = f[keep], a[keep], b[keep]
    grip_ok = None
    if rules.hand_cut:
        grip_ok = np.ones(len(f), bool)
        pairs = np.flatnonzero([(x, y) in rules.hand_cut or (y, x) in rules.hand_cut for x, y in zip(a.tolist(), b.tolist())])
        if len(pairs):
            p = overlap(M[f[pairs], a[pairs]], B[f[pairs], a[pairs]], M[f[pairs], b[pairs]], B[f[pairs], b[pairs]])
            lo, hi = _bounds(p)
            for n, x in enumerate(pairs):
                h = a[x] if rules.case.layer[a[x]] == "held" else b[x]
                q, end = rules.holders[rules.case.keys[h][2]]
                if q in rules.forearm and np.isfinite(M[f[x], rules.forearm[q], 0, 0]):
                    q = rules.forearm[q]  # bent, the hand is at the end of the lower half
                w = M[f[x], q, :, :3] @ end + M[f[x], q, :, 3]
                if np.isfinite(w).all() and np.isfinite(lo[n]).all():
                    grip_ok[x] = np.linalg.norm((lo[n] + hi[n]) / 2 - w) * PX <= T["grip_px"]
    Ma, Mb = M[f, a], M[f, b]
    Ba, Bb, gone = rules.trimmed(M, f, a, b, B[f, a], B[f, b], grip_ok)
    live = np.flatnonzero(~gone)
    d = sat(*boxes(Ma[live], Ba[live]), *boxes(Mb[live], Bb[live]))
    hit = live[d > 0.02]
    d = d[d > 0.02]
    if not len(hit):
        return None
    f, a, b, Ma, Mb, Ba, Bb = (x[hit] for x in (f, a, b, Ma, Mb, Ba, Bb))
    pts = np.concatenate([overlap(Ma[s:s + 5000], Ba[s:s + 5000], Mb[s:s + 5000], Bb[s:s + 5000])
                          for s in range(0, len(f), 5000)]).astype(np.float32)
    lo, hi = _bounds(pts)
    ok = np.isfinite(lo).all(1)
    f, a, b, d, pts, lo, hi, Ma, Mb = (x[ok] for x in (f, a, b, d, pts, lo, hi, Ma, Mb))
    return f, a, b, d, pts, (lo + hi) / 2, _bounds(to_local(Ma, pts)), _bounds(to_local(Mb, pts))


def swallowed(Ma, Ba, Mb, Bb):
    """True where one box of a pair lies wholly inside the other."""
    out = np.zeros(len(Ma), bool)
    for M, B, N, C in ((Ma, Ba, Mb, Bb), (Mb, Bb, Ma, Ba)):
        p = to_local(N, corners(M, B))
        out |= ((p > C[:, None, 0]) & (p < C[:, None, 1])).all((1, 2))
    return out


def hidden(case, M, B, f, a, b, pts):
    """True where the whole shared solid lies inside other solid boxes, so that no camera could see it."""
    out = np.zeros(len(f), bool)
    cover = np.flatnonzero([k[0] in SOLID and not SKIN.search(k[1].rsplit("/", 1)[-1]) for k in case.keys])
    if not len(f) or not len(cover):
        return out
    size = max(8, 20000 // len(cover))  # keeps memory level however many cubes there are
    for s in range(0, len(f), size):
        F = f[s:s + size]
        p = pts[s:s + size]
        mid = np.nanmean(p, 1, keepdims=True)
        # Corners, points halfway to the middle and halfway between corners: a gap between two covers shows up.
        q = np.concatenate([mid, p, (p + mid) / 2, (p + p[:, ::-1]) / 2, (p + np.roll(p, 7, 1)) / 2], 1)
        used = np.isfinite(q[..., 0])
        need = ~used
        for cols in (slice(0, 1), slice(1, None)):
            rows = np.flatnonzero(need[:, 0]) if cols.start else np.arange(len(F))
            if not len(rows):
                break
            N, C = M[F[rows]][:, cover], B[F[rows]][:, cover]
            inv = np.linalg.inv(np.where(np.isfinite(N[..., :3]), N[..., :3], np.eye(3)))
            w = np.nan_to_num(q[rows][:, cols])
            loc = np.einsum("hcij,hkj->hcki", inv, w) - np.einsum("hcij,hcj->hci", inv, np.nan_to_num(N[..., 3]))[:, :, None]
            eps = 2e-4
            ins = ((loc > C[:, :, None, 0] + eps) & (loc < C[:, :, None, 1] - eps)).all(3)
            ins &= np.isfinite(N[..., 0, 0])[:, :, None]
            ins &= ((cover != a[s:s + size][rows, None]) & (cover != b[s:s + size][rows, None]))[:, :, None]
            got = ins.any(1)
            need[rows[:, None], np.arange(q.shape[1])[cols]] |= got
        out[s:s + size] = need.all(1)
    return out


# ---- collecting faults ----
class Faults:
    def __init__(self, case):
        self.case, self.by = case, {}

    def add(self, kind, group, a, b, value, frame, at=None, over=None):
        """One sighting. Of several cube pairs of the same two parts in one frame the worst is kept."""
        seen = self.by.setdefault((kind, group, a, b), {})
        if frame not in seen or value > seen[frame][0]:
            seen[frame] = (float(value), over, at)

    def list(self):
        out = []
        for (kind, group, a, b), seen in self.by.items():
            run = T["clip_run"] if kind in ("clip", "clip_hidden", "armour_poke") else T["ground_run"] if kind == "ground" else 1
            if run > 1:
                once = T["clip_once_px"] if kind != "ground" else np.inf
                seen = {f: v for f, v in seen.items() if (v[1] if v[1] is not None else v[0]) > once or self._lasts(seen, f, run)}
            if not seen:
                continue
            f = max(seen, key=lambda f: seen[f][0])
            value, over, at = seen[f]
            fr = [int(self.case.f[x]) for x in seen]
            r = {"kind": kind, "group": group, "a": a, "b": b, "worst": round(value, 2), "worst_frame": int(self.case.f[f]),
                 "first": min(fr), "last": max(fr), "frames": len(fr), "at_frames": sorted(fr)}
            if over is not None:
                r["over_rest"] = round(float(over), 2)
            if at is not None:
                r["at"] = [round(float(v), 3) for v in np.asarray(at) * self.case.scale + self.case.origin]
            out.append(r)
        return sorted(out, key=lambda r: (r["kind"], -r["worst"]))

    @staticmethod
    def _lasts(seen, f, run):
        n, x = 1, f
        while x - 1 in seen:
            x, n = x - 1, n + 1
        x = f
        while x + 1 in seen:
            x, n = x + 1, n + 1
        return n >= run


def _label(case, q):
    return f"{case.keys[q][0]}:{case.keys[q][1]}"


def _names(case, a, b):
    x, y = sorted(((case.layer[a], a), (case.layer[b], b)), key=lambda v: (v[0], _label(case, v[1])))
    return f"{x[0]}-{y[0]}", _label(case, x[1]), _label(case, y[1])


def clipping(case, rules, faults):
    M, B = case.M, case.B
    c, e = boxes(M, B)
    r = np.abs(e).sum(2)
    lo, hi = (c - r).astype(np.float32), (c + r).astype(np.float32)
    i, j = rules.i, rules.j
    step = max(1, 1_500_000 // max(len(i), 1))
    got = []
    for s in range(0, len(M), step):
        L, H = lo[s:s + step], hi[s:s + step]
        near = (L[:, i, 0] < H[:, j, 0]) & (L[:, j, 0] < H[:, i, 0])
        f, p = np.nonzero(near)
        for ax in (1, 2):
            k = (L[f, i[p], ax] < H[f, j[p], ax]) & (L[f, j[p], ax] < H[f, i[p], ax])
            f, p = f[k], p[k]
        got.append((f + s, p))
    f, p = (np.concatenate(x) for x in zip(*got))
    for s in range(0, len(f), 40_000):
        hits = narrow(rules, M, B, f[s:s + 40_000], i[p[s:s + 40_000]], j[p[s:s + 40_000]])
        if hits is None:
            continue
        F, a, b, d, pts, mid, (alo, ahi), (blo, bhi) = hits
        allow = rules.rest_depth[a, b].astype(float)
        hot = np.flatnonzero(d > T["clip_px"])
        # Somewhere else than at rest: the middle of the overlap left the rest overlap, seen from either part.
        for x in hot[allow[hot] > 0]:
            box = rules.rest_box[a[x], b[x]]
            for m, l, h, q in (((alo[x] + ahi[x]) / 2, box[0], box[1], a[x]), ((blo[x] + bhi[x]) / 2, box[2], box[3], b[x])):
                s_ = np.linalg.norm(M[F[x], q, :, :3], axis=0) * PX
                if ((m - h) * s_ > T["place_px"]).any() or ((l - m) * s_ > T["place_px"]).any():
                    allow[x] = 0
        hot = hot[d[hot] > allow[hot] + T["clip_px"]]
        hid = hidden(case, M, B, F[hot], a[hot], b[hot], pts[hot])
        if len(hot):
            was = np.array([(x, y) in rules.inside for x, y in zip(a[hot].tolist(), b[hot].tolist())])
            hid |= was & swallowed(M[F[hot], a[hot]], B[F[hot], a[hot]], M[F[hot], b[hot]], B[F[hot], b[hot]])
        for x, h in zip(hot, hid):
            g, na, nb = _names(case, a[x], b[x])
            faults.add("clip_hidden" if h else "clip", g, na, nb, d[x], F[x], mid[x], d[x] - allow[x])


def walls(Mq, Bq, Mc, Bc, slack=0.02):
    """Which of the six walls of a cover (low x, y, z, high x, y, z) the limb inside stays behind.
    A negative slack asks for room to spare: two boxes side by side with level edges are not one inside the other."""
    p = to_local(Mq, corners(Mc, Bc))
    s = np.linalg.norm(Mq[:, :, :3], axis=1) * PX
    return np.concatenate([(Bq[:, 0] - p.min(1)) * s, (p.max(1) - Bq[:, 1]) * s], 1) <= slack


def poke(Mq, Bq, Mc, Bc, wall):
    """How far a limb comes out through the closed walls of its cover. The stretch beyond an open end (a hem) is free."""
    p = to_local(Mq, corners(Mc, Bc))
    a, d = p[:, _EDGE[:, 0]], p[:, _EDGE[:, 1]] - p[:, _EDGE[:, 0]]
    near, far = np.zeros(a.shape[:2]), np.ones(a.shape[:2])
    for ax in range(3):
        for side, sign in ((0, 1), (1, -1)):
            if wall[ax + 3 * side]:
                continue
            x, v = sign * (a[..., ax] - Bq[:, None, side, ax]), sign * d[..., ax]  # inside while x + t v >= 0
            t = -x / np.where(np.abs(v) < 1e-9, 1, v)
            near = np.maximum(near, np.where(v > 1e-9, t, np.where((np.abs(v) <= 1e-9) & (x < 0), 2, 0)))
            far = np.minimum(far, np.where(v < -1e-9, t, 1))
    pts = np.concatenate([a + d * near[..., None], a + d * far[..., None]], 1)
    pts = np.where(np.concatenate([near <= far] * 2, 1)[..., None], pts, np.nan)
    lo, hi = _bounds(pts)
    s = np.linalg.norm(Mq[:, :, :3], axis=1) * PX
    out = np.concatenate([(Bq[:, 0] - lo) * s, (hi - Bq[:, 1]) * s], 1)
    return np.where(wall & np.isfinite(out), out, 0).max(1)


def armour_fit(case, rules, faults):
    """A limb coming out through a wall of the armour or robe drawn around it."""
    for q in np.flatnonzero(case.layer == "armour"):
        for c in np.flatnonzero((case.layer == "body") & (case.own == case.own[q]) & ~case.skin):
            v = rules._view_for(q, c)
            if v < 0:
                continue
            M, B = rules.views[v][:2]
            wall = walls(M[q:q + 1], B[q:q + 1], M[c:c + 1], B[c:c + 1])[0]
            if wall.sum() >= 4:  # worn around this cube
                _poke(case, rules, faults, "armour_poke", q, c, wall)
    for q, c, wall in rules.cover:
        _poke(case, rules, faults, "clip", q, c, wall)


def _poke(case, rules, faults, kind, q, c, wall):
    fr = np.flatnonzero(case.on[:, q] & case.on[:, c])
    if not len(fr):
        return
    _q, Bc, gone = rules.trimmed(case.M, fr, np.full(len(fr), q), np.full(len(fr), c), case.B[fr, q], case.B[fr, c])
    d = np.where(gone, 0, poke(case.M[fr, q], case.B[fr, q], case.M[fr, c], Bc, wall))
    g, na, nb = _names(case, q, c)
    for x in np.flatnonzero(d > T["clip_px"]):
        faults.add(kind, g, na, nb, d[x], fr[x], case.M[fr[x], c, :, 3])


def _bone_gap(M, B, pairs):
    """Gap in pixels between two bones in each frame: the closest of their cube pairs, 0 when they touch."""
    best = np.full(len(M), np.inf)
    for a, b in pairs:
        f = np.flatnonzero(np.isfinite(M[:, a, 0, 0]) & np.isfinite(M[:, b, 0, 0]))
        if len(f):
            best[f] = np.minimum(best[f], -sat(*boxes(M[f, a], B[f, a]), *boxes(M[f, b], B[f, b])))
    return best.clip(0)


def apart(case, rules, faults):
    """Daylight in a joint, a worn piece that left its limb, a held item that left the hand."""
    def check(group, a, b, now, rest, at):
        for f in np.flatnonzero(np.isfinite(now) & (now > rest + T["apart_px"])):
            faults.add("apart", group, a, b, now[f] - rest, f, at[f])

    for (child, other), (a, _p, b, _q, v, near) in rules.joints.items():
        if child[1] == "armour" or other[1] == "armour":
            continue  # worn pieces are held against their own limb below
        if a in rules.forearm.values() or b in rules.forearm.values():
            continue  # a forearm hangs on its own upper arm, whatever it rests against at first
        M, B = rules.views[v][:2]
        check(f"{child[1]} joint", _label(case, a), _label(case, b), _bone_gap(case.M, case.B, near),
              _bone_gap(M[None], B[None], near)[0], case.M[:, a, :, 3])
    for q in np.flatnonzero(case.layer == "armour"):
        limb = np.flatnonzero((case.layer == "body") & (case.own == case.own[q]))
        limb = [c for c in limb if rules._view_for(q, c) >= 0]
        if not limb:
            continue
        c = limb[0]
        M, B = rules.views[rules._view_for(q, c)][:2]
        rest = np.linalg.solve(M[c, :, :3], boxes(M[q], B[q])[0] - M[c, :, 3])
        where = boxes(case.M[:, q], case.B[:, q])[0]
        due = np.einsum("fij,j->fi", case.M[:, c, :, :3], rest) + case.M[:, c, :, 3]
        now = np.linalg.norm(due - where, axis=1) * PX
        # Folded, a piece is only its upper half, whose middle is elsewhere: then the same spot of it is held against its limb.
        spot = np.einsum("fij,j->fi", case.M[:, q, :, :3], B[q].mean(0)) + case.M[:, q, :, 3]
        now = np.fmin(now, np.linalg.norm(due - spot, axis=1) * PX)
        check("armour", _label(case, q), _label(case, c), now, 0, where)
    for item, (arm, _end) in rules.holders.items():
        pairs = [(arm, h) for h in np.flatnonzero(case.layer == "held") if case.keys[h][2] == item]
        v = next((v for v in rules.views if any(np.isfinite(v[0][[arm, h], 0, 0]).all() for _a, h in pairs)), None)
        rest = _bone_gap(v[0][None], v[1][None], pairs)[0] if v else 0
        now = _bone_gap(case.M, case.B, pairs)
        for lower in [rules.forearm[arm]] if arm in rules.forearm else []:  # bent, the hand is on the lower half
            bent = np.isfinite(case.M[:, lower, 0, 0])
            now[bent] = _bone_gap(case.M, case.B, [(lower, h) for _a, h in pairs])[bent]
        check("held", _label(case, pairs[0][1]), _label(case, arm), now, rest, case.M[:, arm, :, 3])


# ---- the ground ----
def surface(ground, p):
    """Top of the ground under (or just above) each point, -inf where there is none."""
    top = np.full(len(p), -np.inf)
    for g in ground:
        over = (p[:, 0] >= g[0]) & (p[:, 0] <= g[3]) & (p[:, 2] >= g[2]) & (p[:, 2] <= g[5]) & (g[4] <= p[:, 1] + 0.5)
        top = np.where(over, np.maximum(top, g[4]), top)
    return top


def sunk(ground, p):
    """Depth of each point inside the ground, in pixels, by the shortest way out that is open."""
    depth = np.zeros(len(p))
    if not len(ground):
        return depth
    inside = lambda q: ((q[:, None] > ground[None, :, :3] + 1e-6) & (q[:, None] < ground[None, :, 3:] - 1e-6)).all(2)
    for s in range(0, len(p), 20000):
        P = p[s:s + 20000]
        ins = inside(P)
        for n in np.flatnonzero(ins.any(1)):
            best = np.inf
            for ax, sign in ((1, 1), (0, 1), (0, -1), (2, 1), (2, -1)):
                q = P[n].copy()
                for _ in range(16):  # walk through joined blocks to open air
                    k = np.flatnonzero(inside(q[None])[0])
                    if not len(k):
                        break
                    q[ax] = ground[k, ax + 3].max() + 1e-5 if sign > 0 else ground[k, ax].min() - 1e-5
                else:
                    continue
                best = min(best, abs(q[ax] - P[n, ax]))
            depth[s + n] = best if np.isfinite(best) else 1
    return depth * PX


def _sink_of(case, M, B, ground):
    """Deepest corner of each cube under the ground: (frames, cubes)."""
    n, c = M.shape[:2]
    out = np.zeros((n, c))
    if not len(ground):
        return out
    p = corners(M, B)
    lo = np.where(np.isfinite(p), p, np.inf)
    low = (lo.min((2)) < ground[:, 3:].max(0)).all(2)
    fr, q = np.nonzero(low)
    if len(fr):
        d = sunk(ground, p[fr, q].reshape(-1, 3)).reshape(-1, 8)
        out[fr, q] = d.max(1)
    return out


def _levels(case, ground, p):
    return ((p[:, 1] - surface(ground, p)) * PX)


def feet_of(case, view):
    """Bones that stand on the floor at rest, with the cubes that touch it."""
    M, B, _name, src = view
    low = corners(M, B)[..., 1].min(1)
    drawn = np.isfinite(low) & ~case.skin
    body = (case.layer == "body") & drawn
    dressed = np.isin(case.layer, ("body", "armour", "other")) & drawn  # a suit can take the place of the legs
    leg = lambda path: FOOT.search(path.rsplit("/", 1)[-1]) and not re.search("fore?arm", path.rsplit("/", 1)[-1])
    # Without a leg by name: whatever reaches the floor, but nothing that is part of a head, an arm, a wing or a tail.
    other = lambda path: not NOT_FOOT.search(path.rsplit("/", 1)[-1]) and not re.search("head|arm|wing|tail|tendril|strand", path, re.I)
    for group, want in ((body, leg), (dressed, leg), (body, other)):
        if not group.any():
            continue
        size = max((np.nanmax(corners(M, B)[group][..., 1]) - low[group].min()) * PX, 1)
        near = group & ((low - low[group].min()) * PX <= 2 * max(1, size / 32))
        feet = defaultdict(list)
        for q in np.flatnonzero(near):
            if want(case.keys[q][1]):
                feet[case.keys[q][1]].append(q)
        if feet:
            for c, whole in case.limb.items():  # bent, the foot is on the lower half
                name = case.keys[whole][1]
                if name in feet and c not in feet[name] and any(case.layer[q] == case.layer[c] for q in feet[name]):  # (not the armour's shin)
                    feet[name].append(c)
            return {k: v for k, v in feet.items() if not any(k == o + BENT for o in feet)}
    return {}


def grounding(case, rules, faults, rest_faults, notes):
    if not len(case.ground):
        notes.append("no ground in the dump: feet not measured")
        return
    sink = np.where(case.skin, 0, _sink_of(case, case.M, case.B, case.ground))
    rest = np.zeros(len(case.keys))
    for M, B, name, src in rules.views[::-1]:
        d = _sink_of(case, M[None], B[None], src.ground)[0]
        rest = np.where(np.isfinite(M[:, 0, 0]), d, rest)
    by = {}
    for q in np.flatnonzero((rest > T["ground_px"]) & ~case.skin):
        k = _label(case, q)
        if rest[q] > by.get(k, (0,))[0]:
            by[k] = (rest[q], q)
    for k, (d, q) in by.items():
        rest_faults.append({"kind": "ground", "group": str(case.layer[q]), "a": k, "b": "ground", "worst": round(float(d), 2)})
    for f, q in zip(*np.nonzero(sink > rest + T["ground_px"])):
        at = corners(case.M[f, q], case.B[f, q])
        faults.add("ground", str(case.layer[q]), _label(case, q), "ground", sink[f, q], f, at[at[:, 1].argmin()], sink[f, q] - rest[q])

    n = len(case.M)
    up = np.array([s in UPRIGHT for s in case.state])
    rs = surface(case.ground, case.root)
    base = np.abs(case.root[:, 1] - rs) * PX <= 1.0  # the body itself is on the floor, not in a leap
    view = next(v for v in rules.views if (np.isfinite(v[0][:, 0, 0]) & (case.layer == "body")).any()) if (case.layer == "body").any() else None
    under = _standing_on(case, _width(case, view, notes))
    landed = np.abs(case.root[:, 1] - under) * PX <= 1.0
    said = np.isfinite(case.on_ground)
    if said.any():
        # The server says "landed" a few frames before the client has drawn the entity down to the floor. So its word counts
        # once the drawn position is at the floor too, or no longer moves down.
        dy = np.diff(case.root[:, 1]) * PX
        calm = np.abs(np.concatenate([dy[:1] * 0, dy])) < 0.25
        calm &= np.abs(np.concatenate([dy, dy[-1:] * 0])) < 0.25
        word = (case.on_ground > 0) & (landed | calm)
        landed, base = np.where(said, word, landed), np.where(said, word, base)
    hung = _hang(case, view, up, landed, under, faults) if view else np.zeros(n, bool)
    feet = feet_of(case, view) if view else {}
    if not feet:
        notes.append("no feet found: slide and float not measured")
        return
    step_root = np.diff(case.root[:, [0, 2]], axis=0) * PX
    heights, rest_h, measured = {}, {}, {}
    full, box = case.straight()
    for name, cubes in feet.items():
        # A bent leg stands on its lower half, so that half is followed through the film, bent or not.
        cubes = feet[name] = [q for q in cubes if q in case.limb] or cubes
        p = corners(full[:, cubes], np.broadcast_to(box[cubes], (n, len(cubes), 2, 3))).reshape(n, -1, 3)
        flat = np.nan_to_num(p.reshape(-1, 3), nan=1e6)
        h = _levels(case, case.ground, flat).reshape(n, -1)
        h = np.where(np.isfinite(p[..., 0]), h, np.nan)
        M, B, _nm, src = view
        rp = corners(M[cubes], B[cubes]).reshape(-1, 3)
        rh = np.nanmin(_levels(src, src.ground, np.nan_to_num(rp, nan=1e6))) if len(src.ground) else 0.0
        rest_h[name] = rh if np.isfinite(rh) else 0.0
        heights[name] = np.where(np.isfinite(h), h, np.inf).min(1)
        if src is case and not _nm.startswith("rest film"):  # its first still frame may already be a step
            rest_h[name] = min(rest_h[name], max(heights[name].min(), 0))
        measured[name] = p, h
    own = view[3] is case and not view[2].startswith("rest film")
    for name, (p, h) in measured.items():
        # A hurt leg held up in the film's own first picture doesn't stand on the height it's held at: its twin does.
        twins = [rest_h[k] for k in feet if _mirrored(k, name)]
        carried = own and twins and rest_h[name] > min(twins) + 1
        _slide(case, name, p, h, max(min(twins) if carried else rest_h[name], 0), up, step_root, faults)
    _float(case, view, feet, heights, rest_h, up & base & ~hung, faults, rest_faults)


def _width(case, view, notes):
    """How wide the entity is in each frame: as the dump says, else as far as its feet stand apart at rest."""
    if np.isfinite(case.width).all():
        return case.width
    feet = [q for cubes in feet_of(case, view).values() for q in cubes if np.isfinite(view[0][q, 0, 0])] if view else []
    if not feet:
        notes.append("no width in the dump and no feet found: taken to be 0.6 blocks wide, as a person is")
        return np.full(len(case.M), 0.6 / case.scale)
    p = corners(view[0][feet], view[1][feet]).reshape(-1, 3)[:, [0, 2]]
    a = np.radians(np.arange(0, 90, 5))  # the turn in which the feet fill the smallest box is the body's own
    ext = np.stack([np.ptp(p @ np.array([np.cos(a), np.sin(a)]), axis=0), np.ptp(p @ np.array([-np.sin(a), np.cos(a)]), axis=0)])
    wide = ext[:, np.argmin(ext.prod(0))].max() + 0.1  # a player's legs fill 0.49 of its 0.6 blocks
    notes.append(f"no width in the dump: taken from the drawn feet, {wide * case.scale:.1f} blocks")
    return np.full(len(case.M), wide)


def _standing_on(case, width):
    """The highest floor anywhere under the entity's own square: on a stair's edge its middle is already past the stair."""
    r, top, half = case.root, np.full(len(case.root), -np.inf), np.asarray(width) / 2 - 0.01  # touching a wall is not standing on it
    for g in case.ground:
        over = (r[:, 0] + half >= g[0]) & (r[:, 0] - half <= g[3]) & (r[:, 2] + half >= g[2]) & (r[:, 2] - half <= g[5]) & (g[4] <= r[:, 1] + 0.5)
        top = np.where(over, np.maximum(top, g[4]), top)
    return top


def _hang(case, view, up, base, floor, faults):
    """The entity is on the ground and its body is drawn in the air. Returns the frames where it is."""
    M, B, _name, src = view
    n = len(case.M)
    body = np.flatnonzero((case.layer == "body") & ~case.skin & np.isfinite(M[:, 0, 0]))
    limb = np.array([any(FOOT.search(x) or ARM.search(x) for x in case.keys[q][1].split("/")) for q in body])
    now = corners(case.M, case.B)[..., 1]
    drawn = np.flatnonzero((case.layer == "body") & ~case.skin)
    low = (np.where(np.isfinite(now[:, drawn]), now[:, drawn], np.inf).min((1, 2)) - floor) * PX
    rest = corners(M, B)[..., 1]
    under = surface(src.ground, src.root[:1] if src is not case else case.root[case.still:case.still + 1])[0] if len(src.ground) else np.nan
    if not np.isfinite(under):
        return np.zeros(n, bool)
    low = low - max((rest[body].min() - under) * PX, 0)
    whole = np.isfinite(case.M[:, body, 0, 0]).all(1)
    # Legs the dump does not show leave it open whether a foot is down. But a hip that is higher over the floor than a
    # straight leg holds it at rest leaves no foot down. The hips are taken to go where the trunk goes.
    rise = np.full(n, -np.inf)
    legs = [q for cubes in feet_of(case, view).values() for q in cubes if q not in case.limb]
    trunk = [q for q in body[~limb] if not re.search("head|hat|nose", case.keys[q][1], re.I)]
    if legs and trunk:
        t = max(trunk, key=lambda q: np.prod(np.ptp(B[q], axis=0)))
        top = corners(M, B)[legs]
        hips = np.array([[*(c.min(0) + c.max(0))[[0]] / 2, c[:, 1].max(), (c.min(0) + c.max(0))[2] / 2] for c in top])
        own = (hips - M[t, :, 3]) @ np.linalg.inv(M[t, :, :3]).T
        y = np.einsum("fj,hj->fh", case.M[:, t, 1, :3], own) + case.M[:, t, 1, 3, None]
        rise = (y - floor[:, None] - (hips[:, 1] - under)).min(1) * PX
    out = np.zeros(n, bool)
    lim = T["hang_px"]
    for bad, gap, sec in ((base & up & (np.minimum(low, rise) > lim), np.minimum(low, rise), T["hang_s"]),
                          (base & whole & np.isfinite(low) & (low > lim), low, T["hang_legs_s"])):
        need = max(2, int(np.ceil(sec * case.fps - 1e-6)))
        for f, e in _runs(bad & np.isfinite(gap)):
            if e - f < need:
                continue
            for x in range(f, e):
                if not out[x]:
                    faults.add("hang", "body", "whole body", "ground", gap[x], x, case.root[x])
            out[f:e] = True
    return out


def _runs(mask):
    edge = np.flatnonzero(np.diff(np.concatenate([[0], np.asarray(mask, int), [0]])))
    return list(zip(edge[::2].tolist(), edge[1::2].tolist()))


def undrawn(case, faults, notes):
    """A bone that is there at rest and then is not. Either it vanished from the screen or the dump lost it. In both cases
    nothing about it was measured in those frames, so the film is not clean."""
    there = np.isfinite(case.M[..., 0, 0])
    body = np.flatnonzero((case.layer == "body") & ~case.skin & there[case.still])
    some = there[:, body].any(1)
    # An illager swaps its folded arms for two loose ones: the limb is on screen under another name.
    arm = lambda q: re.search("arm|shoulder", case.keys[q][1], re.I)
    other = [q for q in np.flatnonzero((case.layer == "body") & ~there[case.still]) if q not in case.limb and arm(q)]
    swapped = there[:, other].any(1)
    halves = defaultdict(list)
    for c, whole in case.limb.items():
        halves[whole].append(c)
    for half in SPLIT:  # (a limb folded by Kitchen: two parts of their own, under the limb's name)
        for c, k in enumerate(case.keys):
            if k[1].endswith(half):
                for q in body:
                    if case.keys[q][:2] == (k[0], k[1][:-len(half)]):
                        halves[q].append(c)
    for name in dict.fromkeys(case.keys[q][1] for q in body):
        own = [q for q in body if case.keys[q][1] == name]
        # Bent, a limb is two boxes and straight it's one: either is the limb.
        same = own + [case.limb[q] for q in own if q in case.limb] + [c for q in own for c in halves[q]]
        gone = some & ~there[:, same].any(1)
        if arm(own[0]):
            gone &= ~swapped
        for f, e in _runs(gone):
            notes.append(f"{name} is not in the dump in frames {case.f[f]} to {case.f[e - 1]}: look whether it is on screen")
            for x in range(f, e):
                faults.add("undrawn", "body", f"body:{name}", "", e - f, x)


def spins(case, faults):
    """A limp body that goes on turning round where it lies."""
    body = (case.layer == "body") & ~case.skin
    full, box = case.straight()
    size = np.where(body & np.isfinite(full[:, :, 0, 0]).any(0), np.prod(box[:, 1] - box[:, 0], -1), 0)
    if not size.any():
        return
    q = int(size.argmax())
    R = rotation(full[:, q, :, :3])
    at = (np.einsum("fij,j->fi", full[:, q, :, :3], box[q].mean(0)) + full[:, q, :, 3])[:, [0, 2]] * PX
    d = R[1:] @ np.swapaxes(R[:-1], 1, 2)
    limp = np.array([s == "limp" for s in case.state])
    by = np.where(limp[1:] & limp[:-1], np.degrees(np.arctan2(d[:, 0, 2] - d[:, 2, 0], d[:, 0, 0] + d[:, 2, 2])), np.nan)
    clock = np.concatenate([[0], np.cumsum(case.dt)])
    for f in range(len(by)):
        e = np.searchsorted(clock, clock[f] + T["spin_window_s"] - 1e-9)
        if e > len(by):
            break
        round_ = abs(by[f:e].sum())
        if round_ > T["spin_deg"] and np.linalg.norm(at[f:e + 1] - at[f], axis=1).max() < T["spin_move_px"]:
            faults.add("spin", "body", "whole body", "", round_, e, case.root[e])


def _slide(case, name, p, h, rest, up, step_root, faults):
    touch = np.nan_to_num(h, nan=np.inf) <= rest + T["touch_px"]
    n = len(p)
    step, planted = np.zeros((n - 1, 2)), np.zeros(n - 1, bool)
    for f in range(n - 1):
        both = np.flatnonzero(touch[f] & touch[f + 1])
        if not len(both) or not (up[f] and up[f + 1]):
            continue
        d = (p[f + 1, both] - p[f, both])[:, [0, 2]] * PX
        # A foot rolling or turning on one corner has not slipped: the corner that moved least is the contact.
        d = d[np.argmin((d ** 2).sum(1))]
        speed = np.hypot(*step_root[f])
        if speed > 0.3 and d @ step_root[f] / speed > T["swing_ratio"] * speed + T["swing_px"]:
            continue
        step[f], planted[f] = d, True
    f = 0
    while f < n - 1:
        if not planted[f]:
            f += 1
            continue
        e = f
        while e < n - 1 and planted[e]:
            e += 1
        calm = np.hypot(*step[f:e].T) > 2 * np.hypot(*step_root[f:e].T)  # the leg moves the foot, the body does not carry it
        near = int(round(T["step_s"] * case.fps))
        part = step[f:e].copy()
        if e >= n - 1 or up[e + 1]:  # a film that ends mid-step is a step too
            part[-near:][calm[-near:]] = 0
        if f == 0 or up[f - 1]:
            part[:near][calm[:near]] = 0
        path = np.concatenate([np.zeros((1, 2)), np.cumsum(part, 0)])
        clock = np.concatenate([[0], np.cumsum(case.dt[f:e])])
        bad = np.zeros(e - f, bool)
        worst, where = 0, f
        for s in range(len(path)):
            far = np.searchsorted(clock, clock[s] + T["slide_window_s"] + 1e-9)
            d = np.hypot(*(path[s:far] - path[s]).T)
            k = int(d.argmax())
            if d[k] > T["slide_px"]:
                bad[s:s + k] = True
                if d[k] > worst:
                    worst, where = d[k], f + s + k
        if worst:
            moving = np.hypot(*part.T) / case.dt[f:e] > T["still_px_s"] / 4
            for x in np.flatnonzero(bad & moving):
                faults.add("slide", "foot", f"body:{name}", "ground", worst, f + x + 1, np.nanmean(p[where], 0))
        f = e


def turn_of_sole(rest, now):
    """Degrees the foot's own up direction leans compared with the rest pose. Facing another way does not count."""
    own_up = rotation(rest)[1]
    return np.degrees(np.arccos(np.clip((rotation(now)[:, 1] * own_up).sum(1), -1, 1)))


def _float(case, view, feet, heights, rest_h, ok, faults, rest_faults):
    n = len(case.M)
    need = max(2, int(np.ceil(T["float_s"] * case.fps)))
    gap = {k: heights[k] - max(rest_h[k], 0) for k in feet}
    for k, r in rest_h.items():
        if r > T["float_px"] and min(rest_h.values()) > T["float_px"]:
            rest_faults.append({"kind": "float", "group": "foot", "a": f"body:{k}", "b": "ground", "worst": round(float(r), 2)})

    def runs(mask):
        f = 0
        while f < n:
            e = f
            while e < n and mask[e]:
                e += 1
            if e - f >= need:
                yield from range(f, e)
            f = max(e, f + 1)

    full, box = case.straight()
    low = np.min(list(gap.values()), 0)
    none = ok & (low > T["float_px"]) & np.isfinite(low)
    lowest = list(gap)
    for f in runs(none):
        k = lowest[int(np.argmin([gap[x][f] for x in lowest]))]
        faults.add("float", "no foot down", f"body:{k}", "ground", low[f], f)
    for k, cubes in feet.items():
        F = full[:, cubes[0]]
        pos = F[:, :, 3] + F[:, :, :3] @ box[cubes[0]].mean(0)
        v = np.linalg.norm(np.diff(pos, axis=0), axis=1) * PX / case.dt if n > 1 else np.zeros(0)
        still = np.zeros(n, bool)
        still[1:] |= v < T["still_px_s"]
        still[:-1] |= v < T["still_px_s"]
        M, B = view[:2]
        flat = turn_of_sole(M[cubes[0]], F) < T["raised_deg"]
        mask = ok & still & flat & (gap[k] > T["float_px"]) & (gap[k] < T["raised_px"]) & ~none
        for f in runs(mask):
            faults.add("float", "one foot", f"body:{k}", "ground", gap[k][f], f)


# ---- jumps ----
def rotation(M):
    """The turn in a matrix, without its scale or shear."""
    x = M[..., 0] / np.linalg.norm(M[..., 0], axis=-1, keepdims=True)
    y = M[..., 1] - (M[..., 1] * x).sum(-1, keepdims=True) * x
    y /= np.linalg.norm(y, axis=-1, keepdims=True)
    return np.stack([x, y, np.cross(x, y)], -1)


def turn(a, b):
    """Degrees between two sets of matrices."""
    r = np.swapaxes(rotation(a), -1, -2) @ rotation(b)
    s = np.stack([r[..., 2, 1] - r[..., 1, 2], r[..., 0, 2] - r[..., 2, 0], r[..., 1, 0] - r[..., 0, 1]], -1)
    return np.degrees(np.arctan2(np.linalg.norm(s, axis=-1), np.trace(r, axis1=-2, axis2=-1) - 1))


def snaps(step, skip, dt, slack, top, calm=0.0):
    """Which steps are jumps. step[f] is the change from f to f+1, skip[f] the change from f to f+2."""
    s = step / (dt * 20)  # per 1/20 s, so that uneven frames compare
    n = len(s)
    before, after = np.concatenate([[np.nan], s[:-1]]), np.concatenate([s[1:], [np.nan]])
    near = np.fmax(before, after)
    if n > 2:  # the film's first and last step have a neighbour on one side only: look two steps in
        near[0], near[-1] = np.fmax(s[1], s[2]), np.fmax(s[-2], s[-3])
    with np.errstate(invalid="ignore"):
        if calm:
            bad = (np.nan_to_num(s) > slack) & (near < calm)
        else:
            bad = (np.nan_to_num(s) > slack + T["jump_ratio"] * np.nan_to_num(near)) & np.isfinite(near)
        bad |= np.nan_to_num(step) > top * dt
        if n > 1:
            least = np.minimum(s[:-1], s[1:])
            pop = (least > slack) & (skip / (dt[:-1] * 20) < T["pop_ratio"] * least)
            bad[:-1] |= pop
            bad[1:] |= pop
    return bad


def jumps(case, rules, faults):
    n = len(case.M)
    if n < 3:
        return
    first = {}
    for q, k in enumerate(case.keys):
        mapped = case.bone_name[case.own[q]][0] == "body" and k[0] != "body"
        if not mapped and not case.skin[q]:  # armour goes where its limb goes; armour_poke tells when it does not
            first.setdefault((k[0], k[1]), q)
    full, box = case.straight()
    # One point per part, the same all film long: a limb's box gets shorter when it is drawn bent.
    c = np.einsum("fcij,cj->fci", full[..., :3], box.mean(1)) + full[..., 3]
    M, B = rules.views[-1][:2]
    p = corners(M, B)[..., 1]
    tall = (np.nanmax(p) - np.nanmin(p)) * PX if np.isfinite(p).any() else 32
    slack = T["jump_move_px"] * max(1, tall / 32)
    top = T["top_move_px_s"] * max(1, tall / 32)
    free, found = [], []
    hinge = {}
    for (child, _other), (a, p, b, q, _v, _n) in rules.joints.items():
        hinge.setdefault((case.keys[a][0], case.keys[a][1]), (a, p, b, q))
    for (layer, path), q in first.items():
        parent = None
        if layer == "held" and case.keys[q][2] in rules.holders:
            parent = rules.holders[case.keys[q][2]][0]
        else:
            up = path
            while "/" in up and parent is None:
                up = up.rsplit("/", 1)[0]
                parent = first.get((layer, up), first.get(("body", up)))
        R, x = rotation(full[:, q, :, :3]), c[:, q] - case.root
        if parent is not None:
            Rp = rotation(full[:, parent, :, :3])
            x = np.einsum("fji,fj->fi", Rp, c[:, q] - c[:, parent])
            R = np.swapaxes(Rp, 1, 2) @ R
        else:
            free.append((layer, path))
        if (layer, path) in hinge:
            # How far the limb's end of the joint sits from its socket, seen from the other part: turning does not count.
            a, p0, b, q0 = hinge[layer, path]
            gap = np.einsum("fij,j->fi", case.M[:, a, :, :3], p0) + case.M[:, a, :, 3]
            gap -= np.einsum("fij,j->fi", case.M[:, b, :, :3], q0) + case.M[:, b, :, 3]
            x = np.einsum("fji,fj->fi", rotation(full[:, b, :, :3]), gap)
        w, w2 = turn(R[:-1], R[1:]), turn(R[:-2], R[2:])
        d, d2 = np.linalg.norm(x[1:] - x[:-1], axis=1) * PX, np.linalg.norm(x[2:] - x[:-2], axis=1) * PX
        a = snaps(w, w2, case.dt, T["jump_turn_deg"], T["top_turn_deg_s"], T["jump_calm_deg"])
        b = snaps(d, d2, case.dt, slack, top)
        if T["jump_joint_px"] and (layer, path) in hinge:
            b = np.nan_to_num(d) > T["jump_joint_px"]
        b &= ~a
        for f in np.flatnonzero(a):
            found.append((f, "jump_turn", layer, path, w[f], c[f + 1, q], parent is None))
        for f in np.flatnonzero(b):
            found.append((f, "jump_move", layer, path, d[f], c[f + 1, q], parent is None))
    whole = {}
    for kind in ("jump_turn", "jump_move"):
        per = defaultdict(list)
        for x in found:
            if x[1] == kind and x[6]:
                per[x[0]].append(x)
        for f, xs in per.items():
            if len(free) >= 3 and len(xs) >= T["whole_body"] * len(free):
                whole[f, kind] = max(x[4] for x in xs)
                faults.add(kind, "whole body", "whole body", "", whole[f, kind], f + 1, case.root[f + 1])
    for f, kind, layer, path, v, at, fr in found:
        if not (fr and (f, kind) in whole):
            faults.add(kind, layer, f"{layer}:{path}", "", v, f + 1, at)
    d = np.linalg.norm(np.diff(case.root, axis=0), axis=1) * PX
    d2 = np.linalg.norm(case.root[2:] - case.root[:-2], axis=1) * PX
    # A shove starts at full speed, so the root gets twice the slack of a limb: 0.4 block a tick is vanilla knockback.
    for f in np.flatnonzero(snaps(d, d2, case.dt, max(8.0, 2 * slack), top)):
        faults.add("jump_move", "root", "root", "", d[f], f + 1, case.root[f + 1])


# ---- shoves ----
def shove(case):
    if case.role:
        return None  # the one who shoves
    st = case.state
    at = next((i for i, s in enumerate(st) if s == "staggering"), None)
    if at is None:
        if "__" in case.id or not SHOVE.search(str(case.head.get("move", ""))):  # a census move of that name is a gesture
            return None
        at = 0
    fell = next((i for i in range(at, len(st)) if st[i] in FELL), None)
    end = st[-1]
    if T["shove_up_s"] and fell is None:
        clock = np.concatenate([[0], np.cumsum(case.dt)])
        up = next((i for i in range(at, len(st)) if st[i] == "standing"), None)
        if up is None or clock[up] - clock[at] > T["shove_up_s"]:
            result = "not up in time" if clock[-1] - clock[at] > T["shove_up_s"] else "film ended too soon"
        elif clock[-1] - clock[up] < T["shove_hold_s"] - 1e-6:
            result = "film ended too soon"
        else:
            later = int(np.searchsorted(clock, clock[up] + T["shove_hold_s"] - 1e-6))
            result = "stood" if st[later] == "standing" else "not up in time"
    elif end == "standing":
        result = "stood" if fell is None else "fell and got up"
    elif fell is not None or end == "rising":
        result = "fell"
    else:
        result = "film ended too soon"
    return {"result": result, "stood": result == "stood", "ended": end, "from": int(case.f[at]),
            "fell_at": None if fell is None else int(case.f[fell])}


# ---- one film, one folder ----
def measure_case(case, rest=None):
    notes = []
    rules = Rules(case, rest)
    faults, rest_faults = Faults(case), []
    by = {}
    for a, b, d, hid, at, src in rules.rest_faults:
        g, x, y = _names(case, a, b)
        k = ("clip_hidden" if hid else "clip", g, x, y)
        if d > by.get(k, {"worst": 0})["worst"]:
            by[k] = {"kind": k[0], "group": g, "a": x, "b": y, "worst": round(float(d), 2), "at": [round(float(v), 3) for v in at], "from": src}
    for a, b, d, at, src in rules.built:
        g, x, y = _names(case, a, b)
        if d > by.get(("built", g, x, y), {"worst": 0})["worst"]:
            by["built", g, x, y] = {"kind": "built", "group": g, "a": x, "b": y, "worst": round(float(d), 2), "at": [round(float(v), 3) for v in at], "from": src}
    for q, c, at, src in rules.enclosed:
        g, x, y = _names(case, q, c)
        by.setdefault(("enclosed", g, x, y), {"kind": "enclosed", "group": g, "a": x, "b": y, "worst": 0.0, "at": [round(float(v), 3) for v in at], "from": src})
    rest_faults += by.values()
    clipping(case, rules, faults)
    armour_fit(case, rules, faults)
    apart(case, rules, faults)
    grounding(case, rules, faults, rest_faults, notes)
    jumps(case, rules, faults)
    spins(case, faults)
    undrawn(case, faults, notes)
    if case.bad:
        notes.append(f"{case.bad} squashed cubes skipped")
    if len(case.M) < 3:
        notes.append("under 3 frames: jumps not measured")
    return {
        "case": case.id, **{k: case.head.get(k) for k in ("body", "armour", "held", "move", "seed", "commit")},
        "frames": len(case.M), "cubes": len(case.keys), "rest": rules.views[0][2], "notes": notes,
        "faults": faults.list(), "rest_faults": sorted(rest_faults, key=lambda r: -r["worst"]), "shove": shove(case),
    }


def _header(path):
    try:
        with (gzip.open if str(path).endswith(".gz") else open)(path, "rt", encoding="utf-8") as fh:
            h = json.loads(fh.readline())
            return h if isinstance(h, dict) else {}
    except (OSError, EOFError, ValueError):
        return {}


def files_in(folder):
    folder = Path(folder)
    # *.views.jsonl.gz holds the cameras and *.stills.jsonl.gz the bodies of single pictures, not films.
    return sorted(p for p in [*folder.rglob("*.jsonl.gz"), *folder.rglob("*.jsonl")] if ".views.jsonl" not in p.name and ".stills.jsonl" not in p.name)


def measure_dir(folder, rest_dir=None, only=None, log=None):
    files = files_in(folder)
    if not files:
        raise BadDump(f"{folder}: no .jsonl.gz dumps")
    heads = {p: _header(p) for p in files}
    rests = {}
    for p in [*(files_in(rest_dir) if rest_dir else []), *files]:
        h = heads.get(p) or _header(p)
        move = str(h.get("move", "")).lower().removeprefix("state.")  # the census calls it state.standing
        if move in REST_MOVES:
            for k in ((h.get("body"), h.get("armour"), h.get("held")), (h.get("body"), h.get("armour"))):
                old = rests.get(k)
                if old is None or REST_MOVES.index(move) < old[0]:
                    rests[k] = (REST_MOVES.index(move), p)
    report = {"v": 1, "dumps": str(folder), "thresholds": dict(T), "cases": [], "errors": []}
    cache = {}
    for p in files:
        h = heads[p]
        if only and only not in str(h.get("case", p.name)):
            continue
        k = (h.get("body"), h.get("armour"), h.get("held"))
        src = rests.get(k) or rests.get(k[:2])
        try:
            case = Case(p)
            rest = None
            if src:
                if src[1] == p:
                    rest = case
                else:
                    if src[1] not in cache:
                        cache.clear()  # only one rest film in memory
                        cache[src[1]] = Case(src[1])
                    rest = cache[src[1]]
            report["cases"].append(measure_case(case, rest))
            if log:
                log(f"{case.id}: {len(report['cases'][-1]['faults'])} faults")
        except BadDump as e:
            report["errors"].append(str(e))
    seen = defaultdict(int)
    for c in report["cases"]:
        seen[c["case"]] += 1
    report["errors"] += [f"case {c} appears {n} times" for c, n in seen.items() if n > 1]
    if not report["cases"] and not report["errors"]:
        raise BadDump(f"{folder}: no case matches {only!r}")
    report["summary"] = summarise(report["cases"])
    return report


def is_shover(c):
    return c["case"].endswith(".shover")


def frames_by_kind(cases):
    """Film frames with at least one fault of a kind, of one case and of all: several limbs at fault in one frame count once.
    "any visible" counts a frame once however many kinds are in it. Faults nobody can see are kept but not in that row."""
    total, each = defaultdict(lambda: [0, 0]), {}
    for c in cases:
        at = defaultdict(set)
        for r in c["faults"]:
            at[r["kind"]].update(r.get("at_frames", ()))
            if r["kind"] not in UNSEEN:
                at["any visible"].update(r.get("at_frames", ()))
        if at:
            each[c["case"]] = {k: len(v) for k, v in sorted(at.items())}
        for k, v in at.items():
            total[k][0] += len(v)
            total[k][1] += 1
    return {"cases": len(cases), "frames": sum(c.get("frames", 0) for c in cases), "total": {k: {"frames": v[0], "cases": v[1]} for k, v in sorted(total.items())}, "each": each}


def _frame_tables(old, new=None, most=40):
    """Text of by_kind: old alone, or old > new."""
    lines = []
    cell = lambda x, y: str(x) if new is None else f"{x} > {y}"
    for who, title in (("body", "Frames with a fault"), ("shover", "Frames with a fault, the shover")):
        a, b = old[who], (new or old)[who]
        if not a["cases"] and not b["cases"]:
            continue
        lines += ["", f"{title} (of {cell(a['frames'], b['frames'])} filmed; a frame counts once per kind)"]
        zero = {"frames": 0, "cases": 0}
        for k in sorted(a["total"].keys() | b["total"].keys()):
            x, y = a["total"].get(k, zero), b["total"].get(k, zero)
            lines.append(f"  {k:<32}{cell(x['frames'], y['frames']):>17}  in {cell(x['cases'], y['cases'])} cases")
        names = sorted(a["each"].keys() | b["each"].keys(), key=lambda n: (-max(s["each"].get(n, {}).get("any visible", 0) for s in (a, b)), n))
        for n in names[:most]:
            x, y = a["each"].get(n, {}), b["each"].get(n, {})
            lines.append(f"    {n}: " + ", ".join(f"{k} {cell(x.get(k, 0), y.get(k, 0))}" for k in sorted(x.keys() | y.keys())))
        if len(names) > most:
            lines.append(f"    and {len(names) - most} more cases, see the report")
        if not names:
            lines.append("  none")
    return lines


def summarise(cases):
    out = {}
    for name in ("faults", "rest_faults"):
        rows = {}
        for c in cases:
            # Frames are counted once however many parts are at fault in them, so a count never exceeds the film.
            for r in c[name]:
                k = f"{r['kind']} {r['group']}"
                x = rows.setdefault(k, {"worst": 0, "unit": UNITS.get(r["kind"], "px"), "frames": 0, "cases": 0, "pairs": 0, "_c": {}})
                x["_c"].setdefault(c["case"], set()).update(r.get("at_frames", ()))
                x["pairs"] += 1
                if r["worst"] > x["worst"]:
                    x["worst"], x["worst_case"] = r["worst"], c["case"]
        for x in rows.values():
            per = x.pop("_c")
            x["frames"], x["cases"] = sum(len(v) for v in per.values()), len(per)
        out[name] = dict(sorted(rows.items()))
    sh = [c["shove"] for c in cases if c["shove"]]
    out["shoves"] = {"total": len(sh), "stood": sum(s["stood"] for s in sh)}
    for s in sh:
        out["shoves"][s["result"]] = out["shoves"].get(s["result"], 0) + (s["result"] != "stood")
    out["by_kind"] = {who: frames_by_kind([c for c in cases if is_shover(c) == (who == "shover")]) for who in ("body", "shover")}
    out["cases"] = len(cases)
    visible = lambda rows: [r for r in rows if r["kind"] not in UNSEEN]
    out["clean_cases"] = sum(not visible(c["faults"]) for c in cases)
    # CHECKING.md: overlap at rest is not a free pass.
    out["clean_with_rest"] = sum(not visible(c["faults"]) and not visible(c["rest_faults"]) for c in cases)
    return out


# ---- text ----
def table(report):
    s = summarise(report["cases"])  # a report saved by an older version has less in its own
    lines = [f"{s['cases']} cases, {s['clean_cases']} with no visible fault in motion, {s['clean_with_rest']} with none at rest either"]
    for name, title in (("faults", "In motion"), ("rest_faults", "Already there at rest")):
        lines += ["", f"{title:<34}{'worst':>10}{'frames':>9}{'cases':>7}{'pairs':>7}"]
        for k, r in s[name].items():
            fr = r["frames"] if name == "faults" else "-"
            lines.append(f"  {k:<32}{r['worst']:>7.1f} {r['unit'][:3]:<3}{fr:>8}{r['cases']:>7}{r['pairs']:>7}  {r.get('worst_case', '')}")
        if not s[name]:
            lines.append("  none")
    lines += _frame_tables(s["by_kind"])
    sh = s["shoves"]
    if sh["total"]:
        rest = ", ".join(f"{v} {k}" for k, v in sh.items() if k not in ("total", "stood"))
        lines += ["", f"Shoves: {sh['stood']} of {sh['total']} stayed standing" + (f" ({rest})" if rest else "")]
    said = defaultdict(list)
    for c in report["cases"]:
        for n in c["notes"]:
            said[n].append(c["case"])
    notes = [f"  {v[0]}{f' and {len(v) - 1} more' if len(v) > 1 else ''}: {n}" for n, v in said.items()]
    own = [c["case"] for c in report["cases"] if c["rest"].startswith("own")]
    if own:
        notes.append(f"  {own[0]}{f' and {len(own) - 1} more' if len(own) > 1 else ''}: no rest film, so its first still frame was taken as rest")
    if notes:
        lines += ["", "Notes"] + notes[:20] + ([f"  and {len(notes) - 20} more, see the report"] if len(notes) > 20 else [])
    if report["errors"]:
        lines += ["", "COULD NOT MEASURE"] + [f"  {e}" for e in report["errors"]]
    return "\n".join(lines)


def _key(r):
    return r["kind"], r["a"], r["b"]


def compare(old, new):
    if old.get("thresholds") != new.get("thresholds"):
        raise BadDump("the two reports were measured with different limits")
    a, b = ({c["case"]: c for c in r["cases"]} for r in (old, new))
    both = sorted(a.keys() & b.keys())
    sa, sb = summarise([a[k] for k in both]), summarise([b[k] for k in both])
    return {"v": 1, "cases": len(both), "only_old": sorted(a.keys() - b.keys()), "only_new": sorted(b.keys() - a.keys()),
            "errors": old["errors"] + new["errors"],
            "old": sa, "new": sb, "new_faults": gate(old, new, set(both))[0],
            "fixed": [{"case": k, **r} for k in both for r in a[k]["faults"] if _key(r) not in {_key(x) for x in b[k]["faults"]}]}


def compare_table(c):
    lines = [f"{c['cases']} cases filmed both times.",
             f"No visible fault in motion:       {c['old']['clean_cases']} before, {c['new']['clean_cases']} after",
             f"No visible fault, rest included:  {c['old']['clean_with_rest']} before, {c['new']['clean_with_rest']} after", "",
             f"{'':<34}{'worst':>17}{'frames':>17}{'cases':>13}"]
    for name, title in (("faults", "In motion"), ("rest_faults", "Already there at rest")):
        lines.append(title)
        zero = {"worst": 0, "frames": 0, "cases": 0}
        for k in sorted(c["old"][name].keys() | c["new"][name].keys()):
            x, y = c["old"][name].get(k, zero), c["new"][name].get(k, zero)
            cell = lambda f, w, p="": f"{x[f]:{p}} > {y[f]:{p}}".rjust(w)
            fr = cell("frames", 17) if name == "faults" else "-".rjust(17)
            lines.append(f"  {k:<32}{cell('worst', 17, '.1f')}{fr}{cell('cases', 13)}")
    lines += _frame_tables(c["old"]["by_kind"], c["new"]["by_kind"])
    x, y = c["old"]["shoves"], c["new"]["shoves"]
    if x["total"] or y["total"]:
        lines += ["", f"Shoves that stayed standing: {x['stood']} of {x['total']} before, {y['stood']} of {y['total']} after"]
    lines += ["", f"{len(c['fixed'])} faults gone, {len(c['new_faults'])} new or worse"]
    for r in c["new_faults"][:20]:
        lines.append("  " + fault_line(r))
    for k, t in (("only_old", "Filmed only before"), ("only_new", "Filmed only after")):
        if c[k]:
            lines.append(f"{t} (not compared): {len(c[k])}: " + ", ".join(c[k][:8]))
    return "\n".join(lines + [f"COULD NOT MEASURE {e}" for e in c["errors"]])


def fault_line(r):
    unit = UNITS.get(r["kind"], "px")
    was = f" (was {r['was']})" if r.get("was") is not None else ""
    frames = f", {r['frames']} frames, worst at {r.get('worst_frame')}" if "frames" in r else ""
    return f"{r['case']}: {r['kind']} {r['a']} {r['b']} {r['worst']} {unit}{was}{frames}"


def gate(base, now, only=None):
    """New or clearly worse visible faults, and reasons why the run cannot be trusted at all."""
    old = {c["case"]: c for c in base["cases"]}
    bad, holes = [], []
    for c in now["cases"]:
        if only is not None and c["case"] not in only:
            continue
        was = old.get(c["case"])
        for name in ("faults", "rest_faults"):
            known = {_key(r): r for r in was[name]} if was else {}
            for r in c[name]:
                if r["kind"] in UNSEEN:
                    continue
                k = known.get(_key(r))
                slack = T["gate_worse_deg"] if r["kind"] == "jump_turn" else T["gate_worse_px"]
                if k is None or r["worst"] > k["worst"] + slack or r.get("frames", 0) > k.get("frames", 0) + T["gate_more_frames"]:
                    bad.append({"case": c["case"], "rest": name == "rest_faults", "was": k and k["worst"], **r})
        sh, before = c["shove"], was and was["shove"]
        if sh and not sh["stood"] and (not before or before["stood"]):
            bad.append({"case": c["case"], "rest": False, "was": None, "kind": "shove", "group": "shove", "a": sh["result"], "b": "", "worst": 1})
    if only is None:
        gone = sorted(old.keys() - {c["case"] for c in now["cases"]})
        if gone:
            holes.append(f"{len(gone)} baseline cases were not filmed: " + ", ".join(gone[:8]))
        holes += now["errors"]
    return bad, holes


def load(path, rest=None):
    path = Path(path)
    if path.is_dir():
        return measure_dir(path, rest)
    try:
        r = json.loads(path.read_text(encoding="utf-8"))
        r["cases"], r["errors"]
        return r
    except (OSError, ValueError, KeyError, TypeError) as e:
        raise BadDump(f"{path}: not a folder of dumps or a saved report ({e})") from e


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("dumps", nargs="?", help="folder of .jsonl.gz dumps, or a saved report")
    ap.add_argument("--out", help="write the full JSON here")
    ap.add_argument("--rest", help="another folder to look for rest films in")
    ap.add_argument("--limits", choices=LIMITS, default="fine", help="which limits make a fault")
    ap.add_argument("--set", action="append", default=[], metavar="NAME=VALUE", help="change one limit")
    ap.add_argument("--only", help="measure only cases whose id contains this")
    ap.add_argument("--compare", nargs=2, metavar=("OLD", "NEW"))
    ap.add_argument("--gate", metavar="BASELINE", help="exit 1 when DUMPS has faults this saved baseline has not")
    ap.add_argument("--save-baseline", metavar="FILE")
    a = ap.parse_args(argv)
    if bool(a.compare) == bool(a.dumps) or (a.compare and (a.gate or a.save_baseline)):
        ap.error("give either DUMPS or --compare OLD NEW")
    if a.only and (a.gate or a.save_baseline):
        ap.error("--only would leave holes in a baseline")
    write = lambda p, d: Path(p).write_text(json.dumps(d, indent=1), encoding="utf-8")
    try:
        try:
            use_limits(a.limits, **{k: float(v) for k, v in (x.split("=", 1) for x in a.set)})
        except ValueError:
            ap.error("--set needs NAME=NUMBER")
        if a.compare:
            c = compare(load(a.compare[0], a.rest), load(a.compare[1], a.rest))
            print(compare_table(c))
            if a.out:
                write(a.out, c)
            return 2 if c["errors"] or not c["cases"] else 0
        r = measure_dir(a.dumps, a.rest, a.only) if Path(a.dumps).is_dir() else load(a.dumps)
        print(table(r))
        if a.out:
            write(a.out, r)
        if a.save_baseline:
            if r["errors"]:
                print("Baseline not saved: some dumps could not be measured.")
                return 2
            write(a.save_baseline, r)
        if a.gate:
            base = load(a.gate)
            if base.get("thresholds") != r.get("thresholds"):
                print("\nGATE: the baseline was measured with other thresholds. Save a new one.")
                return 2
            bad, holes = gate(base, r)
            print(f"\nGATE: {len(bad)} new or worse faults, {T['gate_allowed']} allowed")
            for x in bad[:40]:
                print("  " + fault_line(x))
            for h in holes:
                print("  " + h)
            return 1 if len(bad) > T["gate_allowed"] or holes else 0
        return 2 if r["errors"] else 0
    except BadDump as e:
        print(f"error: {e}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
