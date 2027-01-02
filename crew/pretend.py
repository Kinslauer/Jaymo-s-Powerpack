#!/usr/bin/env python3
"""A small stand-in for the game and the server: plays scenes dry, in seconds, without Minecraft.

    python3 crew/pretend.py                            # every scene
    python3 crew/pretend.py quake combat.py            # by name or by file (also a file of your own anywhere)
    python3 crew/pretend.py --dead combat.py           # nothing ever happens: no blow lands, no beast comes, no screen opens
    python3 crew/pretend.py -v quake                   # with every check, note and clip

Time passes at once. Without --dead the world is friendly: what is summoned is there, a blow lands, and what a scene waits for with
until() comes true if any plain answer of the game can make it true. So it says nothing about whether the pack works; a check that
fails here is no fault. What it finds is what sinks a scene before the pack gets its turn:

  - Python errors, also in lines that were not walked (unknown names, wrong arguments)
  - endpoints and parameters the driver doesn't have
  - keys no control has, or that have no key until the player gives them one
  - items, blocks, entities, effects, structures, commands, classes and static fields that are not in the source (known.py)
  - commands the server would refuse
  - a clip longer than about half a minute, a scene without a check(), a scene that never ends
  - keys still held or the gamemode changed at the end
  - with --dead: a scene that breaks, or ends with no failed check, and so can't tell that the thing is broken

It ends with exit code 1 when it found a mistake. The real game still decides: a command's answer here is a believable one, not
the real one, and the world is flat boxes.
"""
import ast
import builtins
import copy
import functools
import glob
import importlib.util
import inspect
import math
import os
import re
import signal
import sys
import threading
import time as clock
import traceback
import types

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path[:0] = [HERE, HERE + "/scenes"]
import crew
import known
import scene

LONGEST = 33                    # seconds of a clip
NEVER = 40 * 60                 # seconds of the game's time after which a scene is called endless
OURS = re.compile(r"(?<![\w.:/])((?:" + "|".join(known.OURS) + r"):[a-z0-9_./-]*[a-z0-9_])")
LIFELESS = re.compile(r"item|arrow|tnt|boat|raft|minecart|block|display|orb|marker|interaction|snowball|fireball|painting|frame|bolt|cloud|pearl|potion|trident|part$|corpse")
MOUSE = {"key.attack": "left", "key.use": "right", "key.pickItem": "middle", "key.jaymospowers.lock_on": "middle"}
MEEK = set("item cow pig sheep chicken cod salmon wolf fox horse villager iron_golem armor_stand cat rabbit donkey bee squid bat".split())


class Refused(Exception):
    """What the server would not take."""


class Endless(BaseException):
    """Past every sense of time (no scene's own except catches it)."""


def split(command):
    """A command's words: what stands in brackets or quotes stays whole."""
    out, word, deep, quote, skip = [], "", 0, "", False
    for ch in command:
        if skip:
            skip = False
        elif quote:
            skip = ch == "\\"; quote = "" if ch == quote else quote
        elif ch in "\"'":
            quote = ch
        elif ch in "[{(":
            deep += 1
        elif ch in "]})":
            deep -= 1
        elif ch == " " and not deep:
            out.append(word); word = ""
            continue
        word += ch
    if deep or quote:
        raise Refused("Expected a closing bracket or quote at the end")
    return out + [word] if word or not out else out


def parts(text, by=","):
    """What stands between the commas, brackets and quotes left whole."""
    out, word, deep, quote = [], "", 0, ""
    for ch in text:
        if quote:
            quote = "" if ch == quote else quote
        elif ch in "\"'":
            quote = ch
        elif ch in "[{(":
            deep += 1
        elif ch in "]})":
            deep -= 1
        elif ch == by and not deep:
            out.append(word.strip()); word = ""
            continue
        word += ch
    return [p for p in out + [word.strip()] if p]


def fields(nbt):
    """{a:1,b:{c:2}} as {"a": "1", "b": "{c:2}"}."""
    nbt = nbt.strip()
    if not nbt.startswith("{"):
        return {}
    out = {}
    for p in parts(nbt[1:-1]):
        name = parts(p, ":")[0]
        out[name.strip("\"' ")] = p[p.index(name) + len(name):].lstrip(" :")
    return out


def bare(text):
    return re.sub(r"[\s\"']", "", text)


def example(pattern):
    """Some text that a regular expression finds."""
    try:
        from re import _parser as sre
    except ImportError:
        import sre_parse as sre

    def one(items):
        out = ""
        for op, v in items:
            op = str(op)
            if op == "LITERAL":
                out += chr(v)
            elif op in ("ANY", "NOT_LITERAL"):
                out += "a"
            elif op == "IN":
                kind, x = str(v[0][0]), v[0][1]
                out += chr(x) if kind == "LITERAL" else chr(x[0]) if kind == "RANGE" else "x" if kind == "NEGATE" else {"CATEGORY_DIGIT": "7", "CATEGORY_SPACE": " "}.get(str(x), "a")
            elif op in ("MAX_REPEAT", "MIN_REPEAT", "POSSESSIVE_REPEAT"):
                out += one(v[2]) * max(v[0], min(v[1], 1))
            elif op == "SUBPATTERN":
                out += one(v[3])
            elif op == "BRANCH":
                out += one(v[1][0])
        return out
    try:
        return one(sre.parse(pattern))
    except (re.error, TypeError, IndexError):
        return pattern


class Thing(types.SimpleNamespace):
    """The player or anything else that stands in the world."""


