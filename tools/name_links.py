#!/usr/bin/env python3
"""Checks that every class one of our mods names as text is still there.

The mods reach each other by name ("com.jaymoskingdoms." + cls, KingdomsCompat.call("Captives", "bound", ...)), because each
has to run without the others. Java never checks such a name: when the class or method has gone or moved, the lookup
answers "not there" and the feature stops with nothing said. This reads the names out of the source and looks for each.

    python3 tools/name_links.py          exit 1 if a name leads nowhere (run on every pull request)
    python3 tools/name_links.py --list   also prints how many names each file holds, and the helpers it followed

What it follows: whole names ("com.jaymospowers.fight.Drill"), a helper's own prefix joined to what its callers pass
(found by itself, through helpers that call helpers), lists walked in a loop, prefixes kept in a constant, mixin targets
("Lcom/jaymos.../X;"), every *.mixins.json and each fabric.mod.json's entrypoints. Where a method or field is named beside
the class, that has to be there too. What it can't follow: a name put together from something only known in the game.

Names known to lead nowhere are in tools/name_links_known.txt. Fix one and its line has to go too.
"""
import collections
import json
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
KNOWN = ROOT / "tools" / "name_links_known.txt"
SOURCES = ["src", "kingdoms/src", "kitchen/src", "tinkering/src"]

COMMENT_OR_STRING = re.compile(r'"""(?:.|\n)*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])+\'|//[^\n]*|/\*(?:.|\n)*?\*/')
WHOLE = re.compile(r'"(com\.jaymos[a-z]+(?:\.[a-z_][\w]*)*\.[A-Z]\w*)((?:[$.][A-Z]\w*)*)"')
PREFIX = re.compile(r'"(com\.jaymos[a-z]+\.(?:[a-z_]\w*\.)*)"\s*\+\s*(\w+)')
TARGET = re.compile(r'L(com/jaymos[a-z]+/[\w/]*?[A-Z]\w*)((?:\$\w+)*);(\w+)?')
CONSTANT = re.compile(r'\b(\w+)\s*=\s*"(com\.jaymos[a-z]+\.(?:[a-z_]\w*\.)*)"')
METHOD = re.compile(r'(?<![\w>\]?.])(?!new\b|return\b|else\b|throw\b)[\w>\]?.]+\s+(\w+)\s*\(([^(){};]*(?:\([^()]*\)[^(){};]*)*)\)\s*(?:throws [\w., ]+)?\{')
MEMBER = r'\s*\)?\s*(?:,\s*|\.get(?:Declared)?(?:Method|Field)\(\s*)"(\w+)"'
LITERAL = re.compile(r'\s*"((?:[a-z_]\w*\.)*[A-Z]\w*(?:[$.][A-Z]\w*)*)"')


def blank_comments(text):
    """The text with its comments blanked out, every other character where it was."""
    return COMMENT_OR_STRING.sub(lambda m: re.sub(r"[^\n]", " ", m[0]) if m[0][0] == "/" else m[0], text)


def blank_strings(text):
    return COMMENT_OR_STRING.sub(lambda m: re.sub(r"[^\n]", " ", m[0]), text)


def closing(text, at, opens="{", closes="}"):
    depth = 0
    for i in range(at, len(text)):
        if text[i] == opens:
            depth += 1
        elif text[i] == closes:
            depth -= 1
            if not depth:
                return i
    return len(text)


def split_args(text):
    """Where each top-level argument of a call starts, in text with its strings blanked: text begins just inside the "("."""
    starts, depth = [0], 0
    for i, c in enumerate(text):
        if c in "([{":
            depth += 1
        elif c in ")]}":
            if not depth:
                break
            depth -= 1
        elif c == "," and not depth:
            starts.append(i + 1)
    return starts


