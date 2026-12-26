"""Writes the charged punch's own motions: src/main/resources/assets/jaymospowers/fight/clips/charged_punch.json

    python3 tools/gen_charged_punch.py            # writes the clips
    python3 tools/gen_charged_punch.py OUT_DIR    # and draws them (needs numpy and Pillow)

Three ways to throw it (standing, from the air, from low), each with
  wind     the arm drawn back, ticks since it began (it goes on tightening to WIND_END, where the greatest one is ready)
  strike   let go, ticks since: contact at HIT, held to FREE, through, home
  own_*    the same for your own eyes in first person
in the fourteen channels of fight/anim/BodyClips (bare fists), and
  *_legs   ticks, the front leg's and the back leg's turn (degrees, + forward), the whole body's lift (pixels)
which client/fight/ChargedPunchPose lays on the body. HIT, FREE and the stages are in mortal/gravitas/ChargedPunch.

A pose is written as where each fist is from its own shoulder: ahead, up, out to the right (pixels).
"""
import json
import math
import os
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "jaymospowers", "fight", "clips")
HIT, FREE, THROUGH, HOME = 2.0, 7.0, 13.0, 20.0
WIND_END = 80.0
ARM = 9.95


def P(tw, le, lf, lb, r, l, flare=0.5, hop=0.0, bank=0.0, hp=0.0):
    """twist (+ the punching shoulder back), lean, front and back leg, both fists, whose elbow stands out (0 off, 1 main), hop."""
    return dict(tw=tw, le=le, lf=lf, lb=lb, r=list(r), l=list(l), flare=flare, hop=hop, bank=bank, hp=hp)


GUARD = P(24, 6, 12, -12, [6.4, 1.2, -2.6], [7.2, 0.6, 1.2], hp=2)
TAKES = {
    # the coil: wound back at the hip, the other hand out at the mark, then straight through
    "coil": (P(58, 9, 24, -32, [-4.2, -2.6, 3.4], [9.4, 0.8, 0.6], 0.85, bank=3, hp=2),
             P(-50, 16, 36, -38, [9.9, 0.4, -0.8], [-3.6, -4.6, -2.0], 0.5, bank=-2, hp=5),
             P(-60, 22, 38, -40, [9.0, -1.6, -3.6], [-4.4, -4.4, -1.4], 0.5, bank=-3, hp=7)),
    # from the air: up behind the head, then over the top and down
    "overhand": (P(48, -14, 10, -22, [-4.0, 6.6, 1.6], [8.2, 4.2, 0.4], 0.95, bank=5, hp=4),
                 P(-46, 30, 30, -34, [7.2, -6.6, -1.6], [-4.4, -4.6, -1.8], 0.75, bank=-3, hp=9),
                 P(-58, 42, 34, -36, [3.4, -9.0, -3.2], [-5.4, -3.6, -1.8], 0.7, bank=-4, hp=12)),
    # from low: down beside the back knee, then up through the chin
    "rising": (P(52, 32, 42, -50, [-4.2, -7.4, 1.6], [7.6, -2.8, 0.4], 0.5, bank=5, hp=-14),
               P(-42, -8, 14, -20, [5.4, 8.0, -1.8], [-2.8, -6.0, -1.4], 0.55, hop=3, bank=-4, hp=-8),
               P(-56, -16, 6, -26, [1.6, 9.7, -1.6], [-3.6, -5.2, -1.0], 0.55, hop=8, bank=-5, hp=-16)),
}
# where your own fists are from your own eyes (ahead, up, right): the punching one and the other, wound, thrown and through
OWN = {
    "coil": (([10.5, -4.2, 7.4], [13.0, -5.6, -5.4]), ([17.5, -2.4, 0.8], [8.0, -9.0, -8.0]), ([15.0, -3.6, -3.2], [7.0, -10.0, -8.0])),
    "overhand": (([10.0, 3.4, 7.0], [13.0, -4.6, -6.0]), ([14.0, -4.4, 0.6], [8.0, -9.0, -8.0]), ([12.0, -8.4, -2.0], [7.0, -10.0, -8.0])),
    "rising": (([10.5, -7.0, 6.2], [13.0, -6.4, -5.6]), ([16.5, 0.4, 0.8], [8.0, -9.0, -8.0]), ([14.5, 5.2, -0.6], [7.0, -10.0, -8.0])),
}
OWN_GUARD = ([11.5, -5.2, 4.6], [13.0, -5.6, -4.6])


