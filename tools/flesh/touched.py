#!/usr/bin/env python3
"""Which census cases a change can affect, so that they can be filmed on the old and the new version and judged by gate.py.

    python tools/flesh/touched.py                          this working tree against where it left origin/master
    python tools/flesh/touched.py --base B --head H        two commits
    options: --cases 400   the budget, in cases (each is filmed twice, once per version)
             --out plan.json   what gate.py and the film rig need;  --tsv census.tsv   what the rig could not play before

A case is taken for one of three reasons, in this order:
  new      a body, move, worn look or held item the old census has not
  changed  one of its files changed: model, clip, look, item, or the class that draws or poses it
  shared   a class changed that many bodies are drawn through; a sample stands for them all
Every touched thing gets one case before any gets a second, over different moves and bodies. The order within that is
fixed by each case's own id, so the same change always picks the same cases, and one more body in the census does not
reshuffle the rest. Whatever is left out is printed and is in the plan.
"""
import argparse
import hashlib
import json
import re
import subprocess
import sys
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
CENSUS = "tools/flesh/census.json"
# Families of moves the film rig has no way to begin (FleshMoves.of), and what it says of them.
UNDRIVEN = {"pose": "a pose class of its own, each begun its own way", "school": "a school's stroke, picked by its swordsman's own string"}
# Code that moves or builds a body, or changes how the game draws one. Particles, bubbles and the like only push poses.
DRAWS = re.compile(r"\b(ModelPart|HumanoidModel|EntityModel|setupAnim|GeoBone|BbModel|GeoModel)\b|@Mixin\([^)]*(LivingEntityRenderer|AvatarRenderer|PlayerRenderer|Model|ModelFeatureRenderer|Layer)\b")
# One file used by more bodies than this is a shared one.
SHARED_FROM = 12
# When shared code changed too, this much of the budget is kept for its sample.
SHARED_PART = 0.25
KINDS = ("bodies", "worn", "held", "moves")
WORD = {"bodies": "body", "worn": "look", "held": "held item", "moves": "move"}


class Repo:
    """Files as they are at one commit, or in the working tree (ref None)."""

    def __init__(self, root, ref=None):
        self.root, self.ref = Path(root), ref

    def git(self, *args, ok=(0,)):
        r = subprocess.run(["git", "-C", str(self.root), "-c", "core.quotepath=off", *args], capture_output=True)
        if r.returncode not in ok:
            raise SystemExit(f"git {' '.join(args[:3])}: {r.stderr.decode('utf-8', 'replace').strip()}")
        return r.stdout.decode("utf-8", "replace")

    def read(self, path):
        if self.ref is None:
            p = self.root / path
            return p.read_text(encoding="utf-8", errors="replace") if p.is_file() else None
        r = subprocess.run(["git", "-C", str(self.root), "show", f"{self.ref}:{path}"], capture_output=True)
        return None if r.returncode else r.stdout.decode("utf-8", "replace")

    def files(self, *where):
        if self.ref is None:
            return self.git("ls-files", "-co", "--exclude-standard", "--", *where).splitlines()
        import fnmatch  # ls-tree knows no globs
        return [f for f in self.git("ls-tree", "-r", "--name-only", self.ref).splitlines() if any(fnmatch.fnmatchcase(f, w) for w in where)]

    def grep(self, pattern, *where):
        """Files that hold this pattern."""
        args = ["grep", "-lE", "--untracked", pattern] if self.ref is None else ["grep", "-lE", pattern, self.ref]
        out = self.git(*args, "--", *where, ok=(0, 1)).splitlines()
        return out if self.ref is None else [x.split(":", 1)[1] for x in out]


def changed_files(root, base, head):
    """{path: "A" added, "M" changed, "D" deleted}. A renamed file is one deleted and one added."""
    repo = Repo(root)
    out = {}
    for line in repo.git("diff", "--name-status", "--no-renames", base, *([head] if head else [])).splitlines():
        how, _, path = line.partition("\t")
        out[path] = how[0] if how[0] in "AD" else "M"
    if not head:
        out.update({p: "A" for p in repo.git("ls-files", "-o", "--exclude-standard").splitlines()})
    return out


