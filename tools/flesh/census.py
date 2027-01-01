#!/usr/bin/env python3
"""The census: every body, worn piece, held thing and move the four mods can draw, and the combinations of them.

    python tools/flesh/census.py            write tools/flesh/census.json
    python tools/flesh/census.py --check    say whether census.json is what the source gives now (exit 1 if not)

Everything is read from Java source, resources and (for vanilla bodies) the Minecraft jar. The only lists typed here are
RULES: which enums are moves, which words make a weapon a kind, and so on. What the rules can't settle goes in "unknown".

An id is built from its parts, so it stays the same when other things are added:
    case = <body>__<worn>__<held>__<move>, "none" for bare or empty-handed; no part holds a double underscore.
"""
import collections
import json
import os
import re
import struct
import sys
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
OUT = HERE / "census.json"
MODS = {"powers": "", "kingdoms": "kingdoms/", "kitchen": "kitchen/", "tinkering": "tinkering/"}
HOME_NS = {"powers": "jaymospowers", "kingdoms": "jaymoskingdoms", "kitchen": "jaymoskitchen", "tinkering": "tconstruct"}

# ===== RULES =========================================================================================================
# Enums that list moves, by "Class.Enum" (the class alone when the enum is its own file). "own": a move of the entity the
# enum sits in; otherwise who makes it.
MOVE_ENUMS = {
    "Shadowbox.Move": "player", "Acrobatics.Trick": "player", "GravitasMove": "player", "LodeMove": "player",
    "ChronoRush.Action": "player", "WebExecutions.Move": "player", "Cyclebow.Move": "player", "HeritageKits.Move": "player",
    "DownedFight.Act": "player", "Evade": "player", "GuardStance": "player", "FreefallPose.Style": "player",
    "FreefallPose.Drop": "player", "CrouchPose.Style": "player", "GunState.Pose": "player", "Casting.Gesture": "player",
    "Finishers.Kind": "player", "NanoForm": None, "DownedPose.Kind": "person", "DownedPose.Style": "person",
    "MobExecutions.Move": "person", "NpcClimbPose.Part": "person", "Chats.Emote": "person", "SceneActs.Act": "person",
    "StoryFigure.Act": "person", "BodyMotion.Mood": "person", "Postures.Kind": "person", "PetPoses.Act": "beast",
    "DogTricks.Trick": "beast", "Gait": "beast", "BalanceBody.State": "person",
}
# Enums that look like moves by name and are not: what they are instead.
NOT_MOVES = {
    "a kind of blow or how a kill reads, drawn by other moves": ["Finishers.Strike", "TogetherScenes.Strike", "WebExecutions.Strike", "WeaponKind.Blow", "ExecutionReact.Blow"],
    "the names of clips, counted as the clips themselves": ["BodyClips.Motion", "School"],
    "talk, deeds or training, not a pose": ["Hails.Act", "Persuasion.Move", "Sparks.Act", "Retaking.Act", "Rescue.Act", "LairBeats.Beat", "DialogueCinematic.Beat", "Schools.School"],
    "a mood or a temper, not a pose": ["WebSymbioteMind.Mood", "OrcSightings.Mood", "Duels.Mood"],
    "item or screen state, or a key": ["CyclebowItem.Act", "Enchanting.State", "CodexScreen.State", "PowerPage.State", "SocketAnvil.Action", "ArtKeys.Gesture", "PlayerInteractEvent.Action", "ModifyTagCommand.Action", "TagEntriesCommand.Action"],
    "errands of the mind, drawn with the body's own walk": ["Cafe.State", "Shadowers.State", "FindAWay.Move", "Swing.State"],
    "a sound": ["AnimatedCorruptedIllager.AnimationSound"],
}
MOVE_NAME = re.compile(r"^(Move|Act|Trick|Motion|Gesture|Emote|Stance|GuardStance|Evade|School|Swing|Strike|Drop|Pose|Action|Beat|Posture|Gait|Blow|State|Mood|Anim\w*|\w+(Move|Pose|Act|Anim|Stance|Trick))$")
# Words in a clip or move name that tell which weapon style it is made with.
CLIP_STYLE = [(r"greatsword|great_sword|claymore|odachi", "greatsword"), (r"dagger|knife|kunai", "dagger"), (r"rapier", "rapier"),
    (r"longsword|sword|katana|blade", "sword"), (r"polearm|halberd|glaive|naginata", "polearm"), (r"spear|(?<![a-z])lance|javelin|trident", "spear"),
    (r"staff", "staff"), (r"hammer", "hammer"), (r"(?<![a-z])mace", "mace"), (r"(^|_)axe(?!_kick)", "axe"), (r"crossbow|cyclebow", "crossbow"),
    (r"(^|_)bow_|archer|(?<![a-z])arrow", "bow"), (r"rifle|pistol|(?<![a-z])gun|shotgun|musket", "gun"), (r"shield", "shield"),
    (r"punch|kick|jab|hook|uppercut|elbow|knee|fist|palm|stomp|choke", "empty")]
AIR = re.compile(r"fly|flight|air|aerial|jump|leap|glid|fall|plunge|swim|hover|freefall|soar|dive|rise_|launch|flip|swoop", re.I)
RAISED = {"guard": r"guard|block|ward|parry", "overhead": r"overhead|chop|slam|axe_kick|hammer|plunge|descending", "raise": r"raise|lift|hoist|hold_up|overhead_throw|rise|cheer|flex|praise|pray",
    "hang": r"hang|climb|ledge|cling|swing_from|dangle|vault", "wave": r"wave|point|beckon|salute|snap", "throw": r"throw|hurl|toss|cast|javelin", "uppercut": r"uppercut|rising", "dance": r"dance|spin|flip|trick|tornado|acrobat"}
RAISED_RE = {k: re.compile(v, re.I) for k, v in RAISED.items()}
LONG = 1.3  # blocks past the grip: what sweeps the ground when you sneak
SNEAK = re.compile(r"crouch|sneak", re.I)
# ======================================================================================================================

TOK = re.compile(r'//[^\n]*|/\*.*?\*/|"""(?:\\.|[^\\])*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])*\'', re.S)


def strip(t):
    return TOK.sub(lambda m: " " if m.group()[0] == "/" else m.group(), t)


def balanced(t, i):
    """t[i] opens a bracket: the index after the one that closes it."""
    d, n, k = 0, len(t), i
    while k < n:
        c = t[k]
        if c in "\"'":
            k += 1
            while k < n and t[k] != c:
                k += 2 if t[k] == "\\" else 1
        elif c in "([{":
            d += 1
        elif c in ")]}":
            d -= 1
            if d == 0:
                return k + 1
        k += 1
    return n


def split_args(s, sep=","):
    out, d, a, cur, k, n = [], 0, 0, "", 0, len(s)
    while k < n:
        c = s[k]
        if c in "\"'":
            j = k + 1
            while j < n and s[j] != c:
                j += 2 if s[j] == "\\" else 1
            cur += s[k:j + 1]
            k = j + 1
            continue
        if c in "([{":
            d += 1
        elif c in ")]}":
            d -= 1
        elif c == "<" and re.match(r"<[\w\s,.?<>&\[\]]*>[\s(>:\w]", s[k:k + 200]):
            a += 1
        elif c == ">" and a and s[k - 1] != "-":
            a -= 1
        if c == sep and d == 0 and a == 0:
            out.append(cur.strip())
            cur = ""
        else:
            cur += c
        k += 1
    if cur.strip():
        out.append(cur.strip())
    return out


def enums(s):
    """(name, [(constant, its arguments)], body text) for each enum in stripped source."""
    for m in re.finditer(r"\benum\s+(\w+)[^{;]*\{", s):
        i = m.end() - 1
        body = s[i + 1:balanced(s, i) - 1]
        d = k = 0
        while k < len(body):
            c = body[k]
            if c in "\"'":
                k += 1
                while body[k] != c:
                    k += 2 if body[k] == "\\" else 1
            elif c in "([{":
                d += 1
            elif c in ")]}":
                d -= 1
            elif c == ";" and d == 0:
                break
            k += 1
        got = []
        for one in split_args(body[:k]):
            c = re.match(r"(?:@\w+(?:\([^)]*\))?\s*)*(\w+)\s*", one)
            if c:
                rest = one[c.end():]
                got.append((c.group(1), split_args(rest[1:balanced(rest, 0) - 1]) if rest.startswith("(") else []))
        yield m.group(1), got, body


def part(text):
    """One part of an id: lower case, no double underscore."""
    return re.sub(r"_{2,}", "_", re.sub(r"[^a-z0-9_.\-]+", "-", text.lower())).strip("-_") or "x"


def snake(name):
    """RightArmPose -> right_arm_pose, so a class name stays readable inside an id."""
    return re.sub(r"(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])", "_", name).lower()


def load(path):
    return json.loads(Path(path).read_text(encoding="utf-8-sig"))


class Source:
    def __init__(self):
        self.java, self.res = {}, []
        todo = []
        for mod, at in MODS.items():
            for side in ("main", "client"):
                for top in ("java", "resources", "generated"):
                    base = ROOT / at / "src" / side / top
                    for d, _, names in os.walk(base):
                        rel = Path(d).relative_to(ROOT).as_posix()
                        for n in names:
                            f = rel + "/" + n
                            if n.endswith(".java"):
                                if n not in ("package-info.java", "module-info.java"):
                                    todo.append(f)
                            elif n.endswith((".json", ".bbmodel", ".txt")):
                                self.res.append(f)
        todo.sort()
        self.res.sort()
        # opening files is most of the run: everything that will be read is read here, many at a time
        want = re.compile(r"/tags/entity_type/|/geckolib/|/equipment/|/bbmodels/|/fight/clips/|/player_animations/|/symbiote_models/|/assets/\w+/(geo|items)/|_models/")
        early = [f for f in self.res if want.search(f)]
        self.early = {}
        with ThreadPoolExecutor(48) as pool:
            for f, t in zip(todo, pool.map(lambda f: (ROOT / f).read_text(encoding="utf-8", errors="replace"), todo, chunksize=1)):
                self.java[f] = t
            for f, t in zip(early, pool.map(lambda f: (ROOT / f).read_text(encoding="utf-8-sig"), early)):
                self.early[f] = t
        self._s = {}
        self.by_name = collections.defaultdict(list)
        for f in todo:
            self.by_name[f.rsplit("/", 1)[1][:-5]].append(f)
        # every class, nested ones too: name -> [(file, extends)]
        self.classes = collections.defaultdict(list)
        pat = re.compile(r"\b(?:class|record|enum|interface)\s+(\w+)\s*(<[^{]*?>)?\s*(?:\([^{]*?\)\s*)?(?:extends\s+([\w.]+))?[^{;]*\{")
        for f, t in self.java.items():
            for m in pat.finditer(t):
                self.classes[m.group(1)].append((f, (m.group(3) or "").rsplit(".", 1)[-1]))

    def text(self, f):
        return self.early[f] if f in self.early else (ROOT / f).read_text(encoding="utf-8-sig")

    def s(self, f):
        if f not in self._s:
            self._s[f] = strip(self.java[f])
        return self._s[f]

    def mod(self, f):
        return next((m for m in ("kingdoms", "kitchen", "tinkering") if f.startswith(m + "/")), "powers")

    def find(self, name, near):
        """The file and parent of class `name`, the one closest to file `near` if several."""
        got = self.classes.get(name, [])
        return max(got, key=lambda g: (g[0] == near, "/pw/" not in g[0], len(os.path.commonprefix([g[0], near]))), default=None)


def standby(f):
    """Kitchen's copy of Powers' movement and fight: switched off when Powers is there, as it is in the pack."""
    return f.startswith("kitchen/") and "/pw/" in f