def ease_out(t):
    return 1 - (1 - min(1, max(0, t))) ** 3


def smooth(t):
    t = min(1, max(0, t))
    return t * t * (3 - 2 * t)


def mix(a, b, t):
    if isinstance(a, dict):
        return {k: mix(a[k], b[k], t) for k in a}
    if isinstance(a, (list, tuple)):
        return [mix(x, y, t) for x, y in zip(a, b)]
    return a + (b - a) * t


def wound(guard, back, t):
    """How far back it is t ticks in: most of the way at once, the rest as it fills, and a little further after."""
    return mix(guard, back, ease_out(t / 11) * (0.55 + 0.35 * min(1, t / 30) + 0.1 * smooth((t - 30) / 40)))


def thrown(guard, back, strike, through, t):
    if t <= HIT:
        return mix(back, strike, (t / HIT) ** 1.7)
    if t <= FREE:
        return strike
    if t <= THROUGH:
        return mix(strike, through, ease_out((t - FREE) / (THROUGH - FREE)))
    return mix(through, guard, smooth((t - THROUGH) / (HOME - THROUGH)))


def polar(f, out):
    """A fist's place as the clips say it: degrees out from ahead (out: +1 right, -1 left), degrees up, pixels."""
    a, u, r = f
    d = max(1e-3, math.sqrt(a * a + u * u + r * r))
    return math.degrees(math.atan2(r * out, a)), math.degrees(math.asin(u / d)), min(ARM, max(4.0, d))


def near(yaw, last):
    while yaw - last > 180:
        yaw -= 360
    while yaw - last < -180:
        yaw += 360
    return yaw


def rows(times, at, own=None):
    out, legs, ry, by = [], [], 0.0, 0.0
    for t in times:
        p = at(t)
        main, off = (polar(p["r"], 1), polar(p["l"], -1)) if own is None else own(t, p)
        ry, by = near(main[0], ry), near(off[0], by)
        turn = 1.0 if own is None else 0.35
        out.append([t, p["tw"] * turn, p["le"] * turn, ry, main[1], main[2], by, off[1], off[2], (p["lf"] - p["lb"]) * 0.3, p["flare"], p["bank"] * turn, 0,
                    p["hp"] * turn])
        legs.append([t, p["lf"], p["lb"], p["hop"]])
    return [[round(v, 2) for v in row] for row in out], [[round(v, 2) for v in row] for row in legs]


# ---- a copy of BodyRig's bare fists, to aim your own and to draw them
EYE_Y, EYE_Z = 24 - 1.62 / 0.9375 * 16, -0.25 / 0.9375 * 16


def rot(axis, deg):
    c, s = math.cos(math.radians(deg)), math.sin(math.radians(deg))
    return {"x": [[1, 0, 0], [0, c, -s], [0, s, c]], "y": [[c, 0, s], [0, 1, 0], [-s, 0, c]], "z": [[c, -s, 0], [s, c, 0], [0, 0, 1]]}[axis]


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def app(m, v):
    return [sum(m[i][k] * v[k] for k in range(3)) for i in range(3)]


def torso(tw, le, bank):
    return mul(mul(rot("x", le), rot("z", bank)), rot("y", tw))


def shoulders(t):
    up = [t[i][1] for i in range(3)]
    return [-12 * up[0] + 2 * up[0], 12 - 12 * up[1] + 2 * up[1], -12 * up[2] + 2 * up[2]]


