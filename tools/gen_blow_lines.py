"""Where a monster's blow comes from, read off its own model.

For every GeckoLib monster this lays its attack animations on its model and follows each jaw, claw, fist, horn or
weapon through them, then writes the leading one's root and tip every second tick to
data/<mod>/fight/blow_lines.json. The server guards and clashes against that line (fight/BlowLines.java).

  python tools/gen_blow_lines.py            write the tables
  python tools/gen_blow_lines.py --show X   print one monster's lines
  python tools/gen_blow_lines.py --check    fail if a table is out of date

Lengths are blocks from the monster's feet at its ordinary size: right, up, ahead.
"""
import glob
import json
import math
import os
import re
import sys

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
KINGDOMS = "kingdoms/src/main/resources"
POWERS = "src/main/resources"
STEP = 2  # ticks between two samples
BLOW = re.compile(r"attack|swing|slam|smash|bite|claw|strike|swipe|slash|cleave|sweep|combo|pound|butt|kick|punch|rake|lunge"
                  r"|melee|bash|thrust|blow_|leap|stomp|stamp|peck|bonk|tail|charge|chop|hew|overhead|mace|sword|obliterate|spin"
                  r"|swoop|pounce|counter|decimate|dawnbreaker|reap|fang|embrace|gore|shove|horn|ram|clap|grab|cuts$|whirl$", re.I)
NOT_BLOW = re.compile(r"idle|walk|run$|death|windup|ready|fire(?!_cuts$|_whirl$)|beam|laser|breath|meteor|spell|storm|quake|nova|lances|rain|lightning"
                      r"|call|whirlpool|tidal|jet|missile|shoot|throw|summon|start|stop|end$|loop|charge_|barrage|gravity|eclipse|corona"
                      r"|supernova|solar|collapse|black_hole|lava|spikes|blizzard|gust|recover|vomit", re.I)
# (what a body part is called when it can strike, and what never does)
LIMB = re.compile(r"jaw|mouth|snout|beak|head|horn|tusk|fang|claw|hand|fist|palm|finger|arm|paw|foot|feet|leg|hoof|tail|sword|axe|blade|weapon"
                  r"|club|mace|staff|scythe|hammer|anchor|spear|item|cleaver|bone|bat|tongue|skull|neck|knife|tool|shield|pincer|sting", re.I)
NOT_LIMB = re.compile(r"armor|armour|hair|eye|ear|hat|cape|cloak|robe|skirt|beard|brow|wing|feather|root|body|torso|chest|waist|belly|shoulder(?!.*arm)", re.I)

# (the limb a move is named for; the first that fits, if the model has one)
NAMED = (
    (re.compile(r"bite|gore|butt|horn|ram|peck|fang|chomp|headbutt", re.I), re.compile(r"jaw|mouth|snout|beak|head|horn|tusk|fang|skull|neck", re.I)),
    (re.compile(r"kick|stomp|stamp", re.I), re.compile(r"leg|foot|feet|hoof", re.I)),
    (re.compile(r"tail", re.I), re.compile(r"tail|sting", re.I)),
    (re.compile(r"punch|claw|rake|swipe|slap|clap|grab|pound", re.I), re.compile(r"claw|hand|fist|palm|finger|arm|paw", re.I)),
)
# (no limb reaches further from the feet than this many times the model's own size: a bone hidden by being thrown far off)
WILD = 2.0

