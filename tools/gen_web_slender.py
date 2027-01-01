"""Generates the red strain's slender body (the red form of Andy's own Symbiote 1.20.1 mod, worn by our red symbiote).

Provenance: the geometry and the art are Andy's own (his mod, made with Claude/GPT; he confirmed it 2026-11-24 and
authorised reusing it here). tools/recover_symbiote_slender.py read them out of that jar into tools/data/slender_*: this
script needs only those files, not the jar. The original's six back tendrils and two arm blades were left out there: our
own tendrils and weapon arm are drawn on this body instead.

Writes:
  src/client/java/com/jaymospowers/client/power/web/WebSlenderMesh.java   the body cut at the player model's joints: a
      holder part ("slender") under each of the player model's head, body, arms and legs, holding the original's parts
      for it (the head with its jaw and tongue; the hips and torso; each arm with its forearm and fingers; each leg with
      its shin), every cube the original's, its own texOffs and mirror, in the original's units. WebSlender scales the
      holders and moves the player model's joints to the original's (WebSuitGrowth.shift), so everything drawn on the
      body lines up with it.
      Added to the original: the flesh that moves (flesh(): ropes of muscle wound round the body and every limb, their
      ends peeled off it, and the sinews strung from the body to the arms and thighs), textured from the body's own skin.
  textures/entity/web_symbiote_slender.png        the original's art (only the kept cubes' UV rectangles), its oranges
                                                  brought round to red (Andy, 2026-12-31: the forms are white, red or black)
  textures/entity/web_symbiote_tendril_red.png    the red strain's tendrils, cut from the same skin, so they read as flesh
                                                  grown out of it (run this after gen_web_strains.py, which writes a plain one)
  textures/entity/web_symbiote_slender_glow.png   the eyes' glow, drawn fullbright

Run from the project root, with numpy and Pillow:  python3 -I tools/gen_web_slender.py
"""
import json
import math
import random
from pathlib import Path

import numpy as np
from PIL import Image

TOOLS = Path(__file__).resolve().parent
PROJECT = TOOLS.parent
DATA = TOOLS / "data"
ENTITY = PROJECT / "src" / "main" / "resources" / "assets" / "jaymospowers" / "textures" / "entity"
JAVA = PROJECT / "src" / "client" / "java" / "com" / "jaymospowers" / "client" / "power" / "web" / "WebSlenderMesh.java"

# which of the player model's parts holds each of the original's subtrees (cut off its parent there)
CUTS = {"head": "head", "right_arm": "right_arm", "left_arm": "left_arm", "right_leg": "right_leg", "left_leg": "left_leg", "hips": "body"}
# the original's ground (its feet stand on y 24, as a player model's do)
GROUND = 24.0


def f(x):
    """A Java float literal."""
    text = ("%.4f" % x).rstrip("0").rstrip(".")
    return (text if text not in ("", "-0") else "0") + "F"


def cube_chain(cubes):
    out = "CubeListBuilder.create()"
    mirrored = False
    for c in cubes:
        if c["mirror"] != mirrored:
            out += ".mirror()" if c["mirror"] else ".mirror(false)"
            mirrored = c["mirror"]
        box = ", ".join(f(n) for n in c["box"])
        out += ".texOffs(%d, %d).addBox(%s, new CubeDeformation(%s))" % (c["uv"][0], c["uv"][1], box, f(c["grow"]))
    if mirrored:
        out += ".mirror(false)"
    return out


def pose(pos, rot):
    if not any(rot):
        return "PartPose.offset(%s, %s, %s)" % tuple(f(n) for n in pos)
    return "PartPose.offsetAndRotation(%s, %s, %s, %s, %s, %s)" % tuple(f(n) for n in list(pos) + list(rot))


def absolute(by, name):
    x = y = z = 0.0
    p = by[name]
    while p:
        x, y, z = x + p["pos"][0], y + p["pos"][1], z + p["pos"][2]
        p = by.get(p["parent"])
    return x, y, z