def fist(t, side, yaw, lift, reach, flare, own):
    reach = min(ARM, max(4.0, reach))
    extended = min(1, max(0, (reach - 6.5) / 3))
    along = app(rot("y", -side * yaw), app(rot("x", -lift), [0, 0, -1]))
    s = shoulders(t)
    at = [t[i][0] * side * 5.5 + s[i] for i in range(3)]
    if own:
        at = [at[0], at[1] - 2, at[2] - 4.5 - 4 * extended]
        to = [0 - at[0], EYE_Y + 7 - at[1], EYE_Z - 40 - at[2]]
        n = math.sqrt(sum(v * v for v in to))
        k = extended * (1 - 0.55 * flare) * (1 - 0.6 * min(1, abs(lift) / 45))
        along = [along[i] + (to[i] / n - along[i]) * k for i in range(3)]
        n = math.sqrt(sum(v * v for v in along))
        along = [v / n for v in along]
    return [at[i] + along[i] * reach for i in range(3)], at, along, reach


def aim(target, t, side, flare):
    """The yaw, lift and reach that put your own fist at target (ahead, up, right of the eyes), found by walking there."""
    want = [-target[2], EYE_Y - target[1], EYE_Z - target[0]]

    def miss(v):
        if not 4 <= v[2] <= ARM or abs(v[1]) > 88 or abs(v[0]) > 100:
            return 1e9
        f = fist(t, side, v[0], v[1], v[2], flare, True)[0]
        return sum((f[i] - want[i]) ** 2 for i in range(3)) + 0.0004 * (v[0] ** 2 + v[1] ** 2)
    best = [0.0, 0.0, 7.0]
    score = miss(best)
    for step in (24, 12, 6, 3, 1.5, 0.7, 0.3, 0.1):
        moved = True
        while moved:
            moved = False
            for i, scale in ((0, 1), (1, 1), (2, 0.12)):
                for sign in (-1, 1):
                    v = list(best)
                    v[i] += sign * step * scale
                    m = miss(v)
                    if m < score - 1e-9:
                        best, score, moved = v, m, True
    return best


def own_fists(name, stage):
    wind, strike, through = OWN[name]

    def at(t, p):
        r, l = (wound(OWN_GUARD, wind, t) if stage == "wind" else thrown(OWN_GUARD, wind, strike, through, t))
        body = torso(p["tw"] * 0.35, p["le"] * 0.35, p["bank"] * 0.35)
        out = p["flare"] * 2 - 1
        return aim(r, body, -1, max(0, out)), aim(l, body, 1, max(0, -out))
    return at


def clips():
    out = {}
    winds = [0, 2, 4, 6, 8, 11, 15, 20, 30, 40, 55, 70, WIND_END]
    strikes = [0, 0.5, 1, 1.5, HIT, FREE, 8, 9.5, 11, THROUGH, 14.5, 16.5, 18.5, HOME]
    for name, (back, strike, through) in TAKES.items():
        def wind_at(t):
            return wound(GUARD, back, t)

        def strike_at(t):
            return thrown(GUARD, back, strike, through, t)
        wind, wind_legs = rows(winds, wind_at)
        go, go_legs = rows(strikes, strike_at)
        out[name] = {"wind": wind, "wind_legs": wind_legs, "strike": go, "strike_legs": go_legs,
                     "own_wind": rows(winds, wind_at, own_fists(name, "wind"))[0], "own_strike": rows(strikes, strike_at, own_fists(name, "strike"))[0]}
    return out


