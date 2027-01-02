#!/usr/bin/env python3
"""The census: every body, worn piece, held thing and move the four mods can draw, and the combinations of them.

    python tools/flesh/census.py            write tools/flesh/census.json
    python tools/flesh/census.py --check    say whether census.json is what the source gives now (exit 1 if not)
    python tools/flesh/census.py --quick    the same in a few seconds, by names only: what is new or gone (exit 1 if anything is)

Everything is read from Java source, resources and (for vanilla bodies) the Minecraft jar. The only lists typed here are
RULES: which enums are moves, which words make a weapon a kind, and so on. What the rules can't settle goes in "unknown".

An id is built from its parts, so it stays the same when other things are added:
    case = <body>__<worn>__<held>__<move>, "none" for bare or empty-handed; no part holds a double underscore.
"""
import collections
import copy
import hashlib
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
    "StoryFigure.Act": "person", "BodyMotion.Mood": "person", "Postures.Kind": "person", "PetPoses.Act": "pets",
    "DogTricks.Trick": "dogs", "Gait": "beast", "BalanceBody.State": "person",
}
# Enums first counted as moves that only say which pose is taken. Their old cases keep their ids, and can't be played.
LABELS = {
    "DownedPose.Kind": "not a move: what kind of body is down; how it lies is DownedPose.Style",
    "FreefallPose.Drop": "not a move: how far there is to fall; how the body falls is FreefallPose.Style",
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
# Who plays clips through Player Animation Library: a class that calls it, or one of these, which hand it a name.
PLAYS = re.compile(r"PlayerAnimResources|PlayerAnimationAccess|CoreMotion\.play\(|\bMobSwing\(|FieryMobAnimations\.")
HANDS_ON = {"TwinBatons", "BowStance", "CloseBows", "Anglers", "SnowAnimations", "CoreMotion", "NpcDodge"}
# Players that are still in the source but never get as far as playing, and how to tell that it is still so.
GATES = {
    "NpcStances": (lambda src: not [f for f in src.by_name.get("FieryCombatClient", []) if not standby(f)],
        "only NpcStances asks for it, and only after Powers' FieryCombatClient has named a stance: that class is gone"),
    "MobCombat": (lambda src: any(re.search(r"\bMoves\s+moves\(ItemStack \w+\)\s*\{\s*return null;", src.s(f)) for f in src.by_name.get("BetterCombatBridge", [])),
        "only MobCombat's weapon strings ask for it, and BetterCombatBridge.moves gives no weapon a string any more"),
}
# Vanilla+ is Kitchen without Powers and Kingdoms. These play its clips there, beside whoever PLAYS or HANDS_ON names.
ALONE_PLAYS = {"FieryCombatClient", "StanceMotion", "CombatMode", "StringMoves", "Bind", "CoreMotionPal"}
# A move of Vanilla+ has this before its name, as the same body doing the same thing is drawn by other code there.
ALONE = "vanilla_plus."
UNASKED = "no live code builds its name and no data lists it"
# Living things of no body: what is drawn is an item, or nothing.
CORPSE = re.compile(r"(^|[._])corpse$")
WHOLE_LIFE = ("state.walking", "fall.limp", "fall.ragdoll", "state.dying")
HEADGEAR = re.compile(r"helm|hood|hat\b|(^|_)hat|coif|cowl|bascinet|sallet|armet$|barbute|burgonet|morion|kettle|turban|bonnet|lobster_tail|(^|_)cap$|visor|laurel_wreath")
LONG = 1.3  # blocks past the grip: what sweeps the ground when you sneak
SNEAK = re.compile(r"crouch|sneak", re.I)
STAGES = re.compile(r"^(?!ADULT$|UNASSIGNED$|VALUES$|ENGLISH$)[A-Z]{4,}$")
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

    def only(self, at):
        """The same source with nothing but the files under `at`."""
        one = copy.copy(self)
        one.java = {f: t for f, t in self.java.items() if f.startswith(at)}
        one.res = [f for f in self.res if f.startswith(at)]
        one.by_name = collections.defaultdict(list, {n: got for n, fs in self.by_name.items() if (got := [f for f in fs if f.startswith(at)])})
        one.classes = collections.defaultdict(list, {n: got for n, cs in self.classes.items() if (got := [c for c in cs if c[0].startswith(at)])})
        return one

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
        return max(got, key=lambda g: (g[0] == near, SETUP != "powers" or "/pw/" not in g[0], len(os.path.commonprefix([g[0], near]))), default=None)


SETUP = "powers"  # or "vanilla_plus": which of the two is being counted


def standby(f):
    """Kitchen's copy of Powers' movement and fight: switched off when Powers is there (KitchenFreerun.enabled, FreerunMixins)."""
    return SETUP == "powers" and f.startswith("kitchen/") and "/pw/" in f


def plain(s):
    return re.sub(r"[^a-z0-9]", "", s.lower())


class Others:
    """The other mods of the pack whose mobs our tags and mixins name: what their jars say of each. Jars are read, never run.
    What was read stays in census.json, and a jar is opened again only for a mob that isn't there yet."""

    def __init__(self, old, van):
        self.old, self.van, self.data = (old or {}).get("other_mods") or {}, van, {}
        pack = (ROOT / "build.gradle").read_text(encoding="utf-8")
        self.slugs = sorted(set(re.findall(r'dep:\s*"(?:maven\.modrinth|curse\.maven):([\w-]+):', pack)))
        self.own = {"mca": next(iter(sorted((ROOT / "libs").glob("mca-fabric-*.jar"))), None)} if "mcaJar" in pack else {}
        self.jars = None

    def ships(self, ns):
        """The name the pack's mod list has for this mod, or None."""
        if self.own.get(ns):
            return "libs/" + self.own[ns].name
        want = plain(ns)
        return next((s for s in self.slugs if plain(s).startswith(want)), None) or next((s for s in self.slugs if want in plain(s)), None)

    def jar(self, ns, slug):
        if self.own.get(ns):
            return self.own[ns]
        if self.jars is None:
            home = Path.home()
            self.jars = sorted([*home.glob("AppData/Roaming/PrismLauncher/instances/*/.minecraft/mods/*.jar"), *home.glob(".local/share/PrismLauncher/instances/*/.minecraft/mods/*.jar")], key=lambda p: p.name)
        for j in self.jars:
            if plain(j.name).startswith((plain(ns), plain(slug))):
                with zipfile.ZipFile(j) as z:
                    if any(n.startswith(f"assets/{ns}/lang/") for n in z.namelist()):
                        return j
        return None

    def look(self, ns, paths, classes=()):
        """What is known of these mobs: {path: facts}; a path the jar doesn't register has the fact "gone"."""
        slug = self.ships(ns)
        was = self.old.get(ns, {})
        got = {p: was["mobs"][p] for p in paths if p in was.get("mobs", {})}
        tried = {c: was["classes"][c] for c in classes if c in was.get("classes", {})}
        got.update({p: was["mobs"][p] for p in tried.values() if p in was.get("mobs", {})})
        jar = self.jar(ns, slug) if set(paths) - set(got) or set(classes) - set(tried) else None
        name = was.get("jar")
        if jar:
            name = jar.name
            with zipfile.ZipFile(jar) as z:
                files = z.namelist()
                index = {n.rsplit("/", 1)[1][:-6]: n for n in files if n.endswith(".class")}
                flat = {plain(c): c for c in sorted(index, reverse=True) if "$" not in c}
                lang = json.loads(z.read(f"assets/{ns}/lang/en_us.json").decode("utf-8-sig"))
                facts = {}

                def read(c):
                    if c not in facts:
                        facts[c] = Vanilla.read(z.read(index[c]))
                    return facts[c]

                def living(c, want="LivingEntity"):
                    for _ in range(30):
                        if not c or c == want or c not in index:
                            break
                        c = read(c)[0]
                    return bool(c) and self.van.chain_has(c, want)
                for c in sorted(set(classes) - set(tried)):
                    p = snake(c)
                    tried[c] = p if c in index and living(c) and f"entity.{ns}.{p}" in lang else ""
                for p in sorted((set(paths) | {x for x in tried.values() if x}) - set(got)):
                    if f"entity.{ns}.{p}" not in lang:
                        got[p] = {"gone": True}
                        continue
                    w = plain(p)
                    cls = next((flat[x] for x in (w + "entity", w, "entity" + w) if x in flat), None)
                    egg = any(n.endswith((f"/items/{p}_spawn_egg.json", f"/items/spawn_egg_{p}.json", f"/loot_table/entities/{p}.json")) for n in files)
                    draws = sorted((c for x, c in flat.items() if w in x and "render" in x and not re.search("state|feature|layer|access", x)), key=lambda c: (len(c), c))
                    models = sorted((c for x, c in flat.items() if "model" in x and (x.startswith((w, "model" + w, "adult" + w))) and not re.search("state|baby|boots|headgear|saddle|tail", x)), key=lambda c: (len(c), c))
                    geo = next((n for n in files if n.endswith(f"/{p}.geo.json")), None)
                    parts = [b.get("name", "") for g in json.loads(z.read(geo)).get("minecraft:geometry", []) for b in g.get("bones", [])] if geo else []
                    for c in models[:1] if not geo else ():
                        parts = [x for x in read(c)[1] if re.fullmatch(r"[A-Za-z_]\w{1,30}", x)]
                    parts = [x for x in parts if re.search(r"leg|arm(?!ou?r)|thigh", x, re.I)]
                    got[p] = {k: v for k, v in {"class": cls, "living": living(cls) if cls else egg, "drawn_by": draws[0] if draws else None, "model": "GeckoLib" if geo else "ModelPart" if models else "unknown",
                        "animal": bool(cls) and living(cls, "Animal"), "limbs": sorted(set(parts))[:24], "shape": Census.bone_shape(parts)}.items() if v}
        known = {p: v for p, v in got.items()}
        self.data[ns] = {"in_pack_as": slug, "jar": name, "mobs": dict(sorted(known.items())), "classes": dict(sorted(tried.items()))}
        return known

    def mca(self):
        """What MCA's own classes say of its people: their stages of growing up, and the layers drawn on them."""
        if not self.own.get("mca"):
            return self.old.get("mca", {}).get("people", {})
        with zipfile.ZipFile(self.own["mca"]) as z:
            at = {n.rsplit("/", 1)[1][:-6]: n for n in z.namelist() if n.endswith(".class")}
            read = lambda c: Vanilla.read(z.read(at[c]))
            born = read("EntitiesMCA")[1]
            like = read("VillagerLikeEntityMCARenderer")
            people = {"stages": sorted(w.lower() for w in read("AgeState")[1] if STAGES.match(w)), "types": sorted(w for w in born if re.fullmatch(r"[a-z]+(_[a-z]+)*", w) and w.upper() in born and w not in ("attributes", "entities", "misc", "monster"))}
            for c in ("VillagerEntityMCARenderer", "ZombieVillagerEntityMCARenderer", "GrimReaperRenderer"):
                sup, _, made = read(c)
                up = like[2] if sup == "VillagerLikeEntityMCARenderer" else set()
                people[c] = {"layers": sorted(x[:-5].lower() for x in made if x in ("SkinLayer", "FaceLayer", "ClothingLayer", "HairLayer")), "wears": "HumanoidArmorLayer" in made | up, "holds": self.van.chain_has(like[0] if up else sup, "HumanoidMobRenderer")}
            people["slim_players"] = "slim" in read("PlayerEntityExtendedModel")[1]
            return people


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
            z_items = {n.rsplit("/", 1)[1][:-6]: self.read(z.read(n))[1] for n in names if re.match(r"net/minecraft/world/item/\w+Item\.class$", n)}
            self.data = {
                "bodies": sorted(n.rsplit("/", 1)[1][:-5] for n in names if n.startswith("data/minecraft/loot_table/entities/") and n.count("/") == 4 and n.endswith(".json")),
                "equipment": {n[27:-5]: sorted(json.loads(z.read(n)).get("layers", {})) for n in names if n.startswith("assets/minecraft/equipment/") and n.endswith(".json")},
                "items": sorted(n[23:-5] for n in names if n.startswith("assets/minecraft/items/") and n.endswith(".json")),
                "tags": {t: json.loads(z.read(f"data/minecraft/tags/item/{t}.json"))["values"] for t in ("swords", "axes", "spears", "pickaxes", "shovels", "hoes", "head_armor", "chest_armor", "leg_armor", "foot_armor")},
                "poses": sorted(w for w in self.words.get("Pose", ()) if re.fullmatch(r"[A-Z][A-Z_]{4,}", w) and w not in ("BY_ID", "CODEC", "STREAM_CODEC")),
                # which renderer class a vanilla body is drawn by, as EntityRenderers' own method references pair them
                "renderers": {},
            }
            self.data["arms"] = self.thrown(z_items, [i for i in self.data["items"] if f"assets/minecraft/blockstates/{i}.json" not in names])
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
    def thrown(classes, items):
        """Vanilla's things that are thrown or thrust by their own class: item -> how. An item's class has its name, or the end of it."""
        ways = {}
        for c, words in classes.items():
            how = {"thrown"} if words & {"spawnProjectileFromRotation", "spawnProjectileUsingShoot", "shootFromRotation"} else set()
            if "TRIDENT" in words or "SPEAR" in words:
                how.add("thrust")
            ways[c[:-4].lower()] = how
        out = {}
        for i in items:
            bits = i.split("_")
            c = next((k for n in range(len(bits)) if (k := "".join(bits[n:])) in ways), None)
            if c and ways[c]:
                out[i] = " ".join(sorted(ways[c]))
        return out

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
        self.others = Others(old, self.van)
        # the cases already dealt stay as they are, as long as they can still happen: people have the ids in hand
        self.old = old
        self.dealt = [c for c in case_ids(old) if not c[4].startswith(ALONE)] if old and old.get("reduced_parts") else []
        self.old_looks = {k: w for k, w in (old or {}).get("worn", {}).items() if k.startswith("layered.")}
        self.unknown = []
        self.bodies, self.worn, self.groups, self.moves = {}, {}, {}, {}
        self.clips_inside_unplayed = []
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

    def enum_number(self, name, const, field, near):
        """The number a constant of enum `name` is made with for `field`."""
        got = self.src.find(name, near)
        for n, consts, body in enums(self.src.s(got[0])) if got else ():
            args = dict(consts).get(const) if n == name else None
            for c in re.finditer(r"(?<![.\w])" + name + r"\s*\(([^)]*)\)\s*\{", body) if args else ():
                names = [p.split()[-1] for p in split_args(c.group(1))]
                if field in names and len(names) == len(args) and re.fullmatch(r"[\d.]+[fFdD]?", args[names.index(field)]):
                    return float(args[names.index(field)].rstrip("fFdD"))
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
                    if not me["cls"] and en:
                        g = re.search(r"\(\s*(?:\w+\.)?" + v.upper() + r"\s*,\s*(?:[A-Z]\w*\.)*([A-Z]\w*)::new", s)
                        me["cls"] = g.group(1) if g else None
                    if size:
                        me["size"] = [float(size.group(1)), float(size.group(2))]
                    elif en and (g := re.search(r"\.sized\(\s*\w+\.(\w+)\s*,\s*\w+\.(\w+)\s*\)", s[m.start():s.find(";", m.start())])):
                        got = [self.enum_number(en, v.upper(), x, f) for x in g.groups()]
                        if all(got):
                            me["size"] = got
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
        if {"fore_l", "fore_r", "hind_l", "hind_r"} <= {(n or "").lower() for n in names}:
            return "beast"
        if len({m.group(1) for n in names if (m := re.match(r"leg_?(\d)_?[lr]", (n or "").lower()))}) >= 3:
            return None  # six legs or more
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
        self.horse_builds()
        self.player_forms()
        blank = [k for k, b in self.bodies.items() if b["living"] and b["shape"] == "other" and b["shape_from"] in ("nothing to tell by", "no arms and legs, nor four legs, by name")]
        self.dunno("body", f"{len(blank)} living bodies of shape \"other\": " + ", ".join(blank), "no tag, measured rig, vanilla model or telling part names: flyers, swimmers, blobs and crawlers mostly, but a two- or four-legged one whose parts have other names may be among them, and then the shared person or beast moves are missing for it")
        self.other_mobs(rig, measured)
        self.dunno("body", "the young of animals, other than MCA's children and our own young with a model of their own", "many draw a smaller model when young; the census lists the grown one")

    def other_mobs(self, rig, measured):
        """Mobs of the pack's other mods that our tags or mixins name, and MCA's people."""
        ours = {"minecraft", "c", "fabric", "neoforge", "forge", *(x.split(":")[0] for x in self.types)}
        seen, where = collections.defaultdict(set), {}
        for f in self.src.res:
            if "/tags/entity_type/" in f:
                for v in self.json(f).get("values", []):
                    v = v["id"] if isinstance(v, dict) else v
                    if ":" in v and v.lstrip("#").split(":")[0] not in ours:
                        ns, p = v.lstrip("#").split(":")
                        if v.startswith("#"):
                            self.dunno("body", v, f"a tag of another mod, named in {f}: which mobs it holds is in that mod")
                            continue
                        seen[ns].add(p)
                        where.setdefault(f"{ns}:{p}", f)
        # classes our mixins reach into; the mod is told by a word of the class's package
        classes = collections.defaultdict(dict)
        for f, t in self.src.java.items():
            if "@Mixin" in t and not standby(f):
                for c in re.findall(r'targets\s*=\s*\{?\s*"([\w.$]+)"', t):
                    ns = next((n for n in seen if plain(n) in {plain(x) for x in c.split(".")}), None)
                    if ns:
                        classes[ns].setdefault(c.rsplit(".", 1)[-1].split("$")[0], f)
        tags = lambda *names: set().union(*(self.tag(n) for n in names))
        four = tags("jaymoskitchen:body/quadruped", "jaymospowers:body/quadruped")
        odd = tags("jaymoskitchen:birds", "jaymoskingdoms:nature/snakes", "jaymoskitchen:no_legs", "jaymoskitchen:body/arthropod", "jaymoskitchen:body/flyer", "jaymoskitchen:body/simple", "jaymospowers:blood/bug", "jaymoskingdoms:squashable_bugs", "jaymoskitchen:small_corpses", "jaymoskitchen:fish_corpses")
        hides = tags("jaymoskitchen:hide_animals", "jaymoskitchen:small_hide_animals")
        for ns in sorted(seen):
            slug = self.others.ships(ns)
            if not slug:
                self.dunno("body", f"{ns}: " + ", ".join(sorted(seen[ns])), f"{len(seen[ns])} named in our tags, but the pack's mod list has no mod of that name")
                continue
            if ns == "mca":
                self.townsfolk(seen[ns], rig)
                continue
            facts = self.others.look(ns, seen[ns], classes[ns])
            gone = sorted(seen[ns] - set(facts) | {p for p, d in facts.items() if d.get("gone")})
            if gone:
                self.dunno("body", f"{ns}: " + ", ".join(gone), f"{len(gone)} named in our tags, but the {slug} the pack ships registers nothing of that name" if set(gone) <= set(facts) else "its jar could not be read here")
            dull = sorted(p for p, d in facts.items() if not d.get("gone") and not d.get("living"))
            if dull:
                self.dunno("body", f"{ns}: " + ", ".join(dull), f"{len(dull)} named in our tags, but its jar gives no living body: thrown, shot, or only a name")
            blank = []
            for p, d in sorted(facts.items()):
                if d.get("gone") or not d.get("living"):
                    continue
                i = f"{ns}:{p}"
                b = self.body(i, f"{ns}.{p}", None, d.get("model", "unknown"), [], True, rig, measured, None, None, "src/")
                tagged = b["shape_from"] in ("ragdoll tag", "measured rig")
                if not tagged:
                    got = d.get("shape")
                    b["shape"], b["shape_from"] = ("beast", "our tags for four-legged bodies") if i in four else ("other", "our tags for birds, fish, bugs and the legless") if i in odd or "crab" in p \
                        else ("beast", "its model's part names, in its mod's jar: an animal, so its arms are forelegs") if got == "person" and (d.get("animal") or i in hides) else (got, "its model's part names, in its mod's jar") if got \
                        else ("beast", "our tag for animals with a hide") if i in hides else ("other", "its model's part names don't say")
                    b.pop("wings", None)
                if b["shape"] == "person":
                    b["wears"] = b["holds"] = False
                b.update({k: v for k, v in {"drawn_by": d.get("drawn_by"), "entity_class": d.get("class"), "other_mod": slug, "registered": where.get(i) or classes[ns].get(d.get("class"))}.items() if v})
                if b["model"] == "unknown" or b["shape_from"] == "its model's part names don't say":
                    blank.append(p)
            if blank:
                self.dunno("body", f"{ns}: {', '.join(blank)}", f"{len(blank)} mobs of {slug} whose shape its jar doesn't tell by leg and arm names: walked, limped and dropped like the rest, but the shared beast or person moves may be missing for them")

    def townsfolk(self, named, rig):
        """MCA's people: a man's and a woman's build, each stage of growing up, their dead, the reaper, and players in MCA's look."""
        mca = self.others.mca()
        self.others.data["mca"] = {"in_pack_as": self.others.ships("mca"), "people": mca}
        if not mca:
            self.dunno("body", "mca: " + ", ".join(sorted(named)), "MCA's jar is not in libs, so its people could not be read")
            return
        note = "MCA sizes each by its genes (height, width, head, breasts): the same model, stretched"
        for v in mca["types"]:
            if not re.search("villager|reaper", v):
                continue
            by = "GrimReaperRenderer" if "reaper" in v else "ZombieVillagerEntityMCARenderer" if "zombie" in v else "VillagerEntityMCARenderer"
            for stage in [None] + (mca["stages"] if "villager" in v else []):
                b = self.bodies[part(f"mca.{v}" + (f".{stage}" if stage else ""))] = {"id": f"mca:{v}", "model": "ModelPart", "living": True, "shape": "person", "shape_from": "its renderer", "drawn_by": by,
                    "ground": "not in source", "wears": mca[by]["wears"], "holds": mca[by]["holds"], "registered": self.others.data["mca"]["in_pack_as"], "changed_by_pack": "Kingdoms' mixins on MCA (hair, cover, armour fit, head size) and the limp, ragdoll and wound mixins"}
                if "villager" in v:
                    b.update({"build": "female" if "female" in v else "male", "layers": mca[by]["layers"], "sized": note})
                    if "hair" in mca[by]["layers"]:
                        b["hair"] = True
                if stage:
                    b["stage"] = stage
        for build in ("male", "female"):
            for arms in ("wide", "slim") if mca["slim_players"] else ("wide",):
                self.bodies[f"player.mca.{build}.{arms}"] = {"id": "minecraft:player", "form": f"MCA's look, {build}, {arms} arms", "model": "ModelPart", "living": True, "shape": "person", "shape_from": "the player's rig, in MCA's look", "drawn_by": "AvatarRenderer",
                    "ground": "measured feet", "wears": True, "holds": True, "player": True, "hair": True, "build": build, "layers": mca["VillagerEntityMCARenderer"]["layers"], "sized": note}
        other = sorted(set(mca["types"]) - {v for v in mca["types"] if re.search("villager|reaper", v)})
        gone = sorted(named - set(mca["types"]))
        if gone:
            self.dunno("body", "mca: " + ", ".join(gone), "named in our tags, but the MCA the pack ships registers nothing of that name")
        self.dunno("body", "mca: " + ", ".join(other), "MCA's things, not bodies: a crib and a fishing bobber")
        self.dunno("body", "MCA's people: how far the genes stretch them, where their soles are, and whether villagers are ever drawn with slim arms", "set in MCA's code when the game runs; only names and parents were read from its jar")
        self.dunno("body", "MCA's people: clothes, faces and hair textures", "pictures on the same layer boxes, not shapes, so one body stands for all of them; the 3D hair on them is Immersive Hair Growth's, whose models are not in this repository")

    def horse_builds(self):
        """Our horses are one renderer and a build for each breed, and some wear wings or a horn: each is a body of its own."""
        horse = self.bodies.get("minecraft.horse")
        winged = {f.rsplit("/", 1)[1][:-5] for f in self.src.res if re.search(r"/assets/\w+/wings/\w+\.json$", f)}
        for f in sorted(x for x in self.src.res if x.endswith("/horse/builds.json") and not standby(x)):
            for n, d in sorted(self.json(f).get("builds", {}).items()) if horse else ():
                b = self.bodies[part(f"minecraft.horse.{n}")] = {**horse, "build_of": "minecraft.horse", "form": f"the {n.replace('_', ' ')}'s build", "model_file": f}
                if n in winged or any("wing" in p.get("name", "") for p in d.get("parts", [])):
                    b["wings"] = True
        kinds = next((x for x in self.src.by_name.get("WonderHorses", []) if not standby(x)), None)
        m = re.search(r"static final int ([^;]*\bNONE\b[^;]*);", self.src.s(kinds)) if kinds and horse else None
        for n in re.findall(r"\b([A-Z]+)\s*=", m.group(1)) if m else ():
            if n != "NONE":
                b = self.bodies[f"minecraft.horse.{n.lower()}"] = {**horse, "build_of": "minecraft.horse", "form": f"any build, {n.lower()}", "model_file": kinds}
                if n == "WINGED":
                    b["wings"] = True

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
        self.layered_looks(add)
        layers = []
        for name, where in sorted(self.src.classes.items()):
            for f, up in where:
                if re.search(r"(RenderLayer|Layer|FeatureRenderer)$", up) and "/client/" in f and not standby(f) and "Mixin" not in name:
                    layers.append(name)
        self.layers = sorted(set(layers))
        self.dunno("worn", f"{len(self.layers)} render layers: " + ", ".join(self.layers), "each adds something to a body when its own condition holds (a power, a wound, a glow, a back item): which ones add shapes and which only skin is not in data, so they are not in the combinations")
        self.dunno("worn", "armour trims, dyes, and sets mixed piece by piece", "a case wears one look at a time; trims and dyes change only the picture, mixed pieces are not counted")

    def harness(self):
        """The heraldry harness: {worn look: (slot, whether it is metal or mail)}, from the table that registers its pieces."""
        f = next((x for x in self.src.by_name.get("HeraldryArmour", []) if not standby(x)), None)
        out = {}
        if not f:
            return out
        s = self.src.s(f)
        lists = {m.group(1): re.findall(r'"(\w+)"', m.group(2)) for m in re.finditer(r"\b([A-Z_]+)\s*=\s*(?:java\.util\.)?(?:List|Set)\.of\(([^;]*?)\);", s)}
        cloth = set(lists.get("NOT_METAL", []))
        loops = [(m.start(), balanced(s, m.end() - 1), m.group(1), re.findall(r'"(\w+)"', m.group(2)) or lists.get(m.group(2).strip().rsplit(".", 1)[-1], [])) for m in re.finditer(r"for\s*\(\s*String\s+(\w+)\s*:\s*([^{]*?)\)\s*\{", s)]
        for m in re.finditer(r"(?<![\w.])(part|worn|coat)\(", s):
            a = split_args(s[m.end():balanced(s, m.end() - 1) - 1])
            if a and a[0].startswith("String "):
                continue
            loop = next((x for x in loops if x[0] < m.start() < x[1] and x[2] == a[0]), None) if a else None
            for n in loop[3] if loop else re.findall(r'^"(\w+)"$', a[0]) if a else []:
                if m.group(1) == "part" and len(a) >= 8:
                    model = n if loop and a[7] == loop[2] else (re.findall(r'^"(\w+)"$', a[7]) or [None])[0]
                    slot, metal = a[1].rsplit(".", 1)[-1], ("IRON_INGOT" in a[6] or a[5] == "true") and n not in cloth
                else:
                    model, slot, metal = n, "CHEST" if "CHESTPLATE" in "".join(a) or m.group(1) == "coat" else "BODY", m.group(1) == "worn" and n not in cloth
                k = part(f"bb.heraldry_{model}")
                if model and k in self.worn:
                    out[k] = (slot, metal or out.get(k, (0, False))[1])
        return out

    def layered_looks(self, add):
        """Two looks at once, where the code draws both: hair under what covers a head, a costume under metal, a backpack over clothes."""
        W, harness = self.worn, self.harness()
        if not harness:
            self.dunno("worn", "HeraldryArmour", "the harness's table could not be read: no looks over or under it are listed")

        def both(a, b, kind, fits, **more):
            add(f"layered.{a}.{b}", kind, fits, "both at once", of=[a, b], **more)

        def near(x, xs):
            """The same partner for `x` every time, whatever else joins the list."""
            return min(xs, key=lambda y: hashlib.sha1(f"{x}|{y}".encode()).digest())
        # hair: its own layer on everyone MCA draws, and on a plain skin Immersive Hair Growth's
        heads = {k for k, (slot, _) in harness.items() if slot == "HOOD"}
        heads |= {k for k, w in W.items() if k.startswith(("bb.", "geo.", "costume.mask.", "costume.helm.", "look.")) and HEADGEAR.search(k.rsplit(".", 1)[-1]) and not re.search("crest|skirt|cuirass|armor$", k)}
        heads |= {k for k in W if k.startswith(("costume.mask.", "costume.helm."))}
        for k in sorted(heads):
            kept = k.startswith("look.") or k.endswith("laurel_wreath")
            both("hair", k, "hair under headgear", "haired" if W[k]["fits"] == "armour" else "haired_player", hair="kept: nothing hides it under this" if kept else "hidden where the mask covers the head, else kept" if k.startswith("costume.") else "only a beard shows: HairCover hides the rest")
        cuts = sorted(k for k in W if k.startswith("costume.") and not k.startswith(("costume.mask.", "costume.helm.", "costume.metal.")))
        metal = sorted(k for k, (slot, m) in harness.items() if m and slot not in ("HOOD", "CREST"))
        bodied = [k for k in cuts if k.startswith("costume.cut.")]
        pairs = {(near(m, bodied), m) for m in metal if bodied} | {(c, near(c, metal)) for c in cuts if metal}
        bag = next((x for x in self.src.by_name.get("BackpackModel", []) if not standby(x)), None)
        if bag:
            add("back.backpack", "backpack", "player", "built in code", source=bag)
            over = [k for k in bodied] + sorted(k for k, (slot, _) in harness.items() if slot in ("OVER", "SHOULDERS", "MAIL", "NECK", "WAIST", "CHEST", "PADDING")) + sorted(k for k in W if k.startswith("set."))
            for k in over:
                both(k, "back.backpack", "backpack over clothes", "player")
        for k, w in self.old_looks.items():  # a pair dealt before stays, while both its pieces are there
            if w["kind"] == "costume under metal" and set(w["of"]) <= set(W) and w["of"][1] in metal:
                pairs.add(tuple(w["of"]))
        for a, b in sorted(pairs):
            both(a, b, "costume under metal", "player")
        self.dunno("worn", "layers that are never drawn together", "by the code: bandages and splints under armour, a costume or a symbiote suit; a harness's hood or crest over a costume; cloth of the harness over a costume; a cape under a backpack. So no case has them")
        self.dunno("worn", "three or more looks at once, and pairs other than hair, costume, metal and backpack", "they occur (a full harness is a dozen pieces); the census pairs each costume and each metal piece with one partner, not with all")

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
        self.find_arms()
        self.no_length = [i for i in self.item_len if i not in lengths]
        self.dunno("held", "how each item is held", "the game asks WeaponKind and item components that are only set at run time; the census goes by the same words, the sword/axe/spear tags and weapon_lengths.json, so a few items may sit in the neighbouring group")
        self.dunno("held", f"{len(self.no_length)} weapons without a measured length", "their style's own length is used: " + ", ".join(self.no_length[:30]) + (" ..." if len(self.no_length) > 30 else ""))
        self.dunno("held", "items of other mods (Epic Knights, TACZ gun packs and the like)", "only those named in weapon_lengths.json are listed; the rest are not in this repository")

    def find_arms(self):
        """Things in no weapon group that are fought with all the same: thrown, shot, thrust, or struck with by their own code.

        self.arms: item -> how. Read from each item class (its own text and its parents'), from what its registration says
        (sword, axe or spear of a material), from vanilla's item classes, and from the tag of things that hurt when thrown."""
        src, loose = self.src, {f"{ns}:{i}" for d in self.groups.values() if not d["weapon"] for ns, v in d["items"].items() for i in v.split()}
        every = loose | {f"{ns}:{i}" for d in self.groups.values() for ns, v in d["items"].items() for i in v.split()}
        self.arms = arms = {}

        def say(i, how):
            if i in loose:
                if arms.get(i) == "flung":
                    del arms[i]
                arms[i] = " ".join(sorted(set(arms.get(i, "").split()) | set(how)))
        for i, how in self.van.data.get("arms", {}).items():
            say("minecraft:" + i, how.split())
        for i in self.tag("jaymospowers:q_throw_hurts", "item"):
            if i not in arms:
                say(i, ["flung"])
        # every item class: how it is used
        kin = collections.defaultdict(list)
        for c, got in src.classes.items():
            for f, up in got:
                if up:
                    kin[up].append((f, c))
        classes, todo = {}, [(f, c, None) for up, got in kin.items() if up == "Item" or up.endswith("Item") and up not in src.classes for f, c in got]
        while todo:
            f, c, up = todo.pop()
            if (f, c) in classes:
                continue
            classes[f, c] = up
            todo += [(g, k, (f, c)) for g, k in kin.get(c, ()) if g == f or not any(x == g for x, _ in src.classes[c])]
        body = {}

        def text(f, c):
            if (f, c) not in body:
                m = re.search(r"\bclass\s+" + c + r"\b[^{;]*\{", src.s(f))
                body[f, c] = src.s(f)[m.start():balanced(src.s(f), m.end() - 1)] if m else ""
            return body[f, c]
        shoot = re.compile(r"\b(?:spawnProjectile\w*|shootFromRotation|shoot)\s*\(")

        def used(f, c, up):
            t, how = text(f, c), set()
            # the one who holds it is not who it hits
            if re.search(r"\b(?:hurtEnemy|postHurtEnemy)\s*\(", t) or any(w not in ("player", "user", "entity", "living", "holder", "self", "sp", "p", "stack", "super") for w in re.findall(r"\b(\w+)\.(?:hurtServer|hurtOrSimulate|hurt)\s*\(", t)):
                how.add("struck")
            if shoot.search(t):
                how.add("thrown")
            for k, n in set(re.findall(r"\b([A-Z]\w+)\.(\w+)\(", t)):
                for g in src.by_name.get(k, ()):
                    for m in re.finditer(r"\bstatic\b[^;{}=()]*\b" + n + r"\s*\([^{;]*\{", src.s(g)):
                        if shoot.search(src.s(g)[m.start():balanced(src.s(g), m.end() - 1)]):
                            how.add("thrown")
            if re.search(r"ItemUseAnimation\.(?:TRIDENT|SPEAR)\b", t):
                how.add("thrust")
            return how | (used(*up, classes[up]) if up else set())
        ways = {k: w for k, up in classes.items() if "ArrowItem" not in (k[1], up and up[1]) and (w := used(*k, up))}
        # where each is registered, and as what
        blocks = {f"{ns}:{i}" for d in self.groups.values() if d["size"] == "block" for ns, v in d["items"].items() for i in v.split()}
        by_path = collections.defaultdict(set)
        for i in every:
            by_path[i.split(":")[1]].add(i)
        named = collections.defaultdict(list)
        for k in ways:
            named[k[1]].append(k)
        made, lost = re.compile(r"\bnew\s+(?:\w+\.)*(\w+)\s*\(|\b(\w+)::new\b|(?<=\w\))\s*\.(sword|axe|spear)\(|\b[a-z]\w*\.(sword|axe|spear)\("), collections.defaultdict(set)
        for f in sorted(src.java):
            t = src.java[f]
            if standby(f) or "Item" not in t or not ("Properties" in t or "::new" in t):
                continue
            t = src.s(f)
            for m in made.finditer(t):
                c, how = m.group(1) or m.group(2), None
                if c:
                    near = [k for k in named.get(c, ()) if k[0] == f] or [k for k in named.get(c, ()) if k[0].endswith("/" + c + ".java") or k[0].rsplit("/", 1)[1][:-5] in t]
                    how = ways[near[0]] if near else None
                elif "Properties" in t and not re.search(r"ToolGrades|getItem", t[max(0, m.start() - 20):m.start()]):
                    how = {"struck", "thrust"} if (m.group(3) or m.group(4)) == "spear" else {"struck"}
                if how:
                    got = self.registered(f, t, m.start(), by_path)
                    for i in got:
                        if c or i not in blocks:
                            say(i, how)
                    if not got and c:
                        lost[c].add(f.rsplit("/", 1)[1])
        if lost:
            self.dunno("held", ("" if SETUP == "powers" else "Vanilla+: ") + "things fought with, by class: " + ", ".join(f"{c} ({', '.join(sorted(w))})" for c, w in sorted(lost.items())), "the ids they are registered under are put together when the game starts; if one is in no weapon group, it has no case of its own")
        for g, d in self.groups.items():
            got = {i: arms[i] for ns, v in d["items"].items() for i in (f"{ns}:{n}" for n in v.split()) if i in arms}
            if got:
                d["fought_with"] = got

    def registered(self, f, t, at, by_path, depth=0):
        """The item ids that the registration around index `at` of file `f` can be for."""
        home = HOME_NS[self.src.mod(f)]

        def ids(words):
            out = set()
            for w in words:
                got = by_path.get(w, ())
                out |= {i for i in got if i.startswith(home + ":")} or {i for i in got if not i.startswith("minecraft:")}
            return out
        a = max(t.rfind(x, 0, at) for x in ";{}") + 1
        # a lambda's braces belong to the statement around them
        while a > 1 and t[a - 1] == "{" and re.search(r"->\s*$", t[max(0, a - 8):a - 1]):
            a = max(t.rfind(x, 0, a - 1) for x in ";{}") + 1
        z = t.find(";", at)
        st = t[a:z if z > 0 else len(t)]
        got = ids(re.findall(r'"([a-z0-9_/]+)"', st))
        if got:
            return got
        here = self.method(t, at)
        if here:
            name, params, start, end = here
            up = t[start:at]
            # a key made a few lines above
            for w in re.findall(r"\bsetId\((\w+)\)|\bITEM,\s*(\w+)\s*,", st):
                w = w[0] or w[1]
                k = re.findall(r"\b" + w + r"\s*=\s*([^;]+);", up) or re.findall(r"\b" + w + r"\s*=\s*([^;]+);", t)
                for e in k[-1:]:
                    got |= ids(re.findall(r'"([a-z0-9_/]+)"', e))
                    for x in [] if got else re.findall(r"\bid\((\w+)\[", e):  # one of a list
                        for y in re.findall(r"\b" + x + r"\s*=\s*(?:new String\[\]\s*)?\{([^}]*)\}", t):
                            got |= ids(re.findall(r'"([a-z0-9_/]+)"', y))
                    for x in [] if got else re.findall(r"\bid\(([^()]*(?:\(\))?[^()]*)\)", e):
                        got |= ids(v for v, _, _ in self.value(f, t, x, at) or ())
            if got:
                return got
            # a helper: whoever calls it says the id
            if depth < 3 and params and any(re.search(r"\b" + n + r"\b", st) for _, n in params):
                cls = f.rsplit("/", 1)[1][:-5]
                for g in [f] + [g for g in sorted(self.src.java) if g != f and cls + "." + name + "(" in self.src.java[g]]:
                    s = self.src.s(g)
                    for c in re.finditer((r"(?<![\w.])" if g == f else r"\b" + cls + r"\.") + name + r"\s*\(", s):
                        if start > c.start() > start - 400 and g == f and "{" in s[c.end():start] and not ";" in s[c.end():start]:
                            continue  # where it is written
                        stop = balanced(s, c.end() - 1)
                        if re.match(r"\s*(?:throws [\w., ]+)?\{", s[stop:stop + 60]):
                            continue
                        w = ids(re.findall(r'"([a-z0-9_/]+)"', s[c.end():stop]))
                        got |= w or self.registered(g, s, c.start(), by_path, depth + 1)
                if got:
                    return got
            for x in re.findall(r"\b(?:id|item)\(\s*(\w+\.\w+(?:\(\))?|\w+)", st):
                got |= ids(v for v, _, _ in self.value(f, t, x, at) or ())
                k = re.fullmatch(r"\w+\.(\w+)\(\)", x)
                for g in sorted(self.src.java) if k and not got else ():  # a prefix and each constant's own word
                    m = re.search(r"\bString " + k.group(1) + r"\(\)\s*\{\s*return \"(\w+)\" \+ this\.\w+;", self.src.java[g]) if os.path.dirname(g) == os.path.dirname(f) else None
                    got |= ids(m.group(1) + w for w in re.findall(r'\("([a-z0-9_]+)"', self.src.s(g))) if m else set()
        m = re.search(r"\b([A-Z][A-Z0-9_]+)\s*=", st)
        if not got and m:
            got = ids([m.group(1).lower()])
        if not got:  # a file that is about one item
            only = len(re.findall(r"BuiltInRegistries\.ITEM\s*,", t)) == 1 and ids(re.findall(r'\bid\(\s*"([a-z0-9_/]+)"\s*\)', t))
            got = only if only and len(only) == 1 else got
        return got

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
        self.subs = subs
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
            if f.startswith("kitchen/") and SETUP == "powers":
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

        self.player_clips()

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
            if f.startswith("kitchen/") and stem.startswith("player_") and SETUP == "powers":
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
            row = [(c, int(v)) for c, v in re.findall(r"\b([A-Z][A-Z_]+)\s*=\s*(\d+)", n)]
            choices = len(row) > 1 and [v for _, v in row] == list(range(len(row)))  # 0, 1, 2 ... in one line: ways to get up
            for c, v in row:
                if choices and not c.startswith("NO_"):
                    self.move("getup." + c, f, "person", code=True)
                elif re.match(r"PLAIN|STAND|GUARD|LOW|MID|TENDRILS|OCTO|NANITE|ROUGH_NANITE|NO_LIFT", c):  # once counted as moves
                    self.move("getup." + c, f, "person", code=True, not_a_move=True, unplayed="not a move: it says that no limbs lift the body" if choices else "not a move: a number of ticks in GetUp")
        for cls in ("KeelOver", "WallSlump", "RiseMoves", "Limp", "Flop", "Pinned", "Ragdoll"):
            fs = [x for x in src.by_name.get(cls, []) if not standby(x)]
            if fs:
                self.move("fall." + snake(cls), fs[0], "living" if cls in ("Limp", "Flop", "Pinned", "Ragdoll") else "person", code=True)
            else:
                self.dunno("move", cls, "a fall the rules name, but the class is gone")
        models = [k for k, b in self.bodies.items() if b["model"] == "ModelPart" and b["living"]]
        self.model_moved = len(models)

    def player_clips(self):
        """Clips for the player's rig, and Kingdoms' own for its people. A file counts once however many copies of it there are,
        and each says whether anything live can play it."""
        src, kingdoms = self.src, "jaymoskingdoms"
        players = {}
        for f in src.java:
            n = f.rsplit("/", 1)[1][:-5]
            if not standby(f) and (n in HANDS_ON or PLAYS.search(src.java[f])):
                players.setdefault(n, []).append(f)
        shut = {n: why for n, (closed, why) in GATES.items() if n in players and closed(src)}
        for n in sorted(set(GATES) - set(players)):
            self.dunno("move", n, "a class the rules name as playing clips, but it is gone or plays none now")
        said, starts, words = collections.defaultdict(set), collections.defaultdict(set), set()
        for n, fs in players.items():
            for f in fs:
                s = src.s(f)
                for m in re.finditer(r'"([^"\\\n]{1,120})"(\s*\+)?', s):
                    w = m.group(1).split(":")[-1]
                    if re.search(r"\b(equals|startsWith|endsWith|contains)\(\s*$", s[max(0, m.start() - 20):m.start()]):
                        continue  # only compared with, not played
                    words.add(w.strip("_"))
                    if m.group(2) and w[-1:] in "_.v" and len(w) > 3:
                        starts[w].add(n)
                    else:
                        said[w].add(n)

        def pieces(x):
            """Whether `x` is made of words the players write, and numbers."""
            return x == "" or any(pieces(x[i:].lstrip("_")) for i in range(len(x), 0, -1) if x[:i].strip("_") in words or x[:i].isdigit())

        everywhere = {x.split(":")[-1] for f, t in src.java.items() if not standby(f) for x in re.findall(r'"([a-z0-9_:/]{4,80})"', t)}

        def who(name):
            """(how its name is come by, the open player's classes) or (why nothing plays it, ())."""
            by = said.get(name, set()) | {n for w, ns in starts.items() if name.startswith(w) and pieces(name[len(w):]) for n in ns}
            live = by - set(shut)
            if live:
                return "written out" if said.get(name, set()) - set(shut) else "built up", live
            return (shut[min(by)] if by else "its name is written in the code, but only by a class that plays no clips" if name in everywhere else UNASKED), ()

        files, same = {}, collections.defaultdict(list)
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
            files[f] = (f"clip.{pack}{m.group(1)}.{n}", m.group(1), n)
            same[(pack, n, hashlib.sha1(re.sub(r"\s+", "", self.src.text(f)).encode()).digest())].append(f)
        first = {}
        for fs in same.values():
            # the copy that is asked for by its mod's name, else the one in Powers
            asks = {n for f in fs for n in who(files[f][2])[1]}
            home = any(kingdoms in src.java[g] for n in asks for g in players[n])
            fs = sorted(fs, key=lambda f: ((files[f][1] == kingdoms) != home, files[f][1] != "jaymospowers", f))
            first.update({f: fs[0] for f in fs[1:]})
        unplayed = collections.defaultdict(list)
        for f, (key, ns, n) in files.items():
            d = self.json(f)
            clips = d["animations"] if isinstance(d.get("animations"), dict) else {}
            up = False
            for a in clips.values():
                for b, v in (a.get("bones") or {}).items():
                    if re.search(r"(right|left)_?arm$", b, re.I):
                        up = up or any(float(x) <= -110 for x in re.findall(r"\[\s*(-?\d+(?:\.\d+)?)", json.dumps(v.get("rotation", "") if isinstance(v, dict) else "")))
            whose = "player" if not f.startswith("kingdoms/") else "person"
            if len(clips) > 1:
                # one file, many clips: the file keeps its place, and the clips that are played are moves of their own
                can = {c: who(c) for c in clips}
                self.move(key, f, whose, self.style_of(n), arms_up=up, holds=len(clips), played="a file of clips; those played are listed one by one" if any(x[1] for x in can.values()) else None, unplayed=None if any(x[1] for x in can.values()) else UNASKED)
                for c, (how, by) in can.items():
                    if by:
                        self.move(f"{part(key)}.{c.split('.')[-1]}", f, whose, self.style_of(c), played=how, by=sorted(by))
                    else:
                        self.clips_inside_unplayed.append(f"{n}: {c}")
                continue
            if f in first:
                self.move(key, f, whose, self.style_of(n), arms_up=up, alias_of=part(files[first[f]][0]))
                continue
            how, by = who(n)
            self.move(key, f, whose, self.style_of(n), arms_up=up, **({"played": how, "by": sorted(by)} if by else {"unplayed": how}))
            if not by:
                unplayed[how].append(n)
        for why, ns in sorted(unplayed.items()):
            self.dunno("move", f"{len(ns)} player clips nothing can play: " + ", ".join(sorted(ns)), why)
        if self.clips_inside_unplayed:
            self.dunno("move", f"{len(self.clips_inside_unplayed)} clips inside files that hold many, that nothing plays: " + ", ".join(self.clips_inside_unplayed), UNASKED + "; they are not counted as moves")
        self.dunno("move", "clips a resource pack, a command or another mod could start by name", "Player Animation Library plays whatever id it is handed; only our own code and data were searched")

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
                        self.move(f"act.{'.'.join(snake(x) for x in q.split('.'))}.{c}", f, who, need, code=True, unplayed=LABELS.get(q), not_a_move=q in LABELS)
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
        who = {"player": [], "person": [], "beast": [], "living": [], "armour": [], "golem": [], "dogs": [], "pets": [], "haired": [], "haired_player": []}
        wolves, cats = ({"minecraft." + v} | self.subs.get(c, set()) for v, c in (("wolf", "Wolf"), ("cat", "Cat")))
        for k, b in sorted(B.items()):
            if not b["living"] or b["model"] == "nothing drawn":
                continue
            if k in wolves:
                who["dogs"].append(k)
            if k in wolves | cats:
                who["pets"].append(k)
            hair = b.get("hair") or k.startswith("player.heritage.") or k in ("player.wide", "player.slim")
            if hair and b.get("wears"):
                who["haired"].append(k)
                if b.get("player"):
                    who["haired_player"].append(k)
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
        builds = collections.defaultdict(list)
        for k, b in sorted(B.items()):
            if b.get("build_of"):
                builds[b["build_of"]].append(k)
        for m in M.values():
            if isinstance(m["bodies"], list) and set(m["bodies"]) & set(builds):
                m["bodies"] = sorted(set(m["bodies"]).union(*(builds[k] for k in m["bodies"] if k in builds)))
        self.who = who
        self.who_set = ws = {k: set(v) for k, v in who.items()}
        fit = {}
        for w, d in W.items():
            f = d["fits"]
            fit[w] = {k for k in ws["player"] if B[k].get("wears")} if f == "player" else ws[f] if f in ws else {f, *builds.get(f, ())} & set(B)
            if not fit[w]:
                self.dunno("worn", w, f"no body in the census wears it ({f})")
        self.fit = fit
        held_by = {}
        for k, b in B.items():
            if b.get("holds"):
                held_by[k] = True
        self.allow = {}
        for need in {m["needs"] for m in M.values()}:
            self.allow[need] = [] if need == "empty" else [g for g, d in G.items() if need == "any" or d["pose"] in need.split("+")]
        for n, m in M.items():
            bs = m["bodies"]
            m["_b"] = [k for k in bs if B[k]["living"] and B[k]["model"] != "nothing drawn" or CORPSE.search(k)] if isinstance(bs, list) else who[bs]
            if bs and not m["_b"]:
                m["effect"] = True  # the clip of an effect or a thrown thing: no body to check
        wn = collections.Counter(k for w in fit.values() for k in w)
        items = {g: d["count"] for g, d in G.items()}
        by_group = by_item = 0
        bare = {n: sum(items[g] for g in a) for n, a in self.allow.items()}
        for n, m in M.items():
            if m.get("alias_of") or m.get("unplayed"):
                continue  # the same clip again, or one that never happens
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
        body_move, worn_move, worn_body = set(), set(), set()

        def add(b, w, h, m, reason):
            if not self.can(b, w, h, m):
                return False
            k = (b, w, h, m)
            if k not in cases:
                cases[k] = reason
                why[reason] += 1
            if not M[m].get("not_a_move"):
                used_b.add(b)
                used_w.add(w)
                used_h.add(h)
            body_move.add((b, m))
            worn_move.add((w, m))
            worn_body.add((w, b))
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
        worn_all = Turn([w for w in sorted(W) if not W[w].get("of")])
        # 0: what was dealt before and can still happen keeps its id; the steps below only fill what is missing
        for _, b, w, h, m, reason in self.dealt:
            if b in B and (w == "none" or w in W) and m in M:
                add(b, w, h, m, reason)
        used_m = {k[3] for k in cases}
        went = {(k[0], k[3]) for k in cases}
        lively = lambda n: not M[n].get("alias_of") and not M[n].get("unplayed")
        # 1: every move once, the bodies, looks and weapons dealt out as they come round
        for n in sorted(M):
            m = M[n]
            if not m["_b"] or n in used_m or not lively(n):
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
            if b not in used_b and B[b]["living"] and B[b]["model"] != "nothing drawn":
                add(b, "none", "none", "state.walking", "every body")
        persons = [k for k in self.who["player"] if B[k].get("wears")]
        pt = Turn(persons)
        for w in sorted(W):
            if w not in used_w and self.fit[w] and not W[w].get("of"):
                add(pt.next(lambda x: x in self.fit[w]) or min(self.fit[w]), w, "none", "state.walking", "every worn piece")
        for h in other + weapon_items:
            if h not in used_h:
                add(pt.next(), "none", h, "state.walking", "every weapon")
        # what is no weapon by kind but is fought with: carried, in use, and low when it is as long as a spear
        held_at = {(k[2], k[3]) for k in cases}
        for i, how in sorted(self.arms.items()):
            h = part(i.replace(":", "."))
            for n in ["state.walking"] * (how != "flung") + ["state.using_item"] * bool({"thrown", "thrust"} & set(how.split())) + ["state.swinging"] * ("struck" in how or how == "flung") + ["state.crouching"] * ("thrust" in how):
                if (h, n) not in held_at:
                    add(pt.next(), "none", h, n, "a thing fought with")
        # 3: the risky pairs
        low = [n for n in sorted(M) if lively(n) and SNEAK.search(n) and not isinstance(M[n]["bodies"], list) and M[n]["bodies"] in ("player", "person")]
        for g, d in G.items():
            if not d["weapon"]:
                continue
            long_ones = [i for i in items[g] if d["size"] in ("long", "very_long")] or ([items[g][0]] if d["hands"] == "two" else [])
            lt = Turn([n for n in low if g in self.allow[M[n]["needs"]]])
            sneaks = {(k[2], k[3]) for k in cases if self.group_of.get(k[2]) == g and SNEAK.search(k[3])}
            for i in long_ones:
                if (i, "state.crouching") not in sneaks:
                    add(pt.next(), "none", i, "state.crouching", "long weapon, sneaking")
                n = None if any(x == i and y != "state.crouching" for x, y in sneaks) else lt.next(lambda x: x != "state.crouching")
                if n:
                    add(pt.next(), "none", i, n, "long weapon, sneaking")
                    sneaks.add((i, n))
            if long_ones:
                for n in [n for n in lt.xs if n not in {y for _, y in sneaks}]:
                    add(pt.next(), "none", long_ones[0], n, "long weapon, sneaking")
        shared = [n for n in sorted(M) if lively(n) and M[n]["bodies"] in ("player", "person") and M[n]["needs"] in ("any", "empty")]
        up = {k: Turn([n for n in shared if r.search(n.split(".", 1)[-1])]) for k, r in RAISED_RE.items()}
        up["clip whose arm passes the shoulder"] = Turn([n for n in shared if M[n].get("arms_up")])
        self.raised = {k: len(t.xs) for k, t in up.items()}
        wide = [w for w in sorted(W) if W[w].get("wide") and self.fit[w] & set(persons)]
        wt = Turn(wide)
        fam = {k: {(c[1], c[3]) for c in cases if W.get(c[1], {}).get("wide")} for k in up}
        raises = {k: (lambda n, k=k: bool(M[n].get("arms_up")) if k not in RAISED_RE else bool(RAISED_RE[k].search(n.split(".", 1)[-1]))) for k in up}
        fam = {k: {(w, n) for w, n in v if raises[k](n)} for k, v in fam.items()}
        for w in wide:
            for k, t in up.items():
                n = None if any(x == w for x, _ in fam[k]) else t.next()
                if n:
                    add(pt.next(lambda x: x in self.fit[w]), w, "none", n, "wide piece, arms raised")
        for k, t in up.items():
            met = {c[3] for c in cases if W.get(c[1], {}).get("wide")}
            for n in t.xs:
                if n in met:
                    continue
                w = wt.next()
                add(pt.next(lambda x: x in self.fit[w]), w, "none", n, "wide piece, arms raised")
        # wings on everything done on the ground: every winged look with each such move
        ground = [n for n in shared if not AIR.search(n.split(".", 1)[-1])]
        wings = [w for w in sorted(W) if W[w].get("wings") and self.fit[w] & set(persons)]
        winged = [b for b in sorted(B) if B[b].get("wings")]
        self.ground, self.wings = ground, wings
        gt = Turn(wings)
        flown = {c[3] for c in cases if W.get(c[1], {}).get("wings")}
        for n in ground:
            w = None if n in flown else gt.next()
            if w:
                add(pt.next(lambda x: x in self.fit[w]), w, "none", n, "wings on the ground")
        for b in winged:
            for n in sorted(M):
                if b in M[n]["_b"] and lively(n) and (b, n) not in went and not AIR.search(n.split(".", 1)[-1]) and (isinstance(M[n]["bodies"], list) or M[n]["bodies"] in ("living", "beast") or n.startswith("state.")):
                    add(b, "none", "none", n, "wings on the ground")
        for w in wings:
            for n in ("state.standing", "state.walking", "state.crouching", "state.sitting", "state.sleeping", "state.dying", "state.sprinting", *(x for x in M if x.startswith(("getup.", "fall.")))):
                if n in M and lively(n) and (w, n) not in worn_move:
                    add(pt.next(lambda x: x in self.fit[w]), w, "none", n, "wings on the ground")
        # 4: the pack's townsfolk, and the beasts of the Far Shore and of other mods, each walking, limping, falling and dying
        life = [n for n in WHOLE_LIFE if n in M]
        folk = [b for b in sorted(B) if b.startswith("mca.")]
        for b in sorted(B):
            if b in folk or B[b].get("other_mod") or B[b].get("build_of") or B[b].get("drawn_by") == "ShoreBeastRenderer":
                for n in life + (["state.standing", "state.hurt", "state.sitting", "state.sleeping"] if b in folk else []):
                    if n in M and (b, n) not in body_move:
                        add(b, "none", "none", n, "whole life")
        kits_of = {x: Turn([w for w in sorted(W) if W[w]["fits"] == x]) for x in sorted({d["build_of"] for d in B.values() if d.get("build_of")})}
        for b in sorted(B):  # what is strapped on sits otherwise on each build
            kit = kits_of.get(B[b].get("build_of"), Turn([]))
            for w in [kit.next() for _ in range(3)] if kit.xs and not any((w, b) in worn_body for w in kit.xs) else ():
                add(b, w, "none", "state.walking", "whole life")
        grown = [b for b in folk if B[b].get("build") and not B[b].get("stage")]
        people, young = Turn(grown), Turn([b for b in folk if B[b].get("stage")])
        on_folk = {c[3] for c in cases if c[0].startswith("mca.")}
        kits = Turn([w for w in sorted(W) if w.startswith("bb.heraldry_") and grown and grown[0] in self.fit[w]])
        for n in sorted(M):
            if grown and M[n]["bodies"] == "person" and lively(n) and n not in on_folk:
                b, h = people.next(), "none"
                if M[n]["needs"] not in ("any", "empty"):
                    h = turn_h[M[n]["needs"]].next() or "none"
                add(b, kits.next() or "none", h, n, "townsfolk")
        for w in kits.xs:  # a breastplate sits otherwise on each build
            for build in ("male", "female"):
                if not any((w, b) in worn_body for b in folk if B[b].get("build") == build):
                    add(people.next(lambda x: B[x]["build"] == build), w, "none", "state.walking", "townsfolk")
        # 5: two looks at once: walking, sneaking, and one move with the arms up
        arms = Turn([n for n in up["overhead"].xs + up["raise"].xs if M[n]["bodies"] == "player" or "player" in M[n]["bodies"]])
        two = collections.defaultdict(set)
        for c in cases:
            two[c[1]].add(c[3])
        for w in sorted(W):
            if not W[w].get("of") and W[w]["kind"] != "backpack" or not self.fit[w]:
                continue
            those = pt if self.fit[w] & set(persons) else None
            if "state.walking" not in two[w]:
                b = people.next(lambda x: x in self.fit[w]) or (those and those.next(lambda x: x in self.fit[w]))
                add(b, w, "none", "state.walking", "two looks at once")
            if those:
                if "state.crouching" not in two[w]:
                    add(those.next(lambda x: x in self.fit[w]), w, "none", "state.crouching", "two looks at once")
                if not two[w] - {"state.walking", "state.crouching"}:
                    n = arms.next()
                    if n:
                        add(those.next(lambda x: x in self.fit[w]), w, "none", n, "two looks at once")
        self.cases, self.why = cases, why
        self.pair_wide, self.winged = wide, winged
        for what, all_, used in (("body", [b for b in B if B[b]["living"] and B[b]["model"] != "nothing drawn"], used_b), ("worn", [w for w in W if self.fit[w]], used_w), ("held", other + weapon_items, used_h), ("move", [n for n in M if M[n]["_b"] and lively(n)], {k[3] for k in cases})):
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
        drawn = [m for m in M.values() if not m.get("thing") and not m.get("effect") and not m.get("not_a_move")]
        single = [m for m in drawn if not m.get("alias_of")]
        clips = [m for k, m in M.items() if k.startswith("clip.")]
        ids = collections.Counter(next((k for k in ("alias_of", "not_a_move", "unplayed") if M[c[3]].get(k)), "played") for c in self.cases)
        kinds = lambda xs, k: dict(sorted(collections.Counter(str(x.get(k)) for x in xs).items()))
        also = self.alone.join(self)
        src_of = lambda m: m.split(".", 1)[0]
        mine = {id(m) for m in single}
        counts = {
            "bodies": len(B), "living bodies": len(living), "player forms": sum(1 for b in B.values() if b.get("player")),
            "entity types registered by the mods": len(self.types), "places that build an entity type": self.type_sites, "renderer registrations": self.reg_sites, "vanilla bodies": sum(1 for k in B if k.startswith("minecraft.")),
            "horse builds": sum(1 for b in B.values() if b.get("build_of")),
            "MCA's people": sum(1 for k in B if k.startswith("mca.")), "mobs of other mods": sum(1 for b in B.values() if b.get("other_mod")),
            "bodies by model": kinds(B.values(), "model"), "living bodies by shape": kinds(living, "shape"), "living bodies by ground contact": kinds(living, "ground"),
            "worn looks": sum(1 for w in W.values() if not w.get("of")), "two looks at once": sum(1 for w in W.values() if w.get("of")), "worn looks by kind": kinds(W.values(), "kind"),
            "held items": sum(d["count"] for d in G.values()), "held groups": len(G), "weapons among them": sum(d["count"] for d in G.values() if d["weapon"]), "other things fought with": len(self.arms),
            "moves of bodies": len(single), "of these, clips nothing can play": sum(1 for m in single if m.get("unplayed")), "moves of bodies that can be played": sum(1 for m in single if not m.get("unplayed")),
            "second copies of a clip, not counted": len(drawn) - len(single), "clips of blocks, items and guns (not bodies)": sum(1 for m in M.values() if m.get("thing")), "clips of effects and thrown things (not bodies)": sum(1 for m in M.values() if m.get("effect")),
            "player clips": {"each once": sum(1 for m in clips if not m.get("alias_of")), "played, name written out": sum(1 for m in clips if m.get("played") == "written out"), "played, name built up": sum(1 for m in clips if m.get("played") == "built up"), "nothing can play": sum(1 for m in clips if m.get("unplayed"))},
            "cases by their move": {"played": ids["played"], "a clip nothing can play": ids["unplayed"], "a second copy of a clip": ids["alias_of"], "not a move after all": ids["not_a_move"]}, "read as moves, but numbers or labels": sum(1 for m in M.values() if m.get("not_a_move")),
            "moves by where they are written": dict(sorted(collections.Counter(src_of(k) for k, m in M.items() if id(m) in mine).items())),
            "moves written in code": sum(1 for m in single if m["code"]), "moves written in data": sum(1 for m in single if not m["code"]),
            "moves with no body found": sum(1 for m in single if not m["_b"]),
            "animation files": {k: len(v) for k, v in sorted(self.files.items())},
            "GeckoLib animation files in art/ (not shipped)": len(art),
            "classes with Pose in the name": {"all": sum(named.values()), **dict(sorted(named.items()))},
            "pose-writing classes without Pose in the name": pose.get("writes limbs, without Pose in its name", 0),
            "Java classes of keyframes": len(self.key_classes),
            "combinations that can happen": self.full, "reduced set": len(self.cases) + len(also["cases"]), "reduced set with Powers": len(self.cases), "reduced set of Vanilla+": len(also["cases"]),
            "reduced set by reason": dict(sorted((self.why + collections.Counter(also["cases"].values())).items())),
            "by set-up": also["by set-up"], "Vanilla+": also["counts"],
            "unknown": len(self.unknown),
        }
        every = {**self.cases, **also["cases"]}
        B, W, M = {**B, **also["bodies"]}, W, {**M, **also["moves"]}
        parts = {k: sorted({c[i] for c in every}) for i, k in enumerate("bwhm")}
        rev = {k: {x: i for i, x in enumerate(v)} for k, v in parts.items()}
        by_reason = collections.defaultdict(list)
        for (b, w, h, m), r in sorted(every.items()):
            by_reason[r].append(f"{rev['b'][b]},{rev['w'][w]},{rev['h'][h]},{rev['m'][m]}")
        slim = lambda d: {k: v for k, v in d.items() if not k.startswith("_") and v not in (None, False, [], "") or k in ("living", "code", "bodies")}
        files = sorted({m["from"] for m in M.values()})
        at = {f: i for i, f in enumerate(files)}
        data = {
            "about": {
                "made_by": "tools/flesh/census.py", "case_id": "<body>__<worn>__<held>__<move>; none = bare or empty-handed",
                "a_case": "one body, at most one worn look, at most one held item, one move",
                "scope": "the four mods (Powers, Kingdoms, Kitchen, Tinkering) as they run together, vanilla's living bodies, MCA's people, and the mobs of the pack's other mods that our tags or mixins name; not ports/ or resource packs",
                "can_happen": "a move only on the bodies it names; a worn look only on bodies that draw it (armour: a renderer with an armour layer); a held item only in hands that draw it and only for moves of its own pose, or of any",
                "reduction": "keep every case dealt before that can still happen, so ids last; then, for what is still missing: deal every move once (not second copies, nor clips nothing can play), taking bodies, looks and weapons in turn; add each body, look, weapon and held group not yet met; then the risky pairs: long or two-handed weapons with sneaking, wide pieces with each family of arm-raising move and each such move with a wide piece, winged looks and winged bodies with what is done on the ground; then the townsfolk, Far Shore beasts and other mods' mobs walking, limping, falling and dying, every harness piece on both of MCA's builds, and two looks at once",
                "moves": "alias_of: a second copy of the same clip; played: how the code comes by its name; unplayed: why nothing can play it (its old cases keep their ids); not_a_move: a number or a label once read as a move, unplayed too; effect: no body to check",
                "in": "the set-up it is drawn in: powers (the four mods together), vanilla_plus (Kitchen without Powers and Kingdoms), both, or none (a clip nothing plays with Powers); counts speak of the four mods together unless they say Vanilla+",
                "vanilla_plus": "on a move: the move of the same name in Vanilla+, drawn by other code there, with cases of its own; same_clip: its clip is the same, number for number. On a body: what else draws it there",
                "not_shipped_yet": "in this source, but not in the Kitchen that Vanilla+ last shipped",
                "fought_with": "on a held group that is no weapon's: its items that are fought with all the same, and how (thrown, thrust, struck by its own code; flung: hurts when dropped hard, as any thing in the tag q_throw_hurts)",
                "quick": "marks of the names the census was made from, for --quick",
                "off_hand": "what the other hand must hold for it: a case names only the main hand's item",
                "other_mods": "what the jars of other mods said, kept so that the census comes out the same where they are not installed; take an entry out to have it read again",
                "moves_from": "index into move_files", "reduced_rows": "body,worn,held,move: indexes into reduced_parts",
            },
            "counts": counts, "bodies": {k: slim(b) for k, b in sorted(B.items())}, "worn": {k: slim(w) for k, w in sorted(W.items())}, "held": G,
            "move_files": files, "moves": {k: {**slim(m), "from": at[m["from"]]} for k, m in sorted(M.items())},
            "files": {k: v for k, v in sorted(self.files.items()) if k != "player animations"} | {"art, not shipped": art},
            "who": {**self.who, **also["who"]}, "pose_classes": {r: sorted(f for f, x in self.pose_role.items() if x == r) for r in sorted(pose)},
            "no_ground_contact": sorted(k for k, b in B.items() if b["living"] and b["ground"] in ("none", "not in source")),
            "reduced_parts": parts, "reduced": {r: " ".join(v) for r, v in sorted(by_reason.items())},
            "unknown": self.unknown, "quick": {k: " ".join(marks(v)) for k, v in sorted(facts(tree(), read_all).items())}, "vanilla_plus": self.alone.pack, "vanilla": self.van.data, "other_mods": self.others.data,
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
        self.alone = Alone(self)
        return self.write()


class Alone(Census):
    """Vanilla+: Kitchen by itself, on vanilla's bodies, with its own copy of the fight and the movement switched on."""

    def __init__(self, main):
        global SETUP
        self.main, old = main, main.old
        self.src, self.van, self.others = main.src.only("kitchen/"), main.van, main.others
        self.dealt = [(None, b, w, h, m[len(ALONE):], r.removeprefix("Vanilla+: ")) for _, b, w, h, m, r in case_ids(old) if m.startswith(ALONE)] if old and old.get("reduced_parts") else []
        self.old_looks, self.unknown, self.clips_inside_unplayed = {}, [], []
        self.bodies, self.worn, self.groups, self.moves = {}, {}, {}, {}
        self.lang, self.js, self.users = main.lang, main.js, collections.defaultdict(set)
        self.item_ids = {i for i in main.item_ids if i.startswith("jaymoskitchen:")}
        SETUP = "vanilla_plus"
        try:
            for step in (self.make_bodies, self.make_worn, self.make_held, self.make_moves, self.settle, self.combine, self.reduce):
                step()
        finally:
            SETUP = "powers"
        self.pack = (old or {}).get("vanilla_plus") or self.shipped()

    def player_forms(self):
        for k in ("player.wide", "player.slim"):
            self.bodies[k] = dict(self.main.bodies[k])

    def horse_builds(self):
        pass

    def other_mobs(self, rig, measured):
        """None of the mods whose mobs our tags name is in Vanilla+ (see `shipped`)."""
        for k, b in self.bodies.items():  # the same body is the same shape, whoever draws it
            m = self.main.bodies.get(k)
            if m:
                self.bodies[k] = {**m, "drawn_by": b.get("drawn_by"), "model": b["model"], "living": b["living"]}

    def make_worn(self):
        self.worn = {k: dict(w) for k, w in self.main.worn.items() if k == "cape.player" or str(w.get("source")).startswith(("vanilla", "kitchen/"))}

    def make_held(self):
        """The main pack's groups, with only what vanilla and Kitchen have; a weapon only if its name or tag makes it one."""
        self.styles, self.item_len = self.main.styles, self.main.item_len
        tagged = set().union(*(self.main.tag("minecraft:" + t, "item") for t in ("swords", "axes", "spears")))
        for g, d in self.main.groups.items():
            items = {ns: v.split() for ns, v in d["items"].items() if ns in ("minecraft", "jaymoskitchen")}
            if d["pose"] in self.styles:
                items = {ns: [i for i in v if f"{ns}:{i}" in tagged or re.search(r"knife|mace|trident", i)] for ns, v in items.items()}
            items = {ns: " ".join(v) for ns, v in items.items() if v}
            if items:
                d = {k: v for k, v in d.items() if k != "fought_with"}
                self.groups[g] = {**d, "items": items, "count": sum(len(v.split()) for v in items.values())}
        self.find_arms()

    def player_clips(self):
        """Kitchen's own clips. Each says which weapon it is for, as the code that names it has it; only players play them."""
        src = self.src
        names = {f: re.search(r"/player_animations/(.+)\.json$", f).group(1) for f in src.res if "/player_animations/" in f and f.endswith(".json")}
        players = {n: f for n, fs in src.by_name.items() for f in fs if n in HANDS_ON | ALONE_PLAYS or PLAYS.search(src.java[f])}
        text = {n: src.s(players[n]) for n in sorted(players)}
        kinds = lambda s: {k.lower() for k in re.findall(r"\b[A-Z]{3,}\b", s)}
        need = {"FieryCombatClient", "StanceMotion", "CombatMode", "StringMoves", "Bind"}
        if need - set(text):
            self.dunno("move", ", ".join(sorted(need - set(text))), "Kitchen's own fight has moved: its clips could not be tied to weapons")
            return

        def switch(s, head):
            """[(the kinds of a case, what it gives)] of the switch in the method that starts with `head`."""
            at = s.find(head)
            at = s.find("switch (kind)", at)
            body = s[at:balanced(s, s.find("{", at))]
            return [(kinds(m.group(1)), m.group(2)) for m in re.finditer(r"case ([A-Z, ]+) ->(.*?)(?=\bcase [A-Z, ]+ ->|\bdefault ->|$)", body, re.S)]
        mode, fiery, moves = text["CombatMode"], text["FieryCombatClient"], text["StringMoves"]
        # a family of swings: its clip's name, how many blows, whether it lunges
        family = {m.group(1): (m.group(2), len(m.group(3).split(",")), int(m.group(4)) > 0) for m in re.finditer(r'\b([A-Z]+)\("(\w+)", new int\[\] \{([^}]*)\}, (-?\d+)', mode)}
        swings = collections.defaultdict(set)
        for ks, gives in switch(mode, "Family home(WeaponKind"):
            for f in re.findall(r"Family\.(\w+)", gives):
                swings[family[f][0]] |= ks
        home = {k: f for f, ks in swings.items() for k in ks}
        swings["greatsword"] |= swings["sword"]  # both hands on a one-hander
        swings["gauntlet"].add("empty")
        ours = set(re.findall(r'"(\w+)"', re.search(r"OURS = Set\.of\(([^;]*)\);", text["StanceMotion"]).group(1)))
        forms = set(re.findall(r'"(\w+)"', re.search(r"FORM_CLIPS = [\w.]*Set\.of\(([^;]*)\);", fiery).group(1)))
        shielded = set(re.findall(r'"(\w+)"', re.search(r"SHIELDED = [\w.]*Set\.of\(([^;]*)\);", fiery).group(1)))
        stance = collections.defaultdict(set, {"gauntlet": {"empty"}})
        for ks, gives in switch(fiery, "String stance(LivingEntity"):
            for s in re.findall(r'"(\w+)"', gives):
                stance[s] |= ks
            if re.search(r"\bweapon\b", gives):
                for k in ks:
                    stance[home[k]].add(k)
        stance["dual"] = {"sword", "axe", "mace", "dagger", "rapier"}
        can = {}  # clip name -> (weapons, what the off hand holds)

        def say(name, ks, off=None):
            old = can.get(name, (set(), off))
            can[name] = (old[0] | set(ks), off)
        for s, ks in stance.items():
            off = "a second one-handed weapon" if s == "dual" else None
            for go in ("base", "move"):
                for end in ("pose", "guard", "guard_high", "guard_low", *(("guard_long", "guard_hanging") if s in forms else ())):
                    say(f"fiery_{s}_{go}_{end}", ks, off)
                    if s in shielded and (not end.startswith("guard_l") and end != "guard_hanging" or s + "_shield" in forms or end == "guard_low"):
                        say(f"fiery_{s}_shield_{go}_{end}", ks, "a shield" if end in ("pose", "guard") else "a round shield or a buckler")
            for end in ("parry_1", "parry_2", *(("enter", "idle", "recover") if s in ours else ())):
                say(f"fiery_{s}_{end}", ks, off)
        for clip, blows, lunges in family.values():
            for i in range(blows):
                say(f"fiery_{clip}_attack_{i + 1}", swings[clip])
            if lunges:
                say(f"fiery_{clip}_sprint_attack", swings[clip])
        if re.search(r"slam\(int index\)\s*\{\s*return this == GREATSWORD", mode):
            say("fiery_greatsword_slam_attack_0", swings["greatsword"])
            say("fiery_greatsword_slam_attack_1", swings["greatsword"])
        for m in re.finditer(r'^\s*[A-Z_]+\("(\w+)", (?:"(\w+)", )?\d+, Shape\.\w+((?:, \w+(?:\.\w+)?|, "\w+")*)\)[,;]', moves, re.M):
            ks = set(re.findall(r'"(\w+)"', m.group(3))) | ({"empty"} if "FISTS" in m.group(3) else set())
            if m.group(1).startswith("launcher_"):
                ks = {"empty" if m.group(1) == "launcher_fist" else m.group(1)[9:]}
            if not (m.group(2) and not ks):  # a technique from a bind: Bind says what with
                say(m.group(2) or "string_" + m.group(1), ks or {"any"})
        for ks, gives in switch(text["Bind"], "String technique(LivingEntity"):
            for c in re.findall(r'"(\w+)"', gives):
                say(c, ks)
        say("fiery_offhand_cut", stance["dual"], "a second one-handed weapon")
        for c in ("fiery_rebound", "fiery_stunned"):
            if f'"jaymoskitchen:{c}"' in src.java[players["FieryCombatClient"]]:
                say(c, {"any"})
        # a clip the code asks for that has no file: nothing new is drawn then, and the last clip stays
        have = set(names.values())
        written = set(re.findall(r'new Clip\("jaymoskitchen:(\w+)"', src.java[players["FieryCombatClient"]]))
        for c in written & have - set(can):
            say(c, {"any"})
        asked = written | set(can)
        lost = sorted(c for c in asked if c not in have and not c.endswith("_"))
        if lost:
            self.dunno("move", "Vanilla+ asks for clips it has no file of: " + ", ".join(lost), "FieryAnimations then plays nothing new, and the clip before it stays on the body")
        hold = {d["pose"] for d in self.groups.values()} | {"any", "empty"}
        handy = any(re.search("round|buckler", i) for d in self.groups.values() if d["pose"] == "shield" for v in d["items"].values() for i in v.split())
        plain_names = {w.split(":")[-1]: n for n in sorted(text) if n not in need for w in re.findall(r'"([a-z0-9_:./]{3,80})"', src.java[players[n]])}
        for f, n in sorted(names.items()):
            d = self.json(f)
            clips = d["animations"] if isinstance(d.get("animations"), dict) else {}
            key = f"clip.jaymoskitchen.{n}"
            up = any(float(x) <= -110 for a in clips.values() for b, v in (a.get("bones") or {}).items() if re.search(r"(right|left)_?arm$", b, re.I)
                for x in re.findall(r"\[\s*(-?\d+(?:\.\d+)?)", json.dumps(v.get("rotation", "") if isinstance(v, dict) else "")))
            if len(clips) > 1:
                motion = " ".join(src.s(x) for x in (*src.by_name["CoreMotion"], *src.by_name["CoreMotionPal"]))
                played = []
                for c in clips:
                    short = c.split(".")[-1]
                    if re.search(r'"(animation\.player\.)?' + short + '"', motion) or '"animation.player.landingposev"' in motion and re.fullmatch(r"landingposev[1-4]", short):
                        played.append(c)
                        self.move(f"{part(key)}.{short}", f, "player", self.style_of(c), played="CoreMotionPal")
                self.move(key, f, "player", "any", arms_up=up, holds=len(clips), **({"played": "a file of clips; those played are listed one by one"} if played else {"unplayed": UNASKED}))
                continue
            ks, off = can.get(n, (None, None))
            if ks is None and n in plain_names:
                self.move(key, f, "player", self.style_of(n), arms_up=up, played=plain_names[n])
            elif ks is None:
                self.move(key, f, "player", self.style_of(n), arms_up=up, unplayed="nothing in Kitchen asks for it")
            elif not ks & hold:
                self.move(key, f, "player", "any", arms_up=up, unplayed="it is for " + ", ".join(sorted(ks)) + ", and nothing vanilla or Kitchen has is one")
            elif off and "buckler" in off and not handy:
                self.move(key, f, "player", "any", arms_up=up, unplayed=f"it is for {off} in the off hand, and nothing vanilla or Kitchen has is one: any other shield is held in front (FieryCombatClient.heldInFront)")
            else:
                self.move(key, f, "player", "any" if "any" in ks else "+".join(sorted(ks & hold - {"empty"})) or "empty", arms_up=up, played="Kitchen's own fight", off_hand=off)

    def settle(self):
        """Takes out what is the very same thing with Powers, and what can't be done with what there is."""
        # a kind of blow the code draws, but never picks: named by nothing but its own list, a comparison or the drawing class
        idle, at, src = set(), {m["from"] for k, m in self.moves.items() if k.startswith("act.")}, self.src
        for f in sorted(f for f in at if f.endswith(".java")):
            cls = f.rsplit("/", 1)[-1][:-5]
            for n, consts, _ in enums(src.s(f)):
                own = re.sub(r"\benum\s+" + n + r"\b[^{]*\{[^;]*;?", " ", src.s(f))
                if re.search(r":\s*(?:" + n + r"\.)?values\(\)", src.s(f)):
                    continue  # gone through one by one
                rest = own + "\n".join(src.s(g) for g in src.java if g != f and cls in src.java[g] and not g.endswith("Pose.java"))
                for c, _ in consts:
                    uses = [rest[max(0, q.start() - 60):q.start()] for q in re.finditer(rf"\b(?:{n}\.)?{c}\b", rest)]
                    if all(re.search(r"(?:\bcase [\w., \t\n]*|[=!]=\s*)$", u) for u in uses):
                        idle.add(f"act.{snake(cls)}.{snake(n)}.{c.lower()}")
        # limbs that lift a fallen body are told of by another mod, over Fabric's shared objects
        lifts, hoist = set(), False
        for f in src.by_name["GetUp"]:
            m = re.search(r"\bint NO_LIFT = 0((?:,\s*\w+ = \d+)+);", src.s(f))
            if m and not any(re.search(r"\bput\w*\(\s*(?:GetUp\.)?SHARE_LIFTER", src.s(g)) for g in src.java if "SHARE_LIFTER" in src.java[g]):
                hoist, lifts = True, {"getup." + x.lower() for x in re.findall(r"(\w+) =", m.group(1))}
        self.same = set()
        for k, m in list(self.moves.items()):
            there = self.main.moves.get(k)
            if there and there["from"] == m["from"] and isinstance(m["bodies"], list):
                self.same.add(k)  # a clip of one of Kitchen's own beasts
                del self.moves[k]
                continue
            hold = {d["pose"] for d in self.groups.values()}
            if m["needs"] not in ("any", "empty") and not set(m["needs"].split("+")) & hold:
                m["unplayed"] = f"it is for {m['needs']}, and nothing vanilla or Kitchen has is one"
            cls = m["from"].rsplit("/", 1)[-1][:-5]
            if k.startswith("pose.") and m["from"].endswith(".java") and not any(re.search(r"\b" + cls + r"\b", t) for f, t in self.src.java.items() if f != m["from"]) and not any(cls in self.src.text(f) for f in self.src.res if f.endswith("mixins.json")):
                m["unplayed"] = "no other class of Kitchen names it"
            if k in idle:
                m["unplayed"] = "drawn by Kitchen, but nothing in it picks this one"
            if k in lifts or hoist and k == "pose.hoist_pose":
                m["unplayed"] = "only Powers gives a body limbs that lift it (GetUp.SHARE_LIFTER)"

    def shipped(self):
        """What the Vanilla+ pack on this machine holds: the launcher's instance with Kitchen and without Powers. Read once and kept."""
        for d in sorted((Path.home() / "AppData/Roaming/PrismLauncher/instances").glob("*/.minecraft/mods")):
            mods = sorted(p.name for p in d.glob("*.jar"))
            mine = [n for n in mods if n.startswith("jaymos-kitchen-")]
            if not mine or any(re.match(r"jaymos-?(powers|kingdoms)", n) for n in mods):
                continue
            with zipfile.ZipFile(d / mine[0]) as z:
                inside = {n.rsplit("/", 1)[-1].rsplit(".", 1)[0] for n in z.namelist() if re.search(r"^com/jaymoskitchen/[^$]*\.class$|^assets/", n)}
                nested = sorted(n[14:] for n in z.namelist() if re.match(r"META-INF/jars/.", n))
            parts_ = json.loads((d.parents[1] / "mmc-pack.json").read_text(encoding="utf-8")).get("components", [])
            listed = d.parent / "packwiz.json"
            packs = sorted(k.split("/")[1][:-8] for k in json.loads(listed.read_text(encoding="utf-8")).get("cachedFiles", {}) if k.startswith("resourcepacks/")) if listed.exists() else []
            froms = {m["from"].rsplit("/", 1)[-1].rsplit(".", 1)[0] for m in self.moves.values()}
            return {"found_in": "the launcher's Vanilla+ instance: the one with Kitchen and neither Powers nor Kingdoms", "versions": {c.get("cachedName"): c.get("version") for c in parts_},
                "mods": mods, "inside_kitchen": nested, "resource_packs": packs, "has": sorted(froms & inside)}
        return {}

    def join(self, main):
        """Everything to be written beside the main pack's: its moves and cases under their own names, and who is in which set-up."""
        M, N, B = main.moves, self.moves, main.bodies
        has = set(self.pack.get("has", ()))
        words = lambda f: hashlib.sha1(re.sub(r"\s+", "", self.src.text(f)).encode()).digest()
        twin = {}
        for k, m in N.items():
            if k.startswith("clip."):
                twin.setdefault(k.split(".", 2)[2], k)
        for k, m in M.items():
            other = k if k in N else None
            clip = k.startswith("clip.") and "blender" not in k and twin.get(k.split(".", 2)[2])
            m["in"] = "both" if k in self.same or other and not N[other].get("unplayed") else "powers"
            if other and not N[other].get("unplayed"):
                m["vanilla_plus"] = ALONE + other
            elif clip and not N[clip].get("unplayed"):
                m["vanilla_plus"] = ALONE + clip
                m["same_clip"] = m["from"].endswith(".json") and words(m["from"]) == words(N[clip]["from"])
            if m.get("unplayed"):
                m["in"] = "none"
        for k, m in M.items():
            if m.get("alias_of"):
                m["in"] = M[m["alias_of"]]["in"]
        for k, b in B.items():
            b["in"] = "both" if k in self.bodies else "powers"
            if k in self.bodies and b.get("drawn_by") != self.bodies[k].get("drawn_by"):
                b["vanilla_plus"] = {"drawn_by": self.bodies[k].get("drawn_by")}
        for k, w in main.worn.items():
            w["in"] = "both" if k in self.worn else "powers"
        for g, d in main.groups.items():
            d["in"] = "both" if g in self.groups else "powers"
            if g in self.groups:
                d["vanilla_plus"] = {"count": self.groups[g]["count"], "of": sorted(self.groups[g]["items"])}
        extra = {k: {**b, "in": "vanilla_plus"} for k, b in self.bodies.items() if k not in B}
        moves = {}
        for k, m in N.items():
            m["in"] = "none" if m.get("unplayed") else "vanilla_plus"
            if has and m["from"].startswith("kitchen/") and m["from"].rsplit("/", 1)[-1].rsplit(".", 1)[0] not in has:
                m["not_shipped_yet"] = True
            moves[ALONE + k] = {**m, "bodies": m["bodies"] if isinstance(m["bodies"], list) else ALONE + m["bodies"]}
        cases = {(b, w, h, ALONE + m): "Vanilla+: " + r for (b, w, h, m), r in self.cases.items()}
        some = [u for u in self.unknown if "registered only on a condition" in u["why"]]
        if some:
            main.dunno("body", "Vanilla+: " + some[0]["what"].split(":")[0] + ": " + ", ".join(u["what"].split(":")[1] for u in some), some[0]["why"])
        for u in self.unknown:
            if u not in some and u["kind"] != "worn" and u not in main.unknown and not re.search("the rules name|no rule says whether", u["why"]) and not re.match(r"\d+ living bodies|the young of", u["what"]):
                main.dunno(u["kind"], u["what"] if "Vanilla+" in u["what"] else "Vanilla+: " + u["what"], u["why"])
        dead = collections.defaultdict(list)
        for k, m in N.items():
            if m.get("unplayed"):
                dead[m["unplayed"]].append(k)
        for why, ks in sorted(dead.items()):
            main.dunno("move", f"Vanilla+: {len(ks)} moves that can't happen: " + ", ".join(sorted(ks)), why)
        if self.pack.get("resource_packs"):
            main.dunno("drawing", "Vanilla+: " + ", ".join(self.pack["resource_packs"]), "resource packs its pack installs, which move vanilla's beasts and people by their own clips where they are switched on: what they draw is not in this repository")
        main.dunno("drawing", "Vanilla+ runs Minecraft " + self.pack.get("versions", {}).get("Minecraft", "of its own version"), "vanilla's bodies here are read from the main pack's Minecraft; a mob only the other version has would be missing") if self.pack else main.dunno("drawing", "Vanilla+", "its pack was not found on this machine: what it ships beside Kitchen is not known")
        body = [m for m in N.values() if not m.get("thing") and not m.get("effect") and not m.get("not_a_move")]
        clips = [m for k, m in N.items() if k.startswith("clip.")]
        tally = lambda xs: dict(sorted(collections.Counter(x["in"] for x in xs).items()))
        single = [m for m in M.values() if not m.get("thing") and not m.get("effect") and not m.get("alias_of") and not m.get("not_a_move")]
        counts = {"bodies": len(self.bodies), "living bodies": sum(1 for b in self.bodies.values() if b["living"]), "bodies only there": len(extra), "worn looks": len(self.worn), "held items": sum(d["count"] for d in self.groups.values()),
            "weapons among them": sum(d["count"] for d in self.groups.values() if d["weapon"]), "moves of its own": len(body), "of these, can't happen": sum(1 for m in body if m.get("unplayed")), "moves of its own that can happen": sum(1 for m in body if not m.get("unplayed")),
            "moves of Kitchen's beasts, the same with Powers": sum(1 for k in self.same if not M[k].get("thing") and not M[k].get("effect")),
            "moves by where they are written": dict(sorted(collections.Counter(k.split(".", 1)[0] for k, m in N.items() if not m.get("unplayed") and not m.get("thing")).items())),
            "player clips": {"all": len(clips), "played": sum(1 for m in clips if m.get("played")), "can't be played": sum(1 for m in clips if m.get("unplayed"))},
            "clips nothing plays with Powers, but Vanilla+ does": sum(1 for m in single if m.get("unplayed") and m.get("vanilla_plus")),
            "moves that can happen but are not in the Kitchen it last shipped": sum(1 for m in body if m.get("not_shipped_yet") and not m.get("unplayed")),
            "combinations that can happen": self.full, "read as moves, but numbers or labels": sum(1 for m in N.values() if m.get("not_a_move")), "cases that can't be played": sum(1 for c in cases if moves[c[3]].get("unplayed")), "reduced set": len(cases)}
        setups = {"moves": tally([*single, *(m for m in body)]), "bodies": tally([*B.values(), *extra.values()]), "worn looks": tally(main.worn.values()), "held groups": tally(main.groups.values())}
        return {"bodies": extra, "moves": moves, "cases": cases, "who": {ALONE + k: v for k, v in self.who.items()}, "counts": counts, "by set-up": setups}


def case_ids(data):
    """Every case of the reduced set as (id, body, worn, held, move, reason), from a loaded census.json."""
    p = data["reduced_parts"]
    for reason, rows in data["reduced"].items():
        for row in rows.split():
            b, w, h, m = (int(x) for x in row.split(","))
            one = p["b"][b], p["w"][w], p["h"][h], p["m"][m]
            yield ("__".join(one), *one, reason)


# ----- the quick look -------------------------------------------------------------------------------------------------------
REFRESH = "python tools/flesh/census.py"


def tree():
    """Every file the census reads from, as its path in the repository."""
    out = []

    def walk(d, rel):
        with os.scandir(d) as it:
            for e in it:
                if e.is_dir():
                    walk(e.path, f"{rel}/{e.name}")
                elif e.name.endswith((".java", ".json", ".bbmodel")):
                    out.append(f"{rel}/{e.name}")
    for at in MODS.values():
        for side in ("main", "client"):
            for top in ("java", "resources", "generated"):
                rel = f"{at}src/{side}/{top}"
                if (ROOT / rel).is_dir():
                    walk(str(ROOT / rel), rel)
    return sorted(out)


def facts(files, read):
    """What the census is made from, by name and cheaply: {kind: names}. `read` gives files' bytes, in the order asked."""
    out = collections.defaultdict(set)
    texts, lists = [], []
    for f in files:
        if f.endswith(".java"):
            texts.append(f)
            if re.search(r"/client/.*Pose\w*\.java$", f):
                out["pose class"].add(f)
        elif re.search(r"\.animation(\.\w+)?\.json$|/player_animations/|/fight/clips/|/animations/", f) and f.endswith(".json"):
            out["animation file"].add(f)
            if "/geckolib/animations/" in f:
                lists.append(f)
        elif m := re.search(r"/assets/(\w+)/(items|equipment)/(.+)\.json$", f):
            out["item" if m.group(2) == "items" else "worn look"].add(f"{m.group(1)}:{m.group(3)}")
        elif re.search(r"/bbmodels/|/symbiote_models/|\.bbmodel$", f):
            out["Blockbench model"].add(f)
        elif re.search(r"/tags/entity_type/|/tags/item/(baubles/.*|swords|axes|spears|pickaxes|shovels|hoes|\w+_armor|q_throw_hurts)\.json$|/weapon_lengths\.json$", f):
            lists.append(f)
    for f, b in zip(lists, read(lists)):
        if "/geckolib/" in f:
            try:
                clips = json.loads(b).get("animations") or {}
            except ValueError:
                clips = ["does not parse"]
            out["clip"] |= {f"{f.rsplit('/', 1)[1].split('.')[0]}: {c}" for c in clips}
        elif re.search(rb"#?[\w]+:", b):
            out["tag or list of lengths"].add(f + " " + hashlib.sha1(b"".join(b.split())).hexdigest()[:8])
    movers = {q.split(".")[0] for q, who in MOVE_ENUMS.items() if who} | {"Emotes", "Expressions", "GetUp", "Style", "WeaponKind"}
    for f, b in zip(texts, read(texts)):
        name = f.rsplit("/", 1)[1][:-5]
        if b"EntityType" in b and b".Builder" in b:
            s = strip(b.decode("utf-8", "replace"))
            n = len(re.findall(r"EntityType\s*\.\s*Builder\s*\.", s))
            if n:
                ids = re.findall(r'(?<!TagKey\.create\(Registries\.)\bENTITY_TYPE\s*,\s*[\w.]+\(\s*"([a-z0-9_]+)"', s) + re.findall(r'\w+\(\s*"([a-z0-9_]+)"\s*,\s*(?:\(\)\s*->\s*)?EntityType\.Builder', s)
                out["entity type"] |= {f"{i} ({name})" for i in ids} or {f"{n} made in {name}"}
        if b"Renderers.register(" in b or b"RendererRegistry.register(" in b:
            s = strip(b.decode("utf-8", "replace"))
            out["renderer"] |= {f"{a.strip().rsplit('.', 1)[-1]} drawn by {r}" for a, r in re.findall(r"Render\w*(?:Registry)?\.register\(\s*([^,]{1,120}),[^;]*?\b(\w+)(?:<>)?(?:::new|\()", s)}
        if name in movers:
            s = strip(b.decode("utf-8", "replace"))
            if name == "GetUp":
                out["move in code"] |= {f"{name}.{c}" for c in re.findall(r"\b([A-Z][A-Z_]+)\s*=\s*\d+\s*[,;]", s)}
            if g := re.search(r"\bNAMES\s*=\s*\{([^}]*)\}", s):
                out["move in code"] |= {f"{name}.{c}" for c in re.findall(r'"(\w+)"', g.group(1))}
            out["move in code"] |= {f"{name}.{n}.{c}" for n, cs, _ in enums(s) for c, _ in cs}
        if b"ItemUseAnimation" in b or b"spawnProjectileFromRotation" in b or b"hurtEnemy" in b:
            s = b.decode("utf-8", "replace")
            if re.search(r"\bextends \w*Item\b", s):
                how = [w for w, r in (("thrown", r"spawnProjectileFromRotation|shootFromRotation"), ("thrust", r"ItemUseAnimation\.(?:TRIDENT|SPEAR)"), ("struck", r"\b(?:hurtEnemy|postHurtEnemy)\s*\(")) if re.search(r, s)]
                out["item class fought with"] |= {f"{name}: {w}" for w in how}
    return out


def marks(names):
    """Names as short marks: census.json keeps these, so that the next quick look can tell what is new."""
    return sorted({hashlib.sha1(n.encode()).hexdigest()[:6] for n in names})


def read_all(files):
    def one(f):
        with open(ROOT / f, "rb", buffering=0) as h:
            return h.read()
    with ThreadPoolExecutor(48) as pool:
        return list(pool.map(one, files, chunksize=50))


def quick(data, now):
    """[(kind, [new names], [names gone], how many more are gone)] between census.json and the source's facts."""
    kept, known = data.get("quick", {}), set(data.get("move_files", ())) | {f for v in data.get("files", {}).values() for f in v}
    known |= {f"{ns}:{i}" for g in data.get("held", {}).values() for ns, v in g["items"].items() for i in v.split()}
    out = []
    for kind in sorted(set(kept) | set(now)):
        old = kept.get(kind, "").split()
        names = {marks([n])[0]: n for n in now.get(kind, ())}
        new, gone = sorted(names[m] for m in set(names) - set(old)), set(old) - set(names)
        told = {marks([n])[0]: n for n in known} if gone else {}
        if new or gone:
            out.append((kind, new, sorted(told[m] for m in gone if m in told), sum(1 for m in gone if m not in told)))
    return out


def quick_main():
    if not OUT.exists():
        print(f"census.json is missing. Make it, and commit it:\n    {REFRESH}")
        return 1
    found = quick(json.loads(OUT.read_text(encoding="utf-8")), facts(tree(), read_all))
    if not found:
        print("census.json names everything the source has (a look at names only; --check compares every detail)")
        return 0
    print("census.json is out of date against the source.")
    for kind, new, gone, more in found:
        for what, names in (("not in the census", new), ("gone from the source", gone)):
            if names:
                print(f"  {kind}, {what}: {len(names)}")
                print("".join(f"    {n}\n" for n in names[:20]) + (f"    ... and {len(names) - 20} more\n" if len(names) > 20 else ""), end="")
        if more:
            print(f"  {kind}, gone from the source or changed: {more}")
    print(f"Refresh it with this command, then commit tools/flesh/census.json:\n    {REFRESH}")
    return 1


def main():
    if "--quick" in sys.argv:
        return quick_main()
    text = Census().run()
    if "--check" in sys.argv:
        same = OUT.exists() and OUT.read_text(encoding="utf-8") == text
        print("census.json is up to date" if same else "census.json is out of date: run " + REFRESH)
        return 0 if same else 1
    OUT.write_text(text, encoding="utf-8", newline="\n")
    print(json.dumps(json.loads(text)["counts"], indent=1))
    print(f"{OUT} {len(text.encode('utf-8')) / 1e6:.2f} MB")
    return 0


if __name__ == "__main__":
    sys.exit(main())
