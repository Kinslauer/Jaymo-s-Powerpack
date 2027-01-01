"""Draws the two-body executions (core/finisher/scene) as strips, without the game, for posing them by eye.

    python3 -I tools/scene_preview.py OUT_DIR [NAME ...] [--frames N] [--yaw DEG] [--times a,b,c] [--air H] [--back B] [--far F] [--drop D]
    python3 -I tools/scene_preview.py OUT_DIR --views NAME:TICK   # one moment from the six views tools/model_qa asks for

Compiles Scene and the scenes beside it alone (they hold no game code), samples every channel, and draws the bodies with
tools/pose_preview.py's box model: the executor in blue and red, a second one in gold, the foe in
grey and green (a beast or a big one as a plain box of about its size), the floor at 0. The matrices
here are ScenePose's, kept in step by hand.
"""
import argparse
import importlib.util
import json
import math
import os
import subprocess
import sys
import tempfile

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("pose_preview", os.path.join(HERE, "pose_preview.py"))
pp = importlib.util.module_from_spec(spec)
spec.loader.exec_module(pp)
SRC = os.path.join(HERE, "..", "src", "main", "java", "com", "jaymospowers", "core", "finisher", "scene")

DUMP = """
import com.jaymospowers.core.finisher.scene.*;
public class Dump {
	public static void main(String[] a) {
		StringBuilder b = new StringBuilder("[");
		java.util.List<Scene> all = new java.util.ArrayList<>();
		WebScenes.all().forEach(all::add);
		AmbushScenes.all().forEach(all::add);
		SuitScenes.all().forEach(all::add);
		WildScenes.all().forEach(all::add);
		TogetherScenes.all().forEach(all::add);
		for (Scene s : all) {
			if (b.length() > 1) b.append(",");
			b.append("{\\"name\\":\\"").append(s.name).append("\\",\\"length\\":").append(s.length).append(",\\"kill\\":").append(s.kill).append(",\\"lines\\":[");
			for (int i = 0; i < s.lines.size(); i++) { var l = s.lines.get(i); b.append(i > 0 ? "," : "").append("[").append(l.from()).append(",").append(l.to()).append(",").append(l.hands()).append(",").append(l.up() ? 1 : 0).append("]"); }
			b.append("],\\"me\\":["); run(b, s.me, s.length); b.append("],\\"foe\\":["); run(b, s.foe, s.length); b.append("],\\"pivot\\":").append(s.pivot).append(",\\"mate\\":["); if (s.mate.size() > 0) run(b, s.mate, s.length); b.append("]}");
		}
		System.out.println(b.append("]"));
	}
	static void run(StringBuilder b, Scene.Actor x, int n) {
		for (int i = 0; i <= n * 2; i++) {
			float[] k = x.sample(i / 2.0F, new float[Scene.CHANNELS]);
			b.append(i > 0 ? ",[" : "[");
			for (int c = 0; c < k.length; c++) b.append(c > 0 ? "," : "").append(k[c]);
			b.append("]");
		}
	}
}
"""
(AHEAD, UP, SIDE, AIR, BACK, FAR, TURN, FLIP, ROLL, ORBIT, BEND, TWIST, RAX, RAO, RAI, LAX, LAO, LAI, RLX, RLO, RK, LLX, LLO, LK, HEAD, DROP) = range(26)
ME = {"head": (190, 40, 50), "body": (40, 60, 170), "rightArm": (200, 45, 50), "leftArm": (150, 30, 40), "rightLeg": (40, 60, 170), "leftLeg": (28, 42, 120)}
MATE = {"head": (205, 160, 50), "body": (150, 110, 40), "rightArm": (215, 170, 60), "leftArm": (160, 120, 40), "rightLeg": (120, 90, 40), "leftLeg": (90, 65, 30)}
# (what isn't a person: wide, tall and long, its shoulders, in blocks)
SIZES = {"F_YANK": (1.4, 0.5, 1.0, 5.0), "F_RIDE": (0.5, 0.85, 1.2, 0.0), "F_MOUNT": (1.4, 2.0, 2.6, 1.7), "F_CLIMB": (1.3, 3.6, 0.7, 2.9)}
FOE = {"head": (120, 165, 110), "body": (120, 120, 125), "rightArm": (110, 150, 100), "leftArm": (80, 115, 75), "rightLeg": (95, 95, 100), "leftLeg": (65, 65, 70)}


def scenes():
    home = os.environ.get("JAVA_HOME", "/opt/jdk25")
    bin_ = os.path.join(home, "bin") if os.path.isdir(home) else ""
    with tempfile.TemporaryDirectory() as tmp:
        open(os.path.join(tmp, "Dump.java"), "w").write(DUMP)
        files = [os.path.join(SRC, f) for f in sorted(os.listdir(SRC)) if f.endswith("Scenes.java") or f == "Scene.java"]
        subprocess.run([os.path.join(bin_, "javac"), "-d", tmp, os.path.join(tmp, "Dump.java"), *files], check=True)
        out = subprocess.run([os.path.join(bin_, "java"), "-cp", tmp, "Dump"], check=True, capture_output=True, text=True).stdout
    return json.loads(out)