# (monster id: its model and its animations, where they aren't named after it, and how much larger its renderer draws it
# where that isn't said beside its name)
OTHER = {
    "troll": ("troll_forest", "troll", None), "zombified_imp": ("imp", "imp", None), "town_golem": ("town_golem_diamond", "town_golem_diamond", None),
    "river_wretch": ("river_drowned", "river_drowned", None), "fog_wisp": ("fog_wight_wisp", "fog_wight_wisp", None),
    "notus_dragon": ("fire_dragon", "fire_dragon", "NOTUS_SCALE"), "boreas_dragon": ("fire_dragon", "fire_dragon", "BOREAS_SCALE"),
    "zephyrus_dragon": ("sylvestria", "sylvestria", "ZEPHYRUS_SCALE"), "aetherion_dragon": ("aetherion", "aetherion", "AETHERION_SCALE"),
    "stegonaut_dragon": ("stegonaut", "stegonaut", "STEGONAUT_SCALE"), "atroxiia_dragon": ("atroxiia", "atroxiia", "ATROXIIA_SCALE"),
    "varasuchus_dragon": ("varasuchus", "varasuchus", "VARASUCHUS_SCALE"), "ignivorus_dragon": ("ignivorus", "ignivorus", "IGNIVORUS_SCALE"),
    "raevyx_dragon": ("raevyx", "raevyx", "RAEVYX_SCALE"),
}
# (a monster whose blows are clips made for something else: the clip, the blow's own name in the code, and how fast it's played)
MOVES = {"zephyrus_dragon": {"eat": ("bite", 2.0), "feather_flare": ("sweep", 1.5), "feather_flare_air": ("sweep_air", 1.5)}}
# (the giants of the aether, one body: Element's keys, and AetherGiant's height over its model's)
GIANTS = ("highfield", "magnetic", "arctic", "irradiated")
OTHER.update({f"{key}_giant": ("aether_giant", "aether_giant", 30.6 / 2.64) for key in GIANTS})
# (a blade that isn't on the model but an item drawn in a bone's hand: the bone, and its tip from the bone's own middle, in pixels)
HELD = {"pyre_keeper": ("weapon", (0.0, 2.0, -29.0))}
GRAVEYARD = {name: ("corrupted_illager", "corrupted_illager", None) for name in ("corrupted_vindicator", "corrupted_pillager", "corrupted_evoker")}


# (models waiting for their creature: nothing by that name is in the game yet, and the game test refuses a line for one)
UNBORN = {"servo_guard"}


def files(root, base):
    found = {}
    for path in glob.glob(f"{HERE}/{root}/assets/{base}/geckolib/models/**/*.geo.json", recursive=True):
        name = os.path.basename(path)[:-9]
        if name not in UNBORN:
            found[name] = path.replace("\\", "/")
    return found


def animations(path):
    if not os.path.isfile(path):
        return {}
    with open(path, encoding="utf8") as f:
        return json.load(f).get("animations", {})


def rot(deg):
    x, y, z = (math.radians(d) for d in deg)
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    # z, then y, then x, as GeckoLib turns a bone
    return ((cz * cy, cz * sy * sx - sz * cx, cz * sy * cx + sz * sx),
            (sz * cy, sz * sy * sx + cz * cx, sz * sy * cx - cz * sx),
            (-sy, cy * sx, cy * cx))


def mul(a, b):
    return tuple(tuple(sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)) for i in range(3))


def app(m, v):
    return tuple(sum(m[i][k] * v[k] for k in range(3)) for i in range(3))


def number(v, t):
    """A keyframe's number, or its Molang worked out {@code t} seconds in where it's plain arithmetic, else 0."""
    if isinstance(v, (int, float)):
        return float(v)
    text = str(v).strip().lower()
    try:
        return float(text)
    except ValueError:
        pass
    text = re.sub(r"(query|q)\.(anim_time|life_time)", repr(t), text)
    text = re.sub(r"math\.sin", "S", text)
    text = re.sub(r"math\.cos", "C", text)
    text = re.sub(r"math\.abs", "A", text)
    if re.search(r"[a-z_]", text):
        return 0.0
    try:
        return float(eval(text, {"__builtins__": {}}, {"S": lambda d: math.sin(math.radians(d)), "C": lambda d: math.cos(math.radians(d)), "A": abs}))
    except Exception:
        return 0.0