def item_name(ns, path):
    return f"{ns}.{path}".replace("/", "-")


def _norm(name):
    return re.sub(r"[^a-z0-9]", "", name.lower())


def clips_of(text):
    """The clips inside a file as {name: content}, and the rest of it. None when it is no clip file."""
    try:
        data = json.loads(text)
    except (TypeError, ValueError):
        return None, None
    got = data.pop("animations", None) if isinstance(data, dict) else None
    if isinstance(got, dict):
        return got, data
    if isinstance(got, list) and all(isinstance(a, dict) and "name" in a for a in got):
        return {a["name"]: a for a in got}, data
    return None, data


class Touched:
    def __init__(self, old, new, files, before, after):
        """old, new: the two censuses, old None when there was none. before, after: Repos of the two versions."""
        self.old, self.new, self.files, self.before, self.after = old, new, files, before, after
        self.things = {}  # (kind, key): ("new" or "changed", why)
        self.shared, self.ignored, self.lost = {}, [], []
        self.cases = {}  # id: (body, worn, held, move, [reasons])
        p = new["reduced_parts"]
        for reason, rows in new["reduced"].items():
            for row in rows.split():
                one = tuple(p[k][int(x)] for k, x in zip("bwhm", row.split(",")))
                self.cases.setdefault("__".join(one), (*one, []))[4].append(reason)
        self.by = {k: defaultdict(list) for k in KINDS}
        for i, one in self.cases.items():
            for k, x in zip(KINDS, one):
                if x != "none":
                    self.by[k][x].append(i)
                    if k == "worn":
                        for o in new["worn"].get(x, {}).get("of", ()):  # two looks at once
                            self.by[k][o].append(i)
        self._index()

    # ---- what belongs to which file
    def _index(self):
        c = self.new
        self.of_path, self.of_class = defaultdict(set), defaultdict(set)
        for key, v in c["bodies"].items():
            if v.get("model_file"):
                self.of_path[v["model_file"]].add(("bodies", key))
            for name in [v.get("drawn_by"), *(v.get("also_drawn_by") or [])]:
                for word in re.findall(r"\b[A-Z]\w+", name or ""):
                    self.of_class[word].add(("bodies", key))
        for key, v in c["worn"].items():
            if "/" in (v.get("source") or ""):
                self.of_path[v["source"]].add(("worn", key))
        for key, v in c["moves"].items():
            path = c["move_files"][v["from"]]
            if "/" in path:
                self.of_path[path].add(("moves", key))
        self.helpers = {p for name, paths in c["pose_classes"].items() if name.startswith(("helper", "mixin", "gives")) for p in paths}
        self.standby = set(c["pose_classes"].get("standby copy", ()))
        self.held = self._held(c)
        # Things that are no weapon: the census takes one of each group for all.
        self.small = self._held({"held": {k: g for k, g in c["held"].items() if not g.get("weapon")}})

    @staticmethod
    def _held(c):
        got = {item_name(ns, x) for g in c["held"].values() for ns, names in g["items"].items() for x in names.split()}
        return got | {item_name(ns, x) for g in c["held"].values() for ns, names in (g.get("vanilla_plus") or {}).items() if isinstance(names, str) for x in names.split()}

    def touch(self, kind, key, how, why):
        if (kind, key) not in self.things or how == "new" and self.things[kind, key][0] != "new":
            self.things[kind, key] = (how, why)

    def find(self):
        if self.old:
            for kind in ("bodies", "worn", "moves"):
                for key in self.new[kind].keys() - self.old[kind].keys():
                    self.touch(kind, key, "new", "new to the census")
                self.lost += sorted(f"{WORD[kind]} {k}" for k in self.old[kind].keys() - self.new[kind].keys())
            was = self._held(self.old)
            for key in self.held - was:
                self.touch("held", key, "new", "new to the census")
            self.lost += sorted(f"held item {k}" for k in was - self.held)
        items = []
        for path, how in sorted(self.files.items()):
            if how == "D":
                # (what it held is in `lost` if the census knew it; what still uses it changed a file of its own)
                continue
            if re.search(r"(^|/)(assets/[^/]+/(items|models/item|textures/item)/|assets/[^/]+/models/held/)", path) and path.endswith((".json", ".png")):
                items.append(path)
            elif not self._file(path, how):
                self.ignored.append(path)
        if items:
            self._items(items)

    def _file(self, path, how):
        name = path.rsplit("/", 1)[-1]
        mine = self.of_path.get(path, set())
        if mine and name.endswith((".json", ".bbmodel")):
            clips, rest = clips_of(self.after.read(path))
            was, rest_was = clips_of(self.before.read(path)) if how == "M" else (None, None)
            if clips is not None and was is not None:
                edited = {_norm(k) for k in clips if clips[k] != was.get(k)}
                moves = {t for t in mine if t[0] == "moves"}
                hit = {t for t in moves if any(_norm(t[1]).endswith(k) for k in edited)}
                if edited and not hit:
                    hit = moves  # clips the census names some other way
                mine = hit | (mine - moves if rest != rest_was else set())
                if not mine and rest != rest_was:
                    mine = moves
        if mine:
            for t in mine:
                self.touch(*t, "changed", path)
            if path in self.helpers:
                self.shared[path] = "a pose class others use"
            return True
        if not name.endswith(".java") or "/gametest/" in path or "/test/" in path:
            return False
        if path in self.standby:
            self.shared[path] = "Kitchen's own copy, drawn in Vanilla+ only"
            return True
        cls = name[:-5]
        if path in self.helpers:
            self.shared[path] = "a pose class others use"
            return True
        drawn = self.of_class.get(cls, set())
        if not drawn and DRAWS.search(self.after.read(path) or ""):
            # A model or helper class: who names it? One step is enough for a renderer and its model.
            users = [u for u in self.after.grep(rf"\b{cls}\b", "*.java") if u != path and "/gametest/" not in u]
            drawn = set().union(*(self.of_path.get(u, set()) | self.of_class.get(u.rsplit("/", 1)[-1][:-5], set()) for u in users))
            if not drawn:
                self.shared[path] = "it draws, and no one body is named with it"
                return True
        if not drawn:
            return False
        if len(drawn) > SHARED_FROM:
            self.shared[path] = f"{len(drawn)} bodies, looks or moves go through it"
            self.through = getattr(self, "through", {})
            self.through[path] = drawn
        else:
            for t in drawn:
                self.touch(*t, "changed", path)
        return True

    def _items(self, paths):
        """Item definitions and models name each other: follow the names up to the items themselves."""
        users = defaultdict(set)
        for f in self.after.files("*assets/*/items/*.json", "*assets/*/models/item/*.json", "*assets/*/models/held/*.json"):
            m = re.search(r"assets/([^/]+)/(items|models)/(.+)\.json$", f)
            if not m:
                continue
            me = ("item" if m[2] == "items" else "model", m[1], m[3])
            for ns, ref in re.findall(r'"(?:([a-z0-9_.-]+):)?((?:item|held|block)/[a-z0-9_./-]+)"', self._text(f)):
                users[ns or "minecraft", ref].add(me)
        for path in paths:
            m = re.search(r"assets/([^/]+)/(items|models|textures)/(.+)\.(json|png)$", path)
            todo = [("item", m[1], m[3])] if m[2] == "items" else [("x", m[1], m[3])]
            seen, hit = set(todo), set()
            while todo:
                kind, ns, ref = todo.pop()
                if kind == "item":
                    hit.add(item_name(ns, ref))
                    continue
                # Older items have no definition: the model's own name is the item's.
                hit.add(item_name(ns, re.sub(r"^item/", "", ref)))
                for u in users[ns, ref] - seen:
                    seen.add(u)
                    todo.append(u)
            hit &= self.held
            for key in hit:
                self.touch("held", key, "changed", path)
            if not hit:
                self.ignored.append(path)

    def _text(self, path):
        if self.after.ref is None:
            return self.after.read(path) or ""
        if not hasattr(self, "_all"):  # one git call for them all instead of one each
            self._all = defaultdict(str)
            for line in self.after.git("grep", "-E", '"([a-z0-9_.-]+:)?(item|held|block)/', self.after.ref, "--", "*assets/*/items/*.json", "*assets/*/models/*.json", ok=(0, 1)).splitlines():
                _ref, _, rest = line.partition(":")
                name, _, text = rest.partition(":")
                self._all[name] += text
        return self._all[path]

    # ---- which cases
    def why_not(self, i, cannot=()):
        """Why the rig can't film this case, or None."""
        b, w, h, m, reasons = self.cases[i]
        if all(r.startswith("Vanilla+") for r in reasons) or m.startswith("vanilla_plus."):
            return "it is drawn in Vanilla+ only, and the rig's census jobs film the four mods together"
        if i in cannot:
            return cannot[i]
        if self.new["moves"].get(m, {}).get("unplayed"):
            return "nothing in the game plays this clip"
        return UNDRIVEN.get(m.split(".")[0])

    def _spread(self, ids):
        """These cases so that any first few differ as much as they can: a move of each family on a body of each shape."""
        groups = defaultdict(list)
        for i in sorted(ids, key=_dice):
            b, _w, _h, m, _r = self.cases[i]
            groups[m.split(".")[0], self.new["bodies"].get(b, {}).get("shape", "")].append(i)
        order = sorted(groups.values(), key=lambda g: _dice(g[0]))
        return [g[n] for n in range(max(map(len, order), default=0)) for g in order if n < len(g)]

    def plan(self, budget, cannot=()):
        picked, direct = {}, defaultdict(list)
        not_filmed = defaultdict(lambda: {"cases": 0, "things": set()})
        nothing, stood_for = [], []
        for (kind, key), (how, why) in self.things.items():
            ids = self.by[kind].get(key, [])
            bad = {i: self.why_not(i, cannot) for i in ids}
            good = [i for i in ids if not bad[i]]
            for i, text in bad.items():
                if text:
                    not_filmed[text]["cases"] += 1
                    not_filmed[text]["things"].add(f"{WORD[kind]} {key}")
            if good:
                direct[how].append(((kind, key), why, self._spread(good)))
            else:
                text = next((t for t in bad.values() if t), "no case of the reduced census has it")
                if kind == "held" and not ids and key in self.small:
                    stood_for.append(f"held item {key}")
                    continue
                nothing.append({"thing": f"{WORD[kind]} {key}", "how": how, "file": why, "why": text, "harmless": text == "nothing in the game plays this clip"})
        pool, names = set(), {}
        for path in sorted(self.shared):
            some = self.cases
            if path in getattr(self, "through", {}):
                some = {i for t in self.through[path] for i in self.by[t[0]].get(t[1], ())}
            elif path in self.standby:
                some = [i for i in self.cases if all(r.startswith("Vanilla+") for r in self.cases[i][4])]
            good = [i for i in some if not self.why_not(i, cannot)]
            if not good:
                nothing.append({"thing": f"shared class {path}", "how": "shared", "file": path, "why": self.why_not(next(iter(some)), cannot) if some else "no case", "harmless": False})
            names[path] = good
            pool.update(good)
        room = budget - (min(len(pool), round(budget * SHARED_PART)) if pool else 0)
        whole = set()
        for how in ("new", "changed"):
            lists = sorted(direct[how], key=lambda x: _dice(x[0][1]))
            whole.update(i for x in lists for i in x[2])
            for n in range(max((len(x[2]) for x in lists), default=0)):
                for (kind, key), why, ids in lists:
                    if n < len(ids) and len(picked) < room:
                        picked.setdefault(ids[n], {"how": how, "why": f"{WORD[kind]} {key}: {why}"})
        if pool:
            turns = {p: self._spread(ids) for p, ids in names.items() if ids}
            n = 0
            while len(picked) < budget and any(n < len(ids) for ids in turns.values()):
                for p, ids in turns.items():
                    if n < len(ids) and len(picked) < budget:
                        picked.setdefault(ids[n], {"how": "shared", "why": p})
                n += 1
        if len(picked) < budget:  # the sample did not need its share
            for how in ("new", "changed"):
                for (kind, key), why, ids in direct[how]:
                    for i in ids:
                        if len(picked) < budget:
                            picked.setdefault(i, {"how": how, "why": f"{WORD[kind]} {key}: {why}"})
        out = []
        for i in sorted(picked):
            out.append({"id": i, **picked[i], "base": self.base_of(i, cannot)})
        left = whole - picked.keys()
        seen = {how: sum(any(i in picked for i in ids) for _t, _w, ids in direct[how]) for how in direct}
        unseen = [f"{WORD[k]} {key}" for how in direct for (k, key), _w, ids in direct[how] if not any(i in picked for i in ids)]
        return {"v": 1, "budget": budget, "cases": out,
                "touched": {how: len(x) for how, x in direct.items()}, "filmed_things": seen, "shared": self.shared,
                "left_out": {"over budget, of touched things": {"cases": len(left), "things without any case": sorted(unseen)},
                             "over budget, of shared classes": {"cases": len(pool - picked.keys()), "of": len(pool)},
                             "cannot be filmed": {k: {"cases": v["cases"], "things": sorted(v["things"])} for k, v in sorted(not_filmed.items())}},
                "unchecked": sorted((x for x in nothing if not x["harmless"]), key=lambda x: x["thing"]),
                "never_played": sorted(x["thing"] for x in nothing if x["harmless"]),
                "stood_for": sorted(stood_for), "gone": self.lost, "ignored": self.ignored}

    def base_of(self, i, cannot=()):
        """The case to film on the old version: the same one, or for a new look or item the same body and move without it."""
        if not self.old:
            return i
        b, w, h, m, _r = self.cases[i]
        if not hasattr(self, "_was"):
            self._was = {"bodies": {*self.old["bodies"]}, "worn": {"none", *self.old["worn"]}, "held": {"none", *self._held(self.old), *self.old["reduced_parts"]["h"]}, "moves": {*self.old["moves"]}}
        was = [x in self._was[k] for k, x in zip(KINDS, (b, w, h, m))]
        if all(was):
            return i
        if not (was[0] and was[3]):
            return None
        like = [j for j in self.by["bodies"][b] if self.cases[j][3] == m and self.cases[j][1] in (w if was[1] else "none", "none")
                and self.cases[j][2] in (h if was[2] else "none", "none") and j != i and not self.why_not(j, cannot)]
        return min(like, key=lambda j: ((self.cases[j][1] != w) + (self.cases[j][2] != h), _dice(j))) if like else None