def body(k, colours, foe, stage):
    m = pp.model()
    for n, c in colours.items():
        m[n].colour = c
    r = math.radians
    m["head"].set(r(k[HEAD]))
    m["rightArm"].set(r(k[RAX]), -r(k[RAI]), r(k[RAO]))
    m["leftArm"].set(r(k[LAX]), r(k[LAI]), -r(k[LAO]))
    m["rightLeg"].set(r(k[RLX]), 0, r(k[RLO]))
    m["leftLeg"].set(r(k[LLX]), 0, -r(k[LLO]))
    m["rightLeg"].bend, m["leftLeg"].bend = r(k[RK]), r(k[LK])
    q = pp.ry(r(k[TWIST])) @ pp.rx(r(k[BEND]))
    for n in ("body", "head", "rightArm", "leftArm"):
        p = m[n]
        p.pivot = q @ (p.pivot - np.array([0, 12.0, 0])) + np.array([0, 12.0, 0])
        p.pre = q @ p.pre
    ahead = k[AHEAD] - k[BACK] * stage["back"] + k[FAR] * stage["far"]
    o = r(k[ORBIT])
    a = ahead * math.cos(o) - k[SIDE] * math.sin(o)
    s = k[SIDE] * math.cos(o) + ahead * math.sin(o)
    up = k[UP] + k[AIR] * stage["air"] - k[DROP] * stage["drop"]
    turn = k[TURN] + k[ORBIT] + (180 if foe else 0)
    root = pp.mat(pp.T(s, up + 0.9, -a), pp.R("y", -turn), pp.R("x", -k[FLIP]), pp.R("z", -k[ROLL]), pp.T(0, -0.9, 0))
    return m, root


def box(k, size, pivot, stage):
    w, h, l, _ = size
    pivot = h / 2 if pivot < 0 else pivot
    r = math.radians
    root = pp.mat(pp.T(k[SIDE], k[UP] + k[AIR] * stage["air"] + pivot, -(k[AHEAD] + k[FAR] * stage["far"])), pp.R("y", -(k[TURN] + k[ORBIT] + 180)),
                  pp.R("x", -k[FLIP]), pp.R("z", -k[ROLL]), pp.T(0, -pivot, 0))
    out = []
    # (its body, and its head out in front: the way it faces is -z)
    for (x0, x1, y0, y1, z0, z1), c in (((-w / 2, w / 2, h * 0.35 if l > h else 0, h * 0.85, -l / 2, l / 2), (125, 125, 120)),
                                        ((-w / 4, w / 4, h * 0.6, h, -l / 2 - 0.3, -l / 2 + 0.2), (120, 165, 110))):
        v = [np.array([x, y, z]) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)]
        for f in ((0, 1, 3, 2), (4, 5, 7, 6), (0, 1, 5, 4), (2, 3, 7, 6), (0, 2, 6, 4), (1, 3, 7, 5)):
            q = (np.c_[np.array([v[j] for j in f]), np.ones(4)] @ root.T)[:, :3]
            mid, e = q.mean(0), [(q[j] + q[(j + 1) % 4]) / 2 for j in range(4)]
            for j in range(4):
                out.append((np.array([q[j], e[j], mid, e[j - 1]]), c, q))
    return out


