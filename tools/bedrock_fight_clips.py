"""Turns theblackchimera's Chimera's Knights attack animations into the fight core's body clips, for the schools our people
of the east fight in (fight/School). Used with his permission; his pack itself is never committed.

    python -I tools/bedrock_fight_clips.py <the pack's resource folder>            # writes fight/clips/school/<school>.json
    python -I tools/bedrock_fight_clips.py <the pack's resource folder> --sheet out.png   # and draws every stroke

A Bedrock animation turns the bones of a jointed figure; a clip of ours says where the hands and the blade are
(fight/anim/BodyClips). So each frame is posed on his figure's bones, and read back as our channels: the torso's turn and
lean, the main hand from the shoulders, the way the blade points and which way its edge is turned.

One of his attacks is a string of blows in one animation. Each blow becomes a stroke of its own here: it runs from where the
last one ended to halfway to the next, and the core throws them on after each other.
"""
import json
import math
import os
import re
import sys

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "jaymospowers", "fight", "clips", "school")
TICK = 20.0

# ------------------------------------------------------------------------------------------------ what each school throws
# (animation, [(when it lands in seconds, its kind)...]); the times are the ones his behaviour pack deals its blows at
HIT, THRUST, SWEEP = "hit", "thrust", "sweep"
SCHOOLS = {
    # grip, then strings: a young levy's three, up to a lord's
    "ashigaru": ("hilt", [
        ("katana", "ashigaru_katana.attack_0", [(0.60, THRUST)]),
        ("katana", "ashigaru_swordsman.attack_1", [(0.53, HIT)]),
        ("katana", "ashigaru_katana.attack", [(0.39, HIT), (1.05, HIT), (1.97, HIT)]),
        ("katana", "ashigaru_swordsman.attack_2", [(0.53, HIT), (1.30, THRUST)])]),
    "bandit": ("hilt", [
        ("katana", "untrained_katana.attack_2", [(0.67, HIT)]),
        ("katana", "untrained_katana.attack_0", [(0.90, HIT)]),
        ("katana", "untrained_katana.attack", [(0.83, HIT), (2.17, HIT)]),
        ("katana", "untrained_katana.attack_1", [(0.83, THRUST), (2.17, THRUST), (3.21, THRUST)])]),
    "ronin": ("hilt", [
        ("katana", "ronin.attack_0", [(0.70, THRUST)]),
        ("katana", "ronin.attack", [(0.44, HIT), (1.22, HIT), (2.17, HIT)]),
        ("katana", "ronin.attack_1", [(0.70, THRUST), (1.54, THRUST)]),
        ("katana", "ronin.attack_2", [(0.48, HIT), (1.37, HIT), (2.15, THRUST)])]),
    "samurai": ("hilt", [
        ("katana", "samurai_katana.attack_0", [(0.56, THRUST)]),
        ("katana", "samurai_katana.attack", [(0.37, HIT), (1.00, HIT), (1.80, HIT)]),
        ("katana", "samurai_katana.attack_1", [(0.56, THRUST), (1.20, THRUST)]),
        ("katana", "samurai_katana.attack_2", [(0.43, HIT), (1.22, HIT), (1.78, THRUST)])]),
    "daimyo": ("hilt", [
        ("katana", "daimyo_katana.attack_0", [(0.56, THRUST)]),
        ("katana", "daimyo_katana.attack", [(0.31, HIT), (0.86, HIT), (1.59, HIT)]),
        ("katana", "daimyo_katana.attack_1", [(0.56, THRUST), (1.20, THRUST), (1.84, THRUST)]),
        ("katana", "daimyo_katana.attack_2", [(0.43, HIT), (1.22, HIT), (1.78, HIT), (2.57, SWEEP)])]),
    "odachi": ("hilt", [
        ("odachi", "samurai_odachi.attack_0", [(0.85, SWEEP)]),
        ("odachi", "samurai_odachi.attack_1", [(0.79, THRUST)]),
        ("odachi", "samurai_odachi.attack", [(0.83, HIT), (1.54, HIT)]),
        ("odachi", "samurai_odachi.attack_2", [(0.85, SWEEP), (1.75, SWEEP)])]),
    "spear": ("haft", [
        ("naginata", "samurai_spear.attack", [(0.60, THRUST)]),
        ("naginata", "samurai_spear.attack_1", [(0.52, THRUST), (1.14, THRUST)]),
        ("naginata", "samurai_spear.attack_0", [(0.59, HIT), (1.16, HIT), (1.82, HIT)]),
        ("naginata", "samurai_spear.attack_2", [(0.39, THRUST), (1.02, THRUST), (1.60, SWEEP)])]),
}
DAMAGE = {HIT: 0.85, THRUST: 1.1, SWEEP: 1.25}
PUSH = {HIT: 0.7, THRUST: 0.8, SWEEP: 1.4}
RECOVERY = {HIT: 11, THRUST: 11, SWEEP: 16}
#: how far the middle of the grip is from the main hand, up the weapon (BodyRig.Grip: pixels)
MAIN = {"hilt": 2.0, "haft": -4.0}
#: the guard a string ends in, as the core's own: GuardStance.MIDDLE's numbers for each grip
GUARD = {"hilt": [5, 8, 3, -13, 7.5, -82, 17, 78, 12, 1, -3, 0, 5], "haft": [8, 7, 2, -34, 8.5, -68, 38, 50, 12, 0, -1, 0, 4]}
#: his arm is a stiff twelve pixels and its hand ten below the shoulder
ARM = 10.0