def vector(v, t):
    if isinstance(v, dict):
        v = v.get("vector", v.get("post", v.get("pre", [0, 0, 0])))
        if isinstance(v, dict):
            v = v.get("vector", [0, 0, 0])
    if not isinstance(v, list):
        v = [v, v, v]
    return [number(c, t) for c in v]


def sample(channel, t):
    if channel is None:
        return None
    if not isinstance(channel, dict) or "vector" in channel and not any(re.match(r"^[\d.]+$", k) for k in channel):
        return vector(channel, t)
    keys = sorted((float(k), v) for k, v in channel.items() if re.match(r"^[\d.]+$", k))
    if not keys:
        return None
    if t <= keys[0][0]:
        first = keys[0][1]
        return vector(first.get("pre", first) if isinstance(first, dict) else first, t)
    for (t0, a), (t1, b) in zip(keys, keys[1:]):
        if t <= t1:
            f = (t - t0) / (t1 - t0) if t1 > t0 else 1.0
            va = vector(a.get("post", a) if isinstance(a, dict) else a, t)
            vb = vector(b.get("pre", b) if isinstance(b, dict) else b, t)
            return [p + (q - p) * f for p, q in zip(va, vb)]
    return vector(keys[-1][1], t)


class Model:
    def __init__(self, path):
        with open(path, encoding="utf8") as f:
            geometry = json.load(f)["minecraft:geometry"][0]
        self.held = HELD.get(os.path.basename(path)[:-9])
        self.bones = {}
        for bone in geometry.get("bones", []):
            self.bones[bone["name"]] = bone
        self.children = {}
        for name, bone in self.bones.items():
            self.children.setdefault(bone.get("parent"), []).append(name)

    def pivot(self, name):
        p = self.bones[name].get("pivot", [0, 0, 0])
        return (-p[0], p[1], p[2])

    def corners(self, name):
        out = []
        for cube in self.bones[name].get("cubes", []):
            o, s = cube.get("origin", [0, 0, 0]), cube.get("size", [0, 0, 0])
            grid = [(-(o[0] + s[0] * i), o[1] + s[1] * j, o[2] + s[2] * k) for i in (0, 1) for j in (0, 1) for k in (0, 1)]
            if cube.get("rotation"):
                r, p = cube["rotation"], cube.get("pivot", [0, 0, 0])
                p = (-p[0], p[1], p[2])
                m = rot((-r[0], -r[1], r[2]))
                grid = [tuple(a + b for a, b in zip(app(m, tuple(c - q for c, q in zip(corner, p))), p)) for corner in grid]
            out += grid
        return out

    def pose(self, animation, t):
        """Every bone's turn and shift, {@code t} seconds into {@code animation}."""
        placed = {}
        moves = animation.get("bones", {}) if animation else {}

        def place(name):
            if name in placed:
                return placed[name]
            bone = self.bones[name]
            parent = bone.get("parent")
            m, at = place(parent) if parent in self.bones else (((1, 0, 0), (0, 1, 0), (0, 0, 1)), (0.0, 0.0, 0.0))
            r = bone.get("rotation", [0, 0, 0])
            move = moves.get(name, {})
            turn, shift = sample(move.get("rotation"), t), sample(move.get("position"), t)
            turn, shift = turn or [0, 0, 0], shift or [0, 0, 0]
            p = self.pivot(name)
            own = rot((-(r[0] + turn[0]), -(r[1] + turn[1]), r[2] + turn[2]))
            whole = mul(m, own)
            moved = app(m, (p[0] - shift[0], p[1] + shift[1], p[2] + shift[2]))
            back = app(whole, p)
            placed[name] = (whole, tuple(a + b - c for a, b, c in zip(at, moved, back)))
            return placed[name]

        for name in self.bones:
            place(name)
        return placed

    def limbs(self):
        """The parts that can strike: (root bone, tip bone, tip point), the farthest corner of each chain."""
        found = []
        if self.held:
            bone, tip = self.held
            return [(bone, bone, tuple(a + b for a, b in zip(self.pivot(bone), tip)))]
        for name in self.bones:
            if not LIMB.search(name) or NOT_LIMB.search(name) and not re.search(r"arm(?!o)|sword|axe|blade|weapon|jaw", name, re.I):
                continue
            corners = self.corners(name)
            if not corners:
                continue
            # (its root: the topmost bone of the same limb, so an arm goes back to its shoulder)
            root, up = name, self.bones[name].get("parent")
            while up in self.bones and LIMB.search(up) and not NOT_LIMB.search(up):
                root, up = up, self.bones[up].get("parent")
            p = self.pivot(root)
            tip = max(corners, key=lambda c: sum((a - b) ** 2 for a, b in zip(c, p)))
            if math.dist(tip, p) > 1.0:
                found.append((root, name, tip))
        return found


