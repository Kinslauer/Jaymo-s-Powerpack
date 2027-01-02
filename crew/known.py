"""What really exists, read out of the source for pretend.py: our keys, ids, commands and static fields, the driver's endpoints
and their parameters, and Minecraft's own names (vanilla.txt). Nothing here is written by hand that the code could say itself.

    python3 crew/known.py vanilla <a 26.3 client jar> > crew/vanilla.txt      # Minecraft's own names again, for a new version
"""
import functools
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
MODS = ("src", "kingdoms/src", "kitchen/src", "tinkering/src")
OURS = ("jaymospowers", "jaymoskingdoms", "jaymoskitchen", "jaymosnanites", "jaymostinkering", "tconstruct", "mantle")
# Minecraft's own commands that a server takes, and those of other mods in the pack that the crew uses
VANILLA = set("""advancement attribute ban ban-ip banlist bossbar clear clone compute damage data datapack debug defaultgamemode deop dialog difficulty
effect enchant execute experience fetchprofile fill fillbiome forceload function gamemode gamerule give help item jfr kick kill list locate loot me msg op
pardon pardon-ip particle perf place playsound publish random recipe reload return ride rotate save-all save-off save-on say schedule scoreboard seed
setblock setidletimeout setworldspawn spawnpoint spectate spreadplayers stop stopsound stopwatch summon swing tag team teammsg teleport tell tellraw tick
time title tm tp transfer trigger version w waypoint weather whitelist worldborder xp""".split())
OTHER_MODS = {"trinkets", "chunky", "fieldguide"}


def plain(java):
    """The code without its comments (strings kept)."""
    return re.sub(r'"""(?:\\.|[^\\])*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])+\'|//[^\n]*|/\*.*?\*/', lambda m: " " if m[0][0] == "/" else m[0], java, flags=re.S)


def close(text, i):
    """Where the bracket opened at i is shut again."""
    deep = 0
    for m in re.compile(r'"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])+\'|[()\[\]{}]').finditer(text, i):
        deep += 1 if m[0] in "([{" else -1 if m[0] in ")]}" else 0
        if not deep:
            return m.start()
    return len(text)


class Node:
    """One word of a command: fixed (word), or something to fill in (kind is its Java type). open: what follows isn't known."""
    def __init__(self, word=None, kind=None, open=False):
        self.word, self.kind, self.open, self.run, self.next = word, kind, open, False, []