# ------------------------------------------------------------------------------------------------ small matrices (rows)
def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def app(m, v):
    return [sum(m[i][k] * v[k] for k in range(3)) for i in range(3)]


def add(a, b):
    return [p + q for p, q in zip(a, b)]


def sub(a, b):
    return [p - q for p, q in zip(a, b)]


def unit(v):
    n = math.sqrt(sum(c * c for c in v)) or 1.0
    return [c / n for c in v]


def cross(a, b):
    return [a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]]


def dot(a, b):
    return sum(p * q for p, q in zip(a, b))


def rot(axis, deg):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    return {"x": [[1, 0, 0], [0, c, -s], [0, s, c]], "y": [[c, 0, s], [0, 1, 0], [-s, 0, c]], "z": [[c, -s, 0], [s, c, 0], [0, 0, 1]]}[axis]


def zyx(r):
    return mul(rot("z", r[2]), mul(rot("y", r[1]), rot("x", r[0])))


# ------------------------------------------------------------------------------------------------ his animations
def read(path):
    with open(path, encoding="utf-8-sig") as f:
        return json.loads(re.sub(r"^\s*//.*$", "", f.read(), flags=re.M))


def number(v):
    if isinstance(v, (int, float)):
        return float(v)
    # ("12.5+this", "0-this": the pose itself, laid over or in place of what's under it)
    return float(re.match(r"\s*(-?[\d.]+)", v).group(1))


def triple(v):
    if isinstance(v, (list, tuple)):
        return [number(c) for c in v]
    return [number(v)] * 3


class Track:
    """One bone's rotation or position over time."""

    def __init__(self, data):
        self.keys = []
        if not isinstance(data, dict):
            data = {"0.0": data}
        elif "post" in data or "pre" in data:
            data = {"0.0": data}
        for t, v in sorted(data.items(), key=lambda kv: float(kv[0])):
            smooth = isinstance(v, dict) and v.get("lerp_mode") == "catmullrom"
            pre = v.get("pre", v.get("post")) if isinstance(v, dict) else v
            post = v.get("post", v.get("pre")) if isinstance(v, dict) else v
            self.keys.append((float(t), triple(pre), triple(post), smooth))

    def at(self, t):
        k = self.keys
        if t <= k[0][0]:
            return k[0][1]
        if t >= k[-1][0]:
            return k[-1][2]
        i = max(j for j in range(len(k)) if k[j][0] <= t)
        a, b = k[i], k[i + 1]
        s = (t - a[0]) / (b[0] - a[0])
        p1, p2 = a[2], b[1]
        if not (a[3] or b[3]):
            return [p + (q - p) * s for p, q in zip(p1, p2)]
        p0 = k[i - 1][2] if i > 0 else p1
        p3 = k[i + 2][1] if i + 2 < len(k) else p2
        return [0.5 * (2 * b1 + (b2 - b0) * s + (2 * b0 - 5 * b1 + 4 * b2 - b3) * s * s + (3 * b1 - b0 - 3 * b2 + b3) * s ** 3)
                for b0, b1, b2, b3 in zip(p0, p1, p2, p3)]