class World:
    def __init__(self, known, dead):
        self.known, self.dead, self.t, self.wrongs, self.staging, self.searching = known, dead, 1_800_000_000.0, [], 0, False
        self.seen, self.files = set(), {inspect.unwrap(s["run"]).__code__.co_filename for s in scene.SCENES.values()}
        self.nod = False        # (the second time round, past failed checks: whoever and whatever a scene asks for is there)
        self.me = Thing(id=7, kind="minecraft:player", name=os.environ.get("CREW_NAME", "Crew1"), pos=[0.5, 80.0, 0.5], look=[0.0, 0.0], hp=20.0, most=20.0, tags=set(),
                        data={}, effects={}, bag={}, mode="creative", slot=0, pose="STANDING", dead=False, riding=None, words="", chat=[], biome="minecraft:plains", selves={})
        self.things, self.boxes, self.facts, self.asked, self.held = [], [], {}, [], set()
        self.window, self.camera, self.hud, self.rate, self.ticks, self.noon, self.last = None, "FIRST_PERSON", True, 20, 100000.0, 6000, 7
        self.film, self.clips, self.waited, self.waiting = None, [], 0, 0        # (waited: how long of a clip went by on something that never came)
        self.world, self.kinds = "minecraft:overworld", {}

    def wrong(self, text):
        """A mistake, once, with the line of the scene file it comes from."""
        f = sys._getframe(1)
        while f and f.f_code.co_filename not in self.files:
            f = f.f_back
        if text not in self.seen:
            self.seen.add(text)
            self.wrongs.append(f"{os.path.basename(f.f_code.co_filename)}:{f.f_lineno}: {text}" if f else text)

    # ---- time
    def sleep(self, seconds):
        here = threading.current_thread()
        if here is threading.main_thread():
            for other in threading.enumerate():
                if other is not here and not other.daemon:
                    other.join(.2)
        seconds = max(0.0, seconds)
        self.t += seconds
        self.ticks += seconds * self.rate
        self.live(seconds * self.rate / 20)
        if self.ticks - 100000 > NEVER * 20:
            raise Endless(f"the scene is still going after {NEVER // 60} minutes of the game's time")

    def live(self, seconds):
        """Foes walk up and strike whoever can be hurt; effects wear off."""
        me = self.me
        for k in [k for k, v in me.effects.items() if v[1] <= self.ticks]:
            del me.effects[k]
        if self.dead or me.mode != "survival" or me.dead:
            return
        for e in self.things:
            gap = math.dist(e.pos, me.pos)
            if e.hp and gap < 24 and not e.data.get("NoAI", "").startswith(("1", "true")) and e.kind.split(":")[1] not in MEEK and "mca:" not in e.kind:
                step = min(max(0, gap - 1.5), 3 * seconds)
                if gap > 1.5:
                    e.pos = [a + (b - a) * step / gap for a, b in zip(e.pos, me.pos)]
                elif seconds:
                    me.hp = max(1.0, me.hp - seconds)

    # ---- who is where
    def ray(self):
        yaw, pitch = (math.radians(v) for v in self.me.look)
        return -math.sin(yaw) * math.cos(pitch), -math.sin(pitch), math.cos(yaw) * math.cos(pitch)

    def ahead(self, far, narrow=.8):
        """Who stands within a blow's reach in the direction he looks."""
        eye, way, out = [self.me.pos[0], self.me.pos[1] + 1.6, self.me.pos[2]], self.ray(), []
        for e in self.things:
            for up in (.3, 1, 1.7):
                d = [a - b for a, b in zip((e.pos[0], e.pos[1] + up, e.pos[2]), eye)]
                along = sum(a * b for a, b in zip(d, way))
                if 0 < along <= far and math.sqrt(max(0, sum(v * v for v in d) - along * along)) < narrow + along * .1:
                    out.append((along, e.id, e))
                    break
        return [e for _, _, e in sorted(out)]

    def strike(self, far, harm, wide=.8, most=9):
        for e in self.ahead(far, wide)[:most]:
            if e.hp:
                e.hp = max(0.0, e.hp - harm)
        self.things = [e for e in self.things if e.hp != 0]

    def block(self, x, y, z, boxes=None):
        x, y, z = math.floor(x), math.floor(y), math.floor(z)
        for a, b, what in reversed(self.boxes if boxes is None else boxes):
            if a[0] <= x <= b[0] and a[1] <= y <= b[1] and a[2] <= z <= b[2]:
                return what
        return "minecraft:stone" if y < 64 else "minecraft:air"

    def spawn(self, kind, pos, nbt=""):
        data = fields(nbt)
        self.last += 1
        tail = kind.split(":")[-1]
        name = re.sub(r"[\"'{}]|text:", "", data.get("CustomName", "")) or self.known.words.get("entity." + kind.replace(":", "."), tail.replace("_", " ").title())
        hp = None if LIFELESS.search(tail) else float(re.sub(r"[^\d.]", "", data.get("Health", "")) or 20)
        e = Thing(id=self.last, kind=kind, name=name, pos=[float(v) for v in pos], look=[180.0, 0.0], hp=hp, most=hp, tags={t.strip("\"' ") for t in parts(data.get("Tags", "[]")[1:-1])}, data=data, riding=None)
        self.things.append(e)
        return e

    # ---- what the crew is told
    def item(self, kind, n=1):
        what = re.split(r"[\[{]", kind)[0]
        path = what.replace(":", ".").replace("/", ".")
        return f'{what} x{n} "{self.known.words.get("item." + path) or self.known.words.get("block." + path) or what.split(":")[-1].replace("_", " ").title()}"'

    def state(self, r=32, kind="", chat=8):
        me, near = self.me, []
        self.asked.append(("state", ""))
        if kind:
            self.asked.append(("near", kind))
            if kind not in self.kinds and not self.kinds.setdefault(kind, any(kind in e for e in self.known.entities)):
                self.wrong(f"no entity's id has \"{kind}\" in it")
            if self.nod and not self.staging and kind.split(":")[0] != "minecraft" and not any(kind in e.kind for e in self.things):
                self.come(kind)
        for e in sorted(self.things, key=lambda e: math.dist(e.pos, me.pos)):
            d = math.dist(e.pos, me.pos)
            if d <= float(r) and kind in e.kind:
                near.append(f'{e.id} {e.kind} "{e.name}" {self.nums(e.pos)} d={round(d * 10) / 10}' + (f" hp={e.hp}/{e.most}" if e.hp is not None else ""))
        held = me.bag.get(str(me.slot))
        aim = {}
        hit = next(iter(self.ahead(5, .5)), None)
        if hit:
            aim["aim"] = f"entity {hit.id} {hit.kind}"
        else:
            way = self.ray()
            for i in range(1, 46):
                at = [me.pos[0] + way[0] * i / 10, me.pos[1] + 1.62 + way[1] * i / 10, me.pos[2] + way[2] * i / 10]
                what = self.block(*at)
                if not what.endswith("air"):
                    aim["aim"] = "block " + re.split(r"[\[{]", what)[0] + " at " + ", ".join(str(math.floor(v)) for v in at)
                    break
        return dict(fps=60, screen=f'{self.window["screen"]} "{self.window["title"]}"' if self.window else None, loading=False, pos=[round(v, 2) for v in me.pos], look=[round(v, 2) for v in me.look],
                    world=self.world, biome=me.biome, light=15, ground=True, pose=me.pose, health=f"{round(me.hp, 3)}/{round(me.most, 3)}", food=20, dead=me.dead,
                    hand=self.item(*held) if held else "", offhand=self.item(*me.bag["40"]) if "40" in me.bag else "", effects=[f"{k} {a} {max(1, int(until - self.ticks))}" for k, (a, until) in me.effects.items()],
                    bag=[f"{k}: {self.item(*v)}" for k, v in sorted(me.bag.items(), key=lambda b: int(b[0]))], **aim, near=near[:40] + ([f"... {len(near) - 40} more"] if len(near) > 40 else []),
                    riding=next((e.kind for e in self.things if e.id == me.riding), ""), words=me.words, chat=me.chat[-int(chat):])

    @staticmethod
    def nums(pos):
        return "[" + ",".join(str(round(v, 2)) for v in pos) + "]"

    def open(self, cls, texts=(), slots={}):
        name = cls.split(".")[-1]
        self.window = dict(screen=cls, title=re.sub(r"(?<=[a-z])(?=[A-Z])", " ", name.removesuffix("Screen")), size=[640.0, 360.0],
                           parts=[{"is": "Button", "text": t, "at": [120.0, 60.0 + 22 * i], "size": [100.0, 20.0]} for i, t in enumerate(texts)], slots=[f"{i} @{200 + 18 * (i % 9)},{100 + 18 * (i // 9)} {self.item(*s)}" for i, s in sorted(slots.items())])

    def press_key(self, name, action, ms):
        name = "key.mouse." + MOUSE[name] if name in MOUSE else name
        (self.held.add if action == "down" else self.held.discard)(name)
        me = self.me
        if name == "key.sneak" and not self.dead:
            me.pose = "CROUCHING" if action == "down" else "STANDING"
        if action == "up" or self.dead and not self.staging:
            return
        if name.startswith("key.mouse."):
            self.strike(4, 6) if name.endswith("left") else None
        elif self.window:
            self.window = None if name in ("key.keyboard.escape", "key.inventory") else self.window
        elif name in ("key.forward", "key.back", "key.left", "key.right"):
            turn = math.radians(me.look[0] + {"forward": 0, "back": 180, "left": -90, "right": 90}[name[4:]])
            far = 4.3 * (ms / 1000 * self.rate / 20 if action != "down" else 1)
            me.pos = [me.pos[0] - math.sin(turn) * far, me.pos[1], me.pos[2] + math.cos(turn) * far]
        elif name == "key.jump":
            me.pose = "STANDING" if me.pose != "CROUCHING" else me.pose
        elif name == "key.togglePerspective":
            self.camera = "THIRD_PERSON_BACK" if self.camera == "FIRST_PERSON" else "FIRST_PERSON"
        elif name == "key.jaymospowers.front_camera":
            self.camera = "THIRD_PERSON_BACK" if self.camera == "THIRD_PERSON_FRONT" else "THIRD_PERSON_FRONT"
        elif name == "key.inventory":
            self.open("net.minecraft.client.gui.screens.inventory.InventoryScreen", slots={int(k) + 36 * (int(k) < 9) if int(k) < 36 else 44 - int(k): b for k, b in me.bag.items() if int(k) < 41})
        elif m := re.fullmatch(r"key\.(?:hotbar|keyboard)\.(\d)", name):
            me.slot = int(m[1]) - 1
        elif name.startswith("key.jaymos") and not self.staging:
            self.strike(12, 5, 2)

    def call(self, path, t=60, **q):
        self.sleep(.01)
        fault = self.known.door(path, q)
        if fault:
            self.wrong(fault)
            return {"error": fault}
        me, ok = self.me, {"ok": True}
        if path == "state":
            return self.state(**q)
        if path == "screen":
            self.asked.append(("screen", ""))
            return copy.deepcopy(self.window) if self.window else {"screen": "none"}
        if path == "peek":
            fault, value = self.known.field(q["class"], q["field"])
            if fault:
                self.wrong(f"peek: {fault}")
            key = f"peek {q['class']} {q['field']}"
            self.asked.append(("peek", key))
            return ok | {"value": self.facts.get(key, value)}
        if path == "key":
            fault = self.known.key(q["key"])
            if fault:
                self.wrong(fault)
                return {"error": fault}
            self.press_key(q["key"], q.get("action", "tap"), float(q.get("ms", 80)))
            return ok | {"key": q["key"]}
        if path == "mouse":
            button = {"0": "left", "1": "right", "2": "middle"}.get(str(q.get("button", "left")), q.get("button", "left"))
            if button not in ("left", "right", "middle") and not str(button).isdigit():
                self.wrong(f"/mouse has no button {button}")
            if not self.window or q.get("action") == "up":
                self.press_key(f"key.mouse.{button}", q.get("action", "tap"), float(q.get("ms", 60)))
        elif path == "look":
            if "id" in q or "x" in q:
                at = next((e.pos for e in self.things if str(e.id) == str(q["id"])), None) if "id" in q else [float(q[k]) for k in "xyz"]
                if at is None:
                    return {"error": f"no entity {q['id']}"}
                d = [at[0] - me.pos[0], at[1] + (1 if "id" in q else 0) - me.pos[1] - 1.62, at[2] - me.pos[2]]
                me.look = [math.degrees(math.atan2(-d[0], d[2])), -math.degrees(math.atan2(d[1], math.hypot(d[0], d[2]) or .001))]
            else:
                me.look = [float(q.get("yaw", me.look[0])) + float(q.get("dyaw", 0)), float(q.get("pitch", me.look[1])) + float(q.get("dpitch", 0))]
        elif path == "close":
            self.window = None
        elif path == "hud":
            self.hud = q.get("show", str(self.hud).lower()) == "true"
            return ok | {"shown": self.hud}
        elif path == "camera":
            return ok | {"camera": self.camera}
        elif path == "say":
            me.chat.append(f"<{me.name}> {q['c']}")
        elif path == "cmd":
            self.op(f"execute as {me.name} at @s run {q['c']}")
        elif path == "keys":
            return [f"{self.known.words.get(k, k)} | {k} | {'bound' if b else ''} | " for k, b in self.known.keys.items() if str(q.get("q", "")).lower() in k.lower()]
        return ok

    def press(self, text, button="left"):
        self.sleep(.02)
        if not self.known.button(text):
            self.wrong(f"no button or language file of ours says \"{text}\"")
        if self.dead or not self.window:
            return {"error": f"no button '{text}'"}
        return {"ok": True}

    def film_start(self, name, every=100):
        self.sleep(.02)
        self.film, self.waited = (name, self.ticks), 0
        return {"ok": True}

    def film_end(self, name, slow=1):
        long = (self.ticks - self.film[1]) / 20
        self.clips.append((name, long, self.waited)); self.film = None
        self.sleep(1.5)
        return {"file": f"{crew.HERE}/films/{name}.mp4", "frames": int(long * 10), "seconds": round(long, 2)}

    # ---- commands
    def op(self, command):
        self.sleep(.01)
        kept = self.kept() if self.dead and not self.staging else None
        try:
            words = split(command.strip().lstrip("/"))
            out = self.run(words, [Thing(who=None, pos=[0.0, 0.0, 0.0], look=[0.0, 0.0])])
            for i in OURS.findall(command):
                if not self.known.id(i):
                    self.wrong(f"nothing of ours is called {i}: {command[:160]}")
        except Refused as e:
            self.wrong(f"the server would refuse \"{command[:200]}\": {e}")
            out = f"{e}{command[-20:]}<--[HERE]"
        if kept:                                # nothing ever happens: only the gamemode is his own
            mode = self.me.mode
            self.back(kept); self.me.mode = mode
        return out

    def run(self, w, ctxs):
        """One command for everyone it runs as: what each answers, in a row."""
        if not w or not w[0]:
            raise Refused("Unknown or incomplete command. See below for error")
        if w[0] == "execute":
            return self.execute(w[1:], ctxs)
        fault = self.known.command(w)
        if fault:
            raise Refused(f"Incorrect argument for command: {fault}" if w[0] in self.known.commands else f"Unknown or incomplete command. See below for error: {fault}")
        name = w[0]
        if name in self.known.commands or name in known.OTHER_MODS:
            return "".join(self.ours(w, c) for c in ctxs)
        do = getattr(self, "do_" + name.replace("-", "_"), None)
        try:
            return "".join(str((do or (lambda w, c: "")) (w[1:], c)) for c in ctxs)
        except (IndexError, ValueError) as e:
            raise Refused(f"Unknown or incomplete command. See below for error ({type(e).__name__}: {e})")

    def ours(self, w, c):
        """Our own commands: known to the source, so taken. What they do isn't played, only what they say in their own words."""
        text, me = " ".join(w), self.me
        self.asked.append(("text", text))
        if text in self.facts:
            return self.facts[text]
        if w[0] == "crewpeek":
            fault, value = self.known.field(w[1], w[2])
            if fault:
                self.wrong(f"peek: {fault}")
            return value
        if w[0] == "crewset":
            fault, _ = self.known.field(w[1], w[2])
            if fault:
                self.wrong(f"crewset: {fault}")
            return "set"
        if w[0] == "crewrested":
            return "rested"
        if w[0] == "crewforget":
            return "forgotten"
        for i, x in enumerate(w):
            if x.startswith("@"):
                self.pick(x, c)
        if w[0] == "power":
            if w[1] == "set":
                me.selves = {"power": w[3], "level": "1"}
            elif w[1] == "clear":
                me.selves = {}
            elif w[1] == "level":
                me.selves["level"] = w[3]
            elif w[1] == "get":
                if not me.selves.get("power"):
                    return f"{me.name} has no power"
                return f"{me.name} has {me.selves['power'].replace('_', ' ').title()} ({me.selves['level']}/4 abilities, 150 mastery) [ascended: no, corruption: 0/100]"
        if text.startswith("powerdebug web symbiote"):
            return "bonded=true strain=BLACK bond=100 trust=100 satiety=70 stress=0 rejections=0 flags=0 feeding[stage=0 target=-1]"
        if text.startswith("blackshell unburied"):
            return "0 of 0 are asleep"
        return f"{me.name}: {text}"

    def place(self, xyz, c):
        """Three words as a place: ~ from where it runs, ^ along the look."""
        if len(xyz) < 3 or not all(re.fullmatch(r"[~^]?-?\d*\.?\d*", v) and v for v in xyz):
            raise Refused("Incorrect argument for command: a place is three numbers, not " + " ".join(xyz))
        if any(v[0] == "^" for v in xyz):
            if not all(v[0] == "^" for v in xyz):
                raise Refused("Cannot mix world & local coordinates (everything must either use ^ or not)")
            left, up, on = (float(v[1:] or 0) for v in xyz)
            yaw, pitch = math.radians(c.look[0]), math.radians(c.look[1])
            f = (-math.sin(yaw) * math.cos(pitch), -math.sin(pitch), math.cos(yaw) * math.cos(pitch))
            u = (-math.sin(yaw) * math.sin(pitch), math.cos(pitch), math.cos(yaw) * math.sin(pitch))
            s = (math.cos(yaw), 0, math.sin(yaw))
            return [p + s[i] * left + u[i] * up + f[i] * on for i, p in enumerate(c.pos)]
        return [p + float(v[1:] or 0) if v[0] == "~" else float(v) + (.5 if i != 1 and "." not in v else 0) for i, (v, p) in enumerate(zip(xyz, c.pos))]

    def cell(self, xyz, c):
        whole = [v if v[0] in "~^" or "." in v else v + ".0" for v in xyz]
        return [math.floor(v) for v in self.place(whole, c)]

    def pick(self, sel, c):
        """Whom a selector means."""
        if sel == self.me.name:
            return [self.me]
        if not sel.startswith("@"):
            return [e for e in self.things if e.name == sel] if re.fullmatch(r"[\w.-]+", sel) else []
        m = re.fullmatch(r"@([aepnrs])(?:\[(.*)\])?", sel, re.S)
        if not m:
            raise Refused(f"Unknown selector type '{sel}'")
        found = {"s": [c.who] if c.who else [], "a": [self.me], "p": [self.me], "r": [self.me]}.get(m[1], self.things + [self.me])
        mine = self.nod and not self.staging and re.search(r"(?:^|,)\s*type=(jaymos\w+:\w+)", m[2] or "")
        if mine and self.known.id(mine[1], "entity") and not any(e.kind == mine[1] for e in self.things):
            found += self.come(mine[1])
        if m[1] in "en" and m[2]:
            self.asked.append(("who", sel))
        seen, limit, sort, here = set(), 1 if m[1] in "pnrs" else None, "nearest" if m[1] in "pn" else "arbitrary", list(c.pos)
        box = {}
        for k, v in re.findall(r"(?:^|,)\s*([xyz])\s*=\s*(-?[\d.]+)", m[2] or ""):
            here["xyz".index(k)] = float(v)
        for part in parts(m[2] or ""):
            k, _, v = part.partition("=")
            k, v, no = k.strip(), v.strip().lstrip("!"), v.strip().startswith("!")
            if k in seen and not (k in ("tag", "nbt", "predicate") or k in ("type", "name", "gamemode", "team") and no):
                raise Refused(f"Option '{k}' isn't applicable here")
            seen.add(k)
            if k == "type":
                v = v if ":" in v or v[:1] == "#" else "minecraft:" + v
                if v[0] != "#":
                    self.exists(v, "entity")
                    found = [e for e in found if (e.kind == v) != no]
            elif k == "tag":
                found = [e for e in found if (v in e.tags if v else bool(e.tags)) != no]
            elif k == "name":
                found = [e for e in found if (e.name == v.strip("\"'")) != no]
            elif k == "distance":
                a, dots, b = v.partition("..")
                lo, hi = float(a or 0), float(b or "inf") if dots else float(a)
                found = [e for e in found if lo <= math.dist(e.pos, here) <= hi]
            elif k in ("x", "y", "z"):
                pass
            elif k in ("dx", "dy", "dz"):
                box["xyz".index(k[1])] = float(v)
            elif k == "limit":
                limit = int(v)
            elif k == "sort":
                if v not in ("nearest", "furthest", "random", "arbitrary"):
                    raise Refused(f"Invalid or unknown sort type '{v}'")
                sort = v
            elif k == "nbt":
                want = fields(v)
                found = [e for e in found if all(self.has(e, a, b) for a, b in want.items()) != no]
            elif k == "gamemode":
                found = [e for e in found if (getattr(e, "mode", None) == v) != no]
            elif k not in ("scores", "advancements", "predicate", "team", "level", "x_rotation", "y_rotation"):
                raise Refused(f"Unknown option '{k}'")
        if box:
            found = [e for e in found if all(min(here[i], here[i] + box.get(i, 0)) <= e.pos[i] <= max(here[i], here[i] + box.get(i, 0)) + 1 for i in range(3))]
        if sort in ("nearest", "furthest"):
            found = sorted(found, key=lambda e: math.dist(e.pos, here), reverse=sort == "furthest")
        return found[:limit]

    def has(self, e, name, want):
        got = self.data(e, [name])
        if got is None:
            return False
        if want.startswith("{"):
            inner = fields(got)
            return all(bare(inner.get(k, "")) == bare(v) for k, v in fields(want).items())
        return bare(got).rstrip("bsfdL") == bare(want).rstrip("bsfdL")

    def data(self, e, path):
        """One saved value of somebody, as the game writes it."""
        plain = {"Pos": lambda: "[" + ", ".join(f"{v}d" for v in e.pos) + "]", "Motion": lambda: "[0.0d, 0.0d, 0.0d]", "Rotation": lambda: "[" + ", ".join(f"{v}f" for v in e.look) + "]",
                 "Health": lambda: None if e.hp is None else f"{e.hp}f", "UUID": lambda: f"[I; 1, 2, 3, {e.id}]", "Fire": lambda: "0s", "OnGround": lambda: "1b"}
        name = path[0].strip("\"'")
        if e is self.me and name == "SelectedItem":
            held = e.bag.get(str(e.slot))
            value = held and self.held_item(*held)
        elif e is self.me and name == "Inventory":
            value = "[" + ", ".join("{Slot: " + k + "b, " + self.held_item(*v)[1:] for k, v in e.bag.items()) + "]"
        elif name == "fabric:attachments" and len(path) == 1:
            value = "{" + ", ".join(f'"{k}": {v}' for k, v in e.data.items() if ":" in k) + "}"
        elif name == "fabric:attachments":
            return self.data(e, path[1:])
        else:
            value = e.data.get(name) or (plain[name]() if name in plain else None)
        for p in path[1:]:
            value = value and fields(value).get(re.sub(r"\[.*", "", p).strip("\"'"))
        return value

    @staticmethod
    def held_item(what, n):
        kind, _, more = what.partition("[")
        return f'{{count: {n}, id: "{kind}"' + (", components: {" + re.sub(r"=", ": ", more[:-1]) + "}" if more else "") + "}"

    def exists(self, name, kind):
        name = re.split(r"[\[{]", name)[0]
        if not name:
            raise Refused("Unknown or incomplete command. See below for error")
        name = name if ":" in name else "minecraft:" + name
        if name[0] not in "#*" and not self.known.id(name, kind):
            raise Refused(f"Unknown {kind} '{name}'")
        return name

    def whom(self, sel, c, nobody="No entity was found"):
        found = self.pick(sel, c)
        return found, "" if found else nobody

    # ---- execute
    def execute(self, w, ctxs):
        new = lambda c, **q: Thing(**{**vars(c), **q})
        need = lambda n: w[i + 1:i + 1 + n] if len(w) > i + n else (_ for _ in ()).throw(Refused("Unknown or incomplete command. See below for error"))
        i, count = 0, None
        while i < len(w):
            s = w[i]
            count = None
            if s == "run":
                return self.run(w[i + 1:], ctxs) if ctxs else self.run_dry(w[i + 1:])
            if s == "as":
                ctxs = [new(c, who=e) for c in ctxs for e in self.pick(need(1)[0], c)]; i += 2
            elif s == "at":
                ctxs = [new(c, pos=list(e.pos), look=list(e.look)) for c in ctxs for e in self.pick(need(1)[0], c)]; i += 2
            elif s == "in":
                where = need(1)[0]
                if not self.known.id(where, "world"):
                    raise Refused(f"Unknown dimension '{where}'")
                i += 2
            elif s == "positioned" and need(1)[0] == "as":
                ctxs = [new(c, pos=list(e.pos)) for c in ctxs for e in self.pick(need(2)[1], c)]; i += 3
            elif s == "positioned" and need(1)[0] == "over":
                need(2); i += 3
            elif s == "positioned":
                ctxs = [new(c, pos=self.place(need(3), c)) for c in ctxs]; i += 4
            elif s == "facing" and need(1)[0] == "entity":
                need(3); ctxs = [new(c, look=self.towards(c.pos, e.pos)) for c in ctxs for e in self.pick(w[i + 2], c)]; i += 4
            elif s == "facing":
                ctxs = [new(c, look=self.towards(c.pos, self.place(need(3), c))) for c in ctxs]; i += 4
            elif s == "rotated" and need(1)[0] == "as":
                ctxs = [new(c, look=list(e.look)) for c in ctxs for e in self.pick(need(2)[1], c)]; i += 3
            elif s == "rotated":
                ctxs = [new(c, look=self.turned(need(2), c)) for c in ctxs]; i += 3
            elif s == "on":
                if need(1)[0] not in ("attacker", "controller", "leasher", "origin", "owner", "passengers", "target", "vehicle"):
                    raise Refused(f"Incorrect argument for command: on {w[i + 1]}")
                ctxs = [new(c, who=e) for c in ctxs for e in self.things if w[i + 1] == "vehicle" and c.who and c.who.riding == e.id]; i += 2
            elif s in ("anchored", "align", "summon"):
                need(1)
                if s == "summon":
                    self.exists(w[i + 1], "entity")
                    ctxs = [new(c, who=self.spawn(self.exists(w[i + 1], "entity"), c.pos)) for c in ctxs]
                i += 2
            elif s == "store":
                need(3); i += 2 + {"block": 7, "entity": 5, "storage": 5, "score": 3, "bossbar": 3}.get(w[i + 2], 99)
                if i > len(w):
                    raise Refused("Unknown or incomplete command. See below for error")
            elif s in ("if", "unless"):
                size = {"entity": 1, "block": 4, "blocks": 10, "loaded": 3, "biome": 4, "dimension": 1, "predicate": 1, "function": 1, "stopwatch": 2}.get(need(1)[0])
                kind = w[i + 1]
                if kind == "data":
                    size = {"entity": 3, "storage": 3, "block": 5}.get(need(2)[1])
                elif kind == "items":
                    size = {"entity": 4, "block": 6}.get(need(2)[1])
                elif kind == "score":
                    size = 4 if need(4)[3] == "matches" else 5
                if size is None:
                    raise Refused(f"Incorrect argument for command: {s} {kind}")
                args, count, passed = need(size + 1)[1:], 0, []
                for c in ctxs or [Thing(who=None, pos=[0.0, 0.0, 0.0], look=[0.0, 0.0])]:
                    n = self.test(kind, args, c)
                    if bool(n) == (s == "if"):
                        passed.append(c); count += n or 1
                i += size + 2
                ctxs = passed if ctxs else []
                if i >= len(w):
                    many = kind in ("entity", "items", "data", "blocks") and s == "if"
                    return ("Test passed" + (f". Count: {count}" if many else "") if ctxs else "Test failed")
            else:
                raise Refused(f"Incorrect argument for command: execute {s}")
        raise Refused("Unknown or incomplete command. See below for error")

    def run_dry(self, w):
        """Nobody to run it: still read, and nothing said."""
        kept = self.kept()
        self.run(w, [Thing(who=self.me, pos=list(self.me.pos), look=[0.0, 0.0])])
        self.back(kept)
        return ""

    @staticmethod
    def towards(a, b):
        d = [y - x for x, y in zip(a, b)]
        return [math.degrees(math.atan2(-d[0], d[2])), -math.degrees(math.atan2(d[1], math.hypot(d[0], d[2]) or .001))]

    @staticmethod
    def turned(two, c):
        return [o + float(v[1:] or 0) if v[0] == "~" else float(v) for v, o in zip(two, c.look)]

    def test(self, kind, a, c):
        """How many pass this part of an execute."""
        key = f"if {kind} {' '.join(a)}"
        self.asked.append(("test", key))
        if kind == "entity":
            honest = len(self.pick(a[0], c))
        elif kind == "block":
            self.exists(a[3], "block")
            honest = int(self.same(self.block(*self.cell(a[:3], c)), a[3]) or self.nod and not self.staging)
        elif kind == "loaded":
            self.cell(a, c); honest = 1
        elif kind == "biome":
            self.place(a[:3], c); honest = int(self.me.biome == a[3])
        elif kind == "dimension":
            honest = int(self.world.endswith(a[0]))
        elif kind == "data" and a[0] == "entity":
            honest = sum(self.data(e, parts(a[2], ".")) is not None for e in self.pick(a[1], c)[:1])
        elif kind == "items" and a[0] == "entity":
            self.exists(a[3], "item") if a[3][0] not in "#*" else None
            want = re.split(r"[\[{]", a[3])[0]
            bag = self.me.bag if self.me in self.pick(a[1], c) else {}
            honest = sum(n for k, (i, n) in bag.items() if want in ("*", i.split("[")[0]) and (a[2].endswith("*") or k == self.slot(a[2])))
        else:
            honest = 0
        return self.facts.get(key, honest)

    @staticmethod
    def same(block, want):
        kind, _, more = want.partition("[")
        kind = kind.split("{")[0]
        have, _, own = block.partition("[")
        return have.split("{")[0] == (kind if ":" in kind else "minecraft:" + kind) and all(p in own for p in parts(more.split("]")[0]))

    # ---- Minecraft's own commands, those the crew uses
    def do_tp(self, a, c):
        if len(a) in (3, 5) and not a[0].startswith("@") and a[0] != self.me.name:
            a = ["@s"] + a
        if len(a) == 1:
            a = ["@s"] + a
        who, none = self.whom(a[0], c)
        if len(a) == 2:
            to, missing = self.whom(a[1], c)
            at, look = (to[0].pos, to[0].look) if to else (None, None)
            none = none or missing
        else:
            at, look = self.place(a[1:4], c), None
            if len(a) >= 6 and a[4] != "facing":
                look = self.turned(a[4:6], c)
            elif len(a) > 5 and a[5] == "entity":
                look = self.towards(at, self.pick(a[6], c)[0].pos) if self.pick(a[6], c) else None
            elif len(a) > 5:
                look = self.towards(at, self.place(a[5:8], c))
        for e in who if at else []:
            e.pos, e.look = list(at), list(look) if look else e.look
        return none or f"Teleported {who[0].name} to " + ", ".join(f"{v:f}" for v in at)
    do_teleport = do_tp

    def do_summon(self, a, c):
        kind = self.exists(a[0], "entity")
        nbt = a[4] if len(a) > 4 else ""
        if nbt and not nbt.startswith("{"):
            raise Refused("Expected '{'")
        riders = [fields(p).get("id", "").strip("\"'") for p in parts(fields(nbt).get("Passengers", "[]")[1:-1])]
        at = self.place(a[1:4], c) if len(a) > 1 else c.pos
        for r in riders:
            self.spawn(self.exists(r, "entity"), at)
        return f"Summoned new {self.spawn(kind, at, nbt).name}"

    def do_kill(self, a, c):
        who, none = self.whom(a[0] if a else "@s", c)
        self.things = [e for e in self.things if not any(e is x for x in who)]
        if self.me in who:
            self.me.hp, self.me.dead = 0.0, True
        return none or (f"Killed {who[0].name}" if len(who) == 1 else f"Killed {len(who)} entities")

    def do_damage(self, a, c):
        who, none = self.whom(a[0], c)
        harm = float(a[1])
        for e in who[:1]:
            if e is self.me and e.mode in ("creative", "spectator"):
                return "Target is invulnerable to the given damage type"
            if e.hp is not None:
                e.hp = max(0.0, e.hp - harm)
            if e is self.me and e.hp == 0:
                e.dead = True
        self.things = [e for e in self.things if e.hp != 0]
        return none or f"Applied {harm} damage to {who[0].name}"

    def do_gamemode(self, a, c):
        if a[0] not in ("creative", "survival", "adventure", "spectator"):
            raise Refused(f"Unknown game mode: {a[0]}")
        who, none = self.whom(a[1] if len(a) > 1 else "@s", c)
        for e in who:
            e.mode = a[0]
        return none or f"Set {who[0].name}'s game mode to {a[0].title()} Mode"

    def do_effect(self, a, c):
        who, none = self.whom(a[1] if len(a) > 1 else "@s", c)
        if a[0] == "clear":
            gone = self.exists(a[2], "effect") if len(a) > 2 else None
            for e in who:
                if e is self.me:
                    e.effects = {k: v for k, v in e.effects.items() if gone and k != gone}
            return none or f"Removed every effect from {who[0].name}"
        if a[0] != "give":
            raise Refused(f"Incorrect argument for command: effect {a[0]}")
        what = self.exists(a[2], "effect")
        last = 10 ** 9 if a[3:4] == ["infinite"] else int(a[3]) * 20 if len(a) > 3 else 600
        for e in who:
            if what in ("minecraft:instant_health", "minecraft:regeneration") and e.hp is not None:
                e.hp = e.most
            if e is self.me:
                e.dead = e.dead and what != "minecraft:instant_health"
                if not what.startswith("minecraft:instant"):
                    e.effects[what] = (int(a[4]) if len(a) > 4 else 0, self.ticks + last)
        return none or f"Applied effect {what.split(':')[1].replace('_', ' ').title()} to {who[0].name}"

    def do_attribute(self, a, c):
        who, none = self.whom(a[0], c)
        name = a[1] if ":" in a[1] else "minecraft:" + a[1]
        if a[2:4] == ["base", "set"]:
            value = float(a[4])
            for e in who[:1]:
                e.data["at " + name] = value
                if name.endswith("max_health"):
                    e.most = value; e.hp = min(e.hp or value, value) if e is self.me else value
            return none or f"The base value for attribute {name} for entity {who[0].name} set to {value}"
        if a[2] not in ("get", "base", "modifier"):
            raise Refused(f"Incorrect argument for command: attribute {a[2]}")
        return none or f"The value of attribute {name} for entity {who[0].name} is {who[0].data.get('at ' + name, who[0].most if name.endswith('max_health') else 1.0)}"

    SLOTS = {"weapon": 0, "weapon.mainhand": 0, "weapon.offhand": 40, "armor.feet": 36, "armor.legs": 37, "armor.chest": 38, "armor.head": 39, "armor.body": 41, "saddle": 42}

    def slot(self, name):
        m = re.fullmatch(r"(hotbar|inventory|container|enderchest)\.(\d+)", name)
        if name in ("weapon", "weapon.mainhand"):
            return str(self.me.slot)
        if not m and name not in self.SLOTS and not re.fullmatch(r"(horse|villager|mob\.inventory|player\.\w+)\.[\w.]+|contents", name):
            raise Refused(f"Unknown slot '{name}'")
        return str(int(m[2]) + (9 if m[1] == "inventory" else 0)) if m else str(self.SLOTS.get(name, 50))

    def do_item(self, a, c):
        cut = {"block": 5, "entity": 3}.get(a[1])
        if a[0] not in ("replace", "modify") or not cut:
            raise Refused("Incorrect argument for command: item " + " ".join(a[:2]))
        slot, rest = self.slot(a[cut]), a[cut + 1:]
        if a[0] == "modify":
            return ""
        if rest[0] not in ("with", "from"):
            raise Refused(f"Incorrect argument for command: item replace … {rest[0]}")
        what = rest[1] if rest[0] == "with" else "air"
        name, n = self.exists(what, "item"), int(rest[2]) if len(rest) > 2 else 1
        if cut == 5:
            self.cell(a[2:5], c)
            return f"Replaced a slot at {', '.join(a[2:5])} with {name}"
        who, none = self.whom(a[2], c)
        if self.me in who:
            self.hand_over(slot, name + what[len(re.split(r"[\[{]", what)[0]):], n)
        return none or f"Replaced a slot on {who[0].name} with {self.item(name, n).split(' ', 2)[2]}"

    def hand_over(self, slot, what, n):
        self.me.bag.pop(slot, None)
        if what != "minecraft:air":
            self.me.bag[slot] = (what, n)

    def do_give(self, a, c):
        who, none = self.whom(a[0], c)
        name, n = self.exists(a[1], "item"), int(a[2]) if len(a) > 2 else 1
        if self.me in who:
            self.hand_over(next(str(i) for i in range(99) if str(i) not in self.me.bag), name + a[1][len(re.split(r"[\[{]", a[1])[0]):], n)
        return none or f"Gave {n} {name} to {who[0].name}"

    def do_clear(self, a, c):
        who, none = self.whom(a[0] if a else "@s", c)
        what = self.exists(a[1], "item") if len(a) > 1 and a[1] != "*" else None
        most, bag = int(a[2]) if len(a) > 2 else -1, self.me.bag
        found = {k: n for k, (i, n) in bag.items() if what in (None, i.split("[")[0])}
        total = sum(found.values())
        if none or not total:
            return none or f"No items were found on player {who[0].name}"
        if not most:
            return f"Found {total} matching item(s) on player {who[0].name}"
        left = total if most < 0 else min(total, most)
        for k, n in found.items():
            took = min(left, n); left -= took
            bag.pop(k) if took == n else bag.__setitem__(k, (bag[k][0], n - took))
        return f"Removed {total if most < 0 else min(total, most)} item(s) from player {who[0].name}"

    def do_data(self, a, c):
        kinds = {"entity": 1, "block": 3, "storage": 1}
        size = kinds.get(a[1]) if a[0] in ("get", "merge", "modify", "remove") else None
        if not size:
            raise Refused("Incorrect argument for command: data " + " ".join(a[:2]))
        on, rest = a[2:2 + size], a[2 + size:]
        if a[1] == "entity":
            who, none = self.whom(on[0], c)
            if none:
                return none
            e, name = who[0], who[0].name + " has the following entity data: "
        else:
            e = Thing(data=fields("{" + self.block(*self.cell(on, c)).partition("{")[2]) if size == 3 else {}, hp=None, pos=[0, 0, 0], look=[0, 0], id=0)
            name = ", ".join(on) + " has the following block data: "
        if a[0] == "get":
            key = "data " + " ".join(a)
            self.asked.append(("data", (key, name)))
            if key in self.facts:
                return self.facts[key]
            value = self.data(e, parts(rest[0], ".")) if rest else "{" + ", ".join(f"{k}: {v}" for k, v in e.data.items() if isinstance(v, str)) + "}"
            return name + value if value is not None else f"Found no elements matching {rest[0]}"
        if a[0] == "merge":
            if not rest[0].startswith("{"):
                raise Refused("Expected '{'")
            new = fields(rest[0])
        elif a[0] == "modify":
            if rest[1] not in ("set", "append", "merge", "prepend", "insert"):
                raise Refused(f"Incorrect argument for command: data modify … {rest[1]}")
            path, value = parts(rest[0], "."), rest[3] if rest[2] == "value" else "1b"
            for p in reversed(path[1:]):
                value = "{" + f"{p}: {value}" + "}"
            new = {path[0].strip("\"'"): value}
            if path[0] == "fabric:attachments" or new.keys() & {"fabric:attachments"}:
                new = fields(new["fabric:attachments"])
        else:
            e.data.pop(parts(rest[0], ".")[0].strip("\"'"), None)
            return f"Modified entity data of {on[0]}"
        if "Health" in new and getattr(e, "hp", None) is not None:
            e.hp = float(re.sub(r"[^\d.]", "", new["Health"]))
        if "Tags" in new and a[1] == "entity":
            e.tags = {t.strip("\"' ") for t in parts(new["Tags"][1:-1])}
        e.data.update(new)
        return f"Modified entity data of {e.name}" if a[1] == "entity" else f"Modified block data of {', '.join(on)}"

    def do_setblock(self, a, c):
        at, what = self.cell(a[:3], c), a[3]
        self.exists(what, "block")
        self.boxes.append((at, at, what if ":" in re.split(r"[\[{]", what)[0] else "minecraft:" + what))
        return "Changed the block at " + ", ".join(map(str, at))

    def do_fill(self, a, c):
        p, q, what = self.cell(a[:3], c), self.cell(a[3:6], c), a[6]
        self.exists(what, "block")
        lo, hi = [min(v) for v in zip(p, q)], [max(v) for v in zip(p, q)]
        size = math.prod(b - t + 1 for t, b in zip(lo, hi))
        if size > 32768:
            return f"Too many blocks in the specified area (maximum 32768, specified {size})"
        what = what if ":" in re.split(r"[\[{]", what)[0] else "minecraft:" + what
        how = a[7] if len(a) > 7 else ""
        if how not in ("", "replace", "destroy", "hollow", "keep", "outline", "strict"):
            raise Refused(f"Incorrect argument for command: fill … {how}")
        if how == "replace" and len(a) > 8 or how == "keep":
            old = a[8] if how == "replace" else "air"
            self.exists(old, "block") if old[0] != "#" else None
            near, hit = self.touching(lo, hi), []
            if near or lo[1] < 64 or self.same("minecraft:air", old):
                hit = [(x, y, z) for x in range(lo[0], hi[0] + 1) for y in range(lo[1], hi[1] + 1) for z in range(lo[2], hi[2] + 1) if self.same(self.block(x, y, z, near), old)]
            self.boxes += [(h, h, what) for h in hit] if len(hit) < 400 else [(lo, hi, what)]
            size = len(hit)
        else:
            self.boxes.append((lo, hi, what))
        key = "fill " + " ".join(a)
        self.asked.append(("text", key))
        return self.facts.get(key) or (f"Successfully filled {size} block(s)" if size else "No blocks were filled")

    def do_clone(self, a, c):
        p, q, to = self.cell(a[:3], c), self.cell(a[3:6], c), self.cell(a[6:9], c)
        size = math.prod(abs(s - t) + 1 for s, t in zip(p, q))
        if "filtered" in a:
            self.exists(a[a.index("filtered") + 1], "block") if a[a.index("filtered") + 1][0] != "#" else None
        key = "clone " + " ".join(a)
        self.asked.append(("text", key))
        return self.facts.get(key) or (f"Successfully cloned {size} block(s)" if "filtered" not in a and to else "No blocks were cloned")

    def do_tag(self, a, c):
        who, none = self.whom(a[0], c)
        if a[1] not in ("add", "remove", "list"):
            raise Refused(f"Incorrect argument for command: tag {a[1]}")
        for e in who:
            (e.tags.add if a[1] == "add" else e.tags.discard)(a[2]) if a[1] != "list" else None
        return none or f"Added tag '{a[2]}' to {who[0].name}"

    def do_time(self, a, c):
        if a[0] == "query":
            return f"The game time is {int(self.ticks)} tick(s)" if a[1] == "gametime" else f"The time is {int(self.noon)}"
        if a[0] not in ("set", "add") or not re.fullmatch(r"day|noon|night|midnight|\d+[dst]?", a[1]):
            raise Refused("Incorrect argument for command: time " + " ".join(a))
        return f"Set the time to {a[1]}"

    def do_tick(self, a, c):
        if a[0] == "rate":
            self.rate = float(a[1])
            return f"Set the target tick rate to {self.rate} per second"
        return ""

    def do_ride(self, a, c):
        who, none = self.whom(a[0], c)
        if a[1] == "dismount":
            was = who and next((e.name for e in self.things if e.id == who[0].riding), None)
            for e in who:
                e.riding = None
            return none or (f"{who[0].name} stopped riding {was}" if was else f"{who[0].name} is not riding any vehicle")
        to, missing = self.whom(a[2], c)
        if none or missing:
            return none or missing
        who[0].riding = to[0].id; who[0].pos = [to[0].pos[0], to[0].pos[1] + 1, to[0].pos[2]]
        return f"{who[0].name} started riding {to[0].name}"

    def do_place(self, a, c):
        kind = {"template": "template", "feature": "feature"}.get(a[0])
        if a[0] not in ("template", "feature", "structure", "jigsaw"):
            raise Refused(f"Incorrect argument for command: place {a[0]}")
        if kind:
            self.exists(a[1], kind) if a[1].split(":")[0] in known.OURS else None
        at = ", ".join(str(v) for v in self.cell(a[2:5], c)) if len(a) > 4 else ""
        return f'Loaded template "{a[1]}" at {at}' if kind == "template" else f'Placed "{a[1]}" at {at}'

    def do_fillbiome(self, a, c):
        self.me.biome = a[6] if ":" in a[6] else "minecraft:" + a[6]
        return f"{math.prod((abs(s - t) + 4) // 4 for s, t in zip(self.cell(a[:3], c), self.cell(a[3:6], c)))} biome entry/entries set between " + " ".join(a[:6])

    def do_gamerule(self, a, c):
        return f"Game rule {a[0]} is now set to {a[1]}" if len(a) > 1 else f"Game rule {a[0]} is currently set to: true"

    def do_weather(self, a, c):
        if a[0] not in ("clear", "rain", "thunder"):
            raise Refused(f"Incorrect argument for command: weather {a[0]}")
        return f"Set the weather to {a[0]}"

    def do_rotate(self, a, c):
        who, none = self.whom(a[0], c)
        for e in who:
            e.look = self.turned(a[1:3], c) if a[1] != "facing" else e.look
        return none or f"Rotated {who[0].name}"

    def do_forceload(self, a, c):
        return f"Marked chunk in minecraft:overworld from {' '.join(a[1:])} to be force loaded"

    def do_list(self, a, c):
        return f"There are 1 of a max of 20 players online: {self.me.name}"

    def touching(self, lo, hi):
        """The boxes of blocks that reach into this one."""
        return [b for b in self.boxes if all(p <= d and q >= a for p, q, a, d in zip(b[0], b[1], lo, hi))]

    # ---- a friendly world: what a scene waits for comes true, if any plain answer makes it true
    def kept(self):
        """The world as it is, to come back to."""
        same = lambda v: v.copy() if isinstance(v, (list, dict, set)) else v
        twin = lambda e: Thing(**{k: same(v) for k, v in vars(e).items()})
        return [twin(e) for e in self.things], twin(self.me), list(self.boxes), self.window, dict(self.facts), self.camera, self.ticks, self.t, set(self.held)

    def back(self, k):
        self.things, self.me, self.boxes, self.window, self.facts, self.camera, self.ticks, self.t, self.held = k
        k = self.kept()
        self.things, self.me, self.boxes, self.window, self.facts, self.camera, self.ticks, self.t, self.held = k

    def come_true(self, test):
        """Tries one small change after another (an answer, a blow, somebody more or fewer) until the test holds, and keeps that one."""
        self.searching = True
        try:
            start, tries = self.kept(), [0]

            def holds():
                tries[0] += 1
                self.asked = []
                try:
                    return bool(test())
                except Exception:
                    return False
            if holds():
                return True
            wanted = Wanted(test)
            first = self.changes(self.asked, wanted)
            self.back(start)
            for change in first:
                change()
                if holds():
                    return True
                self.back(start)
            # two at once, where the first made it ask something new
            for change in first[:60]:
                change(); holds()
                then = self.kept()
                for more in self.changes(self.asked, wanted)[:60]:
                    if tries[0] > 1200:
                        break
                    more()
                    if holds():
                        return True
                    self.back(then)
                self.back(start)
            return False
        finally:
            self.searching = False

    def come(self, kind, n=1, far=4):
        """Some of this kind stand ahead of the player."""
        full = min((e for e in self.known.entities if kind in e), key=lambda e: (e.split(":")[1] != kind.split(":")[-1], len(e)), default=None)
        way = self.ray()
        return [self.spawn(full, [self.me.pos[0] + way[0] * far + i, self.me.pos[1], self.me.pos[2] + way[2] * far]) for i in range(n if full else 0)]

    def mount(self, e):
        self.me.riding = e.id

    def as_asked(self, test):
        """For "if entity @e[type=...,tag=...,nbt=...]": one that fits comes, or the one he rides is it."""
        m = re.search(r"^(?:if entity )?@[ens]\[(.*)\]$", test, re.S)
        opts = [p.partition("=")[::2] for p in parts(m[1])] if m else []
        have = lambda k: [v for n, v in opts if n == k and v[:1] not in "!#"]
        kind = next(iter(have("type")), "villager" if have("tag") else None)
        if not kind or not self.known.id(kind if ":" in kind else "minecraft:" + kind, "entity"):
            return []

        def come(ride=False):
            way = self.ray()
            e = self.spawn(kind if ":" in kind else "minecraft:" + kind, [self.me.pos[0] + 4 * way[0], self.me.pos[1], self.me.pos[2] + 4 * way[2]], next(iter(have("nbt")), ""))
            e.tags |= set(have("tag"))
            if ride:
                e.pos = list(self.me.pos); self.mount(e)
        return [come, lambda: come(True)]

    def changes(self, asked, wanted):
        me, out, seen = self.me, [], set()
        say = lambda key, v: lambda: self.facts.__setitem__(key, v)
        on_me = lambda **q: lambda: vars(self.me).update(q)
        for kind, what in asked:
            if (kind, str(what)) in seen:
                continue
            seen.add((kind, str(what)))
            if kind == "test":
                out += self.as_asked(what)
                out += [say(what, n) for n in (1, 0, 2, 3, 5, 8, 20, 100)]
            elif kind == "who":
                out += self.as_asked(what)[:1]
            elif kind == "peek":
                out += [say(what, f"[jaymoskingdoms:{a}{b}]") for a in wanted.texts if a.endswith("_") for b in wanted.texts if re.fullmatch(r"[a-z]+(_[a-z]+)*", b)]      # (a skill bar)
                out += [say(what, v) for v in ["true", "false", *wanted.texts, *wanted.numbers(self.facts.get(what)), "[" + ", ".join(wanted.texts) + "]", "null"]]
            elif kind == "text":
                out += [say(what, v) for v in [*wanted.texts, " ".join(wanted.texts), "nothing"]]
            elif kind == "data":
                key, name = what
                now = re.findall(r"data: (-?[\d.]+)", self.facts.get(key, ""))
                out += [say(key, v if "data:" in v else name + v) for v in [*wanted.texts, " ".join(wanted.texts), *wanted.numbers(now[0] if now else None), "{}"]] + [say(key, "Found no elements matching")]
            elif kind == "screen":
                out += [lambda: setattr(self, "window", None)]
                out += [lambda s=s: self.open(s, wanted.texts, wanted.slots(self.known)) for s in wanted.screens(self.known)]
            elif kind == "near":
                mine = lambda k=what: [e for e in self.things if k in e.kind]
                out += [lambda k=what, n=n: self.come(k, n) for n in (1, 3, 5)] + [ lambda m=mine: setattr(self, "things", [e for e in self.things if e not in m()])]
                out += [lambda m=mine, h=h: [setattr(e, "hp", max(.5, e.hp - h)) for e in m() if e.hp] for h in (4, 19)]
                out += [lambda m=mine: [setattr(e, "hp", e.most) for e in m() if e.hp]]
                out += [lambda m=mine, d=d: [setattr(e, "pos", [self.me.pos[0], self.me.pos[1], self.me.pos[2] + d]) for e in m()] for d in (1, 3, 12, 30)]
            elif kind == "state":
                out += [on_me(hp=max(.5, me.hp - 4)), on_me(hp=.5), on_me(hp=me.most), on_me(hp=0.0, dead=True), on_me(dead=False, hp=me.most), on_me(most=me.most + 4), on_me(words=" ".join(wanted.texts)),
                        on_me(chat=me.chat + wanted.texts), on_me(pose="STANDING"), on_me(pose="CROUCHING"), on_me(pose="SWIMMING"), on_me(effects={}), on_me(riding=None)]
                out += [on_me(pose=v) for v in wanted.texts if v.isupper()] + [on_me(pos=[me.pos[i] + v * (i == j) for i in range(3)]) for j, v in ((1, 6), (1, -6), (2, 6), (0, 6), (2, 20))]
                for i in wanted.ids:
                    out += [lambda i=i: self.hand_over(str(self.me.slot), i, 1)] if self.known.id(i, "item") else []
                    out += [lambda i=i: self.me.effects.__setitem__(i, (0, self.ticks + 400))] if self.known.id(i, "effect") else []
                    out += [lambda i=i: self.mount(self.spawn(i, self.me.pos))] if i in self.known.entities else []
                out += [lambda: setattr(self, "window", None)] + [lambda s=s: self.open(s) for s in wanted.screens(self.known)]
        return out