def _dice(text):
    return hashlib.sha256(text.encode()).hexdigest()


def say(plan):
    """The plan in words."""
    n = Counter(c["how"] for c in plan["cases"])
    stand = sum(c["base"] not in (c["id"], None) for c in plan["cases"])
    alone = sum(c["base"] is None for c in plan["cases"])
    lines = [f"{len(plan['cases'])} cases to film (budget {plan['budget']}): {n['new']} for new things, {n['changed']} for changed ones, {n['shared']} as a sample of shared code."]
    if stand or alone:
        lines.append(f"{stand} are held against the same body and move without the new thing, {alone} have nothing older to be held against: any fault stops those.")
    for how in ("new", "changed"):
        if plan["touched"].get(how):
            lines.append(f"{how.capitalize()}: {plan['touched'][how]} things, {plan['filmed_things'][how]} of them in at least one case.")
    for p, why in plan["shared"].items():
        lines.append(f"Shared: {p} ({why})")
    lines += ["", "LEFT OUT"]
    a, b = plan["left_out"]["over budget, of touched things"], plan["left_out"]["over budget, of shared classes"]
    if a["cases"]:
        lines.append(f"  {a['cases']} more cases of touched things, over the budget")
        if a["things without any case"]:
            lines.append(f"  {len(a['things without any case'])} touched things have no case at all: " + _some(a["things without any case"]))
    if b["cases"]:
        lines.append(f"  {b['cases']} of {b['of']} cases that go through the shared code")
    for why, v in plan["left_out"]["cannot be filmed"].items():
        lines.append(f"  {v['cases']} cases of {len(v['things'])} touched things: {why}")
    if plan["never_played"]:
        lines.append(f"  {len(plan['never_played'])} touched clips that nothing plays")
    if plan["stood_for"]:
        lines.append(f"  {len(plan['stood_for'])} held things that are no weapons (the census holds one of each group for all): " + _some(plan["stood_for"], 4))
    if plan["gone"]:
        lines.append(f"  {len(plan['gone'])} things that are gone now: " + _some(plan["gone"]))
    if plan["ignored"]:
        lines.append(f"  {len(plan['ignored'])} changed files that draw no body, as far as the source tells: " + _some(plan["ignored"], 6))
    if lines[-1] == "LEFT OUT":
        lines.append("  nothing")
    if plan["unchecked"]:
        lines += ["", f"NOT CHECKED: {len(plan['unchecked'])} touched things can't be filmed at all. Look at them by hand."]
        lines += [f"  {x['thing']}: {x['why']}" for x in plan["unchecked"][:30]]
        if len(plan["unchecked"]) > 30:
            lines.append(f"  and {len(plan['unchecked']) - 30} more, see the plan")
    return "\n".join(lines)