# his figure (pivots as Bedrock has them, y up): bone -> parent
BONES = {"root": (None, (0, 12, 0)), "main": ("root", (0, 24, 0)), "waist": ("main", (0, 12, 0)), "body": ("waist", (0, 24, 0)), "head": ("waist", (0, 24, 0)),
         "rightArm": ("waist", (-5, 22, 0)), "lowerrarm": ("rightArm", (-5, 19, 0)), "rightItem": ("lowerrarm", (-6, 15, 1)), "leftArm": ("waist", (5, 22, 0)),
         "rightLeg": ("main", (-1.9, 12, 0)), "leftLeg": ("main", (1.9, 12, 0))}


class Pose:
    """His figure at a moment, in the player model's space (pixels, y down, forward -z). Bedrock's degrees are the model part's own."""

    def __init__(self, tracks, t):
        self.tracks, self.t, self.done = tracks, t, {}

    def bone(self, name):
        if name in self.done:
            return self.done[name]
        parent, pivot = BONES[name]
        track = self.tracks.get(name, {})
        turn = zyx(track["rotation"].at(self.t)) if "rotation" in track else zyx((0, 0, 0))
        move = track["position"].at(self.t) if "position" in track else (0, 0, 0)
        here = [pivot[0], 24 - pivot[1], pivot[2]]
        if parent is None:
            m, o = turn, add(here, [move[0], -move[1], move[2]])
        else:
            pm, po, ph = self.bone(parent)
            m = mul(pm, turn)
            o = add(po, app(pm, add(sub(here, ph), [move[0], -move[1], move[2]])))
        self.done[name] = (m, o, here)
        return self.done[name]

    def point(self, name, at):
        m, o, here = self.bone(name)
        return add(o, app(m, sub([at[0], 24 - at[1], at[2]], here)))

    def way(self, name, v):
        """A direction (y down) carried by a bone."""
        return unit(app(self.bone(name)[0], v))


def tracks(animation):
    return {b: {c: Track(d) for c, d in parts.items() if c in ("rotation", "position")} for b, parts in animation["bones"].items() if b in BONES}


#: the way a held weapon points from his item bone (his own particle marker at the blade: 13 ahead and 2 up), and its edge
BLADE, EDGE = unit([0, -2, -13]), [0, 1, 0]


def frame(pose, grip):
    """This moment in our channels, or the parts of it: a dict."""
    waist = pose.bone("waist")[0]
    # the torso: Rx(lean) Rz(bank) Ry(twist), as BodyRig builds it
    down = [waist[i][1] for i in range(3)]  # where the body's own "down" points
    bank = math.degrees(math.asin(max(-1.0, min(1.0, -down[0]))))
    lean = math.degrees(math.atan2(down[2], down[1]))
    rest = mul(mul(rot("z", -bank), rot("x", -lean)), waist)
    twist = math.degrees(math.atan2(rest[0][2], rest[2][2]))
    neck = pose.point("waist", (0, 22, 0))
    shoulder = pose.point("rightArm", (-5, 22, 0))
    hand = pose.point("rightItem", (-6, 15, 1))
    blade = pose.way("rightItem", BLADE)
    edge = pose.way("rightItem", EDGE)
    # his arms stretch and slide in their sockets, and his hips turn further than ours: ours are ten pixels from a shoulder that stays put
    lean, bank, twist = (max(lo, min(hi, v)) for v, (lo, hi) in ((lean, LIMITS["lean"]), (bank, LIMITS["bank"]), (twist, LIMITS["twist"])))
    arm = sub(hand, shoulder)
    side = app(mul(mul(rot("x", lean), rot("z", bank)), rot("y", twist)), [-5.5, 0, 0])
    reach = add(side, [c * ARM for c in unit(arm)])
    centre = sub(reach, [c * MAIN[grip] for c in blade])
    r = max(4.0, math.sqrt(dot(centre, centre)))
    ry = math.degrees(math.atan2(-centre[0], -centre[2]))
    rl = math.degrees(math.asin(max(-1.0, min(1.0, -centre[1] / r))))
    by = math.degrees(math.atan2(-blade[0], -blade[2]))
    bl = math.degrees(math.asin(max(-1.0, min(1.0, -blade[1]))))
    # roll 0 leads with the edge toward the off side, 90 down: undo the blade's own turn and see where the edge lies
    flat = app(mul(rot("x", bl), rot("y", -by)), edge)
    roll = math.degrees(math.atan2(flat[1], flat[0]))
    rfoot, lfoot = pose.point("rightLeg", (-1.9, 0, 0)), pose.point("leftLeg", (1.9, 0, 0))
    stride = max(-18.0, min(18.0, (rfoot[2] - lfoot[2]) * 1.2))
    look = pose.way("head", [0, 0, -1])
    hy = max(-15.0, min(15.0, math.degrees(math.atan2(-look[0], -look[2]))))
    hp = max(-15.0, min(15.0, math.degrees(math.asin(max(-1.0, min(1.0, look[1]))))))
    return dict(twist=twist, lean=lean, ry=ry, rl=rl, r=r, by=by, bl=bl, roll=roll, stride=stride, brace=0.0, bank=bank, hy=hy, hp=hp,
                tip=add(add(neck, reach), [c * 24 for c in blade]), hand=add(neck, reach), neck=neck)