class Links:
    def __init__(self):
        self.classes, self.text, self.code, self.bare, self.methods = {}, {}, {}, {}, {}
        for source in SOURCES:
            for java in sorted((ROOT / source).glob("*/java")):
                for folder, _, files in os.walk(java):
                    for f in files:
                        if f.endswith(".java"):
                            p = os.path.join(folder, f)
                            self.classes[os.path.relpath(p, java)[:-5].replace(os.sep, ".")] = p
        self.found = {}                               # (class, inner, member) -> the files naming it
        self.helpers = {}                             # (file, method) -> (prefix, which argument)
        self.count = collections.Counter()

    def read(self, path):
        if path not in self.text:
            self.text[path] = Path(path).read_text(encoding="utf-8", errors="replace")
        return self.text[path]

    def stripped(self, path):
        if path not in self.code:
            self.code[path] = blank_comments(self.read(path))
        return self.code[path]

    def blanked(self, path):
        if path not in self.bare:
            self.bare[path] = blank_strings(self.read(path))
        return self.bare[path]

    def name(self, path, cls, inner="", member=None):
        rel = Path(path).relative_to(ROOT).as_posix()
        self.count[rel] += 1
        self.found.setdefault((cls, inner.replace(".", "$"), member), set()).add(rel)

    def dotted(self, path, prefix, tail, member):
        m = re.match(r"((?:[a-z_]\w*\.)*[A-Z]\w*)(.*)", tail)
        self.name(path, prefix + m[1], m[2], member)

    def bodies(self, path):
        """Each method: its name, its parameters' names and where its body lies."""
        if path not in self.methods:
            bare, out = self.blanked(path), []
            for m in METHOD.finditer(bare):
                params = [re.sub(r"<[^<>]*>", "", re.sub(r"<[^<>]*>", "", p)).split() for p in m[2].split(",")]
                out.append((m[1], [p[-1] if p else "" for p in params], m.end() - 1, closing(bare, m.end() - 1)))
            self.methods[path] = out
        return self.methods[path]

    def around(self, path, at):
        inside = [b for b in self.bodies(path) if b[2] < at < b[3]]
        return max(inside, key=lambda b: b[2]) if inside else None

    def calls(self, path, helper, method):
        """Where each call to helper's method starts its arguments, in this file."""
        code = self.stripped(path)
        owner = Path(helper).stem
        pattern = rf"(?<![\w.]){method}\(" if path == helper else rf"\b{owner}\.{method}\("
        if path == helper:
            pattern += rf"|\b{owner}\.{method}\("
        elif re.search(rf"^import static [\w.]+\.{owner}\.(?:\*|{method});", code, re.M):
            pattern += rf"|(?<![\w.]){method}\("
        bare = self.blanked(path)
        for m in re.finditer(pattern, bare):
            if not any(b[0] == method and bare.rfind(method + "(", 0, b[2]) == m.start() for b in self.bodies(path)) or path != helper:
                yield m.end()

    def follow(self, path, at, prefix, word, todo, unread):
        """prefix + word, at this place in the file: word is what the method around it was given, or a loop's own."""
        code = self.stripped(path)
        body = self.around(path, at)
        while body:
            if word in body[1]:
                key = (path, body[0])
                if (key, prefix) not in self.helpers:
                    self.helpers[(key, prefix)] = body[1].index(word)
                    todo.append((path, body[0], prefix, body[1].index(word)))
                return
            loop = [m for m in re.finditer(rf"for \((?:final )?String {word} : (\w+|new String\[\] \{{)", code[body[2]:body[3]])]
            for m in loop:
                if m[1].startswith("new"):
                    opened = body[2] + m.end() - 1
                else:
                    listed = re.search(rf"\b{m[1]}\s*=\s*(?:new String\[\]\s*|(?:java\.util\.)?(?:List|Set)\.of)?([{{(])", code)
                    if not listed:
                        continue
                    opened = listed.start(1)
                ends = closing(self.blanked(path), opened, code[opened], "}" if code[opened] == "{" else ")")
                for lit in LITERAL.finditer(code, opened, ends):
                    self.dotted(path, prefix, lit[1], None)
                return
            outer = [b for b in self.bodies(path) if b[2] < body[2] and b[3] > body[3]]
            body = max(outer, key=lambda b: b[2]) if outer else None
        unread.append((path, code.count("\n", 0, at) + 1, prefix + "..."))

    def gather(self):
        unread, todo = [], []
        ours = [p for p in self.classes.values() if "com.jaymos" in self.read(p) or "Lcom/jaymos" in self.read(p)]
        for path in ours:
            code = self.stripped(path)
            for m in WHOLE.finditer(code):
                member = re.compile(MEMBER).match(code, m.end())
                self.name(path, m[1], m[2], member and member[1])
            for m in TARGET.finditer(code):
                self.name(path, m[1].replace("/", "."), m[2], m[3])
            for m in PREFIX.finditer(code):
                self.follow(path, m.start(), m[1], m[2], todo, unread)
            for c in CONSTANT.finditer(code):
                # (a constant inside a method is that method's; "x = prefix;" with nothing joined is a startsWith, or the like)
                body = self.around(path, c.start())
                lo, hi = (body[2], body[3]) if body else (0, len(code))
                for m in re.compile(rf'\b{c[1]}\s*\+\s*(?:"((?:[a-z_]\w*\.)*[A-Z]\w*(?:\$\w+)*)"|(\w+))').finditer(code, lo, hi):
                    if m[1]:
                        member = re.compile(MEMBER).match(code, m.end())
                        self.dotted(path, c[2], m[1], member and member[1])
                    else:
                        self.follow(path, m.start(), c[2], m[2], todo, unread)
        while todo:
            helper, method, prefix, which = todo.pop()
            owner = Path(helper).stem
            for path in list(self.classes.values()):
                if path != helper and owner + "." + method not in self.read(path) and f".{owner}." + method not in self.read(path):
                    continue
                code, bare = self.stripped(path), self.blanked(path)
                for at in self.calls(path, helper, method):
                    starts = split_args(bare[at:closing(bare, at - 1, "(", ")") + 1])
                    if len(starts) <= which:
                        continue
                    here = at + starts[which]
                    ends = at + starts[which + 1] if len(starts) > which + 1 else closing(bare, at - 1, "(", ")")
                    argument = code[here:ends]
                    literals = LITERAL.match(argument)
                    joined = re.match(r'\s*"((?:[a-z_]\w*\.)*)"\s*\+\s*(\w+)', argument)
                    if literals:
                        member = re.compile(r'\s*,?\s*"(\w+)"').match(code, ends)
                        self.dotted(path, prefix, literals[1], member and member[1])
                    elif joined:
                        self.follow(path, here, prefix + joined[1], joined[2], todo, unread)
                    elif re.fullmatch(r"\s*\w+\s*,?\s*", argument):
                        self.follow(path, here, prefix, argument.strip(" ,\n\t"), todo, unread)
                    else:
                        picked = LITERAL.findall(re.sub(r"\([^()]*\)", " ", argument)) if "?" in argument else []
                        for one in picked:
                            self.dotted(path, prefix, one, None)
                        if not picked:
                            unread.append((path, code.count("\n", 0, here) + 1, prefix + argument.strip()[:60]))
        self.resources()
        return unread

    def resources(self):
        for source in SOURCES:
            for f in sorted((ROOT / source).glob("*/resources/*.mixins.json")):
                data = json.loads(f.read_text(encoding="utf-8"))
                if str(data.get("package", "")).startswith("com.jaymos"):
                    for side in ("mixins", "client", "server"):
                        for m in data.get(side, []):
                            self.dotted(f, data["package"] + ".", m, None)
                if str(data.get("plugin", "")).startswith("com.jaymos"):
                    self.dotted(f, "", data["plugin"], None)
            for f in sorted((ROOT / source).glob("*/resources/fabric.mod.json")):
                for points in json.loads(f.read_text(encoding="utf-8")).get("entrypoints", {}).values():
                    for point in points:
                        point = point["value"] if isinstance(point, dict) else point
                        if point.startswith("com.jaymos"):
                            self.dotted(f, "", *(point.split("::") + [None])[:2])

    def has_member(self, cls, inner, member, seen=()):
        """Whether the class, or one of ours it is made from, declares a method, field, constant or record part so named."""
        if cls not in self.classes or cls in seen:
            return False
        code = self.blanked(self.classes[cls])
        # a declaration: "Type name(", "Type name =", "Type a, name;", a record's part, an enum's constant
        if re.search(rf"[\w>\]]\s+{member}\s*[(=;,)]|,\s*{member}\s*[=;,(]|^\s*{member}\s*[(,;{{]", code, re.M):
            return True
        for above in re.finditer(r"\b(?:extends|implements)\s+([\w., ]+)", code):
            for up in above[1].replace(" ", "").split(","):
                simple = up.rsplit(".", 1)[-1]
                imported = re.search(rf"^import ([\w.]+\.{simple});", code, re.M)
                full = imported[1] if imported else up if "." in up else cls.rsplit(".", 1)[0] + "." + up
                if self.has_member(full, "", member, (*seen, cls)):
                    return True
        return False

    def trouble(self, cls, inner, member):
        if cls not in self.classes:
            return "no such class"
        code = self.blanked(self.classes[cls])
        for part in filter(None, inner.split("$")):
            if not part.isdigit() and not re.search(rf"\b(?:class|interface|enum|record)\s+{part}\b", code):
                return f"no {part} in that class"
        if member and not self.has_member(cls, inner, member):
            return f"no {member} in that class"
        return None