class Wanted:
    """The words and numbers a test looks for: whatever stands in its code, in what it calls and in what it remembers."""
    def __init__(self, test):
        self.found, self.nums, self.texts, seen = [], [], [], set()

        def take(v, deep):
            if isinstance(v, str) and 0 < len(v) < 400:
                self.found.append(v)
            elif isinstance(v, (int, float)) and not isinstance(v, bool):
                self.nums.append(v)
            elif isinstance(v, (tuple, list, set, frozenset)):
                for x in list(v)[:40]:
                    take(x, deep)
            elif isinstance(v, dict):
                take(list(v)[:40], deep); take(list(v.values())[:40], deep)
            elif isinstance(v, types.CodeType):
                for x in v.co_consts:
                    take(x, deep)
            elif isinstance(v, types.FunctionType) and id(v) not in seen and deep < 5 and "/crew/scene.py" not in v.__code__.co_filename:
                seen.add(id(v))
                take(v.__code__, deep + 1); take(v.__defaults__ or (), deep + 1)
                for cell in v.__closure__ or ():
                    try:
                        take(cell.cell_contents, deep + 1)
                    except ValueError:
                        pass
                for n in v.__code__.co_names:
                    take(v.__globals__.get(n), deep + 1)
        take(test, 0)
        for t in self.found:
            for v in (t, example(t) if re.search(r"[\\\[(+*?|]", t) else t, t.split(":")[-1], t.split(".")[-1]):
                if v and v not in self.texts:
                    self.texts.append(v)
        self.texts = self.texts[:60]
        self.ids = [t if ":" in t else "minecraft:" + t for t in self.texts if re.fullmatch(r"[a-z0-9_]+(:[a-z0-9_/]+)?", t)]

    def numbers(self, now=None):
        out = [0, 1, 2, 3, 5, 10, 20, 50, 100, 1000, -1]
        try:
            out += [float(now) + 1, float(now) - 1, float(now) + 50, float(now) - 50]
        except (TypeError, ValueError):
            pass
        return [str(v) for v in out + [n + d for n in self.nums[:12] for d in (0, 1, -1)]]

    def slots(self, known):
        """A window full of what it looks for (or of bread)."""
        things = [i for i in self.ids if known.id(i, "item")] or ["minecraft:bread"]
        return {i: (things[i % len(things)], 1) for i in sorted({int(n) for n in self.nums if 0 <= n < 60} | set(range(len(things))))}

    def screens(self, known):
        """Those named in the test first, then any at all."""
        named = [s for t in self.texts if re.search(r"[A-Z]", t) and len(t) > 4 for s in known.screens if t in s]
        return list(dict.fromkeys(named))[:12] + ["com.jaymospowers.client.menu.CharacterScreen"]


