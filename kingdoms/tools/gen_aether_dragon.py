"""The Aether Dragon's editable Blockbench project, from the Aether Dragon mod's jar.

The Aether Dragon mod (CurseForge "Aether Dragon" by hp12138, its listing dedicated to the public domain; it credits
"Aether bedrock mobs", CC0-1.0) ships the dragon as a GeckoLib model: geometry, 26 animations and one 512 skin. This
turns those three files back into a Blockbench project (kingdoms/art/aether_dragon.bbmodel, "bedrock" format, so its
keyframes stay the way GeckoLib reads them), with the animations given our short names (RENAME). No code from the mod
is used. Then tools/bbmodel_geckolib.py writes the game's files from that project, as for every Kingdoms GeckoLib mob:

    python3 -I kingdoms/tools/gen_aether_dragon.py <aether_dragon-26.1.2-neoforge-1.5.3.jar>
    python3 -I tools/bbmodel_geckolib.py kingdoms/art/aether_dragon.bbmodel kingdoms/src/main/resources/assets/jaymoskingdoms aether_dragon --anims <ANIMS>

Space: the inverse of bbmodel_geckolib.py's: a bone's pivot and a cube's corner flip x back (the corner is at -to.x),
bone and cube rotations flip x and y back, and the up and down faces' UVs come back from the far corner. Sound
keyframes are left out (the dragon's sounds are ours, played from Java). It also writes the spawn egg (vanilla_egg.py:
the dragon's white plumes spotted with its gold crest). Rerunning gives the same files.
"""
import base64
import json
import os
import sys
import uuid
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import vanilla_egg  # noqa: E402

ART = os.path.join(HERE, "..", "art", "aether_dragon.bbmodel")
ASSETS = os.path.join(HERE, "..", "src", "main", "resources", "assets", "jaymoskingdoms")
EGG = "aether_dragon_spawn_egg"
EGG_BODY, EGG_SPOTS = (0xE6, 0xF0, 0xFA), (0xF0, 0xB0, 0x3C)
PREFIX = "animation.aether_dragon."
# their animation names, after the prefix, to ours
RENAME = {
	"riding": "ride", "walk": "walk", "idle": "idle", "idle.flying": "hover", "idle_flying_to_dive": "dive",
	"flying": "fly", "landing": "landing", "dive_to_landing": "land", "standing_roar": "roar",
	"attack.land": "pounce", "attack.air": "air_attack", "idle.neck": "neck_idle",
	"standing_attack_right": "claw_right", "standing_attack_left": "claw_left", "standing_attack_front": "claw_front",
	"phase_transition": "awaken", "skill_breath": "breath", "skill_feather": "feathers", "skill_meteor": "meteor",
	"skill_thunder": "thunder", "skill_gale": "gale", "skill_charge": "charge", "skill_tail_spin": "tail_spin",
	"skill_spike_slam": "spike_slam", "skill_tail_slam": "tail_slam", "skill_quake_breath": "quake_breath",
}
GEO = "assets/aether_dragon/geckolib/models/aether_dragon.geo.json"
ANIM = "assets/aether_dragon/geckolib/animations/aether_dragon.animation.json"
SKIN = "assets/aether_dragon/textures/entities/dragon.png"
# Their walk, idle, hover and air attack have no length: every bone is posed by molang on the animation's time
# (q.anim_time * 120, 240 or 480 degrees a second), so GeckoLib runs them without end. A Blockbench animation needs a
# length, so these get 3 s, a whole number of every one of those cycles, and loop without a seam.
MOLANG_LOOP = 3.0


def uid(*parts):
	"""Deterministic ids, so a rerun writes the same project."""
	return str(uuid.uuid5(uuid.NAMESPACE_URL, "jaymoskingdoms:aether_dragon:" + ":".join(str(p) for p in parts)))


def r4(v):
	return round(v, 4) if isinstance(v, float) else v


def flip(v):
	return [r4(-v[0]), r4(v[1]), r4(v[2])]


def turn(r):
	return [r4(-r[0]), r4(-r[1]), r4(r[2])]


def element(bone, i, c, tw, th):
	o, s = c["origin"], c["size"]
	frm = [r4(-(o[0] + s[0])), r4(o[1]), r4(o[2])]
	to = [r4(frm[k] + s[k]) for k in range(3)]
	e = {"name": bone + "_" + str(i), "box_uv": False, "rescale": False, "locked": False, "render_order": "default",
		 "allow_mirror_modeling": True, "from": frm, "to": to, "autouv": 0, "color": 0,
		 "origin": flip(c["pivot"]) if "pivot" in c else list(frm), "uuid": uid("cube", bone, i), "type": "cube"}
	if c.get("inflate"):
		e["inflate"] = c["inflate"]
	if c.get("rotation"):
		e["rotation"] = turn(c["rotation"])
	faces = {}
	for fn in ("north", "east", "south", "west", "up", "down"):
		fc = c["uv"].get(fn)
		if not fc:
			continue
		u, v = fc["uv"]
		w, h = fc["uv_size"]
		if fn in ("up", "down"):
			uv = [u + w, v + h, u, v]
		else:
			uv = [u, v, u + w, v + h]
		face = {"uv": [r4(float(x)) for x in uv], "texture": 0}
		if fc.get("uv_rotation"):
			face["rotation"] = fc["uv_rotation"]
		faces[fn] = face
	e["faces"] = faces
	return e