def spelled(cls, inner, member):
    return cls + inner + ("#" + member if member else "")


def main():
    links = Links()
    unread = links.gather()
    known = {}
    if KNOWN.exists():
        for line in KNOWN.read_text(encoding="utf-8").splitlines():
            if line.strip() and not line.startswith("#"):
                known[line.split(" | ")[0].strip()] = line
    dead, lost, moved = {}, set(), {}
    simple = collections.defaultdict(list)
    for c in links.classes:
        simple[c.rsplit(".", 1)[1]].append(c)
    for (cls, inner, member), files in sorted(links.found.items(), key=lambda kv: tuple(map(str, kv[0]))):
        why = links.trouble(cls, inner, member)
        if not why:
            continue
        said = cls if why == "no such class" else spelled(cls, inner, member)
        lost.add(said)
        if said not in known:
            dead.setdefault(said, (why, set()))[1].update(files)
            moved[said] = [c for c in simple[cls.rsplit(".", 1)[1]] if c != cls]
    settled = sorted(set(known) - lost)
    if "--list" in sys.argv:
        for (key, prefix), which in sorted(links.helpers.items()):
            print(f"helper {Path(key[0]).stem}.{key[1]}: argument {which + 1} goes after {prefix}")
        for path, line, what in unread:
            print(f"not followed: {Path(path).relative_to(ROOT).as_posix()}:{line}: {what}")
        for rel, n in links.count.most_common():
            print(f"{n:5} {rel}")
    if dead or settled:
        print("Names that lead nowhere:\n" if dead else "", end="")
        for said, (why, files) in dead.items():
            files = sorted(files)
            print(f" - {said}: {why}. Named in {', '.join(files[:4])}{' and more' if len(files) > 4 else ''}."
                  + (f" Moved to {', '.join(moved[said])}?" if moved[said] else ""))
        if dead:
            print("\nJava doesn't check these, so the feature behind each would stop with nothing said. Point the name at where "
                  "the class is now, or take the call out.")
        for said in settled:
            print(f" - {said} is found again, or no longer named: take its line out of tools/name_links_known.txt.")
        return 1
    print(f"Every class named as text is there ({sum(links.count.values())} names in {len(links.count)} files; "
          f"{len(known)} known to lead nowhere, tools/name_links_known.txt; {len(unread)} not followed).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