NAMES = ["twist", "lean", "ry", "rl", "r", "by", "bl", "roll", "stride", "brace", "bank", "hy", "hp"]
ANGLES = ("ry", "by", "roll", "twist")
LIMITS = dict(twist=(-58, 58), lean=(-25, 30), rl=(-65, 55), r=(4, 14), bank=(-25, 25))


def near(a, b):
    """a, turned by whole circles to lie nearest b."""
    return a + 360.0 * round((b - a) / 360.0)


def follow(frame_, last):
    """This frame's angles told so they run on from the last one's: a blade that goes over the top goes past 90, not round."""
    if last is None:
        return frame_
    other = dict(frame_, by=frame_["by"] + 180.0, bl=180.0 - frame_["bl"], roll=frame_["roll"] + 180.0)
    for f in (frame_, other):
        f["by"], f["roll"], f["ry"] = near(f["by"], last["by"]), near(f["roll"], last["roll"]), near(f["ry"], last["ry"])
        f["bl"] = near(f["bl"], last["bl"])
    # near the poles the heading means nothing: weigh the turn by how much of the blade lies flat
    def far(f):
        return abs(f["bl"] - last["bl"]) + abs(f["by"] - last["by"]) + 0.3 * abs(f["roll"] - last["roll"])
    return frame_ if far(frame_) <= far(other) else other


def smooth(t):
    t = max(0.0, min(1.0, t))
    return t * t * (3 - 2 * t)


def blend(a, b, t):
    out = dict(b)
    for n in NAMES:
        out[n] = a[n] + (b[n] - a[n]) * t
    return out


def guard_of(grip, like):
    g = dict(zip(NAMES, GUARD[grip]))
    if like is not None:
        for n in ("by", "roll", "ry"):
            g[n] = near(g[n], like[n])
    return g


def thin(keys, tolerance=0.9):
    """The keys that matter: the rest lie within the tolerance of the line between their neighbours."""
    def far(i, a, b):
        t = (keys[i][0] - keys[a][0]) / (keys[b][0] - keys[a][0])
        worst = 0.0
        for j in range(1, 14):
            gap = abs(keys[i][j] - keys[a][j] - (keys[b][j] - keys[a][j]) * t)
            worst = max(worst, gap * (6 if j == 5 else 1))
        return worst

    def cut(a, b):
        if b - a < 2:
            return []
        i = max(range(a + 1, b), key=lambda k: far(k, a, b))
        return cut(a, i) + [i] + cut(i, b) if far(i, a, b) > tolerance else []
    return [keys[i] for i in [0] + cut(0, len(keys) - 1) + [len(keys) - 1]]


def key(time, p):
    out = [round(time, 2)]
    for n in NAMES:
        v = p[n]
        if n in LIMITS:
            v = max(LIMITS[n][0], min(LIMITS[n][1], v))
        out.append(round(v, 1))
    return out


def across_(shown, grip, peak, end):
    """How far to the side the tip goes as it lands (pixels, toward the off side)."""
    return rig(shown[min(end, peak + 1)], grip)["tip"][0] - rig(shown[peak - 1], grip)["tip"][0]