# ---- the flesh that moves ----
# What the ropes wind round: the part, the limb's half-width and half-depth down its length (y: (x, z)), and the ropes on it:
# (where it starts and ends down the limb, where round it starts (degrees: 0 the left, 90 the back), how far round it
# winds, how thick it is, which way its free end peels (x, y, z), how long the free end is).
LIMBS = {
    "torso": ({-15.0: (7.6, 3.9), -10.0: (6.8, 3.7), -7.0: (5.6, 3.2), -3.0: (3.9, 2.8)}, [
        (-14.6, -6.0, 200, 190, 1.5, (0.9, 0.3, 0.7), 5.0), (-14.2, -4.0, -20, -200, 1.3, (-0.9, 0.1, 0.8), 6.0),
        (-12.5, -8.5, 250, 160, 1.1, (0.8, -0.5, 0.9), 4.5), (-11.0, -5.0, -60, -150, 1.2, (-0.8, 0.5, 0.7), 4.0),
        (-8.5, -2.5, 170, 210, 1.0, (0.7, 0.6, 0.8), 5.5), (-7.5, -3.0, 20, -190, 1.0, (-0.9, 0.5, 0.6), 4.5)]),
    "right_arm": ({0.0: (2.7, 2.7), 4.0: (2.3, 2.3), 10.0: (2.1, 2.1)}, [
        (-1.5, 5.5, 20, 300, 1.2, (-0.8, 0.2, 0.9), 5.0), (1.0, 9.0, 200, -280, 1.0, (-0.9, 0.5, 0.6), 4.0)]),
    "left_arm": ({0.0: (2.7, 2.7), 4.0: (2.3, 2.3), 10.0: (2.1, 2.1)}, [
        (-1.5, 6.5, 160, -300, 1.1, (0.8, 0.1, 0.9), 5.5), (0.5, 8.0, -20, 260, 1.1, (0.9, 0.5, 0.6), 4.0)]),
    "right_forearm": ({0.0: (2.3, 2.3), 4.0: (2.1, 2.1), 9.0: (1.5, 1.6)}, [
        (0.5, 7.5, 60, 320, 1.1, (-0.7, 0.3, 0.9), 5.5), (2.5, 8.5, 240, 240, 0.8, (-0.9, -0.3, 0.6), 4.0)]),
    "left_forearm": ({0.0: (2.3, 2.3), 4.0: (2.1, 2.1), 9.0: (1.5, 1.6)}, [
        (0.0, 7.0, 120, -320, 1.0, (0.7, 0.3, 0.9), 5.0), (3.0, 8.5, -60, -240, 0.9, (0.9, -0.3, 0.6), 4.5)]),
    "right_leg": ({-1.0: (2.8, 2.9), 5.0: (2.5, 2.5), 11.0: (1.8, 1.8)}, [
        (-0.5, 9.0, 30, 310, 1.3, (-0.7, 0.2, 0.9), 4.5), (2.0, 12.0, 210, 290, 1.0, (-0.8, 0.4, 0.7), 4.0)]),
    "left_leg": ({-1.0: (2.8, 2.9), 5.0: (2.5, 2.5), 11.0: (1.8, 1.8)}, [
        (0.0, 10.0, 150, -310, 1.2, (0.7, 0.2, 0.9), 5.0), (3.0, 12.5, -30, -290, 1.1, (0.8, 0.4, 0.7), 4.0)]),
    "right_shin": ({0.0: (2.3, 2.3), 5.0: (2.1, 2.2), 11.0: (1.4, 1.5)}, [(1.0, 10.0, 80, 330, 1.0, (-0.6, -0.2, 1.0), 4.0)]),
    "left_shin": ({0.0: (2.3, 2.3), 5.0: (2.1, 2.2), 11.0: (1.4, 1.5)}, [(1.5, 10.0, 100, -330, 1.0, (0.6, -0.2, 1.0), 4.5)]),
}
# a rope's lengths on the limb, and free of it
WOUND, FREE = 6, 3
# The sinews: from the body (the torso's space) to a limb (its own space): each is two lengths, strung between them as they
# move (WebSlender.Model#string), this thick.
SINEWS = [
    ("right_arm", (-6.9, -14.0, 2.2), (0.4, 3.2, 1.6), 1.1), ("right_arm", (-6.4, -11.5, 1.0), (1.2, 5.6, 0.6), 0.9),
    ("right_arm", (-6.2, -12.6, -2.2), (0.8, 3.8, -1.6), 0.7),
    ("left_arm", (6.9, -14.0, 2.2), (-0.4, 3.6, 1.6), 1.0), ("left_arm", (6.4, -11.0, 1.0), (-1.2, 6.2, 0.6), 1.0),
    ("left_arm", (6.2, -12.9, -2.2), (-0.8, 3.4, -1.6), 0.7),
    ("right_leg", (-3.4, -4.6, 1.8), (-1.6, 4.0, 2.2), 1.0), ("left_leg", (3.4, -4.2, 1.8), (1.6, 5.0, 2.2), 1.0),
]


