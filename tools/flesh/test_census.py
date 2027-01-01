#!/usr/bin/env python3
"""Is the census whole? Counts again by plainer means than census.py and fails when something registered is missing.

    python tools/flesh/test_census.py
"""
import copy
import json
import re
import sys
import unittest
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import census  # noqa: E402

ROOT = census.ROOT
NS = {"jaymospowers", "jaymoskingdoms", "jaymoskitchen", "graveyard", "tconstruct"}


def walk():
    """Every file of the four mods, found without census.py's index."""
    for at in census.MODS.values():
        for side in ("main", "client"):
            yield from (p for p in (ROOT / at / "src" / side).rglob("*") if p.suffix in (".java", ".json", ".bbmodel"))


FILES = [(p.relative_to(ROOT).as_posix(), p) for p in walk()]
with ThreadPoolExecutor(48) as pool:
    JAVA = dict(zip([f for f, _ in FILES if f.endswith(".java")], pool.map(lambda x: x[1].read_text(encoding="utf-8", errors="replace"), [x for x in FILES if x[0].endswith(".java")])))


def missing_files(data):
    """Animation files of every kind the census doesn't name."""
    named = set(data["move_files"]) | {f for v in data["files"].values() for f in v}
    want = [f for f, _ in FILES if re.search(r"\.animation(\.\w+)?\.json$|/player_animations/.*\.json$|/fight/clips/.*\.json$|/jaymos_flintlocks/.*/animations/.*\.json$", f)]
    want += [f for f, p in FILES if "/bbmodels/" in f and f.endswith(".json") and json.loads(p.read_text(encoding="utf-8-sig")).get("anims")]
    return sorted(set(want) - named), len(set(want))


def missing_entities(data):
    """Entity ids written out in source, or with a spawn egg or a name, that are neither a body nor in the unknown list."""
    have = {b["id"] for b in data["bodies"].values()}
    told = {u["what"] for u in data["unknown"]}
    told |= {f"{w.split(': ')[0]}:{n}" for w in told if ": " in w for n in w.split(": ", 1)[1].split(", ")}
    want = {}
    for f, p in FILES:
        m = re.search(r"/assets/(\w+)/items/(\w+)_spawn_egg\.json$", f)
        if m and m.group(1) in NS:
            want[f"{m.group(1)}:{m.group(2)}"] = f
        if f.endswith(".java") and "/pw/" not in f:
            t = JAVA[f]
            if "EntityType.Builder" in t:
                t = re.sub(r"//[^\n]*|/\*.*?\*/", " ", t, flags=re.S)
                ids = re.findall(r'(?<!TagKey\.create\(Registries\.)\bENTITY_TYPE\s*,\s*[\w.]+\(\s*"([a-z0-9_]+)"\s*\)', t) + re.findall(r'\w+\(\s*"([a-z0-9_]+)"\s*,\s*(?:\(\)\s*->\s*)?EntityType\.Builder', t)
                want.update({"?:" + i: f for i in ids})
    paths = {i.split(":")[1] for i in have}
    return sorted(f"{i} ({f})" for i, f in want.items() if i not in have and not (i[0] == "?" and i[2:] in paths) and i not in told), len(want)


def sites(pattern, skip=()):
    n = 0
    for f, t in JAVA.items():
        if "EntityType" in t and not any(s in f for s in skip):
            n += len(re.findall(pattern, census.strip(t)))
    return n


