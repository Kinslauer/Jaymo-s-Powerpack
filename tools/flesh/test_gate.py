"""Tests of touched.py and gate.py on made-up films and a made-up repo. Run: python -B tools/flesh/test_gate.py"""

import io
import json
import subprocess
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import gate  # noqa: E402
import measure as ms  # noqa: E402
import touched  # noqa: E402
from test_measure import Film, ramp  # noqa: E402

CASE = "player.nano.human__none__none__clip.jaymospowers.wave"
NEW = "player.nano.human__bb.spiky_hat__none__clip.jaymospowers.wave"
into = lambda px, hold=8: lambda f: {"right_arm": {"t": (ramp(px, f, hold=hold), 0, 0)}}


class Gate(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.n = 0

    def films(self, commit, *films, tsv=()):
        self.n += 1
        d = Path(self.dir.name) / f"{self.n}"
        d.mkdir()
        for film in films:
            lines = list(film.lines())
            lines[0]["commit"] = commit
            film.lines = lambda lines=lines: iter(lines)
            film.write(d)
        if tsv:
            (d / "census.tsv").write_text("".join(f"{i}\t{how}\t1.0\t40\t0.5\t\n" for i, how in tsv), encoding="utf-8")
        return str(d)

    def run_gate(self, base, head, plan=None, *more):
        args = ["--base", *([base] if isinstance(base, str) else base), "--head", *([head] if isinstance(head, str) else head), "--jobs", "1", *more]
        if plan is not None:
            p = Path(self.dir.name) / "plan.json"
            p.write_text(json.dumps({"v": 1, **plan}), encoding="utf-8")
            args += ["--plan", str(p)]
        out = io.StringIO()
        with redirect_stdout(out), redirect_stderr(out):
            code = gate.main(args)
        return code, out.getvalue()

    def test_planted_clip_is_stopped(self):
        code, text = self.run_gate(self.films("old", Film(name=CASE)), self.films("new", Film(name=CASE, pose=into(3))))
        self.assertEqual(code, 1, text)
        for word in ("player.nano.human", "move clip.jaymospowers.wave", "the right arm goes", "px into the body", "worst in frame", "not there before"):
            self.assertIn(word, text)
        depth = float(text.split(" goes ")[1].split(" px")[0])
        self.assertTrue(1.5 < depth <= 3.1, text)

    def test_unchanged_passes_clean_or_not(self):
        for pose in (lambda f: {}, into(3)):
            code, text = self.run_gate(self.films("old", Film(name=CASE, pose=pose)), self.films("new", Film(name=CASE, pose=pose)))
            self.assertEqual(code, 0, text)
            self.assertIn("PASSED: 1 of 1", text)

    def test_margin(self):
        old = self.films("old", Film(name=CASE, pose=into(2.5)))
        self.assertEqual(self.run_gate(old, self.films("new", Film(name=CASE, pose=into(2.8))))[0], 0)  # noise
        code, text = self.run_gate(old, self.films("new", Film(name=CASE, pose=into(3.4))))
        self.assertEqual(code, 1, text)
        self.assertIn("(2.5 before)", text)
        # new, and only just over the limit: said, not stopped
        code, text = self.run_gate(self.films("old", Film(name=CASE)), self.films("new", Film(name=CASE, pose=into(0.9))))
        self.assertEqual((code, "Worth a look" in text), (0, True), text)
        self.assertEqual(self.run_gate(old, self.films("new", Film(name=CASE)))[0], 0)  # mended

    def test_every_kind_of_fault_can_stop(self):
        up = lambda f: {b: {"t": (0, ramp(8, f), 0)} for b in ("head", "body", "right_arm", "left_arm", "right_leg", "left_leg")}
        sink = lambda f: {"right_leg": {"t": (0, -ramp(3, f), 0)}}
        snap = lambda f: {"left_arm": {"r": (-80 if f >= 20 else 0, 0, 0)}}
        for kind, film, old in (("hang", Film(name=CASE, pose=up, on_ground=lambda f: True), Film(name=CASE)), ("ground", Film(name=CASE, pose=sink), Film(name=CASE)), ("jump_turn", Film(name=CASE, pose=snap), Film(name=CASE)),
                                ("undrawn", Film(name=CASE, drop=lambda f, b: b == "left_arm" and 10 < f < 20), Film(name=CASE)),
                                ("shove", Film(name="a_shove", move="shove", frames=120, state=lambda f: "standing" if f < 10 else "limp"), Film(name="a_shove", move="shove", frames=120))):
            out = Path(self.dir.name) / "out.json"
            code, text = self.run_gate(self.films("old", old), self.films("new", film), None, "--out", str(out))
            self.assertEqual(code, 1, (kind, text))
            self.assertIn(kind, {b["kind"] for b in json.loads(out.read_text())["stops"]}, text)

    def test_missing_film_is_no_pass(self):
        plan = {"cases": [{"id": CASE, "base": CASE}, {"id": CASE + "2", "base": CASE + "2"}]}
        both, one = [Film(name=CASE), Film(name=CASE + "2")], [Film(name=CASE)]
        self.assertEqual(self.run_gate(self.films("old", *both), self.films("new", *both), plan)[0], 0)
        for old, new, side in ((both, one, "new"), (one, both, "old")):
            code, text = self.run_gate(self.films("old", *old), self.films("new", *new), plan)
            self.assertEqual(code, 1)
            self.assertIn(f"{CASE}2: no film of the {side} version", text)
        self.assertEqual(self.run_gate(self.films("old", *both), self.films("new", *one))[0], 1)  # without a plan too
        empty = self.films("new")
        self.assertEqual(self.run_gate(self.films("old", *both), empty, plan)[0], 1)
        self.assertEqual(self.run_gate(empty, empty)[0], 1)
        self.assertEqual(self.run_gate(str(Path(self.dir.name) / "nowhere"), empty)[0], 2)

    def test_what_the_rig_cannot_play(self):
        plan = {"cases": [{"id": CASE, "base": CASE}]}
        sides = lambda a, b: (self.films("old", tsv=[(CASE, a)]), self.films("new", tsv=[(CASE, b)]))
        code, text = self.run_gate(*sides("no clip", "no clip"), plan)
        self.assertEqual((code, "NOT ENOUGH WAS CHECKED" in text, "NOT CHECKED" in text), (3, True, True), text)
        for a, b in (("no clip", "something else"), ("failed: x", "failed: x")):  # not the same, or a crash
            self.assertEqual(self.run_gate(*sides(a, b), plan)[0], 1)

    def test_how_much_was_checked(self):
        names = [CASE + str(i) for i in range(8)]
        def go(unplayed, new=(), unchecked=()):
            sides = [self.films(c, *(Film(name=n) for n in names if n not in unplayed), tsv=[(n, "no clip") for n in unplayed]) for c in ("old", "new")]
            return self.run_gate(*sides, {"cases": [{"id": n, "base": n, "how": "new" if n in new else "changed"} for n in names], "unchecked": list(unchecked)})
        code, text = go(names[:2])  # a quarter is still enough
        self.assertEqual((code, text.splitlines()[0]), (0, "PASSED, but 2 of 8 cases were not checked."), text)
        code, text = go(names[:3])
        self.assertEqual((code, text.splitlines()[0]), (3, "NOT ENOUGH WAS CHECKED, so this is no pass: 3 of 8 cases were not checked, more than a quarter."), text)
        code, text = go(names[:1], new=names[:1])
        self.assertEqual((code, "nothing that is new in this change was checked" in text.splitlines()[0]), (3, True), text)
        self.assertEqual(go(names[:1], new=names[:2])[0], 0)
        pose = {"thing": "move pose.x", "how": "new", "why": "no way"}
        self.assertEqual(go((), unchecked=[pose])[0], 3)
        code, text = go((), unchecked=[{**pose, "how": "changed"}])
        self.assertEqual((code, "1 touched thing can't be filmed at all" in text.splitlines()[0]), (0, True), text)
        empty = self.films("new")
        self.assertEqual(self.run_gate(empty, empty, {"cases": [], "unchecked": [{**pose, "how": "changed"}]})[0], 3)
        self.assertEqual(self.run_gate(empty, empty, {"cases": [], "unchecked": []})[0], 0)

    def test_geckolib_is_only_listed(self):
        def film(pose):
            f = Film(name=CASE, pose=pose)
            lines = list(f.lines())
            for line in lines[1:]:
                for c in line["cubes"]:
                    c["p"] = c["p"].replace("root/", "geo/")
            f.lines = lambda: iter(lines)
            return f
        d = self.films("old", film(lambda f: {})), self.films("new", film(into(3)))
        code, text = self.run_gate(*d)
        self.assertEqual((code, "LOOK AT THIS" in text, "the right arm goes" in text), (0, True, True), text)
        self.assertEqual(self.run_gate(*d, None, "--stop-geckolib")[0], 1)

    def test_films_that_prove_nothing(self):
        plan = {"cases": [{"id": CASE, "base": CASE}]}
        still = [self.films(c, Film(name=CASE), tsv=[(CASE, how)]) for c, how in (("old", "played"), ("new", "still"))]
        self.assertIn("nothing of the body moved", self.run_gate(*still, plan)[1])
        same = self.films("same", Film(name=CASE))
        code, text = self.run_gate(same, same, plan)
        self.assertEqual((code, "same commit" in text), (1, True))
        broken = self.films("new", Film(name=CASE))
        f = next(Path(broken).glob("*.gz"))
        f.write_bytes(f.read_bytes()[:400])
        self.assertEqual(self.run_gate(self.films("old", Film(name=CASE)), broken, plan)[0], 1)
        air = Film(name=CASE)
        lines = list(air.lines())
        lines[0]["ground"] = []
        air.lines = lambda: iter(lines)
        self.assertIn("no floor", self.run_gate(self.films("old", Film(name=CASE)), self.films("new", air), plan)[1])
        code, text = self.run_gate(self.films("old", Film(name=CASE)), self.films("new", Film(name=CASE)), {**plan, "merge_base": "a" * 40})
        self.assertEqual((code, "not of aaaaaaaaaa" in text), (1, True), text)

    def test_new_things(self):
        hat = lambda x: {"hat_spike": ((0, 24, 0), (-1 + x, -3, -1, 1 + x, 4, 1))}
        alone = {"cases": [{"id": NEW, "base": None}]}
        old = self.films("old", Film(name=CASE, pose=into(3)))
        self.assertEqual(self.run_gate(old, self.films("new", Film(name=NEW)), alone)[0], 0)
        code, text = self.run_gate(old, self.films("new", Film(name=NEW, pose=into(1.8))), alone)  # no margin when there is nothing older
        self.assertEqual((code, "nothing older to compare with" in text), (1, True), text)
        # held against the same body and move without the look: what was there is not the look's fault, its own clip is
        like = {"cases": [{"id": NEW, "base": CASE}]}
        self.assertEqual(self.run_gate(old, self.films("new", Film(name=NEW, pose=into(3))), like)[0], 0)
        own = Film(name=NEW, pose=lambda f: {"hat_spike": {"t": (0, -ramp(4, f), 0)}}, extra={"hat_spike": ((0, 36, 0), (-1, -3, -1, 1, 1, 1))})
        code, text = self.run_gate(old, self.films("new", own), like)
        self.assertEqual((code, "hat spike" in text), (1, True), text)

    def test_how_a_new_model_is_built(self):
        """Its own boxes in each other at rest: listed. A look or a sword in the body at rest: stopped."""
        alone = {"cases": [{"id": NEW, "base": None}]}
        ms.use_limits("checker")
        L = dict(ms.T)
        rest = lambda a, b: [{"case": NEW, "faults": [], "rest_faults": [{"kind": "clip", "a": a, "b": b, "worst": 3}], "shove": None}]
        for a, b, stopped in (("body:root/a", "body:root/b", 0), ("armour:root/a", "body:root/b", 1), ("body:root/b", "held:root/b", 1)):
            stops, looks = gate.judge(NEW, [], rest(a, b), L, alone=True)
            self.assertEqual((len(stops), len(looks)), (stopped, 1 - stopped))
            self.assertIn("already at rest", gate.say((stops + looks)[0]))
        self.assertEqual(self.run_gate(self.films("old"), self.films("new", Film(name=NEW)), alone)[0], 0)

    def test_what_does_not_repeat(self):
        clean, clip = (lambda: Film(name=CASE)), (lambda: Film(name=CASE, pose=into(3)))
        old = [self.films("old", clean()), self.films("old", clean())]
        self.assertEqual(self.run_gate(old, [self.films("new", clip()), self.films("new", clean())])[0], 0)  # in one of two films
        self.assertEqual(self.run_gate(old, [self.films("new", clip()), self.films("new", clip())])[0], 1)
        self.assertEqual(self.run_gate([old[0], self.films("old", clip())], [self.films("new", clip())] * 2)[0], 0)  # the old one has it too, at times
        long = [self.films("new", Film(name=CASE, pose=into(3, 22))) for _ in range(2)]
        was = [self.films("old", Film(name=CASE, pose=into(3, 5))) for _ in range(2)]
        code, text = self.run_gate(was[0], long[0])
        self.assertEqual((code, "frames before" in text), (0, True), text)
        self.assertEqual(self.run_gate(was, long)[0], 1)

    def test_shover_counts(self):
        shoved, good, bad = Film(name="a_push"), Film(name="a_push.shover"), Film(name="a_push.shover", pose=into(3))
        plan = {"cases": [{"id": "a_push", "base": "a_push"}]}
        old = self.films("old", shoved, good)
        code, text = self.run_gate(old, self.films("new", Film(name="a_push"), bad), plan)
        self.assertEqual((code, "a_push.shover" in text), (1, True), text)
        self.assertEqual(self.run_gate(old, self.films("new", Film(name="a_push")), plan)[0], 1)

    def test_same_limb_under_other_names(self):
        self.assertEqual(gate.part("body:root/right_arm/right_sleeve"), gate.part("body:root/right_arm"))
        self.assertEqual(gate.part("body:root/right_leg/shin"), "body:root/right_leg")
        self.assertEqual(gate.part("body:root/head"), "body:root/head")

    def test_in_processes(self):
        names = [CASE + str(i) for i in range(4)]
        d = [self.films(c, *(Film(name=n, pose=into(3) if c == "new" and n == names[2] else lambda f: {}) for n in names)) for c in ("old", "new")]
        code, text = self.run_gate(*d, None, "--jobs", "2")
        self.assertEqual(code, 1)
        self.assertIn("3 of 4 cases passed", text)


POSE = "src/client/java/p/SharedPose.java"
DRAGON = "src/main/resources/assets/p/models/dragon.geo.json"
CLIPS = "src/main/resources/assets/p/animations/dragon.animation.json"


def small_census(people=6, extra=()):
    """A census of a few bodies: people who wave, walk and are shoved about, a dragon, and two swords."""
    bodies = {f"p.man{i}": {"id": f"p:man{i}", "shape": "person" if i % 2 else "beast", "drawn_by": "ManRenderer"} for i in range(people)}
    bodies["p.dragon"] = {"id": "p:dragon", "shape": "dragon", "drawn_by": "DragonRenderer", "model_file": DRAGON}
    files = ["src/main/resources/assets/p/player_animations/wave.json", CLIPS, "vanilla", "src/client/java/p/OwnPose.java"]
    moves = {"clip.p.wave": {"from": 0}, "geo.dragon.bite": {"from": 1}, "geo.dragon.fly": {"from": 1}, "state.walking": {"from": 2}, "pose.own_pose": {"from": 3},
             "fall.limp": {"from": 2}, "clip.p.lost": {"from": 0, "unplayed": "nobody"}}
    worn = {"bb.hat": {"source": "src/main/resources/assets/p/bbmodels/hat.json"}}
    ids = [f"p.man{i}__none__none__{m}" for i in range(people) for m in ("clip.p.wave", "state.walking", "fall.limp")]
    ids += ["p.dragon__none__none__" + m for m in ("geo.dragon.bite", "geo.dragon.fly", "state.walking")] + ["p.man0__bb.hat__none__clip.p.wave", "p.man0__none__p.sword__clip.p.wave",
            "p.man1__none__none__pose.own_pose", "p.man1__none__none__clip.p.lost"]
    for kind, key, v, more in extra:
        {"bodies": bodies, "worn": worn, "moves": moves}[kind][key] = v
        ids += more
    parts = {k: sorted({i.split("__")[n] for i in ids}) for n, k in enumerate("bwhm")}
    row = lambda i: ",".join(str(parts[k].index(x)) for k, x in zip("bwhm", i.split("__")))
    return {"bodies": bodies, "worn": worn, "moves": moves, "move_files": files, "held": {"sword.one.short": {"weapon": True, "items": {"p": "sword axe"}}},
            "pose_classes": {"mixin: fits poses into the game's own drawing": [POSE], "standby copy": []}, "reduced_parts": parts, "reduced": {"every move": " ".join(map(row, ids))}}


class Which(unittest.TestCase):
    def setUp(self):
        d = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(d.cleanup)
        self.root = Path(d.name)
        self.git("init", "-q", "-b", "main")
        self.put({CLIPS: {"animations": {"bite": {"a": 1}, "fly": {"a": 1}}}, DRAGON: {"bones": 1}, "readme.md": "hello", POSE: "class SharedPose {}",
                  "src/client/java/p/DragonRenderer.java": "class DragonRenderer { DragonShape s; }", "src/client/java/p/DragonShape.java": "class DragonShape { ModelPart a; }",
                  "src/main/resources/assets/p/items/sword.json": {"model": "p:item/arms/long"}, "src/main/resources/assets/p/models/item/arms/long.json": {"t": 1}})
        self.commit()

    def git(self, *args):
        return subprocess.run(["git", "-C", str(self.root), "-c", "user.name=t", "-c", "user.email=t@example.invalid", "-c", "core.autocrlf=false", "-c", "commit.gpgsign=false", *args],
                              check=True, capture_output=True, text=True).stdout.strip()

    def put(self, files):
        for path, text in files.items():
            p = self.root / path
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(text if isinstance(text, str) else json.dumps(text), encoding="utf-8")

    def commit(self):
        self.git("add", "-A")
        self.git("commit", "-qm", "x")
        return self.git("rev-parse", "HEAD")

    def plan(self, change, old=None, new=None, cases=50, cannot=(), ref=True):
        base = self.git("rev-parse", "HEAD")
        self.put(change)
        head = self.commit() if ref else None
        old, new = old or small_census(), new or small_census()
        t = touched.Touched(old, new, touched.changed_files(self.root, base, head), touched.Repo(self.root, base), touched.Repo(self.root, head))
        t.find()
        p = t.plan(cases, cannot)
        touched.say(p)
        self.git("reset", "-q", "--hard", base)
        return p

    ids = staticmethod(lambda p: {c["id"] for c in p["cases"]})

    def test_a_model(self):
        for ref in (True, False):
            p = self.plan({DRAGON: {"bones": 2}}, ref=ref)
            self.assertEqual(self.ids(p), {"p.dragon__none__none__" + m for m in ("geo.dragon.bite", "geo.dragon.fly", "state.walking")})
        self.assertEqual(self.ids(self.plan({"src/client/java/p/DragonShape.java": "class DragonShape { ModelPart b; }"})), self.ids(p))  # the renderer's model class

    def test_one_clip_of_many(self):
        p = self.plan({CLIPS: {"animations": {"bite": {"a": 2}, "fly": {"a": 1}}}})
        self.assertEqual(self.ids(p), {"p.dragon__none__none__geo.dragon.bite"})

    def test_an_item_by_its_model(self):
        for ref in (True, False):
            self.assertEqual(self.ids(self.plan({"src/main/resources/assets/p/models/item/arms/long.json": {"t": 2}}, ref=ref)), {"p.man0__none__p.sword__clip.p.wave"})

    def test_new_things(self):
        look = ("worn", "bb.cap", {"source": "src/main/resources/assets/p/bbmodels/cap.json"}, ["p.man0__bb.cap__none__clip.p.wave"])
        body = ("bodies", "p.imp", {"id": "p:imp", "shape": "person"}, ["p.imp__none__none__state.walking"])
        p = self.plan({"readme.md": "x"}, new=small_census(extra=[look, body]))
        self.assertEqual({c["id"]: (c["how"], c["base"]) for c in p["cases"]},
                         {"p.man0__bb.cap__none__clip.p.wave": ("new", "p.man0__none__none__clip.p.wave"), "p.imp__none__none__state.walking": ("new", None)})

    def test_nothing_to_film(self):
        p = self.plan({"readme.md": "other"})
        self.assertEqual((p["cases"], p["ignored"]), ([], ["readme.md"]))

    def test_shared_class_is_sampled(self):
        edit = {POSE: "class SharedPose { int a; }"}
        whole = self.plan(edit, cases=500)
        good = {i for i in touched.Touched(None, small_census(), {}, None, None).cases if "pose." not in i and "lost" not in i}
        self.assertEqual(self.ids(whole), good)
        some = self.plan(edit, cases=6)
        self.assertEqual(len(some["cases"]), 6)
        self.assertEqual(self.ids(some), self.ids(self.plan(edit, cases=6)))  # the same every time
        self.assertEqual(some["left_out"]["over budget, of shared classes"], {"cases": len(good) - 6, "of": len(good)})
        self.assertGreaterEqual(len({i.split("__")[3] for i in self.ids(some)}), 4)  # fair: over the moves
        # one more body: most of the sample stays
        more = self.plan(edit, new=small_census(people=7), cases=6)
        shared = {c["id"] for c in more["cases"] if c["how"] == "shared"}
        self.assertGreaterEqual(len(shared & self.ids(some)), 2)

    def test_budget_goes_round(self):
        edit = {DRAGON: {"bones": 2}, "src/main/resources/assets/p/models/item/arms/long.json": {"t": 2}, POSE: "class SharedPose { int a; }"}
        p = self.plan(edit, cases=8)
        how = [c["how"] for c in p["cases"]]
        self.assertEqual((len(how), how.count("shared") >= 2), (8, True))
        self.assertIn("p.man0__none__p.sword__clip.p.wave", self.ids(p))  # each touched thing has one before any has all
        tiny = self.plan(edit, cases=1)
        self.assertEqual(len(tiny["cases"]), 1)
        self.assertEqual(len(tiny["left_out"]["over budget, of touched things"]["things without any case"]), 1)

    def test_what_cannot_be_filmed_is_said(self):
        p = self.plan({"src/client/java/p/OwnPose.java": "class OwnPose {}"})
        self.assertEqual((p["cases"], [x["thing"] for x in p["unchecked"]]), ([], ["move pose.own_pose"]))
        self.assertIn("NOT CHECKED", touched.say(p))
        case = "p.dragon__none__none__geo.dragon.bite"
        p = self.plan({CLIPS: {"animations": {"bite": {"a": 2}, "fly": {"a": 1}}}}, cannot={case: "the rig can't play it: no"})
        self.assertEqual((p["cases"], p["unchecked"][0]["why"]), ([], "the rig can't play it: no"))
        p = self.plan({"src/main/resources/assets/p/player_animations/wave.json": {"a": 1}})
        self.assertEqual(p["never_played"], ["move clip.p.lost"])
        self.assertIn("the rig", touched.say(self.plan({CLIPS: "{}"}, cannot={case: "the rig can't play it: no"})))

    def test_command(self):
        base = self.git("rev-parse", "HEAD")
        self.put({touched.CENSUS: small_census()})
        was = self.commit()
        self.put({DRAGON: {"bones": 3}})
        head = self.commit()
        out = self.root / "plan.json"
        with redirect_stdout(io.StringIO()) as text:
            self.assertEqual(touched.main(["--root", str(self.root), "--base", was, "--head", head, "--out", str(out)]), 0)
        p = json.loads(out.read_text(encoding="utf-8"))
        self.assertEqual((p["merge_base"], p["head"], len(p["cases"])), (was, head, 3))
        self.assertEqual((p["request"]["census"]["ids"], p["request"]["census"]["sides"]), (sorted(self.ids(p)), ["old", "new"]))
        self.assertIn("3 cases to film", text.getvalue())
        with redirect_stdout(io.StringIO()) as text:  # the old version had no census yet
            touched.main(["--root", str(self.root), "--base", base, "--head", head, "--out", str(out)])
        self.assertIn("the old version has no census", text.getvalue())


if __name__ == "__main__":
    unittest.main()