def string(animation, hits, grip):
    """The strokes of one animation: dicts of their times and clips."""
    parts, length = tracks(animation), float(animation["animation_length"]) * TICK
    lands = [t * TICK for t, _ in hits]
    # each runs on from the last, and changes over a third of the way to the next blow, while the follow-through dies
    ends = [int(round(a + min(7.0, (b - a) * 0.4))) for a, b in zip(lands, lands[1:])]
    ends.append(int(round(min(max(length, lands[-1] + 4), lands[-1] + 7))))
    frames, last = [], None
    for t in range(ends[-1] + 1):
        f = follow(frame(Pose(parts, min(t / TICK, animation["animation_length"])), grip), last)
        frames.append(f)
        last = f
    start = guard_of(grip, frames[0])
    shown = [blend(start, f, smooth(t / 5.0)) if t < 5 else f for t, f in enumerate(frames)]
    out, begin = [], 0
    for (land, (_, kind)), end in zip(zip(lands, hits), ends):
        window = [t for t in range(max(begin + 1, int(land) - 4), min(end, int(land + 0.99) + 4))]
        if kind != SWEEP:
            # (what the arm does, not what his behaviour pack calls it: a blade that hardly turns is a thrust)
            turned = max(math.degrees(math.acos(max(-1.0, min(1.0, dot(way(shown[a]), way(shown[b])))))) for a in window for b in window)
            kind = THRUST if turned < 45.0 else HIT
        speed = {t: math.dist(rig(shown[t], grip)["tip"], rig(shown[t - 1], grip)["tip"]) for t in window}
        if kind == THRUST:
            ahead = {t: -rig(shown[t], grip)["tip"][2] for t in window}
            best = max(ahead.values())
            peak = next(t for t in window if ahead[t] >= best - 1.5)
        else:
            def front(t):
                tip = rig(shown[t], grip)["tip"]
                return abs(math.degrees(math.atan2(-tip[0], -tip[2]))) - 0.5 * speed[t] + 4 * abs(t - land)
            peak = min(window, key=front)
        fast = max(speed.values()) * 0.3
        before = after = 0
        while before < 3 and speed.get(peak - before - 1, 0) > fast:
            before += 1
        while after < 3 and speed.get(peak + after + 1, 0) > fast and peak + after + 1 < end:
            after += 1
        before, after = max(1, before), max(1, after)
        # a chop of his that stops over the head comes on down to the chest: his blows find whoever is near, ours what they touch
        high = min(math.degrees(math.asin(-way(shown[t])[1])) for t in range(peak, peak + after + 1)) - 8.0
        if kind != THRUST and high > 8.0 and abs(across_(shown, grip, peak, end)) < 6:
            for t in range(peak - 1, end + 1):
                share = 0.5 if t < peak else 1.0 if t <= peak + after else smooth((end - t) / max(1.0, end - peak - after))
                over = math.cos(math.radians(shown[t]["bl"])) < 0  # (told as gone past the top: down is on)
                shown[t] = dict(shown[t], bl=shown[t]["bl"] + (high if over else -high) * share)
        clip = thin([key(t - begin, shown[t]) for t in range(begin, end + 1)])
        rec = RECOVERY[kind]
        rest = guard_of(grip, shown[end])
        back = [key(rec * s, blend(shown[end], rest, smooth(s))) for s in (0, 0.25, 0.5, 0.75, 1)]
        across = across_(shown, grip, peak, end)
        angle = 0.0 if kind == THRUST or abs(across) < 6 else math.copysign(45.0, -across)
        out.append(dict(kind=kind, peak=peak - begin, duration=end - begin, recovery=rec, before=before, after=after, damage=DAMAGE[kind], angle=angle,
                        push=PUSH[kind], clip=clip, back=back, land=land - begin, frames=[(t, frames[t]) for t in range(begin, end + 1)]))
        begin = end
    return out


# ------------------------------------------------------------------------------------------------ our own body (BodyRig), to measure and draw
def rig(p, grip):
    torso = mul(mul(rot("x", p["lean"]), rot("z", p["bank"])), rot("y", p["twist"]))
    centre = app(mul(rot("y", p["ry"]), rot("x", -max(-65, min(55, p["rl"])))), [0, 0, -p["r"]])
    d = app(mul(rot("y", p["by"]), rot("x", -p["bl"])), [0, 0, -1])
    neck = [0, 2, 0]
    hand, off = add(neck, add(centre, [c * MAIN[grip] for c in d])), add(neck, sub(centre, [c * MAIN[grip] for c in d]))
    return dict(neck=neck, right=add(neck, app(torso, [-5.5, 0, 0])), left=add(neck, app(torso, [5.5, 0, 0])), hand=hand, off=off,
                tip=add(hand, [c * 24 for c in d]), hip=[0, 12, 0])