# ---- what can be read off a scene's text without playing it
def lint(path, known):
    """Every line of a scene file, walked or not."""
    with open(path) as f:
        tree = ast.parse(f.read(), path)
    module = sys.modules[os.path.basename(path)[:-3]]
    name, mine = os.path.basename(path), {n.attr for n in ast.walk(tree) if isinstance(n, ast.Attribute) and isinstance(n.ctx, ast.Store)}
    has = set(dir(scene.Cast)) | set(vars(scene.Cast("x"))) | {"centre"} | mine
    inside = {id(v) for n in ast.walk(tree) if isinstance(n, ast.JoinedStr) for v in n.values}
    found = []

    def wrong(node, text):
        found.append((node.lineno, f"{name}:{node.lineno}: {text}"))

    def opening(node):
        """A string's beginning, up to the first thing filled in, and whether that is all of it."""
        if isinstance(node, ast.Constant) and isinstance(node.value, str):
            return node.value, True
        if isinstance(node, ast.JoinedStr):
            text = ""
            for v in node.values:
                if not isinstance(v, ast.Constant):
                    return text, False
                text += v.value
            return text, True
        if isinstance(node, ast.BinOp) and isinstance(node.op, ast.Add):
            text, whole = opening(node.left)
            return text, False
        return "", False
    for n in ast.walk(tree):
        if isinstance(n, ast.Constant) and isinstance(n.value, str) and id(n) not in inside or isinstance(n, ast.JoinedStr):
            text = n.value if isinstance(n, ast.Constant) else "".join(v.value if isinstance(v, ast.Constant) else "\0" for v in n.values)
            for m in OURS.finditer(text):
                after = text[m.end():m.end() + 1]
                if after not in ("\0", "*", "_", "/") and not known.id(m[1]):
                    wrong(n, f"nothing of ours is called {m[1]}")
            if re.fullmatch(r"key\.[\w.]*\w", text) and known.key(text):
                wrong(n, known.key(text))
            if re.fullmatch(r"com\.jaymos[\w.]*\.[A-Z]\w*", text) and known.source(text) is None:
                wrong(n, f"no class {text} in the source")
        if not isinstance(n, ast.Call):
            if isinstance(n, ast.Attribute) and isinstance(n.value, ast.Name) and (n.value.id == "c" and n.attr not in has and isinstance(n.ctx, ast.Load) or n.value.id == "crew" and not hasattr(crew, n.attr)):
                wrong(n, f"{n.value.id} has no {n.attr}")
            continue
        call = n.func
        owner = call.value.id if isinstance(call, ast.Attribute) and isinstance(call.value, ast.Name) else None
        if owner == "crew" and call.attr == "call" and n.args and isinstance(n.args[0], ast.Constant):
            fault = known.door(n.args[0].value, [k.arg for k in n.keywords if k.arg != "t"]) if all(k.arg for k in n.keywords) else None
            if fault:
                wrong(n, fault)
        if owner in ("c", "crew") and call.attr == "op" and n.args:
            text, whole = opening(n.args[0])
            try:
                words = split(text if whole else text.rsplit(" ", 1)[0] if " " in text else "")
            except Refused:
                continue
            while words and words[0] == "execute":
                words = words[words.index("run") + 1:] if "run" in words else []
            fault = known.command(words, whole) if words and words[0] else None
            if fault:
                wrong(n, fault)
        target = getattr(scene.Cast, call.attr, None) if owner == "c" else getattr(module, call.id, None) if isinstance(call, ast.Name) else None
        if inspect.isfunction(target) and not any(isinstance(a, ast.Starred) for a in n.args) and all(k.arg for k in n.keywords):
            try:
                inspect.signature(target).bind(*[0] * (len(n.args) + (owner == "c")), **{k.arg: 0 for k in n.keywords})
            except TypeError as e:
                wrong(n, f"{call.attr if owner == 'c' else call.id}(): {e}")
    import dis

    def codes(code):
        yield code
        for k in code.co_consts:
            if isinstance(k, types.CodeType):
                yield from codes(k)
    with open(path) as f:
        whole = compile(f.read(), path, "exec")
    for code in codes(whole):
        line = code.co_firstlineno
        for i in dis.get_instructions(code):
            at = getattr(getattr(i, "positions", None), "lineno", None)
            line = at or line
            if i.opname in ("LOAD_GLOBAL", "LOAD_NAME") and not hasattr(module, i.argval) and not hasattr(builtins, i.argval) and code is not whole:
                found.append((line, f"{name}:{line}: the name {i.argval} is not known"))
    return sorted(set(found))