class Vanilla:
    """Names, parents and constants out of the Minecraft jar; the snapshot in census.json when the jar isn't there."""

    def __init__(self, old):
        version = re.search(r"minecraft_version\s*=\s*(\S+)", (ROOT / "gradle.properties").read_text(encoding="utf-8"))
        self.version = version.group(1) if version else "26.3"
        jar = Path.home() / ".gradle/caches/fabric-loom" / self.version / "minecraft-merged.jar"
        self.parents, self.words = {}, {}
        if not jar.exists():
            self.data, self.live = (old or {}).get("vanilla") or {}, False
            self.parents = self.data.get("parents", {})
            self.words = {k: set(v) for k, v in self.data.get("layers", {}).items()}
            return
        self.live = True
        with zipfile.ZipFile(jar) as z:
            names = z.namelist()
            for n in names:
                if n.endswith(".class") and n.startswith(("net/minecraft/world/entity/", "net/minecraft/client/renderer/entity/", "net/minecraft/client/model/")):
                    sup, words, made = self.read(z.read(n))
                    me = n.rsplit("/", 1)[1][:-6].rsplit("$", 1)[-1]
                    self.parents[me] = sup
                    if "/renderer/entity/" in n or n.endswith("/entity/Pose.class"):
                        self.words[me] = words if me == "Pose" else made
            self.data = {
                "bodies": sorted(n.rsplit("/", 1)[1][:-5] for n in names if n.startswith("data/minecraft/loot_table/entities/") and n.count("/") == 4 and n.endswith(".json")),
                "equipment": {n[27:-5]: sorted(json.loads(z.read(n)).get("layers", {})) for n in names if n.startswith("assets/minecraft/equipment/") and n.endswith(".json")},
                "items": sorted(n[23:-5] for n in names if n.startswith("assets/minecraft/items/") and n.endswith(".json")),
                "tags": {t: json.loads(z.read(f"data/minecraft/tags/item/{t}.json"))["values"] for t in ("swords", "axes", "spears", "pickaxes", "shovels", "hoes", "head_armor", "chest_armor", "leg_armor", "foot_armor")},
                "poses": sorted(w for w in self.words.get("Pose", ()) if re.fullmatch(r"[A-Z][A-Z_]{4,}", w) and w not in ("BY_ID", "CODEC", "STREAM_CODEC")),
                # which renderer class a vanilla body is drawn by, as EntityRenderers' own method references pair them
                "renderers": {},
            }
        keep = {"HumanoidArmorLayer", "ItemInHandLayer", "CrossedArmsItemLayer", "SimpleEquipmentLayer", "WingsLayer", "WolfArmorLayer"}
        layers = {}
        for c, w in self.words.items():
            got = sorted(keep & w)
            if got:
                layers[c] = got
        self.words = {k: set(v) for k, v in layers.items()}
        self.data["layers"] = layers
        self.data["parents"] = {k: v for k, v in sorted(self.parents.items()) if re.search("Renderer$|Model$", k) or self.chain_has(k, "Entity")}

    @staticmethod
    def read(b):
        """A class file's parent, its words, and the classes it makes (an <init> it calls)."""
        n, at, utf, cls, names, refs = struct.unpack(">H", b[8:10])[0], 10, {}, {}, {}, []
        i = 1
        while i < n:
            t = b[at]
            if t == 1:
                size = struct.unpack(">H", b[at + 1:at + 3])[0]
                utf[i] = b[at + 3:at + 3 + size].decode("utf-8", "replace")
                at += 3 + size
            elif t == 7:
                cls[i] = struct.unpack(">H", b[at + 1:at + 3])[0]
                at += 3
            elif t in (8, 16, 19, 20):
                at += 3
            elif t == 15:
                at += 4
            elif t in (5, 6):
                at += 9
                i += 1
            else:
                x, y = struct.unpack(">HH", b[at + 1:at + 5])
                if t == 12:
                    names[i] = x
                elif t == 10:
                    refs.append((x, y))
                at += 5
            i += 1
        sup = struct.unpack(">H", b[at + 4:at + 6])[0]
        return (utf[cls[sup]].rsplit("/", 1)[-1].rsplit("$", 1)[-1] if sup else ""), set(utf.values()), {utf[cls[c]].rsplit("/", 1)[-1] for c, nt in refs if utf[names[nt]] == "<init>"}

    def chain_has(self, c, want):
        seen = 0
        while c and seen < 30:
            if c == want:
                return True
            c, seen = self.parents.get(c), seen + 1
        return False