def way(p):
    return app(mul(rot("y", p["by"]), rot("x", -p["bl"])), [0, 0, -1])


def sheet(path, rows):
    import site
    sys.path.append(site.getusersitepackages())
    from PIL import Image, ImageDraw
    cell, cols = 92, 12
    image = Image.new("RGB", (cell * cols + 210, (cell * 2 + 8) * len(rows)), "white")
    draw = ImageDraw.Draw(image)
    for y, (name, s, grip) in enumerate(rows):
        top = y * (cell * 2 + 8)
        draw.text((4, top + 4), "%s\n%s lands %.1f\npeak %d -%d +%d\nof %d, angle %d" % (name, s["kind"], s["land"], s["peak"], s["before"], s["after"], s["duration"], s["angle"]), fill="black")
        n = len(s["frames"])
        first = max(0, min(n - cols, s["peak"] - cols // 2 - 2))
        for x, i in enumerate(range(first, min(n, first + cols))):
            p = dict(zip(NAMES, sample(s["clip"], i)))
            r = rig(p, grip)
            live = s["peak"] - s["before"] <= i <= s["peak"] + s["after"]
            left = 210 + x * cell
            if live:
                draw.rectangle((left, top, left + cell - 2, top + cell * 2), fill="#fff0d8")
            his = s["frames"][i][1]
            shift = sub(r["neck"], his["neck"])
            for row, axes in enumerate(((2, 1), (0, 2))):  # from his left side (forward to the left), and from above (forward up)
                def at(v):
                    return (left + cell / 2 + v[axes[0]] * 1.15, top + row * cell + (cell * 0.45 if row == 0 else cell * 0.6) + (v[axes[1]] - (6 if row == 0 else 0)) * 1.15)
                draw.line([at(add(his["hand"], shift)), at(add(his["tip"], shift))], fill="#9db7e8", width=2)
                draw.line([at(r["hip"]), at(r["neck"])], fill="black", width=2)
                draw.line([at(r["left"]), at(r["right"])], fill="black", width=1)
                draw.line([at(r["right"]), at(r["hand"])], fill="#2a8a2a", width=2)
                draw.line([at(r["left"]), at(r["off"])], fill="#999999", width=1)
                draw.line([at(r["hand"]), at(r["tip"])], fill="#c02020", width=2)
            draw.text((left + 2, top + 2), str(i), fill="black")
    image.save(path)


def sample(keys, t):
    for a, b in zip(keys, keys[1:]):
        if t <= b[0]:
            s = (t - a[0]) / (b[0] - a[0])
            return [p + (q - p) * s for p, q in zip(a[1:], b[1:])]
    return keys[-1][1:]


def main():
    pack = sys.argv[1]
    files = {k: read(os.path.join(pack, "animations", k + "_wielding.animation.json"))["animations"] for k in ("katana", "odachi", "naginata")}
    os.makedirs(OUT, exist_ok=True)
    rows = []
    for school, (grip, strings) in SCHOOLS.items():
        all_ = []
        for file, name, hits in strings:
            strokes = string(files[file]["animation." + name], hits, grip)
            all_.append(strokes)
            rows += [("%s %s.%d" % (school, name.split(".")[-1], i), s, grip) for i, s in enumerate(strokes)]
        with open(os.path.join(OUT, school + ".json"), "w", encoding="utf-8", newline="\n") as f:
            f.write('{"grip": "%s", "strings": [\n' % grip)
            f.write(",\n".join("[" + ",\n".join(json.dumps({k: v for k, v in s.items() if k not in ("frames", "land")}, separators=(",", ":")) for s in strokes) + "]" for strokes in all_))
            f.write("\n]}\n")
    print(len(rows), "strokes in", len(SCHOOLS), "schools")
    if "--sheet" in sys.argv:
        out = sys.argv[sys.argv.index("--sheet") + 1]
        for i in range(0, len(rows), 12):
            sheet(out.replace(".png", "%d.png" % (i // 12)), rows[i:i + 12])


if __name__ == "__main__":
    main()