# ---- playing
def stand_in(world):
    """Puts the world in the place of the game: every call the scenes can make ends here."""
    crew.call, crew.op, crew.rcon = world.call, world.op, lambda c, *a, **q: world.op(c)
    crew.state = lambda **q: world.call("state", **q)
    crew.press, crew.film_start, crew.film_end = world.press, world.film_start, world.film_end
    crew.shot = lambda name: {"file": f"{crew.HERE}/shots/{name}.jpg"}
    crew.sheet = lambda name, n=12, cols=4: {"file": f"{crew.HERE}/shots/{name}-sheet.jpg"}
    crew.serving, crew.join, crew.time = lambda: True, lambda limit=240: world.state(), Time(world)
    scene.real = Time(world)
    scene.time.slow, scene.time.was, scene.time.at = 1.0, world.t, world.t


class Time:
    def __init__(self, world):
        self.world = world

    def time(self):
        self.world.t += 1e-4        # (a loop that only looks at the clock comes to an end)
        return self.world.t

    def sleep(self, seconds):
        w, was = self.world, self.world.ticks
        w.sleep(seconds)
        if w.film and not w.waiting and not w.searching and in_wait(sys._getframe(1)):
            w.waited += (w.ticks - was) / 20


def in_wait(f):
    while f:
        if f.f_lineno in patient(f.f_code.co_filename):
            return True
        f = f.f_back
    return False