class Known:
    def __init__(self, root=ROOT):
        self.root, self.java, self.tried = root, {}, {}
        for mod in MODS:
            for d, _, files in os.walk(os.path.join(root, mod)):
                for f in files:
                    if f.endswith(".java"):
                        with open(os.path.join(d, f), errors="replace") as x:
                            self.java[os.path.relpath(os.path.join(d, f), root)] = x.read()
        if not self.java:
            raise SystemExit(f"no source under {root}: pretend.py needs the whole repository, not only crew/")
        self.by_name = {}
        for p in self.java:
            self.by_name.setdefault(os.path.basename(p)[:-5], []).append(p)
        with open(os.path.join(HERE, "vanilla.txt")) as f:
            self.vanilla = {k: set(v.split()) for k, v in (l.split(":", 1) for l in f if ":" in l)}

    # ---- keys
    @functools.cached_property
    def keys(self):
        """{name: whether it has a key by default} of every control in our mods."""
        out, many = {}, {}
        for path, text in self.java.items():
            if "new KeyMapping(" not in text or "/pw/" in path:      # (Kitchen's copies, for when Powers isn't there)
                continue
            for m in re.finditer(r"new KeyMapping\(\s*", text):
                args = text[m.end():close(text, m.end() - 1 if text[m.end() - 1] == "(" else text.rindex("(", 0, m.end()))]
                bound = "InputConstants.UNKNOWN" not in args
                lit = re.match(r'"(key\.[\w.]+)"\s*(\+)?', args)
                made = re.match(r'[\w.]*makeTranslationKey\("key",\s*"(\w+)"\)', args)
                name = re.match(r"(\w+)\s*,", args)
                if lit and lit[2]:          # one for each of a list: their names are in the language file
                    whose = re.match(r"(\w+)\.\w+", args[lit.end():].lstrip())
                    listed = whose and re.search(rf"\(((?:\w+\.)*)(\w+) {whose[1]} : \1\2\.values\(\)", text)
                    made_of = " ".join(self.java[p] for p in self.by_name.get((listed[1] or listed[2]).rstrip(".").split(".")[-1], [])) if listed else text
                    here = lambda n: f'"{n}"' in made_of or listed and re.search(rf"\b{n.upper()}\b", made_of) or not listed and lit[1][-1] != "."
                    lists = [re.search(rf"\b{n} = \{{([^}}]*)\}}", text) for n in ("NAMES", "DEFAULTS")]
                    free = {n.strip(' \n\t"') for n, d in zip(*(l[1].split(",") for l in lists)) if "UNKNOWN" in d} if all(lists) else set()
                    many.update({k: bound and k[len(lit[1]):] not in free for k in self.words if k.startswith(lit[1]) and k.count(".") == lit[1].count(".") and here(k[len(lit[1]):])})
                elif lit and lit[1][-1] not in "_.":
                    out[lit[1]] = bound
                elif made:
                    out["key.tconstruct." + made[1]] = bound
                elif name:
                    const = re.search(rf'\b{name[1]}\s*=\s*"(key\.[\w.]+)"', text)
                    if const:
                        out[const[1]] = bound
        # (some are made by a method or a class of the mod's own, which takes the name)
        for path, text in self.java.items():
            if "KeyMapping" in text and "/client/" in path and "/pw/" not in path:
                for m in re.finditer(r'\w*(?:[Rr]egister|[Kk]ey|make|bind)\w*\(\s*"(?:key\.(jaymos\w+)\.)?(\w+)"(?=[^"]*[,)])([^;]{0,90})', text):
                    ns = m[1] or next((n for n in OURS if f"/{n}/" in path), None)
                    if f"key.{ns}.{m[2]}" in self.words and re.search("InputConstants|KEY_|UNKNOWN", m[3]):
                        out.setdefault(f"key.{ns}.{m[2]}", "UNKNOWN" not in m[3])
        return many | out

    @functools.cache
    def key(self, name):
        """What is wrong with pressing this, or None."""
        if name.startswith(("key.keyboard.", "key.mouse.")):
            last = name.split(".", 2)[2]
            return None if name in self.vanilla["keys"] or re.fullmatch(r"[a-z0-9]|f\d\d?", last) else f"no keyboard key is called {name}"
        if name in self.vanilla["keys"]:
            return None
        if name not in self.keys:
            return f"no control is called {name}"
        return None if self.keys[name] else f"{name} has no key unless the player gives it one"

    # ---- names in the resource files
    @functools.cached_property
    def words(self):
        """Every name in the English language files of our mods: {key: text}."""
        out = {}
        for mod in MODS:
            for d, _, files in os.walk(os.path.join(self.root, mod)):
                if "/lang" in d and "/custom/" not in d:
                    for f in files:
                        if f == "en_us.json" or d.endswith("/parts") and f.endswith(".json"):
                            try:
                                out.update(json.load(open(os.path.join(d, f), encoding="utf-8")))
                            except ValueError:
                                pass
        return {k: v for k, v in out.items() if isinstance(v, str)}

    def files(self, kind, where="assets"):
        """The names of our resource files of one kind, such as jaymoskitchen:wok for items."""
        if (kind, where) not in self.tried:
            out = set()
            for mod in MODS:
                for side in ("main", "client", "generated"):
                    base = os.path.join(self.root, mod, side, "resources", where)
                    for ns in OURS:
                        top = os.path.join(base, ns, kind)
                        for d, _, files in os.walk(top):
                            out |= {f"{ns}:{os.path.relpath(os.path.join(d, f), top).rsplit('.', 1)[0]}" for f in files}
            self.tried[kind, where] = out
        return self.tried[kind, where]

    @functools.cached_property
    def everything(self):
        return "\n".join(self.java.values())

    @functools.cached_property
    def quoted(self):
        """Every short name that stands in quotes in the code."""
        return {w for t in self.java.values() for w in re.findall(r'"([a-z][\w:./-]{1,60})"', t)}

    def written(self, text):
        """Somewhere in the code."""
        if re.fullmatch(r'"[a-z][\w:./-]{1,60}"', text):
            return text[1:-1] in self.quoted
        if text not in self.tried:
            self.tried[text] = text in self.everything
        return self.tried[text]

    @functools.cached_property
    def entities(self):
        """Every kind of thing that can be summoned or met: ours and Minecraft's."""
        out = {f"{k.split('.')[1]}:{k.split('.')[2]}" for k in self.words if re.fullmatch(r"entity\.\w+\.\w+", k) and k.split(".")[1] in OURS}
        for text in self.java.values():
            if "ENTITY_TYPE" in text or "EntityType.Builder" in text:
                ns = next((n for n, c in (("jaymospowers", "JaymosPowers"), ("jaymoskingdoms", "JaymosKingdoms"), ("jaymoskitchen", "JaymosKitchen")) if c + "." in text), None)
                if ns:
                    out |= {f"{ns}:{i}" for i in re.findall(r'\bid\("(\w+)"\)', text)}
        return out | {"minecraft:" + e for e in self.vanilla["entities"]} | {"mca:male_villager", "mca:female_villager"}

    @functools.cache
    def id(self, name, kind="any"):
        """Whether one of our own ids exists: kind is item, block, entity, effect, template, feature, saved (on a player or an item) or any."""
        name = name.lstrip("#")
        ns, _, path = name.partition(":")
        if ns == "minecraft":
            pool = {"item": "items", "block": "blocks", "entity": "entities", "effect": "effects"}.get(kind)
            return not pool or path in self.vanilla[pool] or pool == "blocks" and path in ("air", "cave_air", "water", "lava")
        if ns not in OURS:
            return True
        named = lambda *kinds: any(f"{k}.{ns}.{path.replace('/', '.')}" in self.words for k in kinds)
        test = {
            "item": lambda: name in self.files("items") and (named("item", "block") or self.written(f'"{path}"')),
            "block": lambda: name in self.files("blockstates") and (named("block", "item") or self.written(f'"{path}"')),
            "entity": lambda: name in self.entities,
            "effect": lambda: named("effect") or any("MOB_EFFECT" in t and f'id("{path}")' in t for t in self.java.values()),
            "template": lambda: name in self.files("structure", "data"),
            "feature": lambda: name in self.files("worldgen/configured_feature", "data") or name in self.files("worldgen/feature", "data"),
            "world": lambda: name in self.files("dimension", "data"),
            "saved": lambda: name in self.quoted or path in self.quoted and self.written(f'id("{path}")') or self.written(f'"{ns}", "{path}"') or ns == "tconstruct" and self.written(f'"{path}"')
                or ns == "jaymosnanites" and self.written(f'NaniteBody.MOD_ID, "{path}"'),     # (the nanites' code writes its ids so)
        }
        return test[kind]() if kind in test else any(t() for t in test.values())

    # ---- static fields, for peek
    def source(self, cls):
        """The source of a class of ours by its full name, or None."""
        tail = cls.split("$")[0].replace(".", "/") + ".java"
        return next((self.java[p] for p in self.by_name.get(cls.split("$")[0].split(".")[-1], []) if p.endswith("/" + tail)), None)

    @functools.cache
    def field(self, cls, name):
        """(what is wrong or None, the value it starts with as text)."""
        if not cls.startswith("com.jaymos"):
            if "jaymos" not in cls and "." in name and "$" in name:
                mine = name.rsplit(".", 1)[1]
                return (None if self.written(mine.split("$", 1)[1]) else f"nothing of ours is called {mine}"), "null"
            return None, "null"
        text = self.source(cls)
        if text is None:
            return f"no class {cls} in the source", "null"
        first, line = name.split(".")[0], None
        for m in re.finditer(r"^[ \t]*((?:(?:public|private|protected|static|final|volatile|transient)\s+)+)([^;{]+)", text, re.M):
            bare, last = m[2], None
            while bare != last:                    # (without what stands in brackets, so that "a = f(x, y), b" is a and b)
                last, bare = bare, re.sub(r"\([^()]*\)|<[^<>]*>", lambda b: "()" if b[0][0] == "(" and b[0] != "()" else b[0] if b[0] == "()" else "", bare)
            if re.search(rf"(?:^[^=(]*[\s\]]|,\s*){re.escape(first)}\s*(?:=|,|$)", bare):
                line = m
                break
        if not line:
            return f"{cls} has no field {first}", "null"
        if "static" not in line[1]:
            return f"{cls}.{first} is not static: peek can't read it", "null"
        begins = re.search(rf"\b{re.escape(first)}\s*=\s*([^,;]*)", line[2])
        start, sort = begins[1].strip() if begins else "", re.sub(r"@\w+\s+", "", line[2]).split()[0]
        if re.fullmatch(r"-?[\d_]+|true|false", start):
            return None, start.replace("_", "")
        if re.fullmatch(r"[A-Z]\w*\.[A-Z_0-9]+", start):
            return None, start.split(".")[1]
        empty = {"boolean": "false", "int": "0", "long": "0", "float": "0.0", "double": "0.0"}.get(sort)
        return None, "null" if "[]" in line[2].split("=")[0] else empty or ("{}" if "Map" in sort and start else "[]" if re.search("List|Set|Queue", sort) and start else "null")

    # ---- the driver's endpoints
    @functools.cached_property
    def doors(self):
        """{endpoint: (parameters it reads, those it can't do without)}, out of Driver.java."""
        with open(os.path.join(HERE, "driver/src/nightcrew/Driver.java")) as f:
            text = plain(f.read())
        body = {m[1]: text[m.end() - 1:close(text, m.end() - 1)] for m in re.finditer(r"static \w+ (\w+)\(Map<String, String> q\)[^{;]*\{", text)}
        out = {}
        for m in re.finditer(r'\bon\(s, "/(\w+)"', text):
            code, seen = text[m.end():close(text, text.index("(", m.start()))], set()
            while True:
                more = {n for n in re.findall(r"\b(\w+)\([qr]\)", code) if n in body} - seen
                if not more:
                    break
                seen |= more; code += "".join(body[n] for n in more)
            reads = set(re.findall(r'q\.(?:get|getOrDefault|containsKey)\("(\w+)"|\bd\(q, "(\w+)"', code))
            needs = {n for n in re.findall(r'q\.get\("(\w+)"\)', code) if f'containsKey("{n}")' not in code}
            out[m[1]] = ({a or b for a, b in reads}, needs)
        return out

    def door(self, name, given):
        """What is wrong with this call, or None."""
        if name not in self.doors:
            return f"the driver has no /{name}"
        reads, needs = self.doors[name]
        odd, left_out = set(given) - reads, needs - set(given)
        return f"/{name} takes no {', '.join(sorted(odd))}" if odd else f"/{name} needs {', '.join(sorted(left_out))}" if left_out else None

    # ---- commands
    @functools.cached_property
    def commands(self):
        """Every command of ours on the server, as {first word: [Node]}, read from the code that registers it."""
        self.plain, self.made, roots = {}, {}, {}
        texts = {p: t for p, t in self.java.items() if "literal(" in t and "/client/java/" not in p and "ommand" in t}
        with open(os.path.join(HERE, "driver/src/nightcrew/Peek.java")) as f:
            texts["crew/driver/src/nightcrew/Peek.java"] = self.java["crew/driver/src/nightcrew/Peek.java"] = f.read()
        for path in texts:
            text = self.code(path)
            for m in re.finditer(r"\.register\(\s*(?=[\w.]*literal\(|\w+\s*[.)])", text):
                node, _ = self.build(path, m.end())
                if node and node.word:
                    roots.setdefault(node.word, []).append(node)
        return roots

    def code(self, path):
        if path not in self.plain:
            self.plain[path] = plain(self.java[path])
        return self.plain[path]

    def build(self, path, i, deep=0):
        """The piece of a command written at i (literal, argument, a variable or a method that gives one), and where it ends."""
        text, unknown = self.code(path), Node(open=True)
        m = re.compile(r"\s*((?:\w+\.)*)(\w+)\s*(\()?").match(text, i)
        if not m or deep > 25:
            return unknown, i
        name, end = m[2], m.end()
        if m[3]:
            end = close(text, m.end() - 1) + 1
            inside = text[m.end():end - 1]
            if name == "literal":
                lit = re.fullmatch(r'\s*"([^"]+)"\s*', inside)
                node = Node(lit[1]) if lit else Node(kind="any word")
            elif name == "argument":
                node = Node(kind=inside.split(",", 1)[-1].strip())
            elif name == "then" and m[1]:         # (a variable with more hung on it: name.then(...))
                node = self.variable(path, i, m[1].split(".")[0], deep) or unknown
                node.next.append(self.build(path, m.end(), deep + 1)[0])
            elif name == "executes" and m[1]:
                node = self.variable(path, i, m[1].split(".")[0], deep) or unknown
                node.run = True
            else:
                node = self.method(path, m[1].rstrip(".").split(".")[-1], name, deep) or unknown
        else:
            node = self.variable(path, i, name, deep) or unknown
        return node, self.chain(path, end, node, deep)

    def chain(self, path, i, node, deep):
        text = self.code(path)
        while m := re.compile(r"\s*\.\s*(?:<[^>]*>\s*)?(\w+)\s*\(").match(text, i):
            if m[1] == "then":
                node.next.append(self.build(path, m.end(), deep + 1)[0])
            elif m[1] == "executes":
                node.run = True
            elif m[1] in ("redirect", "fork", "forward"):
                node.open = True
            i = close(text, m.end() - 1) + 1
        return i

    def method(self, path, cls, name, deep):
        where = [p for p in self.by_name.get(cls, []) if "/client/java/" not in p] if cls else [path]
        for p in where:
            if (p, name) in self.made:
                return self.made[p, name]
            text = self.code(p)
            m = re.search(rf"ArgumentBuilder(?:<[^;=(){{}}]*>)?\s+{name}\s*\([^)]*\)[^{{;]*\{{", text)
            if m:
                body_end = close(text, m.end() - 1)
                # (its own return, not one inside what a word of the command does)
                r, at = None, m.end()
                while r := re.compile(r"[({]|\breturn\s+(?=[\w.]+\s*[(.;])").search(text, at, body_end):
                    if r[0] not in "({":
                        break
                    at = close(text, r.start()) + 1
                if r:
                    self.made[p, name] = Node(open=True)          # (one that calls itself)
                    self.made[p, name] = self.build(p, r.end(), deep + 1)[0]
                    return self.made[p, name]
        return None

    def variable(self, path, i, name, deep):
        """What was put in it nearest before i, with what was hung on it in lines of their own between the two."""
        text = self.code(path)
        last = None
        for m in re.compile(rf"(?<![\w.]){re.escape(name)}\s*=\s*(?=[\w.]+\s*\()").finditer(text, 0, i):
            last = m
        if not last:
            return None
        node, end = self.build(path, last.end(), deep + 1)
        for m in re.compile(rf"(?<=[;{{}}>)])\s*{re.escape(name)}(?=\s*\.\s*(?:then|executes)\()").finditer(text, end, i):
            self.chain(path, m.end(), node, deep + 1)
        return node

    def command(self, words, whole=True):
        """What is wrong with a command of ours, or None. words: split where the game splits it. whole=False: only its beginning is known."""
        if not words:
            return None
        first = words[0]
        if first in VANILLA or first in OTHER_MODS:
            return None
        if first not in self.commands:
            return f"there is no command /{first}"
        best = [0, set()]

        def fits(node, rest, at):
            if at >= best[0]:
                here = {n.word or "<" + (n.kind or "?").split("(")[0].split(".")[-1] + ">" for n in node.next}
                best[:] = [at, here | best[1] if at == best[0] else here]
            if not rest:
                return node.run or node.open or not whole
            return node.open or any(self.takes(n, rest, lambda left: fits(n, left, at + len(rest) - len(left))) for n in node.next)
        if any(fits(n, words[1:], 0) for n in self.commands[first]):
            return None
        good, best[1] = " ".join(words[:best[0] + 1]), ", ".join(sorted(best[1])) or "nothing"
        return f"/{good} ends too soon: after it come {best[1]}" if best[0] + 1 >= len(words) else f"/{good} takes no '{words[best[0] + 1]}': after it come {best[1]}"

    def takes(self, node, rest, go_on):
        if node.word:
            return rest[0] == node.word and go_on(rest[1:])
        kind = node.kind or ""
        if "greedyString" in kind or "MessageArgument" in kind:
            return go_on([])
        n = 3 if re.search(r"BlockPosArgument|Vec3Argument", kind) else 2 if re.search(r"ColumnPos|Vec2|RotationArg", kind) else 1
        if len(rest) < n or re.search(r"IntegerArg|FloatArg|DoubleArg|LongArg", kind) and not re.fullmatch(r"-?\d*\.?\d+", rest[0]) \
                or "BoolArg" in kind and rest[0] not in ("true", "false") \
                or ("StringArgumentType.word" in kind or kind == "any word") and not self.named(rest[0]):
            return False
        return go_on(rest[n:])

    def named(self, word):
        """A word given to one of our commands (a power, a breed, a class) stands in the code as a name or a constant, or is a story scene's file."""
        return not re.fullmatch(r"[a-z]\w*", word) or self.written(f'"{word}"') or any(self.written(word.upper() + e) for e in "(,;") \
            or any(n.endswith(":" + word) for n in self.files("story_scenes", "data"))

    # ---- screens and buttons
    @functools.cached_property
    def screens(self):
        """Full class names of every screen, ours and a few of the game's that scenes meet."""
        out = {re.sub(r".*/java/", "", p)[:-5].replace("/", ".") for p in self.java if p.endswith("Screen.java") and "/client/" in p}
        return out | {"net.minecraft.client.gui.screens.inventory.InventoryScreen", "net.minecraft.client.gui.screens.PauseScreen",
                      "net.minecraft.client.gui.screens.options.OptionsScreen", "com.evandev.fieldguide.client.gui.screens.FieldGuideEntryScreen",
                      "net.conczin.mca.client.gui.InteractScreen"}

    @functools.cache
    def button(self, text):
        """Some text in a language file or in the code holds this."""
        low = text.lower()
        return any(low in v.lower() for v in self.words.values()) or self.written(f'"{text}') or low in self.said

    @functools.cached_property
    def said(self):
        return "\n".join(v.replace("_", " ") for v in self.vanilla["buttons"]).lower()