def patches(skin, wide, tall, most):
    """Solid pieces of the body's own skin this size (texels of the 256 sheet), no eyes or teeth in them, none overlapping: the
    most veined first."""
    a = np.array(skin).astype(float)
    n = a.shape[0] // 256
    flesh = (a[..., 3] > 250) & (a[..., 1] < 150)
    red = flesh & (a[..., 0] > 110)

    def total(mask):
        t = np.zeros((mask.shape[0] + 1, mask.shape[1] + 1))
        t[1:, 1:] = mask.cumsum(0).cumsum(1)
        return lambda x, y: t[y + tall * n, x + wide * n] - t[y, x + wide * n] - t[y + tall * n, x] + t[y, x]

    solid, reds = total(flesh), total(red)
    area = wide * tall * n * n
    found = []
    for y in range(0, 256 - tall):
        for x in range(0, 256 - wide):
            if solid(x * n, y * n) == area:
                share = reds(x * n, y * n) / area
                found.append((abs(share - 0.62), x, y))
    out = []
    for _, x, y in sorted(found):
        if all(abs(x - u) >= wide or abs(y - v) >= tall for u, v in out):
            out.append((x, y))
            if len(out) == most:
                break
    return out


def turn(forward, up=(0.0, 1.0, 0.0)):
    """The rotation whose z runs along {@code forward}."""
    z = np.array(forward, float)
    z /= np.linalg.norm(z)
    x = np.cross(up, z)
    if np.linalg.norm(x) < 1e-3:
        x = np.cross((1.0, 0.0, 0.0), z)
    x /= np.linalg.norm(x)
    return np.stack([x, np.cross(z, x), z], 1)


def angles(m):
    """A rotation as a part's (x, y, z) angles, turned z, then y, then x."""
    return [math.atan2(m[2, 1], m[2, 2]), math.asin(max(-1.0, min(1.0, -m[2, 0]))), math.atan2(m[1, 0], m[0, 0])]


def chain(name, parent, points, thick, rng, skin):
    """A rope through {@code points}: a part for each length, each hung off the last, narrowing to its end."""
    out, before, at = [], np.eye(3), np.array(points[0], float)
    lengths = len(points) - 1
    for k in range(lengths):
        step = np.array(points[k + 1], float) - np.array(points[k], float)
        size, m = float(np.linalg.norm(step)), turn(step)
        t = thick * (1.0 if k < WOUND - 1 else 1.0 - 0.75 * (k - WOUND + 2) / (FREE + 1))
        at_here = at if k == 0 else np.array([0.0, 0.0, gone])
        out.append({"name": name if k == 0 else name + "_%d" % k, "parent": parent if k == 0 else out[-1]["name"],
            "pos": [round(float(v), 3) for v in at_here], "rot": [round(v, 4) for v in angles(before.T @ m)],
            "cubes": [{"box": [-t / 2, -t / 2, -0.2, t, t, size + 0.4], "uv": list(rng.choice(skin)), "grow": 0.0, "mirror": False}]})
        before, gone = m, size
    return out