class Whole(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.text = census.OUT.read_text(encoding="utf-8")
        cls.data = json.loads(cls.text)
        cls.cases = list(census.case_ids(cls.data))

    def test_up_to_date_and_the_same_twice(self):
        self.assertEqual(census.Census().run(), self.text, "census.json is not what the source gives: run census.py")

    def test_every_animation_file(self):
        gone, n = missing_files(self.data)
        self.assertGreater(n, 1900)
        self.assertEqual(gone, [])

    def test_every_entity(self):
        gone, n = missing_entities(self.data)
        self.assertGreater(n, 400)
        self.assertEqual(gone, [])

    def test_every_place_that_builds_a_type(self):
        self.assertEqual(sites(r"EntityType\s*\.\s*Builder\s*\.\s*(?:<[^;{]*?>\s*)?(?:of|createNothing)\s*\("), self.data["counts"]["places that build an entity type"])

    def test_drawn_or_said_not_to_be(self):
        told = {u["what"] for u in self.data["unknown"]}
        told |= {f"{w.split(': ')[0]}:{x}" for w in told if ": " in w for x in w.split(": ", 1)[1].split(", ")}
        bad = [k for k, b in self.data["bodies"].items() if b["model"] == "unknown" and b["id"] not in told]
        self.assertEqual(bad, [])

    def test_it_would_notice(self):
        """Take one body and one file out: both must be missed."""
        d = copy.deepcopy(self.data)
        body = next(k for k, b in d["bodies"].items() if b["id"] == "jaymoskingdoms:troll")
        del d["bodies"][body]
        f = next(f for f in d["files"]["GeckoLib animation files"] if "/entity/" in f)
        d["move_files"] = [x for x in d["move_files"] if x != f]
        d["files"] = {k: [x for x in v if x != f] for k, v in d["files"].items()}
        self.assertTrue(any("troll" in x for x in missing_entities(d)[0]))
        self.assertEqual(missing_files(d)[0], [f])

    def test_ids(self):
        ids = [c[0] for c in self.cases]
        self.assertEqual(len(ids), len(set(ids)))
        self.assertEqual(len(ids), self.data["counts"]["reduced set"])
        self.assertEqual([i for i in ids if not re.fullmatch(r"[a-z0-9_.\-]+", i) or i.count("__") != 3], [])

    def test_reduced_set_covers(self):
        d = self.data
        b, w, h, m = ({c[i] for c in self.cases} for i in (1, 2, 3, 4))
        self.assertEqual([k for k, x in d["bodies"].items() if x["living"] and x["model"] != "nothing drawn" and k not in b], [])
        unworn = {u["what"] for u in d["unknown"]}
        self.assertEqual([k for k in d["worn"] if k not in w and k not in unworn], [])
        items = lambda g: {census.part(f"{ns}.{i}") for ns, v in g["items"].items() for i in v.split()}
        self.assertEqual([i for g in d["held"].values() if g["weapon"] for i in items(g) if i not in h], [])
        self.assertEqual([k for k, g in d["held"].items() if not items(g) & h], [])
        self.assertEqual([k for k, x in d["moves"].items() if x["bodies"] and k not in m and not any(x.get(y) for y in ("thing", "effect", "alias_of", "unplayed"))], [])

    def test_cases_can_happen(self):
        d, bad = self.data, []
        who = {k: set(v) for k, v in d["who"].items()}
        pose = {census.part(f"{ns}.{i}"): g["pose"] for g in d["held"].values() for ns, v in g["items"].items() for i in v.split()}
        for i, b, w, h, m, _ in self.cases:
            mv, bd = d["moves"][m], d["bodies"][b]
            ok = b in (mv["bodies"] if isinstance(mv["bodies"], list) else who[mv["bodies"]])
            ok &= h == "none" and mv["needs"] in ("any", "empty") or h != "none" and bool(bd.get("holds")) and (mv["needs"] == "any" or pose.get(h) in mv["needs"].split("+"))
            ok &= (bd["living"] and bd["model"] != "nothing drawn") or bool(census.CORPSE.search(b))
            fits = d["worn"][w]["fits"] if w != "none" else None
            ok &= fits is None or fits in (b, bd.get("build_of")) or b in who.get(fits, ())
            if not ok:
                bad.append(i)
        self.assertEqual(bad, [])

    def test_risky_pairs(self):
        d = self.data
        sneaking = {c[3] for c in self.cases if re.search("crouch|sneak", c[4])}
        long_ones = {census.part(f"{ns}.{i}") for g in d["held"].values() if g["weapon"] and g["size"] in ("long", "very_long") for ns, v in g["items"].items() for i in v.split()}
        self.assertGreater(len(long_ones), 100)
        self.assertEqual(long_ones - sneaking, set())
        raised = {c[2] for c in self.cases if c[5] == "wide piece, arms raised"}
        on_player = {k for k, x in d["worn"].items() if x.get("wide") and x["fits"] in ("armour", "player")}
        self.assertEqual(on_player - raised, set())

    def test_tricks_only_on_those_that_do_them(self):
        """Dog tricks on wolves, pet poses on wolves and cats."""
        bad = [c[0] for c in self.cases if ".dog_tricks." in c[4] and not re.search("wolf|hound|dog", c[1]) or ".pet_poses." in c[4] and not re.search("wolf|hound|dog|cat", c[1])]
        self.assertEqual(bad, [])

    def test_townsfolk_and_shore_beasts(self):
        b = self.data["bodies"]
        shore = {k for k, x in b.items() if x.get("drawn_by") == "ShoreBeastRenderer"}
        folk = {k for k in b if k.startswith("mca.")}
        self.assertEqual(len(shore), 18)
        self.assertTrue({f"mca.{s}{z}villager{a}" for s in ("male_", "female_") for z in ("", "zombie_") for a in ("", ".baby", ".toddler", ".child", ".teen")} <= folk)
        done = {(c[1], c[4]) for c in self.cases}
        others = {k for k, x in b.items() if x.get("other_mod")}
        self.assertGreater(len(others), 100)
        self.assertEqual([(k, n) for k in sorted(shore | folk | others) for n in census.WHOLE_LIFE if not b[k]["living"] or (k, n) not in done], [])

    def test_copies_and_clips(self):
        """A second copy points at a first one with the same content; every other clip is played or says why not."""
        m, files = self.data["moves"], self.data["move_files"]
        same = lambda k: re.sub(r"\s+", "", (ROOT / files[m[k]["from"]]).read_text(encoding="utf-8-sig"))
        copies = [k for k, x in m.items() if x.get("alias_of")]
        self.assertGreater(len(copies), 0)
        self.assertEqual([k for k in copies if m[m[k]["alias_of"]].get("alias_of") or same(k) != same(m[k]["alias_of"])], [])
        self.assertEqual([k for k, x in m.items() if k.startswith("clip.") and sum(bool(x.get(y)) for y in ("alias_of", "played", "unplayed")) != 1], [])
        # by plainer means: a clip said to have no player is written out in no class that plays clips
        here = {k: x for k, x in m.items() if not k.startswith(census.ALONE)}
        text = "\n".join(t for f, t in JAVA.items() if "/pw/" not in f and census.PLAYS.search(t) and not f.endswith("/MobCombat.java") and not f.endswith("/NpcStances.java"))
        self.assertEqual([k for k, x in here.items() if x.get("unplayed") and re.search(r'[":]' + re.escape(k.split(".", 2)[-1]) + '"', text)], [])

    def test_set_ups(self):
        """Every move, body, look and item says where it can be; Vanilla+ has cases of its own, on what is there without Powers and Kingdoms."""
        d, alone = self.data, census.ALONE
        for part in ("moves", "bodies", "worn", "held"):
            self.assertEqual({x["in"] for x in d[part].values()} - {"powers", "vanilla_plus", "both", "none"}, set(), part)
        there = {k: x for k, x in d["moves"].items() if k.startswith(alone)}
        self.assertEqual([k for k, x in there.items() if (x["in"] == "none") != bool(x.get("unplayed")) or x["in"] not in ("none", "vanilla_plus")], [])
        self.assertEqual([k for k, x in d["moves"].items() if x["in"] == "vanilla_plus" and k not in there], [])
        self.assertEqual([k for k, x in d["moves"].items() if x.get("vanilla_plus") and there[x["vanilla_plus"]]["in"] != "vanilla_plus"], [])
        mine = [c for c in self.cases if c[4].startswith(alone)]
        self.assertEqual(len(mine), d["counts"]["reduced set of Vanilla+"])
        self.assertEqual({k for k, x in there.items() if x["in"] == "vanilla_plus" and x["bodies"] and not x.get("thing") and not x.get("effect")} - {c[4] for c in mine}, set())
        items = {census.part(f"{ns}.{i}") for g in d["held"].values() for ns in ("minecraft", "jaymoskitchen") for i in g["items"].get(ns, "").split()}
        bad = [c[0] for c in mine if not re.match(r"minecraft\.|jaymoskitchen\.|player\.(wide|slim)$", c[1]) or c[3] != "none" and c[3] not in items or c[2] != "none" and d["worn"][c[2]]["in"] != "both" or there[c[4]].get("unplayed") and not there[c[4]].get("not_a_move")]
        self.assertEqual(bad, [])
        self.assertEqual([c[0] for c in self.cases if not c[4].startswith(alone) and d["bodies"][c[1]]["in"] == "vanilla_plus"], [])
        self.assertEqual([k for k, b in d["bodies"].items() if b["in"] in ("both", "vanilla_plus") and not re.match(r"minecraft\.|jaymoskitchen\.|player\.(wide|slim)$", k)], [])

    def test_kitchens_own_fight(self):
        """By plainer means: each of Kitchen's clips is played or says why not, and the ones its code writes out are played."""
        m = {k[len(census.ALONE + "clip.jaymoskitchen."):]: x for k, x in self.data["moves"].items() if k.startswith(census.ALONE + "clip.jaymoskitchen.")}
        on_disk = {f.split("/player_animations/")[1][:-5] for f, _ in FILES if f.startswith("kitchen/") and "/player_animations/" in f and f.endswith(".json")}
        self.assertEqual(on_disk - {k.replace("legends_core-", "legends_core/") for k in m}, set())
        self.assertEqual([k for k, x in m.items() if bool(x.get("played")) == bool(x.get("unplayed"))], [])
        text = "\n".join(re.sub(r"//[^\n]*|/\*.*?\*/", " ", t, flags=re.S) for f, t in JAVA.items() if f.startswith("kitchen/") and "/pw/" in f)
        written = {k for k in m if re.search(r'[":]' + re.escape(k) + '"', text)}
        self.assertGreater(len(written), 15)
        self.assertEqual({k: m[k]["unplayed"] for k in written if m[k].get("unplayed") and "nothing vanilla or Kitchen has" not in m[k]["unplayed"]}, {})
        for k in ("fiery_sword_attack_1", "fiery_dual_base_guard", "fiery_sword_shield_base_guard", "fiery_greatsword_slam_attack_0", "string_jab", "launcher_fist"):
            self.assertTrue(m[k].get("played"), k)
        for k in ("fiery_sword_slam_attack_0", "fiery_claw_base_guard", "fiery_sword_shield_base_guard_high", "fiery_roll"):
            self.assertTrue(m[k].get("unplayed"), k)

    def test_two_looks(self):
        d = self.data
        two = {k: w for k, w in d["worn"].items() if w.get("of")}
        self.assertEqual({w["kind"] for w in two.values()}, {"hair under headgear", "costume under metal", "backpack over clothes"})
        self.assertEqual([k for k, w in two.items() if any(x != "hair" and x not in d["worn"] for x in w["of"])], [])

    def test_ids_last(self):
        """A rerun keeps every case dealt before, and brings back what is missing: here one beast's cases, and one look's."""
        c = census.Census()
        gone = {x[0] for x in c.dealt if "jaymoskingdoms.troll" in x[1] or x[2] == "back.backpack"}
        self.assertTrue(gone)
        c.dealt = [x for x in c.dealt if x[0] not in gone]
        ids = {x[0]: x for x in census.case_ids(json.loads(c.run()))}
        self.assertEqual({x[0] for x in self.cases} - gone - set(ids), set())
        self.assertTrue(any(x[1] == "jaymoskingdoms.troll" for x in ids.values()) and any(x[2] == "back.backpack" for x in ids.values()))

    def test_things_fought_with(self):
        """What is no weapon by kind but is thrown, thrust or struck with has its own cases, in use."""
        arms = {i: how for g in self.data["held"].values() for i, how in g.get("fought_with", {}).items()}
        for i, how in {"jaymoskingdoms:harpoon": "thrown thrust", "minecraft:trident": "thrown thrust", "minecraft:snowball": "thrown", "jaymospowers:twin_batons": "struck", "jaymospowers:stone_rock": "flung"}.items():
            self.assertEqual(arms.get(i), how, i)
        self.assertEqual({i for i in arms if "_block" in i or i == "minecraft:apple"}, set())
        done = {(c[3], c[4]) for c in self.cases}
        want = {"thrown": "state.using_item", "thrust": "state.using_item", "struck": "state.swinging", "flung": "state.swinging"}
        self.assertEqual([(i, w) for i, how in arms.items() for w in how.split() if (census.part(i.replace(":", ".")), want[w]) not in done], [])
        # by plainer means: every item class that is drawn back like a trident has its item in a case
        for f, t in JAVA.items():
            if re.search(r"ItemUseAnimation\.(TRIDENT|SPEAR)", t) and (m := re.search(r"class (\w+) extends Item\b", t)) and "/pw/" not in f and "item(\"" in t:
                self.assertTrue(any(i.split(":")[1] in t for i in arms), f)

    def test_numbers_are_no_moves(self):
        """A count of ticks or a label is not a move: marked, unplayed, and nothing is checked by such a case alone."""
        d = self.data
        m = {k.removeprefix(census.ALONE): x for k, x in d["moves"].items()}
        text = next(t for f, t in JAVA.items() if f.endswith("/GetUp.java"))
        ticks = {"getup." + c.lower() for c in re.findall(r"\b([A-Z_]+(?:_TICKS|_LANDS|_WAIT))\s*=", text)}
        self.assertGreater(len(ticks & set(m)), 7)
        self.assertEqual([k for k in ticks & set(m) if not m[k].get("not_a_move")], [])
        self.assertEqual([k for k, x in d["moves"].items() if x.get("not_a_move") and (not x.get("unplayed") or x["in"] != "none")], [])
        self.assertEqual([k for k in ("plain", "stand", "guard", "low", "mid", "spring") if m["getup." + k].get("unplayed")], [])
        real = [c for c in self.cases if not d["moves"][c[4]].get("not_a_move")]
        for i in (1, 2, 3):
            self.assertEqual({c[i] for c in self.cases} - {c[i] for c in real}, set())

    def test_quick_look(self):
        """The quick look finds nothing now, and names what is new or gone."""
        files = census.tree()
        now = census.facts(files, census.read_all)
        self.assertEqual(census.quick(self.data, now), [])
        gone = next(f for f in files if f.endswith("/items/harpoon.json"))
        clip = next(f for f in files if "/player_animations/" in f)
        mob = "kingdoms/src/main/java/com/jaymoskingdoms/Newcomer.java"
        new = {mob: b'class Newcomer { static final Object T = make("newcomer", EntityType.Builder.of(Newcomer::new, MobCategory.MONSTER)); }', "src/main/resources/assets/jaymospowers/items/new_sword.json": b"{}"}
        real = lambda fs: [new[f] if f in new else b for f, b in zip(fs, census.read_all([f if f not in new else clip for f in fs]))]
        found = {k: (a, b) for k, a, b, _ in census.quick(self.data, census.facts(sorted({*files, *new} - {gone, clip}), real))}
        self.assertEqual(found, {"animation file": ([], [clip]), "entity type": (["newcomer (Newcomer)"], []), "item": (["jaymospowers:new_sword"], ["jaymoskingdoms:harpoon"])})

    def test_size(self):
        self.assertLess(len(self.text.encode("utf-8")), 3_000_000)


if __name__ == "__main__":
    unittest.main()