def draw(scene, t, stage, yaw, pitch=10, size=300, scale=62.0, centre=(0, 1.3, -1.1), label=None, light=(0.4, 0.8, 0.5), bare=False):
    i = min(int(round(t * 2)), len(scene["me"]) - 1)
    size_ = next((v for k, v in SIZES.items() if scene["name"].startswith(k)), None)
    bodies = [body(scene["me"][i], ME, False, stage)] + ([] if size_ else [body(scene["foe"][i], FOE, True, stage)])
    if scene["mate"]:
        bodies.append(body(scene["mate"][i], MATE, False, stage))
    quads = []
    if size_:
        quads += box(scene["foe"][i], size_, scene["pivot"], stage)
    for m, root in bodies:
        for p in m.values():
            for q, c in pp.part_quads(p):
                f = pp.to_frame(q)
                # cut each face in four so the painter's order holds where bodies meet
                w = (np.c_[f, np.ones(4)] @ root.T)[:, :3]
                mid, e = w.mean(0), [(w[j] + w[(j + 1) % 4]) / 2 for j in range(4)]
                for j in range(4):
                    quads.append((np.array([w[j], e[j], mid, e[j - 1]]), c, w))
    cam = pp.rx(math.radians(pitch)) @ pp.ry(math.radians(yaw))
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0) if bare else (236, 238, 234, 255))
    dr = ImageDraw.Draw(img, "RGBA")

    def px(v):
        v = (np.atleast_2d(v) - np.array(centre)) @ cam.T
        return [(size / 2 + p[0] * scale, size / 2 - p[1] * scale) for p in v], v[:, 2].mean()

    for g in range(0 if bare else -5, 0 if bare else 7):
        for a, b in (((-3, 0, -g), (3, 0, -g)), ):
            dr.line(px(np.array([a, b], float))[0], fill=(200, 204, 196, 255), width=1)
    if not bare:
        dr.line(px(np.array([(0, 0, 5), (0, 0, -7)], float))[0], fill=(150, 155, 145, 255), width=2)
    if stage["wall"]:
        b = stage["back"]
        dr.line(px(np.array([(0, 0, b), (0, 4, b)], float))[0], fill=(120, 110, 100, 255), width=3)
    lt = np.array(light, float)
    lt /= np.linalg.norm(lt)
    items = []
    for w, c, whole in quads:
        n = np.cross(whole[1] - whole[0], whole[2] - whole[0])
        nn = np.linalg.norm(n)
        shade = 0.55 + 0.45 * abs(np.dot(n / nn, lt)) if nn > 1e-9 else 0.8
        pts, z = px(w)
        items.append((z, pts, tuple(int(ch * shade) for ch in c) + (255,)))
    items.sort(key=lambda x: x[0])
    for _, pts, col in items:
        dr.polygon(pts, fill=col, outline=col)
    if bare:
        return img
    for a, b, hands, up in scene["lines"]:
        if a <= t <= b:
            dr.text((size - 46, 4), "line " + ("up" if up else "") + str(hands), fill=(200, 30, 30, 255))
    dr.text((5, 4), label or f"{t:g}", fill=(0, 0, 0, 255))
    return img


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("out")
    ap.add_argument("names", nargs="*")
    ap.add_argument("--frames", type=int, default=12)
    ap.add_argument("--cols", type=int, default=6)
    ap.add_argument("--yaw", type=float, default=68)
    ap.add_argument("--times")
    ap.add_argument("--air", type=float, default=0.0)
    ap.add_argument("--back", type=float, default=2.0)
    ap.add_argument("--far", type=float, default=0.0)
    ap.add_argument("--drop", type=float, default=0.0)
    ap.add_argument("--scale", type=float, help="blocks across a picture")
    ap.add_argument("--centre", default="", help="up,ahead of the middle of a picture")
    ap.add_argument("--size", type=int, default=300)
    ap.add_argument("--views")
    a = ap.parse_args()
    os.makedirs(a.out, exist_ok=True)
    everything = {s["name"]: s for s in scenes()}
    stage = {"air": a.air, "back": a.back, "far": a.far, "drop": a.drop, "wall": False}
    if a.views:
        name, t = a.views.split(":")
        s, t = everything[name], float(t)
        stage["air"] = a.air or (3.0 if name == "W_AIR_CATCH" else 0.0)
        for n, yaw, pitch, light in (("front", 0, 0, (0.4, 0.8, 0.5)), ("45_deg", 45, 0, (0.4, 0.8, 0.5)), ("side", 90, 0, (0.4, 0.8, 0.5)),
                                     ("back", 180, 0, (0.4, 0.8, 0.5)), ("high_132", 132, 26, (-0.6, 0.5, 0.2)), ("low_-32", -32, -17, (-0.6, 0.5, 0.2))):
            draw(s, t, stage, yaw, pitch, 512, 62.0, light=light, bare=True).save(os.path.join(a.out, n + ".png"))
        return
    for name in a.names or everything:
        s = everything[name]
        st = dict(stage, wall=name == "W_WALL_FLIP", air=a.air or (3.0 if name == "W_AIR_CATCH" else 0.0))
        times = [float(x) for x in a.times.split(",")] if a.times else [round(s["length"] * i / (a.frames - 1) * 2) / 2 for i in range(a.frames)]
        big = next((v for k, v in SIZES.items() if name.startswith(k)), None)
        if big:
            st["air"], st["far"] = a.air or big[3], a.far or (3.0 if name == "F_YANK" else big[2] / 2 if name.startswith("F_MOUNT") else big[0] / 2)
        tall = name.startswith(("F_YANK", "F_MOUNT", "F_CLIMB")) or name in ("W_AIR_CATCH", "W_SHOULDERS", "W_HEEL", "W_UPPERCUT")
        up, ahead = [float(x) for x in a.centre.split(",")] if a.centre else (2.0 if tall else 1.3, 1.2)
        ims = [draw(s, t, st, a.yaw, size=a.size, scale=a.size / (a.scale or (6.4 if tall else 5.0)), centre=(0, up, -ahead),
                    label=f"{name if i == 0 else ''} {t:g}{' KILL' if abs(t - s['kill']) < 0.6 else ''}") for i, t in enumerate(times)]
        pp.sheet([i.convert("RGB") for i in ims], a.cols).save(os.path.join(a.out, name + ".png"))


if __name__ == "__main__":
    main()