def draw(out, where):
    """Each take from the side and the front, and where your own fists stand in the view."""
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import numpy as np
    from PIL import Image, ImageDraw
    import pose_preview as pp
    os.makedirs(where, exist_ok=True)

    def body(row, legs, own):
        parts = pp.model()
        t = torso(row[1], row[2], row[11])
        m = np.array(t)
        up = m[:, 1]
        drop = 12 * (1 - math.cos(math.radians(max(abs(legs[1]), abs(legs[2]))))) - legs[3]
        neck = np.array([-12 * up[0], 12 - 12 * up[1], -12 * up[2]])
        for n in ("body", "head"):
            parts[n].pivot = neck + [0, drop, 0]
        parts["body"].pre = m
        parts["head"].set(math.radians(row[13]))
        parts["rightLeg"].set(-math.radians(legs[2]))
        parts["leftLeg"].set(-math.radians(legs[1]))
        for n in ("rightLeg", "leftLeg"):
            parts[n].pivot = parts[n].pivot + [0, drop, 0]
        flare = row[10] * 2 - 1
        tips = []
        for n, side, c, fl in (("rightArm", -1, row[3:6], max(0, flare)), ("leftArm", 1, row[6:9], max(0, -flare))):
            tip, at, along, reach = fist(t, side, c[0], c[1], c[2], fl, own)
            a, b = 4.0, 6.0
            bend = math.acos(min(1, max(-1, (reach * reach - a * a - b * b) / (2 * a * b))))
            off = math.atan2(b * math.sin(bend), a + b * math.cos(bend))
            line = m.T @ np.array(along)
            pitch, roll = math.atan2(line[2], line[1]), math.atan2(-line[0], math.hypot(line[1], line[2]))
            r = m @ pp.rx(pitch) @ pp.rz(roll) @ pp.ry(side * (0.25 + 1.2 * fl)) @ pp.rx(off)
            p = parts[n]
            p.pre = r
            p.pivot = np.array(at) + [0, drop, 0] - r @ np.array([side, 0, 0])
            p.bend = -bend
            tips.append(tip)
        return parts, tips

    def see(clip, legs, t):
        times = [r[0] for r in clip]
        i = max(0, min(len(times) - 2, sum(1 for x in times if x <= t) - 1))
        k = min(1, max(0, (t - times[i]) / (times[i + 1] - times[i])))
        return mix(clip[i], clip[i + 1], k), mix(legs[i], legs[i + 1], k)
    for name, c in out.items():
        frames = []
        for stage, ticks in (("wind", (2, 6, 15, 30, 80)), ("strike", (0.5, 1, 1.5, 2, 9, 13, 17))):
            for t in ticks:
                row, legs = see(c[stage], c[stage + "_legs"], t)
                frames.append([pp.render(body(row, legs, False)[0], np.eye(4), [], yaw, 10, 230, 95, label="%s %s" % (stage, t) if yaw == 90 else "")
                               for yaw in (90, 205)])
                eye = Image.new("RGB", (230, 130), (150, 180, 200))
                d = ImageDraw.Draw(eye)
                row, legs = see(c["own_" + stage], c[stage + "_legs"], t)
                for tip, col in zip(body(row, legs, True)[1], ((220, 165, 50), (120, 120, 120))):
                    ahead, up, right = EYE_Z - tip[2], EYE_Y - tip[1], -tip[0]
                    if ahead > 1:
                        f = 65 / math.tan(math.radians(35))
                        x, y, s = 115 + right / ahead * f, 65 - up / ahead * f, 2.2 / ahead * f
                        d.rectangle((x - s, y - s, x + s, y + s), fill=col, outline=(0, 0, 0))
                frames[-1].append(eye)
        w = len(frames) * 230
        sheet = Image.new("RGB", (w, 230 * 2 + 130))
        for i, (a, b, e) in enumerate(frames):
            sheet.paste(a, (i * 230, 0))
            sheet.paste(b, (i * 230, 230))
            sheet.paste(e, (i * 230, 460))
        sheet.save(os.path.join(where, name + ".png"))


def main():
    out = clips()
    with open(os.path.join(ROOT, "charged_punch.json"), "w", encoding="utf-8", newline="\n") as f:
        takes = []
        for name, take in out.items():
            takes.append('\t"%s": {\n%s\n\t}' % (name, ",\n".join('\t\t"%s": %s' % (k, json.dumps(v)) for k, v in take.items())))
        f.write("{\n" + ",\n".join(takes) + "\n}\n")
    if len(sys.argv) > 1:
        draw(out, sys.argv[1])


if __name__ == "__main__":
    main()