def vanilla(jar):
    """Minecraft's own names, out of a client jar."""
    import zipfile
    z = zipfile.ZipFile(jar)
    lang = json.loads(z.read("assets/minecraft/lang/en_us.json"))
    names = lambda kind: {n.split("/", 3)[3][:-5] for n in z.namelist() if n.startswith(f"assets/minecraft/{kind}/") and n.endswith(".json")}
    of = lambda kind: {k.split(".")[2] for k in lang if re.fullmatch(rf"{kind}\.minecraft\.\w+", k)}
    print("# Minecraft's own names (python3 crew/known.py vanilla <client jar>)")
    for name, found in (("items", names("items") | {"air"}), ("blocks", names("blockstates")), ("entities", of("entity")), ("effects", of("effect")),
                        ("keys", {k for k in lang if re.match(r"key\.(?!categor)", k)} | {"key.toggleGui"}),
                        ("buttons", {v.replace(" ", "_") for k, v in lang.items() if re.match(r"(options|gui|menu)\.", k) and re.fullmatch(r"[\w '.]{3,40}", v)})):
        print(name + ": " + " ".join(sorted(found)))


if __name__ == "__main__":
    if sys.argv[1:2] == ["vanilla"]:
        vanilla(sys.argv[2])
    else:
        print(__doc__)