@functools.cache
def patient(path):
    """The lines of a scene file in loops that end early once something has come: what goes by there is waiting."""
    if os.path.basename(path)[:-3] not in {s["file"][:-3] for s in scene.SCENES.values()}:
        return set()
    with open(path) as f:
        tree, out = ast.parse(f.read()), set()

    def leaves(n):
        return isinstance(n, (ast.Break, ast.Return)) or not isinstance(n, (ast.FunctionDef, ast.Lambda)) and any(leaves(k) for k in ast.iter_child_nodes(n))
    for n in ast.walk(tree):
        if isinstance(n, ast.For) and leaves(n) or isinstance(n, ast.While) and (leaves(n) or not isinstance(n.test, ast.Compare)):
            out |= set(range(n.lineno, n.end_lineno + 1))
    return out


class Pictures:
    """In the place of subprocess in a scene file: a grey picture, a lighter one while something is held or a screen is open."""
    def __init__(self, world):
        self.world = world

    def run(self, args, **q):
        grey = 90 + (60 * bool(self.world.held) + 40 * bool(self.world.window)) * (not self.world.dead)
        size = re.search(r"scale=(\d+):(\d+)", " ".join(map(str, args)))
        out = bytes([grey]) * (int(size[1]) * int(size[2]) if size else 1)
        return types.SimpleNamespace(stdout=out.decode("latin1") if q.get("text") else out, stderr=b"", returncode=0)