def points(kf):
	vec = kf["vector"] if isinstance(kf, dict) else kf
	if not isinstance(vec, list):
		vec = [vec, vec, vec]
	return [{"x": vec[0], "y": vec[1], "z": vec[2]}]


def animation(name, a, bones):
	length = a.get("animation_length") or 0
	animators = {}
	for bone, chans in a.get("bones", {}).items():
		if bone not in bones:
			continue
		keys = []
		for ch, val in chans.items():
			if ch not in ("rotation", "position", "scale"):
				continue
			if isinstance(val, list) or (isinstance(val, dict) and "vector" in val):
				val = {"0.0": val}
			for t, kf in sorted(val.items(), key=lambda p: float(p[0])):
				k = {"channel": ch, "data_points": points(kf), "uuid": uid("key", name, bone, ch, t), "time": r4(float(t)),
					 "color": -1, "interpolation": "linear"}
				if isinstance(kf, dict) and kf.get("lerp_mode") == "catmullrom":
					k["interpolation"] = "catmullrom"
				elif isinstance(kf, dict) and kf.get("lerp_mode") == "step":
					k["interpolation"] = "step"
				keys.append(k)
				length = max(length, float(t))
		if keys:
			animators[uid("group", bone)] = {"name": bone, "type": "bone", "keyframes": keys}
	if not length:
		length = MOLANG_LOOP
	loop = a.get("loop")
	return {"uuid": uid("anim", name), "name": PREFIX + name,
			"loop": "loop" if loop is True else "hold" if loop == "hold_on_last_frame" else "once",
			"override": False, "length": r4(float(length)), "snapping": 20, "selected": False,
			"anim_time_update": "", "blend_weight": "", "start_delay": "", "loop_delay": "", "animators": animators}


def write(path, data):
	os.makedirs(os.path.dirname(path), exist_ok=True)
	with open(path, "w", encoding="utf-8", newline="\n") as f:
		json.dump(data, f, indent="\t")
		f.write("\n")


def egg():
	"""Its spawn egg: the item, its model and its picture."""
	write(os.path.join(ASSETS, "items", EGG + ".json"),
		  {"model": {"type": "minecraft:model", "model": "jaymoskingdoms:item/" + EGG}})
	write(os.path.join(ASSETS, "models", "item", EGG + ".json"),
		  {"parent": "minecraft:item/generated", "textures": {"layer0": "jaymoskingdoms:item/" + EGG}})
	vanilla_egg.save(os.path.join(ASSETS, "textures", "item", EGG + ".png"), EGG_BODY, EGG_SPOTS)


def main():
	jar = zipfile.ZipFile(sys.argv[1])
	geo = json.loads(jar.read(GEO))["minecraft:geometry"][0]
	anims = json.loads(jar.read(ANIM))["animations"]
	skin = jar.read(SKIN)
	tw, th = geo["description"]["texture_width"], geo["description"]["texture_height"]

	groups, elements, nodes, outliner = [], [], {}, []
	for b in geo["bones"]:
		g = {"name": b["name"], "origin": flip(b.get("pivot", [0, 0, 0])), "rotation": turn(b.get("rotation", [0, 0, 0])),
			 "color": 0, "uuid": uid("group", b["name"]), "export": True, "mirror_uv": bool(b.get("mirror")),
			 "isOpen": False, "locked": False, "visibility": True, "autouv": 0}
		groups.append(g)
		node = {"uuid": g["uuid"], "children": []}
		nodes[b["name"]] = node
		for i, c in enumerate(b.get("cubes", [])):
			e = element(b["name"], i, c, tw, th)
			elements.append(e)
			node["children"].append(e["uuid"])
		(nodes[b["parent"]]["children"] if b.get("parent") else outliner).append(node)

	bone_names = {b["name"] for b in geo["bones"]}
	animations = []
	for theirs, a in anims.items():
		short = theirs[len(PREFIX):]
		if short not in RENAME:
			raise SystemExit("no name of ours for " + theirs)
		animations.append(animation(RENAME[short], a, bone_names))

	project = {
		"meta": {"format_version": "4.10", "model_format": "bedrock", "box_uv": False},
		"name": "aether_dragon", "model_identifier": "aether_dragon", "visible_box": [50, 36, 2.3],
		"variable_placeholders": "", "variable_placeholder_buttons": [], "timeline_setups": [], "unhandled_root_fields": {},
		"resolution": {"width": tw, "height": th},
		"elements": elements, "groups": groups, "outliner": outliner,
		"textures": [{"path": "", "name": "aether_dragon.png", "folder": "", "namespace": "", "id": "0", "group": "",
					  "width": tw, "height": th, "uv_width": tw, "uv_height": th, "particle": True, "use_as_default": False,
					  "layers_enabled": False, "sync_to_project": "", "render_mode": "default", "render_sides": "auto",
					  "frame_time": 1, "frame_order_type": "loop", "frame_order": "", "frame_interpolate": False,
					  "visible": True, "internal": True, "saved": True, "uuid": uid("texture"),
					  "source": "data:image/png;base64," + base64.b64encode(skin).decode("ascii")}],
		"animations": animations,
	}
	os.makedirs(os.path.dirname(ART), exist_ok=True)
	with open(ART, "w", encoding="utf-8", newline="\n") as f:
		json.dump(project, f, separators=(",", ":"))
	egg()
	print("aether_dragon:", len(groups), "bones,", len(elements), "cubes,", len(animations), "animations")


if __name__ == "__main__":
	main()