def _some(names, n=8):
    return ", ".join(names[:n]) + (f" and {len(names) - n} more" if len(names) > n else "")


def read_tsv(paths):
    """{case: why} of the cases the rig could not play in an earlier run."""
    out = {}
    for p in paths:
        for line in Path(p).read_text(encoding="utf-8").splitlines():
            i, how, *_ = line.split("\t")
            if how not in ("played", "still") and not how.startswith("failed"):
                out[i] = f"the rig can't play it: {how}"
    return out


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--base", default="origin/master", help="the version to merge into; the merge base with it is compared")
    ap.add_argument("--head", help="a commit; default: the working tree")
    ap.add_argument("--root", default=str(ROOT))
    ap.add_argument("--cases", type=int, default=400, help="budget, in cases")
    ap.add_argument("--census", help="the census of the new version; default: made now for the working tree, the committed one for a commit")
    ap.add_argument("--old-census", help="the census of the old version; default: the one committed there")
    ap.add_argument("--tsv", nargs="*", default=[], help="census.tsv files of earlier runs: what they could not play is not asked for again")
    ap.add_argument("--ref", help="branch or commit where the film rig finds census.json; default: --head")
    ap.add_argument("--out")
    a = ap.parse_args(argv)
    if a.cases < 1:
        ap.error("--cases must be 1 or more")
    repo = Repo(a.root)
    base = repo.git("merge-base", a.base, a.head or "HEAD").strip()
    before, after = Repo(a.root, base), Repo(a.root, a.head)
    warn = []
    if a.census:
        new = json.loads(Path(a.census).read_text(encoding="utf-8"))
    else:
        text = after.read(CENSUS)
        if not a.head and Path(a.root).resolve() == ROOT:
            sys.path.insert(0, str(HERE))
            try:
                import census
                fresh = census.Census().run()
                if fresh != text:
                    warn.append("census.json is out of date; a fresh one was used. The film rig reads the committed one, so commit it first.")
                text = fresh
            except Exception as e:  # noqa: BLE001 - whatever ails it, the committed census still serves
                warn.append(f"no fresh census could be made ({type(e).__name__}: {e}): things added since the committed one are not seen")
        else:
            warn.append("the committed census was taken as it is: run census.py --check on that version")
        if text is None:
            raise SystemExit("no census.json in the new version")
        new = json.loads(text)
    was = Path(a.old_census).read_text(encoding="utf-8") if a.old_census else before.read(CENSUS)
    if was is None:
        warn.append("the old version has no census, so what is new can't be told from what changed: new things count as changed, by their files")
    t = Touched(json.loads(was) if was else None, new, changed_files(a.root, base, a.head), before, after)
    t.find()
    plan = t.plan(a.cases, read_tsv(a.tsv))
    plan.update(merge_base=base, head=repo.git("rev-parse", a.head).strip() if a.head else "working tree", warnings=warn)
    ids = sorted({c["id"] for c in plan["cases"]} | {c["base"] for c in plan["cases"] if c["base"]})
    # As film-request.json has it ("old", "new", "census"). Both sides get the same list; what the old one lacks is not played.
    plan["request"] = {"old": base, "new": plan["head"] if a.head else None, "cases": [], "census": {"ref": a.ref or (plan["head"] if a.head else None), "ids": ids, "jobs": 4, "sides": ["old", "new"]}}
    print(say(plan))
    for w in warn:
        print(f"WARNING: {w}")
    if a.out:
        Path(a.out).write_text(json.dumps(plan, indent=1), encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