def at(placed, bone, point):
    m, shift = placed[bone]
    v = app(m, point)
    # model pixels to blocks: right, up, ahead (a model faces -z)
    return ((v[0] + shift[0]) / 16.0, (v[1] + shift[1]) / 16.0, -(v[2] + shift[2]) / 16.0)


def size(model):
    """How far from the feet the resting model's farthest corner is (blocks)."""
    placed = model.pose(None, 0.0)
    return max((math.dist(at(placed, bone, c), (0.0, 0.0, 0.0)) for bone in model.bones for c in model.corners(bone)), default=1.0)


def blow(model, animation, name="", pace=1.0):
    """The leading limb every STEP ticks: [right, up, ahead] of its root and of its tip."""
    length = animation.get("animation_length", 0)
    limbs = model.limbs()
    for move, part in NAMED:
        if move.search(name):
            limbs = [limb for limb in limbs if part.search(limb[1])] or limbs
            break
    if not limbs or not length:
        return None
    ticks = min(int(length * 20 / pace), 160)
    paths, far = [], WILD * size(model)
    poses = [model.pose(animation, tick * pace / 20.0) for tick in range(0, ticks + 1, STEP)]
    for root, bone, tip in limbs:
        pivot = model.pivot(root)
        path = [(at(p, root, pivot), at(p, bone, tip)) for p in poses]
        if all(max(math.hypot(*r), math.hypot(*t)) <= far for r, t in path):
            paths.append(path)
    if not paths:
        return None
    lines, best, best_score = [], 0, -1.0
    for i in range(len(poses)):
        def score(path):
            (r, t), before = path[i], path[max(0, i - 1)][1]
            # (coming on and coming down is the blow; an arm going up or back is only the wind-up)
            on, down = t[2] - before[2], before[1] - t[1]
            across = abs(t[0] - before[0])
            blow = 1.5 * max(0.0, on) + 0.8 * max(0.0, down) + 0.6 * across - 0.5 * max(0.0, -down) - 0.8 * max(0.0, -on)
            return blow * (0.3 + max(0.0, t[2])) + 0.01 * max(0.0, t[2])
        path = max(paths, key=score)
        s = score(path)
        lines.append([round(c, 2) for c in path[i][0] + path[max(0, i - 1)][1] + path[i][1]])
        if s > best_score:
            best, best_score = i, s
    return {"at": best * STEP, "lines": lines} if best_score > 0.03 else None


def scales():
    """How large each renderer draws its monster, from the code that says so: beside its model's name, or a constant of its own."""
    found = {}
    for path in glob.glob(f"{HERE}/kingdoms/src/client/java/**/*.java", recursive=True):
        with open(path, encoding="utf8") as f:
            text = f.read()
        constants = {n: float(v) for n, v in re.findall(r"\b([A-Z_]*SCALE) = ([\d.]+)F", text)}
        if path.endswith("DragonsClient.java"):
            found.update(constants)
        for name, scale in re.findall(r'\(\s*(?:c|context),\s*(?:new Model<[^>]*>\()?"(\w+)"\)?,\s*(?:[A-Za-z]\w*\.)?([\d.]+F|[A-Z_]*SCALE)\b', text):
            size = float(scale[:-1]) if scale[0].isdigit() else constants.get(scale)
            if size is None:
                print("no size found for", name, scale, path)
            else:
                found[name] = size
    return found