class Player(scene.Cast):
    """The Cast of a dry run."""
    world, nod = None, False

    def staged(name):
        def go(self, *a, **q):
            self.world.staging += 1
            try:
                return getattr(scene.Cast, name)(self, *a, **q)
            finally:
                self.world.staging -= 1
        return go
    afresh, hearts, upright = staged("afresh"), staged("hearts"), staged("upright")
    lay = staged("stage")
    del staged

    def stage(self, *a, **q):
        self.world.facts.clear(); self.world.window = None
        self.world.boxes = []
        return self.lay(*a, **q)

    def until(self, test, seconds=20, every=.5):
        w = self.world
        if w.dead or w.staging or w.searching:
            return super().until(test, seconds, every)
        w.waiting += 1
        try:
            was = w.ticks
            v = super().until(test, min(seconds, 3 * every), every)
            if not v:
                v = super().until(test, max(every, .2) if w.come_true(test) else seconds - 3 * every, every)
        finally:
            w.waiting -= 1
        if w.film and not w.waiting and (not v or in_wait(sys._getframe(1))):
            w.waited += (w.ticks - was) / 20
        return v

    def film(self, label, seconds=5, during=None, every=100):
        if seconds > LONGEST:
            self.world.wrong(f"a clip of {seconds} seconds is asked for: \"{label[:60]}\"")
        return super().film(label, seconds, during, every)

    def check(self, what, ok, saw=""):
        self.checks.append(dict(what=what, ok=bool(ok), saw=str(saw)[:400]))
        return True if self.nod else bool(ok)

    def note(self, text):
        self.notes.append(str(text)[:600])