class Census:
    def __init__(self):
        old = load(OUT) if OUT.exists() else None
        self.src = Source()
        self.van = Vanilla(old)
        self.unknown = []
        self.bodies, self.worn, self.groups, self.moves = {}, {}, {}, {}
        self.lang, self.users = set(), collections.defaultdict(set)
        for f in self.src.res:
            if f.endswith("/lang/en_us.json") or "/lang/parts/" in f:
                self.lang |= {k[7:] for k in load(ROOT / f) if re.fullmatch(r"entity\.\w+\.[\w/]+", k)}
        self.js = {}
        self.item_ids = {f"{m.group(1)}:{m.group(2)}" for f in self.src.res if (m := re.search(r"/assets/(\w+)/items/(.+)\.json$", f))}

    def dunno(self, kind, what, why):
        one = {"kind": kind, "what": what, "why": why}
        if one not in self.unknown:
            self.unknown.append(one)

    def chain(self, name, near):
        """`name` and its parents, through our source and into vanilla."""
        out, game = [], False
        while name and name not in out and len(out) < 40:
            out.append(name)
            got = None if game else self.src.find(name, near)
            if got and name in self.van.parents and (not got[0].endswith("/" + name + ".java") or re.search(r"import net\.minecraft\.[\w.]+\." + name + ";", self.src.java.get(near, ""))):
                got = None
            if got:
                near, name = got
            else:
                game, name = True, self.van.parents.get(name, "")
        return out

    # ----- entity types ------------------------------------------------------------------------------------------------
    def method(self, s, at):
        """(name, [(type, parameter)], body start, body end) of the method or constructor around index `at`."""
        best = None
        for m in re.finditer(r"(?<![.\w])(\w+)\s*\(([^(){};]*(?:\([^()]*\)[^(){};]*)*)\)\s*(?:throws [\w., ]+)?\{", s[:at]):
            if m.group(1) in ("if", "for", "while", "switch", "catch", "synchronized", "try"):
                continue
            end = balanced(s, m.end() - 1)
            if end > at:
                best = m.group(1), [tuple(p.rsplit(None, 1)) for p in split_args(m.group(2)) if " " in p], m.end(), end
        return best

    def enum_values(self, name, field, near):
        """[(constant, value of `field`)] of enum `name`."""
        short = name.rsplit(".", 1)[-1]
        files = [g[0] for g in self.src.classes.get(short, [])]
        if "." in name:
            files = [f for f in files if f.endswith("/" + name.split(".")[-2] + ".java")] or files
        files.sort(key=lambda f: (f != near, standby(f) != standby(near), -len(os.path.commonprefix([f, near]))))
        for f in files:
            for n, consts, body in enums(self.src.s(f)):
                if n != short:
                    continue
                lower = [(c, c.lower()) for c, _ in consts]
                got = re.search(r"\b" + re.escape(field.rstrip("()")) + r"\s*\(\s*\)\s*\{\s*return\s+([^;]+);", body) if field.endswith(")") else None
                if got:
                    field = got.group(1).strip()
                    if "toLowerCase" in field:
                        return lower
                field = field.replace("this.", "")
                if re.search(r"\b" + re.escape(field) + r"\s*=\s*(?:this\.)?name\(\)\s*\.toLowerCase", body):
                    return lower
                ctors = [split_args(c.group(1)) for c in re.finditer(r"(?<![.\w])" + short + r"\s*\(([^)]*)\)\s*\{", body) if re.search(r"this\." + re.escape(field) + r"\s*=", body[c.end():balanced(body, c.end() - 1)])]
                src = re.search(r"this\." + re.escape(field) + r"\s*=\s*([^;]+);", body)
                bits = split_args(src.group(1), "+") if src else []
                out = []
                for c, args in consts:
                    val = None
                    for ps in ctors:
                        names, made = [p.split()[-1] for p in ps], ""
                        for b in bits if len(args) >= len(ps) else ():
                            b = b.replace("this.", "")
                            one = args[names.index(b)] if b in names else c.lower() if b.startswith("name()") else b
                            made = made + one.strip('"') if made is not None and (one.startswith('"') or one == c.lower()) else None
                        val = val or made or None
                    if val is None:
                        val = next((a[1:-1] for a in args if re.fullmatch(r'"[a-z][a-z0-9_]*"', a)), None)
                    out.append((c, val or c.lower()))
                return out
        return None

    def value(self, f, s, expr, at, depth=0):
        """What string `expr` at index `at` can be: [(value, constant it is stored in or None, enum it came from or None)], or None."""
        expr = expr.strip()
        if depth > 6:
            return None
        if re.fullmatch(r'"[^"]*"', expr):
            return [(expr[1:-1], None, None)]
        bits = split_args(expr, "+")
        if len(bits) > 1:
            out = [("", None, None)]
            for b in bits:
                v = self.value(f, s, b, at, depth + 1)
                if v is None:
                    return None
                out = [(x[0] + y[0], x[1] or y[1], x[2] or y[2]) for x in out for y in v]
            return out
        here = self.method(s, at)
        body = s[here[2]:at] if here else s[:at]
        m = re.fullmatch(r"(\w+)\.(\w+(?:\(\))?)", expr)
        if m:
            kind = None
            for g in re.finditer(r"\b([A-Z][\w.]*)\s+" + m.group(1) + r"\s*[:=,)]", body):
                kind = g.group(1)
            if kind is None and here:
                kind = next((t for t, n in here[1] if n == m.group(1)), None)
            vals = self.enum_values(kind.split("<")[0], m.group(2), f) if kind else None
            return [(v, None, kind.rsplit(".", 1)[-1]) for _, v in vals] if vals else None
        if re.fullmatch(r"\w+", expr):
            g = list(re.finditer(r"\bString\s+" + expr + r"\s*=\s*([^;]+);", body))
            if g:
                return self.value(f, s, g[-1].group(1), at, depth + 1)
            g = re.search(r"\bString\s+[^;]*\b" + expr + r'\s*=\s*("[^"]*")', s)
            if g:
                return self.value(f, s, g.group(1), at, depth + 1)
            if here and any(n == expr for _, n in here[1]):
                i = [n for _, n in here[1]].index(expr)
                out = []
                for c in re.finditer(r"(?<![\w])" + here[0] + r"\s*(?:<[^()]*>)?\(", s):
                    end = balanced(s, c.end() - 1)
                    if re.match(r"\s*(?:throws [\w., ]+)?\{", s[end:end + 60]):
                        continue
                    args = split_args(s[c.end():end - 1])
                    if len(args) != len(here[1]):
                        continue
                    v = self.value(f, s, args[i], c.start(), depth + 1)
                    if v is None:
                        return None
                    k = re.search(r"([A-Za-z_]\w*)\s*=\s*(?:\([^()]*\)\s*)?$", s[max(0, c.start() - 80):c.start()])
                    out += [(x[0], x[1] or (k and k.group(1)), x[2]) for x in v]
                return out or None
            return None
        m = re.fullmatch(r"(\w+)\((\w*)\)", expr)
        if m:
            g = re.search(r"\bString\s+" + m.group(1) + r"\s*\(([^)]*)\)\s*\{", s)
            if g:
                end = balanced(s, g.end() - 1)
                cases = re.findall(r'case\s+[\w, ]+->\s*"(\w+)"', s[g.end():end])
                if cases:
                    kind = g.group(1).split()[0] if g.group(1).split() else None
                    return [(c, None, kind) for c in cases]
                r = re.findall(r"return\s+([^;]+);", s[g.end():end])
                if len(r) == 1:
                    return self.value(f, s, r[0], end - 2, depth + 1)
        return None

    def namespace(self, f, near):
        m = re.search(r"\b([A-Z]\w*)\.(?:id|getResource|resource|key)\(", near)
        if m:
            got = self.src.find(m.group(1), f)
            if got:
                t = self.src.java[got[0]]
                g = re.search(r'\b(?:MOD_?ID|NAMESPACE|NS|ID)\s*=\s*"(\w+)"', t) or re.search(r'fromNamespaceAndPath\("(\w+)"', t)
                if g:
                    return g.group(1)
        m = re.search(r'fromNamespaceAndPath\("(\w+)"', near)
        if m:
            return m.group(1)
        return "graveyard" if "/graveyard/" in f else HOME_NS[self.src.mod(f)]

    def entity_types(self):
        types, sites = {}, 0
        pat = re.compile(r"EntityType\s*\.\s*Builder\s*\.\s*(?:<[^;{]*?>\s*)?(?:of|createNothing)\s*\(")
        for f, t in self.src.java.items():
            if "EntityType" not in t or "Builder" not in t:
                continue
            s = self.src.s(f)
            for m in pat.finditer(s):
                sites += 1
                here = self.method(s, m.start())
                lo = here[2] if here else 0
                hi = here[3] if here else len(s)
                a = max(s.rfind(";", 0, m.start()), s.rfind("{", 0, m.start()), s.rfind("}", 0, m.start()))
                stmt = s[a + 1:m.start()]
                ctor = s[m.end():balanced(s, m.end() - 1) - 1]
                expr, near = None, stmt
                call = re.search(r"\w+\s*\(\s*((?:\"[^\"]*\"|[\w.()]+)(?:\s*\+\s*(?:\"[^\"]*\"|[\w.()]+))*)\s*,\s*(?:\(\)\s*->\s*)?$", stmt)
                if call and not re.search(r"ENTITY_TYPE|^\w*[kK]ey$|^joint$", call.group(1)) and not re.search(r"ENTITY_TYPE\s*,\s*" + re.escape(call.group(1)), stmt):
                    expr = call.group(1)
                if expr is None or (re.fullmatch(r"\w+", expr) and self.value(f, s, expr, m.start()) is None):
                    keys = [k for k in re.finditer(r"ResourceKey\s*\.\s*create\(", s) if lo <= k.start() < hi or not here]
                    keys = [(k, s[k.end():balanced(s, k.end() - 1) - 1]) for k in keys]
                    keys = [(k, b) for k, b in keys if "ENTITY_TYPE" in b]
                    named = [(k, b) for k, b in keys if (v := re.search(r"(\w+)\s*=\s*(?:[\w.]+\.)?$", s[max(0, k.start() - 120):k.start()])) and re.search(r"\b" + v.group(1) + r"\b", s[a + 1:m.start()] + s[m.start():s.find(";", m.start())])]
                    before = [x for x in (named or keys) if x[0].start() < m.start()] or named or keys
                    if before:
                        near = before[-1][1]
                        g = re.search(r"(?:\bid|getResource|fromNamespaceAndPath)\((.*)\)\s*$", near, re.S)
                        expr = split_args(g.group(1))[-1] if g else None
                vals = self.value(f, s, expr, m.start()) if expr else None
                if vals is None:
                    lit = re.findall(r'"([a-z0-9_/]+)"', stmt)
                    vals = [(lit[0], None, None)] if lit else None
                line = s.count("\n", 0, m.start()) + 1
                if vals is None:
                    self.dunno("body", f"{f}: an entity type", "its id is worked out when the game starts: " + " ".join(stmt.split())[-90:])
                    continue
                const = re.search(r"(?:^|\s)(\w+)\s*=\s*", stmt.strip())
                ns = self.namespace(f, near if near is not stmt else stmt)
                size = re.search(r"\.sized\(\s*([\d.]+)[Ff]?\s*,\s*([\d.]+)[Ff]?\s*\)", s[m.start():s.find(";", m.start())])
                owner = f.rsplit("/", 1)[1][:-5]
                made = re.search(r"([A-Z]\w*)(?:\.\w+)*::|new\s+([A-Z]\w*)", ctor)
                # conditional loops (breeds another mod has): an id with no name in the lang file, when its brothers have one
                eggs = lambda v: f"{ns}:{v}_spawn_egg" in self.item_ids
                known = [v for v in vals if f"{ns}.{v[0]}" in self.lang or eggs(v[0])]
                for v, c, en in vals:
                    if len(vals) > 1 and known and f"{ns}.{v}" not in self.lang and not eggs(v) and en:
                        self.dunno("body", f"{ns}:{v}", f"one of {en}'s, with no name in the lang file and no spawn egg, which its brothers have: registered only on a condition in {owner}")
                        continue
                    me = types.setdefault(f"{ns}:{v}", {"files": [], "consts": set(), "enum": en, "cls": None, "many": len(vals) > 1, "cat": "MISC" if "MobCategory.MISC" in ctor else ""})
                    me["files"].append(f)
                    me["line"] = line
                    cc = c or (const and const.group(1))
                    if cc:
                        me["consts"].add((owner, cc))
                        g = re.search(r"EntityType<\s*([\w.]+)\s*(?:<[^>]*>)?\s*>+\s+(?:\w+\s*,\s*)*" + cc + r"\b", s)
                        if g and g.group(1)[0].isupper() and len(g.group(1)) > 1:
                            me["cls"] = g.group(1).rsplit(".", 1)[-1]
                    if not me["cls"] and made:
                        me["cls"] = (made.group(1) or made.group(2))
                    if not me["cls"]:
                        g = re.search(r"EntityType<\s*([A-Z]\w+)", stmt)
                        me["cls"] = g.group(1) if g else None
                    if size:
                        me["size"] = [float(size.group(1)), float(size.group(2))]
        self.types, self.type_sites = types, sites

    # ----- who draws them -----------------------------------------------------------------------------------------------
    def drawn_class(self, f, s, arg, depth=0):
        g = re.search(r"\bnew\s+([\w.]+)", arg) or re.search(r"([\w.]+)\s*(?:<[^()]*>)?::\w+", arg)
        if g:
            return g.group(1).rsplit(".", 1)[-1]
        g = re.search(r"(?:->\s*)([\w.]+)\(", arg)
        if g and depth < 3:
            b = re.search(r"\b" + g.group(1).rsplit(".", 1)[-1] + r"\s*\([^)]*\)\s*\{", s)
            if b:
                return self.drawn_class(f, s, s[b.end():balanced(s, b.end() - 1)], depth + 1)
        return None

    def renderers(self):
        pat = re.compile(r"(?:\bEntityRenderers|\bEntityRendererRegistry|\bClientRegistryHelper|(?<![\w.])REG)\s*\.?\s*(?:INSTANCE\s*\.)?\s*(?:accept|register(?:EntityRenderer)?)?\s*\(")
        by_const = collections.defaultdict(set)
        for i, t in self.types.items():
            for o, c in t["consts"]:
                by_const[c].add((o, i))
        draws, self.reg_sites, self.replaced = collections.defaultdict(set), 0, {}

        def take(f, tok):
            """Types a constant reference names."""
            bits = tok.split(".")
            if len(bits) > 1 and bits[-2] in ("EntityTypes", "EntityType"):
                return ["minecraft:" + bits[-1].lower()]
            got = by_const.get(bits[-1], set())
            if len(bits) > 1:
                return [i for o, i in got if o == bits[-2]]
            own = [i for o, i in got if o == f.rsplit("/", 1)[1][:-5]]
            return own or ([i for _, i in got] if len(got) == 1 else [i for o, i in got if re.search(r"import static [\w.]*\b" + o + r"\.", self.src.java[f])])

        for f, t in self.src.java.items():
            if not re.search(r"EntityRenderers|EntityRendererRegistry|registerEntityRenderer", t) or "BlockEntityRendererRegistry.java" in f:
                continue
            s = self.src.s(f)
            for m in pat.finditer(s):
                args = split_args(s[m.end():balanced(s, m.end() - 1) - 1])
                if len(args) < 2 or re.match(r"(final )?[\w.<>? ]+\s\w+$", args[0]):
                    continue
                self.reg_sites += 1
                a0 = re.sub(r"^\((?:[^()]|\([^()]*\))*\)\s*", "", args[0]).strip()
                cls = self.drawn_class(f, s, args[1])
                got = []
                bare = re.sub(r"\.get\(\)$", "", a0)
                here = self.method(s, m.start())
                body = s[here[2]:here[3]] if here else s
                if re.fullmatch(r"[\w.]+", bare):
                    got = take(f, bare)
                if not got and (g := re.match(r"([\w.]+?)\.(\w+)(?:\.get)?\((\w*)\)$", a0)):
                    owner = g.group(1).rsplit(".", 1)[-1]
                    mine = [i for i, t2 in self.types.items() if any(x.endswith("/" + owner + ".java") for x in t2["files"])]
                    got = [i for i in mine if self.types[i]["many"]]
                    if not g.group(3):
                        low = g.group(2).lower()
                        got = [i for i in mine if i.endswith(low)] or got
                        kind = re.search(r"\b([A-Z][\w.]*)\s+" + re.escape(owner) + r"\s*[:,)=]", s[:m.end()])
                        if kind:
                            got = [i for i, t2 in self.types.items() if t2["enum"] == kind.group(1).rsplit(".", 1)[-1]]
                if not got:  # a helper's parameter or a loop's variable: the constants its callers or its loop name
                    texts, loops = [body], []
                    if here:
                        for c in re.finditer(r"(?<![\w.])" + here[0] + r"\s*\(", s):
                            loop = s.rfind("for (", max(0, c.start() - 300), c.start())
                            texts.append(s[c.start():balanced(s, c.end() - 1)])
                            if loop >= 0:
                                loops.append(s[loop:balanced(s, loop + 4)])
                    pool = []
                    if re.fullmatch(r"\w+", bare) and here and bare in [n for _, n in here[1]]:
                        at = [n for _, n in here[1]].index(bare)
                        for x in texts[1:]:
                            aa = split_args(x[x.find("(") + 1:-1])
                            if len(aa) == len(here[1]):
                                for i in take(f, re.sub(r"\.get\(\)$", "", aa[at])):
                                    draws[i].add((self.drawn_class(f, s, x) if cls is None or cls == "model" else cls, f))
                                    got.append(None)
                        if got:
                            continue
                    for x in texts + loops:
                        for o, c in re.findall(r"\b([A-Z]\w*)\.([A-Z][A-Z0-9_]+)\b", x):
                            pool += [i for oo, i in by_const.get(c, ()) if oo == o]
                        for o in re.findall(r"\b([A-Z]\w*)\.\w+\b", x):
                            pool += [i for i, t2 in self.types.items() if t2["many"] and any(y.endswith("/" + o + ".java") for y in t2["files"])]
                    got = sorted(set(pool))
                if not got:
                    if "ClientRegistryHelper.java" in f:
                        continue
                    self.dunno("drawing", f"{f}: renderer for {' '.join(args[0].split())[:80]}", "which entity type it draws is settled when the game starts")
                for i in got:
                    if i:
                        draws[i].add((cls, f))
        self.draws, self.by_const = draws, by_const

    def model_kind(self, cls, f):
        chain = self.chain(cls, f) if cls else []
        got = self.src.find(cls, f) if cls else None
        text = self.src.java[got[0]] if got else ""
        if "NoopRenderer" in chain:
            return "nothing drawn", chain
        if any(c.startswith("Geo") or "GeckoLib" in c for c in chain) or re.search(r"\bGeo\w*Renderer\b", text):
            return "GeckoLib", chain
        if any(c.startswith("Bb") for c in chain) or re.search(r"\bBb(Model|Mob|Body)\w*\b", text):
            return "BbModel", chain
        if any(c in ("ThrownItemRenderer", "ItemEntityRenderer") for c in chain) or re.search(r"\bItemStackRenderState\b", text) and "LivingEntityRenderer" not in chain:
            return "item model", chain
        if "LivingEntityRenderer" in chain or re.search(r"bakeLayer|ModelPart|EntityModel", text) or (cls in self.van.parents and cls not in ("EntityRenderer",)):
            return "ModelPart", chain
        return "other", chain

    def json(self, f):
        if f not in self.js:
            try:
                self.js[f] = json.loads(self.src.text(f))
            except ValueError as e:
                self.dunno("data", f, f"not readable as JSON: {e}")
                self.js[f] = {}
        return self.js[f]

    def tag(self, name, kind="entity_type", seen=()):
        ns, path = name.split(":")
        out = set()
        for f in self.src.res:
            if f.endswith(f"/data/{ns}/tags/{kind}/{path}.json"):
                for v in self.json(f).get("values", []):
                    v = v["id"] if isinstance(v, dict) else v
                    if v.startswith("#"):
                        out |= self.tag(v[1:], kind, seen + (name,)) if v[1:] not in seen + (name,) else set()
                    else:
                        out.add(v if ":" in v else "minecraft:" + v)
        if kind == "item" and ns == "minecraft":
            for v in self.van.data.get("tags", {}).get(path, []):
                out |= self.tag(v[1:], kind, seen + (name,)) if v.startswith("#") else {v}
        return out

    @staticmethod
    def bone_shape(names):
        """person: two legs and arms; beast: legs in front and behind, or four and no arms. None when the names don't say."""
        legs, arms = set(), False
        for n in names:
            if re.search(r"armou?r|boot", n or "", re.I):
                continue
            w = re.sub(r"(?<=[a-z0-9])(?=[A-Z])", "_", n or "").lower()
            w = re.sub(r"(left|right|front|hind|back|rear|fore|upper|lower)(?=[a-z])", r"\1_", re.sub(r"(?<=[a-z])(leg|thigh|arm)(?=s?(_|\d|$))", r"_\1", w))
            bits = [x for x in re.split(r"[_\W]+", w) if x]
            if any(re.fullmatch(r"arms?\d*", x) for x in bits):
                arms = True
            if not any(re.fullmatch(r"(leg|thigh)s?\d*[lr]?\d*", x) for x in bits):
                continue
            end = next((e for e in bits if re.fullmatch(r"[fbhr][lr]|[lr][fbh]", e)), "")
            fore = "f" if {"front", "fore", "f"} & set(bits) or "f" in end else "h" if {"hind", "back", "rear", "h", "b"} & set(bits) or end else ""
            side = "l" if {"left", "lft", "l"} & set(bits) or "l" in end else "r" if {"right", "rgt", "rt", "r"} & set(bits) or "r" in end else re.sub(r"\D", "", w)
            legs.add((fore, side))
        if "h" in {a for a, _ in legs} or len(legs) >= 4 and not arms:
            return "beast"
        return "person" if 2 <= len(legs) <= 4 and arms else None

    def class_text(self, c, f):
        """The source of class `c` in file `f`, without its neighbours in the same file."""
        t = self.src.java[f]
        m = re.search(r"\b(?:class|record)\s+" + c + r"\b[^{;]*\{", t)
        return t[m.start():balanced(strip(t[m.start():]), m.end() - m.start() - 1) + m.start()] if m else t

    def part_names(self, cls, near, first=()):
        """Part names of the ModelPart models a renderer of ours names, and the shape of a vanilla model it uses or builds on."""
        out, base, seen = [], None, set()

        def known(up):
            return "person" if {"HumanoidModel", "IllagerModel", "VillagerModel"} & set(up) else "beast" if {"QuadrupedModel", "AbstractEquineModel", "WolfModel", "FelineModel"} & set(up) else None
        if self.layer_made is None:  # X.LAYER, YGeometry::createBodyLayer
            self.layer_made = {a: b for f, t in self.src.java.items() if "/client/" in f and not standby(f) for a, b in re.findall(r"(\w+)\.LAYER\s*,\s*(?:[a-z]\w*\.)*([A-Z]\w*)::", t)}
        for c in self.chain(cls, near):
            got = self.src.find(c, near)
            if not got or c in self.van.parents:
                break
            text = self.class_text(c, got[0])
            made = [self.layer_made[x or c] for x in re.findall(r"(?:\b(\w+)\.)?\bLAYER\b", text) if (x or c) in self.layer_made]
            for g in map(lambda m: self.src.find(m, got[0]), made):
                if g:
                    out += re.findall(r'addOrReplaceChild\(\s*"(\w+)"', self.src.java[g[0]])
            if self.bone_shape(out):
                return out, base
            for m in list(first) + [c] + sorted(set(re.findall(r"\b([A-Z]\w*(?:Model|Body|Figure|Shape|Base))\b", self.class_text(c, got[0])))):
                if m in seen:
                    continue
                seen.add(m)
                own = self.src.find(m, got[0])
                if m in self.van.parents:
                    base = base or known(self.chain(m, got[0]))
                elif own and "/client/" in own[0]:
                    up = self.chain(m, own[0])
                    base = known(up) or base
                    for u in up:
                        g = self.src.find(u, own[0])
                        if g and u not in self.van.parents and "/client/" in g[0]:
                            out += re.findall(r'(?:addOrReplaceChild|getChild|\bpart|\bchild|\bbone)\(\s*(?:\w+,\s*)?"(\w+)"', self.class_text(u, g[0]))
                if first and m == first[-1] and (self.bone_shape(out) or base):
                    return out, base
        return out, base

    def living(self, cls, f):
        chain = self.chain(cls, f) if cls else []
        return "LivingEntity" in chain

    def make_bodies(self):
        self.entity_types()
        self.renderers()
        rig = {k: self.tag("jaymoskitchen:ragdoll_" + k) for k in ("humanoid", "quadruped", "chain", "box")}
        measured = {}
        for f in self.src.res:
            if f.endswith("/measured_rigs.txt"):
                for line in (ROOT / f).read_text(encoding="utf-8").splitlines():
                    if line.strip() and not line.startswith("#"):
                        b = [x.strip() for x in line.split("|")]
                        measured[b[0]] = b[3]
        geo = {f.rsplit("/", 1)[1][:-9]: f for f in self.src.res if f.endswith(".geo.json") and "/block/" not in f and "/item/" not in f}
        shaped = {f.rsplit("/", 1)[1][:-5]: f for f in self.src.res if re.search(r"/(creature|deep|buster)_models/\w+\.json$", f)}
        self.shaped = shaped
        bbm = {f.split("/bbmodels/")[1][:-5]: f for f in self.src.res if "/bbmodels/" in f and f.endswith(".json")}
        self.geo, self.bbm = geo, bbm
        self.tie_stems()
        for i, t in sorted(self.types.items()):
            ns, path = i.split(":")
            f = t["files"][0]
            if all(standby(x) for x in t["files"]):
                continue
            drawn = sorted((c or "?", x) for c, x in self.draws.get(i, ()) if not standby(x))
            live = self.living(t["cls"], f)
            if not drawn:
                self.dunno("body", i, f"registered in {f} but no renderer registration names it" + (" (a living body)" if live else ""))
                kind, chain, cls = "unknown", [], None
            else:
                cls, at = drawn[0]
                kind, chain = self.model_kind(None if cls == "?" else cls, at)
                if cls == "?":
                    self.dunno("drawing", i, f"its renderer is made by code that could not be followed in {at}")
            name = next((n for n, ids in sorted(self.tied.items()) if i in ids and (n in geo or n in bbm)), None)
            name = name or next((n for n in (path, path.split("/")[-1]) if n in geo or n in bbm), None)
            if not name and cls and cls != "?":
                r = self.src.find(cls, drawn[0][1])  # the renderer's own file first, then where it is registered
                lits = re.findall(r'"([\w/]+)"', " ".join(self.src.s(x) for x in dict.fromkeys([r[0], drawn[0][1]]))) if r else []
                name = next((n for n in lits if (n in geo or n in bbm) and (n in path or path in n)), None)
                name = name or (next((n for n in re.findall(r'"([\w/]+)"', self.src.s(r[0]) if r else "") if n in geo), None) or next((n for n in sorted(geo) if n.startswith(path + "_")), None) if kind == "GeckoLib" else None)
            body = self.body(i, ns + "." + path, t.get("size"), kind, chain, live, rig, measured, name, t["cls"], f, drawn[0][1] if drawn else None)
            body["drawn_by"] = cls if cls and cls != "?" else None
            body["entity_class"] = t["cls"]
            body["registered"] = f"{f}:{t['line']}"
            if len(drawn) > 1:
                body["also_drawn_by"] = sorted({c for c, _ in drawn[1:] if c != cls})
        for v in self.van.data.get("bodies", []):
            i = "minecraft:" + v
            if v == "player":
                continue
            cls = "".join(w.capitalize() for w in v.split("_")) + "Renderer"
            ours = sorted((c or "?", x) for c, x in self.draws.get(i, ()))
            at = "src/"
            if ours:
                cls, at = ours[0]
            elif cls not in self.van.parents:
                w = [x.capitalize() for x in v.split("_")]
                tries = [*("".join(w[:n]) for n in range(len(w), 0, -1)), *("".join(w[n:]) for n in range(1, len(w)))]
                cls = next((x + e for x in tries for e in ("Renderer", "MobRenderer", "BossRenderer") if x + e in self.van.parents), None)
                cls = "AvatarRenderer" if v == "mannequin" else "UndeadHorseRenderer" if v in ("zombie_horse", "skeleton_horse") else "DonkeyRenderer" if v == "mule" else cls
            kind, chain = self.model_kind(cls, at) if cls else ("ModelPart", [])
            b = self.body(i, "minecraft." + v, None, "ModelPart" if kind == "other" else kind, chain, True, rig, measured, None, None, at)
            b["drawn_by"] = cls
            b["changed_by_pack"] = "its renderer is ours" if ours else "the pack's limp, ragdoll and wound mixins on LivingEntityRenderer move it"
            if not cls:
                b["drawn_by_note"] = "vanilla renderer shared with another body"
        for i, d in sorted(self.draws.items()):
            if i.startswith("minecraft:") and "minecraft." + i[10:] not in self.bodies:
                cls, at = sorted((c or "?", x) for c, x in d)[0]
                b = self.body(i, "minecraft." + i[10:], None, self.model_kind(cls, at)[0], [], False, rig, measured, None, None, at)
                b["drawn_by"], b["changed_by_pack"] = cls, "its renderer is ours"
        self.egg_looks()
        self.player_forms()
        blank = [k for k, b in self.bodies.items() if b["living"] and b["shape"] == "other" and b["shape_from"] in ("nothing to tell by", "no arms and legs, nor four legs, by name")]
        self.dunno("body", f"{len(blank)} living bodies of shape \"other\": " + ", ".join(blank), "no tag, measured rig, vanilla model or telling part names: flyers, swimmers, blobs and crawlers mostly, but a two- or four-legged one whose parts have other names may be among them, and then the shared person or beast moves are missing for it")
        # tags and mixins also name bodies of mods outside this repository
        seen = set()
        for f in self.src.res:
            if "/tags/entity_type/" in f:
                for v in self.json(f).get("values", []):
                    v = (v["id"] if isinstance(v, dict) else v).lstrip("#")
                    if ":" in v and v.split(":")[0] not in {"minecraft", "c", "fabric", "neoforge", "forge", *(x.split(":")[0] for x in self.types)}:
                        seen.add(v)
        for ns, n in sorted(collections.Counter(v.split(":")[0] for v in seen).items()):
            self.dunno("body", f"{ns}: " + ", ".join(sorted(v.split(":")[1] for v in seen if v.split(":")[0] == ns)), f"{n} named in our tags but belonging to another mod: its model is not in this repository")

    def egg_looks(self):
        """A spawn egg with no entity type of its own is a vanilla mob in a look of ours (Cavegrown skeletons, Gravebound zombies)."""
        idle = []
        makers = {j: t for j, t in self.src.java.items() if '+ "_spawn_egg"' in t and not standby(j)}
        for f in self.src.res:
            m = re.search(r"/assets/(\w+)/items/(\w+)_spawn_egg\.json$", f)
            if not m or part(f"{m.group(1)}.{m.group(2)}") in self.bodies or m.group(1) not in HOME_NS.values() and m.group(1) != "graveyard":
                continue
            ns, n = m.groups()
            at = [j for j, t in makers.items() if re.search(r"\b" + n.split("_")[-1].upper() + r"\b|\b" + n.upper() + r"\b", t)]
            base = [x for j in at for x in re.findall(r"EntityTypes\.([A-Z_]+)\.create\(", self.src.s(j))]
            old = self.bodies.get("minecraft." + base[0].lower()) if base else None
            if old:
                self.bodies[part(f"{ns}.{n}")] = {**old, "id": f"{ns}:{n}", "look_of": "minecraft:" + base[0].lower(), "registered": at[0], "changed_by_pack": "a look of ours hung on the vanilla body"}
            elif f"{ns}:{n}" in self.types and all(standby(x) for x in self.types[f"{ns}:{n}"]["files"]) or ns == "jaymoskitchen":
                idle.append(n)
            else:
                self.dunno("body", f"{ns}:{n}", f"has a spawn egg ({f}) but no entity type or look of that name was found")
        if idle:
            self.dunno("body", "jaymoskitchen: " + ", ".join(sorted(idle)), f"{len(idle)} spawn eggs of Kitchen's own copy of the fish, which is off while Powers is in the pack (as it always is in this one): not counted as bodies")

    def tie_stems(self):
        """Names of models and animation files written in the same statement as an entity type: stem -> entity ids."""
        stems = set(self.geo) | set(self.bbm) | {f.rsplit("/", 1)[1].split(".animation")[0] for f in self.src.res if ".animation" in f}
        # a model or species kept in a constant: SaintsArt.SYLVESTRIA = new Species("sylvestria", ...)
        kept = {}
        for f, t in self.src.java.items():
            for m in re.finditer(r'\bstatic final \w+ ([A-Z][A-Z0-9_]+)\s*=\s*new \w+\(\s*"(\w+)"([^;]*);', t):
                for n in [m.group(2), *re.findall(r'"(\w+)"', m.group(3))]:
                    if n in stems:
                        kept.setdefault((f.rsplit("/", 1)[1][:-5], m.group(1)), set()).add(n)
        self.models_of, self.layer_made = collections.defaultdict(set), None
        self.tied, self.said = collections.defaultdict(set), collections.defaultdict(set)
        for f, t in self.src.java.items():
            if "/client/" not in f or standby(f):
                continue
            for m in re.finditer(r'"(?:\w+/)*(\w+)"(\s*\+)?', t):
                n = m.group(1)
                if n not in stems:
                    if m.group(2) and n.endswith("_") and len(n) > 5:
                        for s in stems:
                            if s.startswith(n):
                                self.said[s].add(f)
                    continue
                self.said[n].add(f)
                a, b = t.rfind(";", 0, m.start()), t.find(";", m.end())
                for o, c in re.findall(r"\b([A-Z]\w*)\.([A-Z][A-Z0-9_]+)\b", t[a + 1:b]):
                    self.tied[n] |= {i for oo, i in self.by_const.get(c, ()) if oo == o}

            if "EntityRenderers" in t or "EntityRendererRegistry" in t:
                for m in re.finditer(r"\b([A-Z]\w*)\.([A-Z][A-Z0-9_]+)\b", t):
                    ids = {i for oo, i in self.by_const.get(m.group(2), ()) if oo == m.group(1)}
                    if ids:
                        said = t[t.rfind(";", 0, m.start()) + 1:t.find(";", m.end())]
                        for i in ids:
                            self.models_of[i] |= set(re.findall(r"\b(?!Bb|Geo)([A-Z]\w*Model)\b", said))
            if "EntityRenderers" in t or "Renderer" in f:
                for m in re.finditer(r"\b([A-Z]\w*)\.([A-Z][A-Z0-9_]+)\b", t):
                    ns = kept.get((m.group(1), m.group(2)))
                    if ns:
                        a, b = t.rfind(";", 0, m.start()), t.find(";", m.end())
                        for o, c in re.findall(r"\b([A-Z]\w*)\.([A-Z][A-Z0-9_]+)\b", t[a + 1:b]):
                            for n in ns:
                                self.tied[n] |= {i for oo, i in self.by_const.get(c, ()) if oo == o}

    def body(self, i, key, size, kind, chain, live, rig, measured, model, cls, near, near_r=None):
        key = part(key)
        b = self.bodies[key] = {"id": i, "model": kind, "living": live}
        ents = self.chain(cls, near) if cls else []
        names = []
        if model in self.geo:
            d = self.json(self.geo[model])
            names = [x.get("name", "") for g in d.get("minecraft:geometry", []) for x in g.get("bones", [])]
            b["model_file"] = self.geo[model]
        elif model in self.bbm:
            d = self.json(self.bbm[model]).get("bones", [])
            names = [x.get("name", "") if isinstance(x, dict) else str(x) for x in (d if isinstance(d, list) else list(d))]
            b["model_file"] = self.bbm[model]
        elif live and i.split(":")[-1] in self.shaped:
            b["model_file"] = self.shaped[i.split(":")[-1]]
            names = [x.get("name", "") for x in self.json(b["model_file"]).get("parts", [])]
        base = None
        if live and not names and chain and (kind in ("ModelPart", "other") or self.models_of.get(i)):
            camel = "".join(w.capitalize() for w in i.split(":")[-1].split("_"))
            first = sorted(self.models_of.get(i, ())) or [n for n in (camel + "Model", (cls or "?") + "Model") if n in self.src.classes][:1]
            names, base = self.part_names(chain[0], near_r or near, first)
            if not first and self.bone_shape(names) == "beast" and sum(any(c == cls for c, _ in d) for d in self.draws.values()) > 3:
                names = []  # one renderer for many beasts: the names are all of theirs together
        path = i.split(":")[-1]
        rigged = next((k for k, v in rig.items() if i in v), None)
        rigged = {"humanoid": "HUMANOID", "quadruped": "QUADRUPED", "chain": "CHAIN", "box": "BOX"}.get(rigged)
        meas = measured.get(i) or (measured.get("minecraft:mannequin") if path == "mannequin" else None)
        human = any(re.search(r"^(Humanoid\w*|Illager\w*|Avatar|Player)Renderer$|ZombieRenderer$|SkeletonRenderer$|^VillagerRenderer$", c) for c in chain)
        if not live:
            b["shape"], b["shape_from"] = "other", "not a living thing"
        elif re.search(r"dragon|wyvern|(^|_)drake|wyrm", path) or any("Dragon" in c or "Wyvern" in c for c in ents):
            b["shape"], b["shape_from"] = "dragon", "its class or name"
        elif meas or rigged:
            s = meas or rigged
            b["shape"] = {"HUMANOID": "person", "QUADRUPED": "beast"}.get(s, "other")
            b["shape_from"] = "measured rig" if meas else "ragdoll tag"
        elif human:
            b["shape"], b["shape_from"] = "person", "its renderer"
        elif (got := self.bone_shape(names)):
            b["shape"], b["shape_from"] = got, "its model's part names"
        elif {"AbstractHorse", "AbstractEquine", "Wolf", "AbstractCow", "Cow", "Pig", "Sheep", "Goat", "Fox", "Cat", "PolarBear", "Ocelot"} & set(ents):
            b["shape"], b["shape_from"] = "beast", "the vanilla beast its class builds on"
        elif base:
            b["shape"], b["shape_from"] = base, "the vanilla model it is built on"
        elif size:
            w, h = size  # RagdollRig.guess
            b["shape"] = "other"
            b["shape_from"] = "no arms and legs, nor four legs, by name"
            b["ragdoll_guess"] = "person" if h >= w * 1.6 and h >= 0.9 else "beast" if w >= 0.6 and h >= 0.6 and h <= w * 1.6 else "box"
        else:
            b["shape"], b["shape_from"] = "other", "nothing to tell by"
        if live:
            s = rigged or meas
            b["ground"] = "measured feet" if meas and s in ("HUMANOID", "QUADRUPED") else "feet placed by body size (tagged)" if s in ("HUMANOID", "QUADRUPED") \
                else "none" if s else "feet guessed from body size" if size and (size[1] >= size[0] * 1.6 and size[1] >= 0.9 or size[0] >= 0.6 and size[1] >= 0.6 and size[1] <= size[0] * 1.6) \
                else "none" if size else "not in source"
            if b["shape"] == "person":
                text = " ".join(self.src.java[self.src.find(c, near)[0]] for c in chain if self.src.find(c, near) and c not in self.van.parents)
                layers = set().union(*(self.van.words.get(c, set()) for c in chain)) if chain else set()
                b["wears"] = bool(layers & {"HumanoidArmorLayer"} or re.search(r"HumanoidArmorLayer|IllagerArmorLayer", text))
                b["holds"] = bool(layers & {"ItemInHandLayer", "CrossedArmsItemLayer"} or human or re.search(r"ItemInHandLayer|ItemArmorGeoLayer|BlockAndItemGeoLayer", text))
        if {"ArmorStandRenderer", "FancyArmorStandRenderer"} & set(chain):
            b["living"], b["wears"], b["holds"] = True, True, True
            b["shape_from"] = "an armour stand: it wears and holds, and never moves"
        if any(re.search(r"wing", n, re.I) for n in names) or b.get("shape") == "dragon":
            b["wings"] = True
        return b

    def player_forms(self):
        def add(key, name, kind, by, frm, shape="person", wears=True, holds=True, **more):
            self.bodies[part(key)] = {"id": "minecraft:player", "form": name, "model": kind, "living": True, "shape": shape, "shape_from": frm, "drawn_by": by,
                "ground": "none" if shape == "other" else "measured feet" if kind == "ModelPart" and shape == "person" else "the plain player's feet, not this mesh's", "wears": wears, "holds": holds, "player": True, **more}
        base = "the player's own rig"
        add("player.wide", "wide arms", "ModelPart", "AvatarRenderer", base)
        add("player.slim", "slim arms", "ModelPart", "AvatarRenderer", base)
        one = lambda n: next((f for f in self.src.by_name.get(n, []) if not standby(f)), None)
        f = one("XenoForms")
        xeno = re.findall(r"XenoForm\s+(\w+)\s*=\s*register\(", self.src.s(f))
        for x in xeno:
            bb = "xenoform_" + x.lower() in self.bbm
            add("player.xenoform." + x, x.lower(), "BbModel" if bb else "ModelPart", "XenoFormModels", "the player's rig, its own mesh", wears=False, model_file=self.bbm.get("xenoform_" + x.lower()), wings=x in ("WISP", "WYRM", "PYRE") or None)
        for r in self.src.res:
            if "/symbiote_models/" in r and r.endswith(".bbmodel"):
                n = r.split("/symbiote_models/")[1][:-8]
                if n.startswith(("props/", "weapons/")):
                    continue
                if n.startswith("pets/"):
                    add("symbiote." + n.replace("/", "."), n, "BbModel", "symbiote_models", "a symbiote's pet", shape="beast", wears=False, holds=False, model_file=r, player=None)
                    continue
                add("player.symbiote." + n.replace("/", "."), n, "BbModel", "symbiote_models", "the player's rig, its own mesh", model_file=r, wears=False)
        for cls, en, tag, by in (("NanoForm", "NanoForm", "nano", "NanoForm"), ("Heritage", "Kind", "heritage", "HeritageLooks"), ("RigFrame", "RigFrame", "rig", "RigSuit")):
            f = one(cls)
            for n, consts, _ in enums(self.src.s(f)):
                if n != en:
                    continue
                for c, _ in consts:
                    other = tag == "nano" and c not in ("HUMAN", "RISEN", "LEGS", "THRUST", "GRAPPLE")
                    add(f"player.{tag}.{c}", c.lower(), "other" if other else "ModelPart", by, "a nanite shape, not a body" if other else "the player's rig", shape="other" if other else "person", wears=not other and tag != "rig", holds=not other)
        f = one("BbBodies")
        for c, n in re.findall(r'case\s+Bodies\.(\w+)\s*->[^;]*?BbModel\.load\([^,]+,\s*"(\w+)"', self.src.s(f)) if f else ():
            add("player.body." + c, c.lower(), "BbModel", "BbBodies", "the player's rig, its own mesh", wears=False, model_file=self.bbm.get(n))
        f = one("BioForms")
        pal = re.search(r"PALETTES\s*=\s*\{([^}]*)\}", self.src.s(f))
        forms = sorted({int(x) for x in re.findall(r"\bpart\((\d+)\s*,", self.src.s(f))})
        for p in re.findall(r'"(\w+)"', pal.group(1)) if pal else []:
            for n in forms or [0]:
                add(f"player.biobuilt.{p}.{n}", f"{p}, form {n}", "ModelPart", "BioForms", "the player's rig", wears=True)
        f = one("NightForms")
        g = re.search(r"String\s+(BAT\s*=[^;]*);", self.src.s(f))
        for n in re.findall(r'"(\w+)"', g.group(1)):
            add("player.night." + n, n, "ModelPart" if n != "mist" else "other", "NightForms", "its own body", shape={"horror": "person"}.get(n, "other"), wears=False, holds=False, wings=n in ("bat", "horror") or None)
        f = one("Druids")
        g = re.search(r"String\s+(WOLF\s*=[^;]*);", self.src.s(f))
        g2 = re.findall(r'String\s+[^;]*?\b(?:FOX|STAG)\s*=[^;]*;', self.src.s(one("WildShapes"))) if one("WildShapes") else []
        for n in sorted(set(re.findall(r'"(\w+)"', g.group(1)) + [x for y in g2 for x in re.findall(r'"([a-z]+)"', y)])):
            add("player.druid." + n, n, "ModelPart", "Druids", "drawn as the beast", shape="beast" if n in ("wolf", "bear", "fox", "stag") else "other", wears=False, holds=False, wings=n == "hawk" or None)
        zf = sorted({m.group(1) for r in self.src.res if (m := re.search(r"/player_animations/zfighter_form_(\w+)\.json$", r)) and not r.startswith("kitchen/")})
        for n in zf:
            add("player.zfighter." + n, n, "ModelPart", "ZFighterFormLooks", "the player's rig")
        for b in self.bodies.values():
            if b.get("wings") is None:
                b.pop("wings", None)
            if b.get("player") is None:
                b.pop("player", None)
            if not b.get("model_file"):
                b.pop("model_file", None)

    # ----- what is worn -------------------------------------------------------------------------------------------------
    def make_worn(self):
        def add(key, kind, fits, shape, **more):
            self.worn[part(key)] = {"kind": kind, "fits": fits, "geometry": shape, **{k: v for k, v in more.items() if v}}

        def layered(key, layers, src):
            human = [x for x in layers if x.startswith("humanoid") and x != "humanoid_baby"]
            if human:
                add(key, "armour", "armour", "vanilla armour model", layers=layers, source=src)
            if "wings" in layers:
                add(key if not human else key + ".wings", "wings", "armour", "vanilla elytra model", layers=["wings"], wings=True, wide=True, source=src)
            for x in layers:
                m = re.fullmatch(r"(\w+?)_(body|saddle)", x)
                if m:
                    add(f"{key}.{x}", "barding" if m.group(2) == "body" else "saddle", "minecraft." + m.group(1), "the beast's own armour model", source=src)
        for n, layers in sorted(self.van.data.get("equipment", {}).items()):
            layered("eq.minecraft." + n, layers, "vanilla")
        for f in self.src.res:
            m = re.search(r"/assets/(\w+)/equipment/(.+)\.json$", f)
            if m:
                layered(f"eq.{m.group(1)}.{m.group(2)}", sorted(self.json(f).get("layers", {})), f)
        geo_wide = re.compile(r"arm|shoulder|pauldron|spaulder|sashimono|cape|mantle|wing", re.I)
        for f in self.src.res:
            m = re.search(r"/assets/\w+/armory/(\w+)\.json$", f)
            if m and m.group(1) != "worn_shapes":
                ps = self.json(f).get("pieces", [])
                wide = any("arm" in str(p.get("bone", "")).lower() and (p.get("size") or [0])[0] > 5 for p in ps) or any("cape" in str(p).lower() for p in ps)
                add("set." + m.group(1), "armour set", "armour", "its own boxes", wide=wide, source=f, pieces=len(ps))
            m = re.search(r"/geo/((?:future/)?\w+)\.geo\.json$", f)
            if m:
                bones = [b.get("name", "") for g in self.json(f).get("minecraft:geometry", []) for b in g.get("bones", [])]
                add("geo." + m.group(1).replace("/", "."), "armour", "armour", "GeckoLib", wide=any(geo_wide.search(b) for b in bones), wings=any("wing" in b.lower() for b in bones), source=f)
        drawn = collections.defaultdict(list)
        for k, b in self.bodies.items():
            drawn[b.get("drawn_by")].append(k)
        for n, f in sorted(self.bbm.items()):
            d = self.json(f)
            bones = d.get("bones", [])
            bones = [x.get("name", "") if isinstance(x, dict) else str(x) for x in (bones if isinstance(bones, list) else list(bones))]
            if any(b.get("model_file") == f for b in self.bodies.values()):
                continue
            if n.startswith("golem_gear"):
                add("bb." + n, "golem gear", "golem", "BbModel", wide=True, source=f)
            elif any(re.match(r"biped|armor[A-Z]|on_body", b) for b in bones) or n.startswith(("blossom/", "tinkerer_")):
                add("bb." + n.replace("/", "."), "armour", "armour", "BbModel", wide=any(geo_wide.search(b) for b in bones), wings="wing" in n or any("wing" in b.lower() for b in bones), source=f)
            elif (by := [k for x in self.said.get(n, ()) for k in drawn.get(x.rsplit("/", 1)[1][:-5], [])]):
                for k in by:
                    self.bodies[k].setdefault("other_models", []).append(f)
            else:
                self.dunno("body", "bbmodel " + n + (" (named in " + ", ".join(sorted(x.rsplit("/", 1)[1] for x in self.said[n])) + ")" if self.said.get(n) else ""), "a model with no registered body or wearer of that name: a prop, a stage of a boss or drawn by code")
        looks = set()
        for f in self.src.res:
            if f.endswith("/worn_looks.json"):
                for i, d in self.json(f).items():
                    bones = {p.get("bone") for p in d.get("parts", [])}
                    looks.add(i)
                    add("look." + i.replace(":", "."), "bauble or clothing", "player", "its own boxes", wide=bool(bones & {"right_arm", "left_arm", "cape"}), wings="wing" in i, source=f)
        baubles = set()
        for f in self.src.res:
            m = re.search(r"/tags/item/baubles/(\w+)\.json$", f)
            if m:
                ns = re.search(r"/data/(\w+)/", f).group(1)
                baubles |= {(m.group(1), v) for v in self.tag(f"{ns}:baubles/{m.group(1)}", "item")}
        by_slot = collections.defaultdict(list)
        for slot, v in sorted(baubles):
            if v not in looks:
                by_slot[slot].append(v)
        for slot, vs in by_slot.items():
            self.dunno("worn", f"baubles worn on {slot}: " + ", ".join(vs), "no worn look in data: either drawn by a class of its own or not drawn at all, which source alone does not settle")
        for cls, skip in (("CostumeDesign", ()), ("CostumeKit", ()), ("CostumePlates", ("Slot",))):
            f = next(x for x in self.src.by_name[cls] if not standby(x))
            for n, consts, _ in enums(self.src.s(f)):
                if n in ("Cut", "Mask", "Cape", "Gloves", "Boots", "Belt", "Helm", "Fins", "Metal"):
                    for c, _ in consts:
                        if c != "NONE":
                            add(f"costume.{n}.{c}", "cape" if n == "Cape" else "costume", "player", "costume boxes", wide=n == "Cape" or c in ("ROBES", "ORDER_ROBE", "COAT", "LONG_COAT", "MANTLED"), source=f)
        add("cape.player", "cape", "player", "vanilla cape", wide=True, source="the player's own cape, and Kingdoms' Capes")
        for f in self.src.java:
            if standby(f) or not re.search(r"ArmorRenderers?\.register\(", self.src.java[f]):
                continue
            if "GeoArmorRenderer.of(" in self.src.java[f]:
                continue
            add("code." + f.rsplit("/", 1)[1][:-5], "armour", "armour", "built in code", wide=True, source=f)
        layers = []
        for name, where in sorted(self.src.classes.items()):
            for f, up in where:
                if re.search(r"(RenderLayer|Layer|FeatureRenderer)$", up) and "/client/" in f and not standby(f) and "Mixin" not in name:
                    layers.append(name)
        self.layers = sorted(set(layers))
        self.dunno("worn", f"{len(self.layers)} render layers: " + ", ".join(self.layers), "each adds something to a body when its own condition holds (a power, a wound, a glow, a back item): which ones add shapes and which only skin is not in data, so they are not in the combinations")
        self.dunno("worn", "armour trims, dyes, and sets mixed piece by piece", "a case wears one look at a time; trims and dyes change only the picture, mixed pieces are not counted")

    # ----- what is held -------------------------------------------------------------------------------------------------
    def make_held(self):
        f = next(x for x in self.src.by_name["WeaponKind"] if not standby(x))
        s = self.src.s(f)
        words = {m.group(1): re.findall(r'"(\w+)"', m.group(2)) for m in re.finditer(r"(\w+_WORDS)\s*=\s*(?:Set\.of\()?[{(]?([^;{}()]*)", s)}
        need = ("DAGGER", "CLAW", "FIST", "RAPIER", "GREAT", "SPEAR", "HAMMER", "AXE", "POLEHAMMER", "POLE")
        if any(not words.get(w + "_WORDS") for w in need):
            raise SystemExit("WeaponKind's word lists moved: " + ", ".join(w for w in need if not words.get(w + "_WORDS")))
        f = next(x for x in self.src.by_name["Style"] if "/fight/" in x and not standby(x))
        styles = {c.lower(): (a[0].split(".")[-1], float(a[1].rstrip("F"))) for n, cs, _ in enums(self.src.s(f)) if n == "Style" for c, a in cs}
        self.styles = styles
        lengths = {}
        for r in self.src.res:
            if r.endswith("/fight/weapon_lengths.json") and not r.startswith("kitchen/"):
                lengths.update(self.json(r))
        tag = {t: self.tag("minecraft:" + t, "item") for t in ("swords", "axes", "spears", "pickaxes", "shovels", "hoes", "head_armor", "chest_armor", "leg_armor", "foot_armor")}
        armour = tag["head_armor"] | tag["chest_armor"] | tag["leg_armor"] | tag["foot_armor"]
        items = {"minecraft:" + n: None for n in self.van.data.get("items", [])}
        for r in self.src.res:
            m = re.search(r"/assets/(\w+)/items/(.+)\.json$", r)
            if m:
                items.setdefault(f"{m.group(1)}:{m.group(2)}", r)
        for i in lengths:
            items.setdefault(i, None)
        digging = tag["pickaxes"] | tag["shovels"] | tag["hoes"]
        blunt = re.compile(r"hammer|maul|sledge|anchor|mace|club|morning_?star|flail|staff|cudgel|bat$|quarterstaff|bo_staff|tonfa|war_?pick")

        def has(p, key):
            return any(w in p for w in words[key + "_WORDS"])

        def kind(i, p):
            toks = set(re.split(r"[_./]", p))
            if i in armour:
                return None
            pole = bool(toks & set(words["POLE_WORDS"]))
            weapon = i in lengths or i in tag["swords"] or i in tag["axes"] or i in tag["spears"]
            if re.search(r"crossbow", p) or "cyclebow" in p:
                return "crossbow"
            if toks & {"bow", "longbow", "shortbow", "recurve"}:
                return "bow"
            if toks & {"gun", "pistol", "rifle", "musket", "shotgun", "revolver", "blunderbuss", "flintlock", "carbine", "blaster"}:
                return "gun"
            if "shield" in toks or "buckler" in toks:
                return "shield"
            if i in digging or "pickaxe" in p:
                return "tool"
            if has(p, "POLEHAMMER"):
                return "polearm"
            if weapon:
                if has(p, "DAGGER") or has(p, "CLAW"):
                    return "dagger"
                if has(p, "FIST"):
                    return "fist"
                if has(p, "SPEAR"):
                    return "spear"
                b = bool(blunt.search(p))
                if pole:
                    return "staff" if b else "polearm"
                if b:
                    return "hammer" if has(p, "HAMMER") else "mace"
                if has(p, "RAPIER"):
                    return "rapier"
                if i in tag["axes"] or has(p, "AXE"):
                    return "axe"
                return "greatsword" if has(p, "GREAT") else "sword"
            if toks & {"lantern", "torch"}:
                return "lantern"
            if toks & {"book", "tome", "grimoire", "scroll", "map", "codex"}:
                return "book"
            if "rod" in toks and "fishing" in toks:
                return "rod"
            return "item"
        groups = collections.defaultdict(list)
        self.item_len = {}
        for i, src in sorted(items.items()):
            p = i.split(":")[1].lower()
            k = kind(i, p)
            if k is None:
                continue
            if k in styles:
                grip, dflt = styles[k] if k != "fist" else ("FISTS", 0.3)
                n = lengths.get(i, dflt)
                self.item_len[i] = n
                hands = {"HILT": "two", "HAFT": "two", "ONE": "one", "FISTS": "both"}[grip]
                size = "short" if n < 0.8 else "middling" if n < LONG else "long" if n < 1.8 else "very_long"
                groups[(k, hands, size)].append(i)
            else:
                size = "block" if k == "item" and src and re.search(r'"[\w]+:block/', self.src.text(src)[:600]) else "hand"
                groups[(k, "two" if k in ("bow", "crossbow", "gun", "rod") else "one", size)].append(i)
        for (k, hands, size), got in sorted(groups.items()):
            by = collections.defaultdict(list)
            for i in got:
                by[i.split(":")[0]].append(i.split(":")[1])
            self.groups[f"{k}.{hands}.{size}"] = {"pose": k, "hands": hands, "size": size, "weapon": k in styles or k in ("bow", "crossbow", "gun", "shield"), "count": len(got), "items": {n: " ".join(v) for n, v in sorted(by.items())}}
        self.no_length = [i for i in self.item_len if i not in lengths]
        self.dunno("held", "how each item is held", "the game asks WeaponKind and item components that are only set at run time; the census goes by the same words, the sword/axe/spear tags and weapon_lengths.json, so a few items may sit in the neighbouring group")
        self.dunno("held", f"{len(self.no_length)} weapons without a measured length", "their style's own length is used: " + ", ".join(self.no_length[:30]) + (" ..." if len(self.no_length) > 30 else ""))
        self.dunno("held", "items of other mods (Epic Knights, TACZ gun packs and the like)", "only those named in weapon_lengths.json are listed; the rest are not in this repository")

    # ----- moves --------------------------------------------------------------------------------------------------------
    def move(self, key, src, bodies, needs="any", code=False, **more):
        """bodies: "player", "person", "beast", "living" ... or a list of body ids; needs: weapon styles, "any" or "empty"."""
        key = part(key)
        m = self.moves.setdefault(key, {"from": src, "bodies": bodies, "needs": needs, "code": code, **{k: v for k, v in more.items() if v}})
        if isinstance(bodies, list) and isinstance(m["bodies"], list) and m["bodies"] is not bodies:
            m["bodies"] = sorted(set(m["bodies"]) | set(bodies))

    @staticmethod
    def style_of(name):
        return next((st for w, st in CLIP_STYLE if re.search(w, name)), "any")

    def make_moves(self):
        src = self.src
        styles = list(self.styles)
        by_class, by_renderer = collections.defaultdict(set), collections.defaultdict(set)
        for k, b in self.bodies.items():
            if b.get("entity_class"):
                by_class[b["entity_class"]].add(k)
            for c in [b.get("drawn_by"), *b.get("also_drawn_by", [])]:
                if c and not b.get("player"):
                    by_renderer[c].add(k)
        subs = collections.defaultdict(set)
        for c, ks in list(by_class.items()):
            reg = self.bodies[min(ks)]["registered"].rsplit(":", 1)[0]
            for up in self.chain(c, reg):
                subs[up] |= ks
        # the states every body is drawn in, from vanilla's own list of poses
        own_pose = {"ROARING": "warden", "SNIFFING": "warden", "EMERGING": "warden", "DIGGING": "warden", "CROAKING": "frog", "USING_TONGUE": "frog", "LONG_JUMPING": "goat", "SLIDING": "breeze", "SHOOTING": "breeze", "INHALING": "breeze"}
        for p in self.van.data.get("poses", []):
            if p in own_pose:
                self.move("state." + p, "vanilla Pose", ["minecraft." + own_pose[p]], code=True)
            elif p in ("STANDING", "DYING"):
                self.move("state." + p, "vanilla Pose", "living", code=True)
            elif p in ("FALL_FLYING", "SWIMMING", "SPIN_ATTACK", "CROUCHING"):
                self.move("state." + p, "vanilla Pose", "player", code=True)
            elif p in ("SLEEPING", "SITTING"):
                self.move("state." + p, "vanilla Pose", "person", code=True)
            else:
                self.dunno("move", "vanilla pose " + p, "no rule says which bodies take it")
        for p in ("walking", "hurt"):
            self.move("state." + p, "vanilla walk and hurt animation", "living", code=True)
        for p in ("sprinting", "swinging", "using_item"):
            self.move("state." + p, "vanilla", "player", code=True)

        # the rebuilt fight: one table of clips a weapon style
        self.files = collections.defaultdict(list)
        for f in src.res:
            m = re.search(r"/fight/clips/(school/)?(\w+)\.json$", f)
            if not m:
                continue
            self.files["fight clip tables"].append(f)
            if f.startswith("kitchen/"):
                continue
            n, d = m.group(2), self.json(f)
            if m.group(1):
                want = {"ashigaru": "spear", "odachi": "greatsword", "spear": "spear"}.get(n, "sword")
                strings = d.get("strings", {})
                for c in strings if isinstance(strings, dict) else range(len(strings)):
                    self.move(f"school.{n}.{c}", f, "player", want)
                continue
            for c, v in d.items():
                need = n if n in styles and n != "fist" else "empty" if n in ("fist", "charged_punch") else "any"
                if isinstance(v, dict):
                    for c2 in v:
                        self.move(f"fight.{n}.{c}.{c2}", f, "player", need)
                else:
                    self.move(f"fight.{n}.{c}", f, "player", need)

        # played on the player's rig, and Kingdoms' own on its people
        all_java = "\n".join(t for f, t in src.java.items() if not standby(f))
        lits = set(re.findall(r'"([a-z0-9_/]+)"', all_java))
        pres = {x for x in lits if x.endswith("_")}
        idle = []
        kitchen_live = "\n".join(t for f, t in src.java.items() if f.startswith("kitchen/") and not standby(f))
        for f in src.res:
            m = re.search(r"assets/(\w+)/player_animations/(.+)\.json$", f)
            if not m:
                continue
            self.files["player animations"].append(f)
            n = m.group(2)
            if f.startswith("kitchen/") and f'"{n}"' not in kitchen_live:
                self.files["player animations, standby copies"].append(f)
                continue
            pack = "blender." if "/resourcepacks/" in f else ""
            named = n in lits or n.split("/")[-1] in lits
            if not named and not any(n.startswith(p) for p in pres):
                idle.append(f)
            t = self.src.text(f)
            d = self.json(f)
            up = False
            for a in (d.get("animations") or {}).values() if isinstance(d.get("animations"), dict) else ():
                for b, v in (a.get("bones") or {}).items():
                    if re.search(r"(right|left)_?arm$", b, re.I):
                        up = up or any(float(x) <= -110 for x in re.findall(r"\[\s*(-?\d+(?:\.\d+)?)", json.dumps(v.get("rotation", "") if isinstance(v, dict) else "")))
            self.move(f"clip.{pack}{m.group(1)}.{n}", f, "player" if not f.startswith("kingdoms/") else "person", self.style_of(n), arms_up=up, unnamed=not named)
        self.dunno("move", f"{len(idle)} player animation files whose name no code spells out", "their names may be built up when played, or nothing plays them; they are counted: " + ", ".join(sorted(x.rsplit('/', 1)[1][:-5] for x in idle)[:60]) + (" ..." if len(idle) > 60 else ""))

        # GeckoLib and Blockbench clips: the body whose model or renderer has that name
        for f in src.res:
            if not re.search(r"\.animation(\.\w+)?\.json$|/flintlocks?/.*/animations/", f):
                continue
            self.files["GeckoLib animation files"].append(f)
            stem = re.sub(r"\.animation(\.\w+)?\.json$", "", f.rsplit("/", 1)[1])
            tail = re.search(r"\.animation\.(\w+)\.json$", f)
            d = self.json(f)
            clips = list(d.get("animations", {})) if isinstance(d.get("animations"), dict) else [tail.group(1)] if tail else []
            if "/block/" in f or "/item/" in f or "/jaymos_flintlocks/" in f:
                self.files["GeckoLib files for blocks, items and guns"].append(f)
                for c in clips:
                    self.move(f"thing.{stem}.{c}", f, [], needs="any", thing=True)
                continue
            if f.startswith("kitchen/") and stem.startswith("player_"):
                self.files["GeckoLib files, standby copies"].append(f)
                continue
            if re.match(r"(player|zfighter_form|avatar)(_|$)", stem):
                for c in clips:
                    self.move(f"geo.{stem}.{c}", f, "player", self.style_of(c + "_" + stem))
                continue
            ks = {k for k, b in self.bodies.items() if k.split(".", 1)[-1] == stem or b.get("model_file", "").rsplit("/", 1)[-1] == stem + ".geo.json"}
            if not ks:
                ks = self.named_by(stem, by_renderer, by_class, subs)
            held = {i.split(":")[1] for i in self.item_ids}
            if not ks and (stem in held or stem.split("_", 1)[-1] in held or stem.startswith("gun_") or "/graveyard/" in f and any("/block/" + stem in r for r in src.res)):
                self.files["GeckoLib files for blocks, items and guns"].append(f)
                for c in clips:
                    self.move(f"thing.{stem}.{c}", f, [], thing=True)
                continue
            if not ks:
                self.dunno("move", f, "an entity animation file, but no registered body's name, model or renderer says it: its clips are counted without a body")
            for c in clips:
                self.move(f"geo.{stem}.{c}", f, sorted(ks), code=False)
        for n, f in sorted(self.bbm.items()):
            an = self.json(f).get("anims") or {}
            if not an:
                continue
            self.files["Blockbench models with clips inside"].append(f)
            ks = {k for k, b in self.bodies.items() if k.split(".", 1)[-1] == n or b.get("model_file") == f} or self.named_by(n, by_renderer, by_class, subs)
            if n.startswith("tinkerer_nano"):
                ks = {"player.wide", "player.slim"}
            if not ks:
                self.dunno("move", f, "a Blockbench model with clips, but no registered body says its name")
            for c in an:
                self.move(f"bb.{n.replace('/', '.')}.{c}", f, sorted(ks))
        for k, b in self.bodies.items():
            if b.get("model_file", "").endswith(".bbmodel"):
                for a in self.json(b["model_file"]).get("animations") or []:
                    self.files["Blockbench source models with clips"].append(b["model_file"])
                    self.move(f"bb.{k}.{a.get('name', 'clip')}", b["model_file"], [k])
        self.files["Blockbench source models with clips"] = sorted(set(self.files["Blockbench source models with clips"]))

        # keyframes written in Java
        self.key_classes = {}
        for f, t in src.java.items():
            if not standby(f) and ("/client/" in f or re.search("Model|Render", f)):
                me = f.rsplit("/", 1)[1][:-5]
                for w in set(re.findall(r"\b[A-Z]\w+", t)):
                    self.users[w].add(me)
        for f, t in src.java.items():
            if "AnimationDefinition" not in t or standby(f):
                continue
            names = re.findall(r"\bAnimationDefinition\s+(\w+)\s*=", src.s(f))
            if not names:
                continue
            cls = f.rsplit("/", 1)[1][:-5]
            self.key_classes[cls] = len(names)
            stem = re.sub(r"(?<!^)([A-Z])", r"_\1", re.sub(r"Anim(s|ations?)?$", "", cls)).lower()
            if any("BlockEntityRenderer" in self.src.java[x] for u in self.users.get(cls, ()) for x in self.src.by_name[u]):
                for n in names:
                    self.move(f"thing.{snake(cls)}.{n}", f, [], code=True, thing=True)
                continue
            ks = self.used_by(cls, by_renderer) or self.named_by(stem, by_renderer, by_class, subs)
            if not ks:
                self.dunno("move", f"{f}: {len(names)} keyframe animations", "no registered renderer could be traced to the class")
            for n in names:
                self.move(f"keys.{snake(cls)}.{n}", f, sorted(ks), code=True)

        self.enum_moves(subs)
        self.pose_classes(by_renderer)

        for cls, key in (("Emotes", "emote"), ("Expressions", "expression")):
            f = next(x for x in src.by_name[cls] if not standby(x))
            g = re.search(r"\bNAMES\s*=\s*\{([^}]*)\}", src.s(f))
            for n in re.findall(r'"(\w+)"', g.group(1)):
                self.move(f"{key}.{n}", f, "player", "any", code=True)
        # getting up again, and the ragdoll's own
        f = next(x for x in src.by_name["GetUp"] if not standby(x))
        for n in re.findall(r"\bint\s+([^;]*=[^;]*);", src.s(f)):
            for c in re.findall(r"\b([A-Z][A-Z_]+)\s*=\s*\d+", n):
                if re.match(r"PLAIN|STAND|GUARD|LOW|MID|SPRINT|TENDRILS|OCTO|NANITE|ROUGH_NANITE|NO_LIFT", c):
                    self.move("getup." + c, f, "person", code=True)
        for cls in ("KeelOver", "WallSlump", "RiseMoves", "Limp", "Flop", "Pinned", "Ragdoll"):
            fs = [x for x in src.by_name.get(cls, []) if not standby(x)]
            if fs:
                self.move("fall." + snake(cls), fs[0], "living" if cls in ("Limp", "Flop", "Pinned", "Ragdoll") else "person", code=True)
            else:
                self.dunno("move", cls, "a fall the rules name, but the class is gone")
        models = [k for k, b in self.bodies.items() if b["model"] == "ModelPart" and b["living"]]
        self.model_moved = len(models)

    def named_by(self, stem, by_renderer, by_class, subs):
        """Bodies an animation or model file named `stem` belongs to."""
        camel = "".join(w.capitalize() for w in stem.split("_"))
        ids = self.tied.get(stem, set())
        out = {k for k, b in self.bodies.items() if b["id"] in ids and not b.get("player")}
        out = out or by_class.get(camel, set()) | by_class.get(camel + "Entity", set()) | by_renderer.get(camel + "Renderer", set())
        if out:
            return out
        out |= {k for c, ks in subs.items() if c == camel for k in ks} | {k for k, b in self.bodies.items() if b.get("model_file", "").rsplit("/", 1)[-1] in (stem + ".json", stem + ".geo.json")}
        for f in self.said.get(stem, ()):
            out |= by_renderer.get(f.rsplit("/", 1)[1][:-5], set())
        if not out:
            bare = re.sub(r"^baby_|_baby$", "", stem)
            for k, b in self.bodies.items():
                n = k.split(".", 1)[-1]
                if not b.get("player") and (n == bare or n.startswith(bare + "_") or bare.startswith(n + "_") or n.endswith("_" + bare)):
                    out.add(k)
        return out

    def used_by(self, cls, by_renderer, depth=0, seen=None):
        """Bodies whose renderer uses `cls`, straight or through one or two models."""
        seen = seen if seen is not None else set()
        out = set(by_renderer.get(cls, ()))
        near = sorted(self.users.get(cls, set()) - seen - {cls})
        for me in near:
            seen.add(me)
            out |= by_renderer.get(me, set())
            if me.endswith("Model"):
                out |= {k for k, b in self.bodies.items() if k.split(".", 1)[-1] == snake(me[:-5]) and not b.get("player")}
        if not out and depth < 2:
            for me in near[:12]:
                if re.search(r"Model|Render|Layer|Anim", me):
                    out |= self.used_by(me, by_renderer, depth + 1, seen)
        return out

    def enum_moves(self, subs):
        no = {n: why for why, ns in NOT_MOVES.items() for n in ns}
        self.enum_kids, found = collections.defaultdict(int), set()
        for f in self.src.java:
            if standby(f) or "enum " not in self.src.java[f]:
                continue
            cls = f.rsplit("/", 1)[1][:-5]
            for n, consts, _ in enums(self.src.s(f)):
                q = n if n == cls else f"{cls}.{n}"
                who = MOVE_ENUMS.get(q, False)
                cs = [c for c, _ in consts if c not in ("NONE",)]
                if who:
                    found.add(q)
                    for c in cs:
                        need = self.style_of(c.lower()) if who == "player" else "any"
                        need = "gun" if q == "GunState.Pose" else "crossbow" if q == "Cyclebow.Move" else need
                        self.move(f"act.{'.'.join(snake(x) for x in q.split('.'))}.{c}", f, who, need, code=True)
                    self.enum_kids[cls] += len(cs)
                elif who is None or q in no:
                    found.add(q)
                elif MOVE_NAME.match(n):
                    if cls in subs:
                        for c in cs:
                            self.move(f"act.{'.'.join(snake(x) for x in q.split('.'))}.{c}", f, sorted(subs[cls]), code=True)
                    else:
                        self.dunno("move", f"{q}: " + ", ".join(cs), f"an enum in {f} named like a move; no rule says whether it is drawn")
        for q in sorted((set(MOVE_ENUMS) | set(no)) - found):
            self.dunno("move", q, "an enum the rules name, but it is gone or renamed")

    def pose_classes(self, by_renderer):
        src = self.src
        wr = re.compile(r"\.\s*[xyz](?:Rot|Scale)?\s*[-+*/]?=[^=]|\.\s*(?:setRotation|offsetRotation|rotateBy|setRot[XYZ]|mulPose|loadPose|offsetPos)\s*\(")
        limb = re.compile(r"\b(?:rightArm|leftArm|rightLeg|leftLeg|body|head|torso|right_arm|left_arm)\s*\.\s*(?:[xyz]Rot\s*[-+*]?=[^=]|offsetRotation\s*\(|setRotation\s*\()")
        poser = re.compile(r"ModelPart|HumanoidModel|PlayerModel|EntityModel|RenderState|BodyClips|PoseStack|Quaternion|GeoBone|BoneSnapshot|PlayerAnim|AnimationStack|LimbPose|BodyAnim")
        role = self.pose_role = {}
        for f, t in src.java.items():
            n = f.rsplit("/", 1)[1][:-5]
            s = None
            if "Pose" in n:
                if standby(f):
                    role[f] = "standby copy"
                elif "Mixin" in n:
                    role[f] = "mixin: fits poses into the game's own drawing"
                elif wr.search(src.s(f)) and poser.search(t):
                    role[f] = "writes a pose"
                elif poser.search(t) and "/client/" in f and not re.search(r"Ease|Copy|Takeover|^Poses?$|^ModelPoses$", n):
                    role[f] = "gives a pose another class writes"
                else:
                    role[f] = "helper: names, copies, eases or stores poses"
                if role[f] not in ("writes a pose", "gives a pose another class writes"):
                    continue
            elif standby(f) or "/client/" not in f or re.search(r"Mixin|Models?$|Renderers?$|Layer$|Screen$|Hud$|Body$|Bodies$|BabyBase$", n) or not limb.search(t) or not limb.search(src.s(f)):
                continue
            elif n in ("Limp", "Flop", "Pinned", "Ragdoll"):
                continue
            else:
                role[f] = "writes limbs, without Pose in its name"
            if self.enum_kids.get(n):
                continue  # counted as its enum's moves
            if re.search(r"Pet|Dog|Cat|Horse|Animal|Beast|Wolf|Mount|Quadruped", n) or "QuadrupedModel" in t:
                who = "beast"
            elif re.search(r"PlayerModel|Avatar|AbstractClientPlayer|LocalPlayer", t) or not re.search(r"Humanoid|LivingEntity|Illager|Villager|Mob\b", t):
                who = "player"
            else:
                who = "person"
            own = by_renderer.get(n)
            self.move("pose." + snake(n), f, sorted(own) if own else who, self.style_of(snake(n)), code=True)

    # ----- who can do what, in what, with what ---------------------------------------------------------------------------
    def combine(self):
        B, W, G, M = self.bodies, self.worn, self.groups, self.moves
        who = {"player": [], "person": [], "beast": [], "living": [], "armour": [], "golem": []}
        for k, b in sorted(B.items()):
            if not b["living"]:
                continue
            who["living"].append(k)
            if b.get("player") and b["shape"] == "person":
                who["player"].append(k)
            if b["shape"] == "person" and b["model"] != "nothing drawn":
                who["person"].append(k)
            if b["shape"] == "beast":
                who["beast"].append(k)
            if b.get("wears"):
                who["armour"].append(k)
            if "golem" in k:
                who["golem"].append(k)
        self.who = who
        self.who_set = ws = {k: set(v) for k, v in who.items()}
        fit = {}
        for w, d in W.items():
            f = d["fits"]
            fit[w] = {k for k in ws["player"] if B[k].get("wears")} if f == "player" else ws[f] if f in ws else {f} & set(B)
            if not fit[w]:
                self.dunno("worn", w, f"no body in the census wears it ({f})")
        self.fit = fit
        held_by = {}
        for k, b in B.items():
            if b.get("holds"):
                held_by[k] = True
        self.allow = {}
        for need in {m["needs"] for m in M.values()}:
            self.allow[need] = [] if need == "empty" else [g for g, d in G.items() if need in ("any", d["pose"])]
        for n, m in M.items():
            bs = m["bodies"]
            m["_b"] = bs if isinstance(bs, list) else who[bs]
            if not m["_b"] and not m.get("thing"):
                pass
        wn = collections.Counter(k for w in fit.values() for k in w)
        items = {g: d["count"] for g, d in G.items()}
        by_group = by_item = 0
        bare = {n: sum(items[g] for g in a) for n, a in self.allow.items()}
        for n, m in M.items():
            empty = 1 if m["needs"] in ("any", "empty") else 0
            for k in m["_b"]:
                if held_by.get(k):
                    hg, hi = len(self.allow[m["needs"]]) + empty, bare[m["needs"]] + empty
                elif empty:
                    hg = hi = 1
                else:
                    continue
                by_group += (1 + wn[k]) * hg
                by_item += (1 + wn[k]) * hi
        self.full = {"by held group": by_group, "by single item": by_item}
        self.held_by, self.wn = held_by, wn

    def can(self, b, w, h, m):
        """Whether a case can happen, by the census's own rules."""
        mv = self.moves[m]
        if b not in mv["_b"]:
            return False
        if w != "none" and b not in self.fit[w]:
            return False
        if h == "none":
            return mv["needs"] in ("any", "empty")
        g = self.group_of.get(h, h)
        return bool(self.held_by.get(b)) and g in self.allow[mv["needs"]]

    def reduce(self):
        B, W, G, M = self.bodies, self.worn, self.groups, self.moves
        self.group_of, items = {}, {}
        for g, d in G.items():
            d_items = [f"{ns}.{n}" for ns, v in d["items"].items() for n in v.split()]
            items[g] = [part(i) for i in d_items]
            for i in items[g]:
                self.group_of[i] = g
        cases, why = {}, collections.Counter()
        used_b, used_w, used_h = set(), set(), set()

        def add(b, w, h, m, reason):
            if not self.can(b, w, h, m):
                return False
            k = (b, w, h, m)
            if k not in cases:
                cases[k] = reason
                why[reason] += 1
            used_b.add(b)
            used_w.add(w)
            used_h.add(h)
            return True

        class Turn:
            """Hands out a list in order, round and round."""
            def __init__(self, xs):
                self.xs, self.i = list(xs), 0

            def next(self, ok=lambda x: True):
                for _ in range(len(self.xs)):
                    x = self.xs[self.i % len(self.xs)]
                    self.i += 1
                    if ok(x):
                        return x
                return None
        turn_b = {k: Turn(v) for k, v in self.who.items()}
        turn_w = collections.defaultdict(lambda: None)
        turn_h = {n: Turn([i for g in a if G[g]["weapon"] for i in items[g]] or [items[g][0] for g in a]) for n, a in self.allow.items()}
        weapon_items = [i for g, d in G.items() if d["weapon"] for i in items[g]]
        other = [items[g][0] for g, d in G.items() if not d["weapon"]]
        turn_any = Turn(other + weapon_items)
        worn_all = Turn(sorted(W))
        # 1: every move once, the bodies, looks and weapons dealt out as they come round
        for n in sorted(M):
            m = M[n]
            if not m["_b"]:
                continue
            own = isinstance(m["bodies"], list)
            dressed = m["needs"] not in ("any", "empty")
            for b in ([m["_b"][0]] if own else [turn_b[m["bodies"]].next(lambda x: not dressed or self.held_by.get(x))]):
                w = worn_all.next(lambda x: b in self.fit[x]) or "none" if self.wn[b] else "none"
                h = "none"
                if self.held_by.get(b) and m["needs"] != "empty":
                    h = (turn_any if m["needs"] == "any" else turn_h[m["needs"]]).next() or "none"
                add(b, w, h, n, "every move")
        # 2: bodies, looks, weapons still not met
        base = ["state.standing", "state.walking", "state.dying"]
        for b in sorted(B):
            if b not in used_b and B[b]["living"]:
                add(b, "none", "none", "state.walking", "every body")
        persons = [k for k in self.who["player"] if B[k].get("wears")]
        pt = Turn(persons)
        for w in sorted(W):
            if w not in used_w and self.fit[w]:
                add(pt.next(lambda x: x in self.fit[w]) or min(self.fit[w]), w, "none", "state.walking", "every worn piece")
        for h in other + weapon_items:
            if h not in used_h:
                add(pt.next(), "none", h, "state.walking", "every weapon")
        # 3: the risky pairs
        low = [n for n in sorted(M) if SNEAK.search(n) and not isinstance(M[n]["bodies"], list) and M[n]["bodies"] in ("player", "person")]
        for g, d in G.items():
            if not d["weapon"]:
                continue
            long_ones = [i for i in items[g] if d["size"] in ("long", "very_long")] or ([items[g][0]] if d["hands"] == "two" else [])
            lt = Turn([n for n in low if g in self.allow[M[n]["needs"]]])
            for i in long_ones:
                add(pt.next(), "none", i, "state.crouching", "long weapon, sneaking")
                n = lt.next()
                if n:
                    add(pt.next(), "none", i, n, "long weapon, sneaking")
            if long_ones:
                for n in lt.xs:
                    add(pt.next(), "none", long_ones[0], n, "long weapon, sneaking")
        shared = [n for n in sorted(M) if M[n]["bodies"] in ("player", "person") and M[n]["needs"] in ("any", "empty")]
        up = {k: Turn([n for n in shared if r.search(n.split(".", 1)[-1])]) for k, r in RAISED_RE.items()}
        up["clip whose arm passes the shoulder"] = Turn([n for n in shared if M[n].get("arms_up")])
        self.raised = {k: len(t.xs) for k, t in up.items()}
        wide = [w for w in sorted(W) if W[w].get("wide") and self.fit[w] & set(persons)]
        wt = Turn(wide)
        for w in wide:
            for k, t in up.items():
                n = t.next()
                if n:
                    add(pt.next(lambda x: x in self.fit[w]), w, "none", n, "wide piece, arms raised")
        for k, t in up.items():
            for n in t.xs:
                w = wt.next()
                add(pt.next(lambda x: x in self.fit[w]), w, "none", n, "wide piece, arms raised")
        # wings on everything done on the ground: every winged look with each such move
        ground = [n for n in shared if not AIR.search(n.split(".", 1)[-1])]
        wings = [w for w in sorted(W) if W[w].get("wings") and self.fit[w] & set(persons)]
        winged = [b for b in sorted(B) if B[b].get("wings")]
        self.ground, self.wings = ground, wings
        gt = Turn(wings)
        for n in ground:
            w = gt.next()
            if w:
                add(pt.next(lambda x: x in self.fit[w]), w, "none", n, "wings on the ground")
        for b in winged:
            for n in sorted(M):
                if b in M[n]["_b"] and not AIR.search(n.split(".", 1)[-1]) and (isinstance(M[n]["bodies"], list) or M[n]["bodies"] in ("living", "beast") or n.startswith("state.")):
                    add(b, "none", "none", n, "wings on the ground")
        for w in wings:
            for n in ("state.standing", "state.walking", "state.crouching", "state.sitting", "state.sleeping", "state.dying", "state.sprinting", *(x for x in M if x.startswith(("getup.", "fall.")))):
                if n in M:
                    add(pt.next(lambda x: x in self.fit[w]), w, "none", n, "wings on the ground")
        self.cases, self.why = cases, why
        self.pair_wide, self.winged = wide, winged
        for what, all_, used in (("body", [b for b in B if B[b]["living"]], used_b), ("worn", [w for w in W if self.fit[w]], used_w), ("held", other + weapon_items, used_h), ("move", [n for n in M if M[n]["_b"]], {k[3] for k in cases})):
            miss = sorted(set(all_) - used)
            if miss:
                raise SystemExit(f"the reduced set misses {len(miss)} of kind {what}: {miss[:10]}")

    # ----- the file -----------------------------------------------------------------------------------------------------
    def write(self):
        B, W, G, M = self.bodies, self.worn, self.groups, self.moves
        pose = collections.Counter(self.pose_role.values())
        named = {k: v for k, v in pose.items() if k != "writes limbs, without Pose in its name"}
        art = sorted(p.relative_to(ROOT).as_posix() for p in (ROOT / "art").rglob("*.animation.json")) if (ROOT / "art").exists() else []
        living = [b for b in B.values() if b["living"]]
        drawn = [m for m in M.values() if not m.get("thing")]
        kinds = lambda xs, k: dict(sorted(collections.Counter(str(x.get(k)) for x in xs).items()))
        src_of = lambda m: m.split(".", 1)[0]
        counts = {
            "bodies": len(B), "living bodies": len(living), "player forms": sum(1 for b in B.values() if b.get("player")),
            "entity types registered by the mods": len(self.types), "places that build an entity type": self.type_sites, "renderer registrations": self.reg_sites, "vanilla bodies": sum(1 for k in B if k.startswith("minecraft.")),
            "bodies by model": kinds(B.values(), "model"), "living bodies by shape": kinds(living, "shape"), "living bodies by ground contact": kinds(living, "ground"),
            "worn looks": len(W), "worn looks by kind": kinds(W.values(), "kind"),
            "held items": sum(d["count"] for d in G.values()), "held groups": len(G), "weapons among them": sum(d["count"] for d in G.values() if d["weapon"]),
            "moves of bodies": len(drawn), "clips of blocks, items and guns (not bodies)": len(M) - len(drawn),
            "moves by where they are written": dict(sorted(collections.Counter(src_of(k) for k, m in M.items() if not m.get("thing")).items())),
            "player animation names, each once": len({k.split(".", 2)[-1] for k in M if k.startswith("clip.")}),
            "moves written in code": sum(1 for m in drawn if m["code"]), "moves written in data": sum(1 for m in drawn if not m["code"]),
            "moves with no body found": sum(1 for m in drawn if not m["_b"]),
            "animation files": {k: len(v) for k, v in sorted(self.files.items())},
            "GeckoLib animation files in art/ (not shipped)": len(art),
            "classes with Pose in the name": {"all": sum(named.values()), **dict(sorted(named.items()))},
            "pose-writing classes without Pose in the name": pose.get("writes limbs, without Pose in its name", 0),
            "Java classes of keyframes": len(self.key_classes),
            "combinations that can happen": self.full, "reduced set": len(self.cases), "reduced set by reason": dict(sorted(self.why.items())),
            "unknown": len(self.unknown),
        }
        parts = {"b": sorted({c[0] for c in self.cases}), "w": sorted({c[1] for c in self.cases}), "h": sorted({c[2] for c in self.cases}), "m": sorted({c[3] for c in self.cases})}
        rev = {k: {x: i for i, x in enumerate(v)} for k, v in parts.items()}
        by_reason = collections.defaultdict(list)
        for (b, w, h, m), r in sorted(self.cases.items()):
            by_reason[r].append(f"{rev['b'][b]},{rev['w'][w]},{rev['h'][h]},{rev['m'][m]}")
        slim = lambda d: {k: v for k, v in d.items() if not k.startswith("_") and v not in (None, False, [], "") or k in ("living", "code", "bodies")}
        files = sorted({m["from"] for m in M.values()})
        at = {f: i for i, f in enumerate(files)}
        data = {
            "about": {
                "made_by": "tools/flesh/census.py", "case_id": "<body>__<worn>__<held>__<move>; none = bare or empty-handed",
                "a_case": "one body, at most one worn look, at most one held item, one move",
                "scope": "the four mods (Powers, Kingdoms, Kitchen, Tinkering) as they run together, and vanilla's living bodies; not ports/, other mods or resource packs of theirs",
                "can_happen": "a move only on the bodies it names; a worn look only on bodies that draw it (armour: a renderer with an armour layer); a held item only in hands that draw it and only for moves of its own pose, or of any",
                "reduction": "deal every move once, taking bodies, looks and weapons in turn; add each body, look, weapon and held group not yet met; then the risky pairs: long or two-handed weapons with sneaking, wide pieces with each family of arm-raising move and each such move with a wide piece, winged looks and winged bodies with what is done on the ground",
                "moves_from": "index into move_files", "reduced_rows": "body,worn,held,move: indexes into reduced_parts",
            },
            "counts": counts, "bodies": {k: slim(b) for k, b in sorted(B.items())}, "worn": {k: slim(w) for k, w in sorted(W.items())}, "held": G,
            "move_files": files, "moves": {k: {**slim(m), "from": at[m["from"]]} for k, m in sorted(M.items())},
            "files": {k: v for k, v in sorted(self.files.items()) if k != "player animations"} | {"art, not shipped": art},
            "who": self.who, "pose_classes": {r: sorted(f for f, x in self.pose_role.items() if x == r) for r in sorted(pose)},
            "no_ground_contact": sorted(k for k, b in B.items() if b["living"] and b["ground"] in ("none", "not in source")),
            "reduced_parts": parts, "reduced": {r: " ".join(v) for r, v in sorted(by_reason.items())},
            "unknown": self.unknown, "vanilla": self.van.data,
        }
        return "{\n" + ",\n".join(f"{json.dumps(k)}:" + self.dump(v) for k, v in data.items()) + "\n}\n"

    @staticmethod
    def dump(v):
        """One line for each entry, so a change reads as one line in a diff."""
        line = lambda x: json.dumps(x, ensure_ascii=False, separators=(",", ":"), sort_keys=True)
        if isinstance(v, dict) and v:
            return "{\n" + ",\n".join(f" {line(k)}:{line(x)}" for k, x in v.items()) + "\n}"
        if isinstance(v, list) and v and isinstance(v[0], dict):
            return "[\n" + ",\n".join(" " + line(x) for x in v) + "\n]"
        return line(v)

    def run(self):
        for step in (self.make_bodies, self.make_worn, self.make_held, self.make_moves, self.combine, self.reduce):
            step()
        return self.write()


def case_ids(data):
    """Every case of the reduced set as (id, body, worn, held, move, reason), from a loaded census.json."""
    p = data["reduced_parts"]
    for reason, rows in data["reduced"].items():
        for row in rows.split():
            b, w, h, m = (int(x) for x in row.split(","))
            one = p["b"][b], p["w"][w], p["h"][h], p["m"][m]
            yield ("__".join(one), *one, reason)


def main():
    text = Census().run()
    if "--check" in sys.argv:
        same = OUT.exists() and OUT.read_text(encoding="utf-8") == text
        print("census.json is up to date" if same else "census.json is out of date: run python tools/flesh/census.py")
        return 0 if same else 1
    OUT.write_text(text, encoding="utf-8", newline="\n")
    print(json.dumps(json.loads(text)["counts"], indent=1))
    print(f"{OUT} {len(text.encode('utf-8')) / 1e6:.2f} MB")
    return 0


if __name__ == "__main__":
    sys.exit(main())