def table(root, spaces):
    out, scale = {}, scales()
    for space in spaces:
        models = files(root, space)
        base = f"{HERE}/{root}/assets/{space}/geckolib/animations"
        other = OTHER if space == "jaymoskingdoms" else GRAVEYARD if space == "graveyard" else {}
        shared = {model for model, _, _ in other.values()} - set(other) - {"imp"}
        wanted = {name: (name, name, None) for name in models if name not in shared}
        wanted.update(other)
        for name, (model_name, animation_name, drawn) in sorted(wanted.items()):
            # (a player's own forms, and the actor other models are posed by, strike nobody)
            if model_name not in models or name.startswith("zfighter_form") or name == "film_actor":
                continue
            clips = {}
            for path in (f"{base}/entity/{animation_name}.animation.json", f"{base}/entity/saints/{animation_name}.animation.json",
                         f"{base}/{animation_name}/{animation_name}.animation.json"):
                clips.update(animations(path))
            blows = {}
            model = Model(models[model_name])
            moves = MOVES.get(name)
            for clip, animation in clips.items():
                short, pace = clip.split(".")[-1], 1.0
                if moves:
                    if short not in moves:
                        continue
                    short, pace = moves[short]
                elif not BLOW.search(short) or NOT_BLOW.search(short):
                    continue
                line = blow(model, animation, short, pace)
                if line:
                    size = drawn if isinstance(drawn, float) else scale.get(drawn or model_name, 1.0)
                    if size != 1.0:
                        line["lines"] = [[round(c * size, 2) for c in row] for row in line["lines"]]
                    blows[short] = line
            if blows:
                plain = next((b for b in blows if re.search(r"attack|bite|swing|strike", b)), next(iter(blows)))
                out[f"{space}:{name}"] = {"plain": plain, "blows": blows}
    return out


def text(data):
    rows = []
    for name, entry in sorted(data.items()):
        blows = ",\n".join(f'   "{k}": ' + json.dumps(v, separators=(",", ":")) for k, v in entry["blows"].items())
        rows.append(f' "{name}": {{"plain": "{entry["plain"]}", "blows": {{\n{blows}}}}}')
    return "{\n" + ",\n".join(rows) + "\n}\n"


def main():
    stale = False
    for root, spaces, out in ((KINGDOMS, ("jaymoskingdoms", "graveyard"), f"{HERE}/{KINGDOMS}/data/jaymoskingdoms/fight/blow_lines.json"),
                              (POWERS, ("jaymospowers",), f"{HERE}/{POWERS}/data/jaymospowers/fight/blow_lines.json")):
        data = table(root, spaces)
        if "--show" in sys.argv:
            for name, entry in data.items():
                if sys.argv[-1] in name:
                    print(name, json.dumps(entry, indent=None)[:3000])
            continue
        if "--sum" in sys.argv:
            for name, entry in data.items():
                b = entry["blows"][entry["plain"]]
                print(name, entry["plain"], b["at"], b["lines"][b["at"] // STEP], list(entry["blows"]))
            continue
        made = text(data)
        if "--check" in sys.argv:
            old = open(out, encoding="utf8").read() if os.path.isfile(out) else ""
            if old != made:
                print("out of date:", out)
                stale = True
            continue
        os.makedirs(os.path.dirname(out), exist_ok=True)
        with open(out, "w", encoding="utf8", newline="\n") as f:
            f.write(made)
        print(out, len(data), "monsters", len(made) // 1024, "KB")
    sys.exit(1 if stale else 0)


if __name__ == "__main__":
    main()