def lines_of(f):
    """The lines of a scene's own function."""
    out, todo = set(), [f.__code__]
    while todo:
        code = todo.pop()
        out |= {l for _, _, l in code.co_lines() if l and l != f.__code__.co_firstlineno}
        todo += [k for k in code.co_consts if isinstance(k, types.CodeType)]
    return out


def dry(name, known, dead, nod=False):
    """One scene, once: what went wrong, and what it did."""
    s, world = scene.SCENES[name], World(known, dead)
    stand_in(world)
    scene.HELD.clear()
    module = sys.modules[s["run"].__module__]
    module.time = scene.time
    if hasattr(module, "subprocess"):
        module.subprocess = Pictures(world)
    path, walked, broke, at = inspect.unwrap(s["run"]).__code__.co_filename, set(), None, None
    c = Player(name)
    c.world, c.nod, world.nod = world, nod, nod

    def trace(frame, event, arg):
        if frame.f_code.co_filename != path:
            return None
        if event == "line":
            walked.add(frame.f_lineno)
        return trace

    def enough(*_):
        raise Endless("the scene keeps the machine busy for more than 20 seconds and never waits")
    signal.signal(signal.SIGALRM, enough)
    signal.setitimer(signal.ITIMER_REAL, 20)
    try:
        c.afresh(); c.hud(True)
        world.held.clear(); c.notes.clear(); world.ticks = 100000.0
        sys.settrace(trace)
        s["run"](c)
    except (Exception, Endless) as e:
        line = next((t.lineno for t in reversed(traceback.extract_tb(e.__traceback__)) if t.filename == path), 0)
        broke, at = e, f"{s['file']}:{line}: {type(e).__name__}: {e}" if not isinstance(e, Endless) else str(e)
    finally:
        sys.settrace(None)
        signal.setitimer(signal.ITIMER_REAL, 0)
    return types.SimpleNamespace(c=c, world=world, broke=broke, at=at, walked=walked)


def play(name, known, dead):
    """(mistakes, things worth a look, one line about it)."""
    run = dry(name, known, dead)
    w, c, wrong, look = run.world, run.c, list(run.world.wrongs), []
    if run.broke:
        wrong.append(("nothing happened, and the scene broke: " if dead else "the scene broke: ") + run.at)
    wrong += [f"left held: {', '.join(sorted(w.held))}"] * bool(w.held)
    if w.me.mode != "creative" and not run.broke:
        wrong.append(f"the gamemode is left at {w.me.mode}")
    failed = [k["what"] for k in c.checks if not k["ok"]]
    clips = {}

    def lengths(run):
        for clip, long, waited in run.world.clips:
            if not dead and long - waited > LONGEST:
                clips.setdefault(clip, f"! the clip {clip} is {long:.0f} seconds long")
            elif long > LONGEST:
                clips.setdefault(clip, f"- the clip {clip} runs to {long:.0f} seconds when what it waits for never comes")
    lengths(run)
    if dead:
        if not failed and not run.broke:
            wrong.append("no check failed though nothing happened: the scene can't tell that the thing is broken" if c.checks else "the scene ends without a single check()")
    else:
        mine = lines_of(inspect.unwrap(scene.SCENES[name]["run"]))
        again = dry(name, known, False, True) if failed or run.broke else run      # past the checks that stopped it, to see the rest
        wrong += [x for x in again.world.wrongs if x not in wrong]
        lengths(again)
        if not run.broke and again.world.held - w.held:
            wrong.append(f"left held when every check is fine: {', '.join(sorted(again.world.held))}")
        if not c.checks and not again.c.checks:
            wrong.append("the scene has no check()")
        missed = mine - run.walked - again.walked
        if missed:
            look.append(f"{len(missed)} of {len(mine)} lines were not walked: " + ", ".join(ranges(missed)))
        if again.broke:
            look.append(f"walked on past failed checks, and there: {again.at}")
    wrong += [x[2:] for x in clips.values() if x[0] == "!"]
    look += [x[2:] for x in clips.values() if x[0] == "-"]
    return wrong, look, run


def ranges(lines):
    out = []
    for n in sorted(lines):
        if out and n <= out[-1][1] + 2:
            out[-1][1] = n
        else:
            out.append([n, n])
    return [f"{a}-{b}" if a != b else str(a) for a, b in out]


def load(path):
    """One scene file, as scene.py loads it."""
    name = os.path.basename(path)[:-3]
    if name not in sys.modules:
        spec = importlib.util.spec_from_file_location(name, path)
        sys.modules[name] = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(sys.modules[name])
    return name


def main(args):
    dead, loud = "--dead" in args, "-v" in args
    want = [a for a in args if a not in ("--dead", "-v")]
    if any(a.startswith("-") for a in want):
        print(__doc__); return 2
    began, files = clock.time(), sorted(glob.glob(HERE + "/scenes/*.py"))
    files += [os.path.abspath(a) for a in want if a.endswith(".py") and os.path.exists(a) and os.path.abspath(a) not in files]
    bad, broken = 0, set()
    for f in files:
        try:
            load(f)
        except Exception as e:
            broken.add(f); bad += 1
            print(f"MISTAKE  {os.path.basename(f)} doesn't load: {type(e).__name__}: {e}")
    want = [os.path.basename(a) if a.endswith(".py") else a for a in want]
    names = [n for n, s in scene.SCENES.items() if not want or any(a in (n, s["file"], s["file"][:-3]) for a in want)]
    strange = [a for a in want if not any(a in (n, s["file"], s["file"][:-3]) for n, s in scene.SCENES.items())]
    if strange:
        print("no such scene or file: " + ", ".join(strange)); return 2
    there = known.Known()
    for f in files:
        if f not in broken and any(scene.SCENES[n]["file"] == os.path.basename(f) for n in names):
            for _, text in lint(f, there):
                print("MISTAKE  " + text); bad += 1
    for n in names:
        wrong, look, run = play(n, there, dead)
        bad += len(wrong)
        ok = sum(k["ok"] for k in run.c.checks)
        print(f"{'MISTAKE ' if wrong else 'ok      '} {n}: {ok} of {len(run.c.checks)} checks hold, {len(run.world.clips)} clips, {(run.world.ticks - 100000) / 20:.0f} s of the game's time")
        for x in wrong:
            print("           ! " + x)
        for x in look:
            print("           - " + x) if loud or x.startswith("the clip") else None
        if loud:
            for k in run.c.checks:
                print(f"           {'holds' if k['ok'] else 'FAILS'}: {k['what']}" + (f" ({k['saw'][:120]})" if k["saw"] else ""))
            for x in run.c.notes:
                print("           note: " + x[:200])
            print("           clips: " + ", ".join(f"{long:.0f} s" for _, long, _ in run.world.clips))
    print(f"{len(names)} scenes, {bad} mistakes, {clock.time() - began:.0f} seconds" + (" (nothing ever happened)" if dead else ""))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