def flesh(skin):
    """The ropes and the sinews, as parts like the original's."""
    rng = random.Random(41)
    parts, ropes = [], []
    for limb, (shape, rows) in LIMBS.items():
        ys = sorted(shape)
        for start, end, round0, wound, thick, peel, free in rows:
            points = []
            for k in range(WOUND + 1):
                y = start + (end - start) * k / WOUND
                a = math.radians(round0 + wound * k / WOUND)
                rx, rz = (np.interp(y, ys, [shape[v][i] for v in ys]) for i in (0, 1))
                # (squared off, as the limb is: half way between round and the box)
                c, s = math.cos(a), math.sin(a)
                out = 0.5 + 0.5 / max(abs(c), abs(s))
                points.append((rx * out * c, y, rz * out * s))
            way = np.array(peel) / np.linalg.norm(peel)
            last = np.array(points[-1])
            along = last - np.array(points[-2])
            along /= np.linalg.norm(along)
            for k in range(FREE):
                lean = (k + 1) / FREE
                step = along * (1 - lean) + way * (0.5 + lean * 0.5) + np.array([0.0, -0.35 * lean, 0.0])
                last = last + step / np.linalg.norm(step) * free / FREE
                points.append(tuple(last))
            name = "rope%d" % len(ropes)
            parts += chain(name, limb, points, thick, rng, skin)
            ropes.append(name)
    for i, (limb, _, _, thick) in enumerate(SINEWS):
        for half in "ab":
            name = "sinew%d%s" % (i, half)
            # (a length of 4, stretched to fit: thick at the end on the flesh, thin in the middle)
            cubes = [{"box": [-w / 2, -w / 2, z, w, w, 2.0], "uv": list(rng.choice(skin)), "grow": 0.0, "mirror": False}
                for z, w in ((0.0, thick if half == "a" else thick * 0.6), (2.0, thick * 0.6 if half == "a" else thick))]
            parts.append({"name": name, "parent": "torso", "pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0], "cubes": cubes})
    return parts, ropes


def path(by, name):
    """The way down the baked model to a part, from the root."""
    names = [name]
    while names[0] not in CUTS:
        names.insert(0, by[names[0]]["parent"])
    return CUTS[names[0]] + "/slender/" + "/".join(names)


def strings(values):
    rows, line = [], "\t\t"
    for v in values:
        item = '"%s", ' % v
        if len(line) + len(item) > 130:
            rows.append(line.rstrip())
            line = "\t\t"
        line += item
    return "\n".join(rows + [line.rstrip(" ,")])


def java(data, skin):
    added, ropes = flesh(skin)
    parts = data["parts"] + added
    by = {p["name"]: p for p in parts}
    for name in CUTS:
        assert name in by, name
    joints = {name: absolute(by, name) for name in CUTS}
    lines = []
    holders = {}
    for name, player_part in CUTS.items():
        var = "slender_" + player_part
        holders[name] = var
        lines.append('\t\tPartDefinition %s = root.getChild("%s").addOrReplaceChild("slender", CubeListBuilder.create(), PartPose.ZERO.withScale(WebSlender.SCALE));'
                     % (var, player_part))
    for p in parts:
        name = p["name"]
        if name in CUTS:
            # the subtree's top sits on its holder: at the joint itself (the hips: the body's holder is at the neck)
            pos = (0.0, 0.0, 0.0) if name != "hips" else (0.0, joints["hips"][1] - neck(joints), 0.0)
            if name == "head":
                pos = (0.0, 0.0, joints["head"][2])
            lines.append('\t\tPartDefinition %s = %s.addOrReplaceChild("%s", %s, %s);' % (name, holders[name], name, cube_chain(p["cubes"]), pose(pos, p["rot"])))
        else:
            lines.append('\t\tPartDefinition %s = %s.addOrReplaceChild("%s", %s, %s);' % (name, p["parent"], name, cube_chain(p["cubes"]), pose(p["pos"], p["rot"])))
    wisps = [p["name"] for p in data["parts"] if p["name"].startswith("wisp_") and not p["name"].endswith("_tip")]
    ends = ",\n".join("\t\t{%s}" % ", ".join(f(v) for v in (*a, *b)) for _, a, b, _ in SINEWS)
    mouth, eyes = data["anchors"]["mouth"]["at"], data["anchors"]["eyes"]["at"]
    return """package com.jaymospowers.client.power.web;

import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;

/**
 * GENERATED by {@code tools/gen_web_slender.py}: don't edit by hand. The red strain's slender body (the red form of Andy's
 * own Symbiote mod), cut at the player model's joints: under each of the player model's head, body, arms and legs a
 * holder part ({@code slender}) holds the original's parts for it, in the original's units, UV-mapped onto
 * {@code web_symbiote_slender.png}. the holders are drawn {@link WebSlender#SCALE} of their size, and WebSlender moves the joints to the original's.
 */
final class WebSlenderMesh {
	static final int TEX_W = %d, TEX_H = %d;
	/**
	 * The original's joints (its units, y down, its feet on {@code GROUND}): the neck (the head's pivot, and the top of the
	 * body's holder), the shoulders, the hips; and how far forward the head sits on the neck.
	 */
	static final float GROUND = %s, NECK_Y = %s, HEAD_Z = %s, SHOULDER_X = %s, SHOULDER_Y = %s, HIP_X = %s, HIP_Y = %s;
	/** The mouth and the eyes in the head's space. */
	static final float MOUTH_X = %s, MOUTH_Y = %s, MOUTH_Z = %s;
	static final float EYES_X = %s, EYES_Y = %s, EYES_Z = %s;

	/** The loose strands on its skin (each has a {@code _tip}), and the ropes of muscle (their lengths: {@code _1} on), as paths from the root. */
	static final String[] WISPS = {
%s
	};
	static final String[] ROPES = {
%s
	};
	static final int ROPE_WOUND = %d, ROPE_FREE = %d;
	/** The sinews ({@code sinew<i>a} and {@code b} in the torso): the limb each is strung to, and its two ends, in the torso's and in that limb's space. */
	static final String[] SINEW_LIMBS = {
%s
	};
	static final float[][] SINEW_ENDS = {
%s
	};
	static final String TORSO = "%s";

	private WebSlenderMesh() {
	}

	static LayerDefinition create() {
		MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, false);
		PartDefinition root = mesh.getRoot();
		// (the player model's own cubes are dropped: only the holders' parts are drawn)
		for (String part : new String[] {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"}) {
			root.clearChild(part).clearRecursively();
		}
%s
		return LayerDefinition.create(mesh, TEX_W, TEX_H);
	}
}
""" % (data["texture"][0], data["texture"][1], f(GROUND), f(neck(joints)), f(joints["head"][2]), f(-joints["right_arm"][0]), f(joints["right_arm"][1]),
       f(-joints["right_leg"][0]), f(joints["right_leg"][1]), f(mouth[0]), f(mouth[1]), f(mouth[2]), f(eyes[0]), f(eyes[1]), f(eyes[2]),
       strings(path(by, n) for n in wisps), strings(path(by, n) for n in ropes), WOUND, FREE,
       strings(path(by, limb) for limb, _, _, _ in SINEWS), ends, path(by, "torso"), "\n".join(lines))


def neck(joints):
    return joints["head"][1]


DEEPER = 0.88


def redden(image):
    """Its oranges brought round to red, everything else as it was: the lights and darks are the original's."""
    a = np.array(image.convert("RGBA")).astype(float)
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    orange = (r > g) & (g > b)
    # (green down to a little over blue, where a red has it)
    a[..., 1] = np.where(orange, b + (g - b) * np.where(r > 2.2 * g, 0.22, np.clip((g / np.maximum(r, 1) - 0.45) / 0.3, 0.22, 1.0)), g)
    # (and a shade deeper: blood, not paint)
    a[..., :3] = np.where((r > 1.6 * g)[..., None], a[..., :3] * DEEPER, a[..., :3])
    return Image.fromarray(a.round().astype(np.uint8), "RGBA")


def tendril(skin):
    """The tendrils' sheet (two lengths, on 32 by 32 at four texels to one), cut from the same skin."""
    sheet = Image.new("RGBA", (128, 128))
    for row, (x, y) in enumerate(patches(skin, 16, 6, 2)):
        piece = skin.crop((x * 4, y * 4, x * 4 + 64, y * 4 + 24))
        sheet.paste(piece, (0, row * 32))
        sheet.paste(piece.transpose(Image.Transpose.FLIP_TOP_BOTTOM).crop((0, 0, 64, 8)), (0, row * 32 + 24))
    return sheet


def main():
    data = json.loads((DATA / "slender_geometry.json").read_text(encoding="utf-8"))
    skin = redden(Image.open(DATA / "slender_source.png"))
    JAVA.write_text(java(data, patches(skin, 12, 6, 10)), encoding="utf-8", newline="\n")
    skin.save(ENTITY / "web_symbiote_slender.png", optimize=True)
    tendril(skin).save(ENTITY / "web_symbiote_tendril_red.png", optimize=True)
    Image.open(DATA / "slender_source_glow.png").convert("RGBA").save(ENTITY / "web_symbiote_slender_glow.png", optimize=True)
    print("slender body written:", len(data["parts"]), "parts")


if __name__ == "__main__":
    main()
