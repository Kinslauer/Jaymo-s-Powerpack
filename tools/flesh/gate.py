#!/usr/bin/env python3
"""Stops a change that makes a body clip, slide, jump or hang where it did not before.

    python tools/flesh/gate.py --plan plan.json --base old-films/ --head new-films/

--plan is touched.py's plan: which cases were to be filmed. A folder is searched with everything below it, so the rig's
artifacts can be put in one folder for each version. Give two or more folders after --base or --head when a version was
filmed more than once: a fault then counts only if it is in every film of the new version, and worse than in every film
of the old. Exit code: 0 passed, 1 stopped, 2 could not run, 3 not enough was checked (which is no pass either).

What stops a change:
  - a fault the old version has not, over its limit by more than the margin; or an old one worse by more than the margin.
    Margins: clip, sink, gap 0.5 px; at rest 1 px; slide, hover 1 px; jump 1 px; snap 10 degrees.
    They are about twice what two films of the same code were seen to differ by. What lies between is listed, not stopped.
  - any fault over its limit, without a margin, of a thing that has no older film to be held against. Only boxes of the
    same model (or the same look) that stand in each other at rest are listed instead: most models are built that way.
  - a part that is gone from the film, a body that hangs in the air, or a shove that now ends on the floor.
  - films that run their GeckoLib clips at the wrong speed (clock.py): that is the rig's fault, and nothing about motion holds.
  - a film that is missing without a reason given, broken, without a floor, of the wrong version, or in which the move no longer moves.
A case the rig has no way to play, for the same stated reason on both versions, is counted as not checked. With more than a
quarter of the cases unchecked, or nothing checked of what is new in the change, the verdict is "not enough was checked".
Faults of bodies drawn by GeckoLib are listed, not stopped, until measure.py is proven on them (--stop-geckolib stops them).
Not stopped: faults as old as they were, and faults nobody can see. How long a fault lasts differs much between two films of
the same code, so a longer one is only listed, unless both versions were filmed twice: then over twice as long stops it.
"""
import argparse
import json
import re
import sys
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import clock  # noqa: E402
import measure as ms  # noqa: E402

# kind: (limits of measure.py whose smallest a fault must be over to be one at all, margin over that or over the old depth)
MARGIN = {"clip": (("clip_px",), 0.5), "armour_poke": (("clip_px",), 0.5), "ground": (("ground_px",), 0.5), "apart": (("apart_px",), 0.5),
          "slide": (("slide_px",), 1.0), "float": (("float_px",), 1.0), "jump_move": (("jump_move_px", "jump_joint_px"), 1.0), "jump_turn": (("jump_turn_deg", "jump_calm_deg"), 10.0)}
REST_MARGIN = 1.0  # without a rest film the calmest frame is taken, and that is not always the same one
ALWAYS = ("hang", "spin", "undrawn")  # new, they stop a change however small
LONGER, LONGER_BY = 2.0, 10  # times as many frames, and at least this many more
UNCHECKED_MOST = 0.25  # of the cases, for a verdict at all
UNSEEN = ms.UNSEEN


def part(name):
    """A limb by one name: its second skin and its bent lower half are the limb."""
    layer, _, path = name.partition(":")
    path = path.replace(ms.BENT, "")
    head, _, last = path.rpartition("/")
    if layer == "body" and head and ms.SKIN.search(last):
        path = head
    return f"{layer}:{path}" if _ else name


def spoken(name):
    """"body:root/right_arm" as people say it."""
    layer, _, path = name.partition(":")
    low = "lower " if path.endswith(ms.BENT) else ""
    word = low + (re.sub(r"[_\W]+", " ", (path or layer).removesuffix(ms.BENT).rsplit("/", 1)[-1]).strip() or layer)
    return {"body": f"the {word}", "armour": f"the worn piece on the {word}", "held": f"the held item ({word})", "cape": "the cape", "wing": f"the wing ({word})",
            "other": f"the worn layer ({word})"}.get(layer, f"the {name}") if _ else f"the {name}"


SAYS = {
    "clip": "{a} goes {n} px into {b}", "armour_poke": "{a} and {b}: one comes {n} px out through the other", "apart": "{a} comes {n} px away from {b}",
    "ground": "{a} sinks {n} px into the ground", "slide": "{a} slides {n} px over the ground while it stands", "float": "{a} is {n} px above the ground while it stands",
    "hang": "the whole body hangs {n} px above the ground", "spin": "a limp body turns {n} degrees round on the spot", "undrawn": "{a} is missing from the film for {n} frames", "jump_turn": "{a} snaps {n} degrees in one frame",
    "jump_move": "{a} jumps {n} px in one frame", "shove": "a shove ends on the floor ({a})"}


def say(bad, fps=20):
    b, w, h, m = (bad["case"].split("__") + [""] * 4)[:4] if bad["case"].count("__") == 3 else (bad["case"], "", "", "")
    who = b + (f" wearing {w}" if w not in ("", "none") else "") + (f" holding {h}" if h not in ("", "none") else "") + (f", move {m}" if m else "")
    a, b2 = bad["a"], bad["b"]
    if bad["kind"] == "clip" and re.search(r"(body|torso|chest|trunk)$", a) and b2.startswith("body:"):
        a, b2 = b2, a  # an arm goes into the trunk, not the trunk into the arm
    what = SAYS.get(bad["kind"], "{a} {b}: " + bad["kind"] + " {n}").format(a=spoken(a), b=spoken(b2), n=f"{bad['worst']:g}")
    when = " already at rest" if bad.get("rest") else f", worst in frame {bad['worst_frame']} ({bad['worst_frame'] / fps:.2f} s), {bad['frames']} frames in all" if "worst_frame" in bad else ""
    was = {"new": "not there before", "alone": "nothing older to compare with", "worse": f"{bad.get('was', 0):g} before", "longer": f"{bad.get('was_frames')} frames before"}[bad["how"]]
    return f"{who}: {what}{when} ({was})"


def _worst(reports, pick):
    """{fault: worst of it} over several films of one case, by pick (max: in any film, min: in every film)."""
    each = []
    for c in reports:
        seen = {}
        for name in ("faults", "rest_faults"):
            for r in c[name]:
                if r["kind"] in UNSEEN:
                    continue
                k = r["kind"], *sorted((part(r["a"]), part(r["b"])))
                old = seen.get(k)
                frames = max(r.get("frames", 0), old["frames"] if old else 0)
                # What is there at rest may be counted as motion in the next film: the two lists are one here.
                if old is None or r["worst"] > old["worst"]:
                    seen[k] = {**r, "rest": name == "rest_faults"}
                seen[k]["frames"] = frames
        each.append(seen)
    keys = set().union(*each) if pick is max else set(each[0]).intersection(*each[1:])
    return {k: {**pick((s[k] for s in each if k in s), key=lambda r: r["worst"]), "frames": pick(s[k]["frames"] for s in each if k in s)} for k in keys}


def limit(kind, limits):
    got = [limits[n] for n in MARGIN[kind][0] if limits.get(n)] if kind in MARGIN else []
    return min(got, default=0.0)


def judge(case, old, new, limits, alone=False, stand_in=False):
    """(stops, looks) for one case from its reports of the old and the new version. alone: there is no older film to ask.
    stand_in: the old film shows the same body and move without the new thing."""
    before, now = _worst(old, max) if old else {}, _worst(new, min)
    twice = len(old) > 1 and len(new) > 1
    stops, looks = [], []
    for k, r in sorted(now.items()):
        kind, was = k[0], before.get(k)
        bad = {**r, "case": case}
        if alone or stand_in and was is None:
            # Boxes of one model that stand in each other at rest are mostly how it was built: a person has to look.
            built = r["rest"] and k[1].partition(":")[0] == k[2].partition(":")[0]
            (looks if built else stops).append({**bad, "how": "alone" if alone else "new"})
            continue
        if kind in ALWAYS:
            if was is None:
                stops.append({**bad, "how": "new"})
            elif kind == "undrawn" and r["worst"] > was["worst"] * LONGER + 2 or kind == "hang" and r["worst"] > was["worst"] + 1:
                stops.append({**bad, "how": "worse", "was": was["worst"]})
            continue
        floor, margin = limit(kind, limits), MARGIN.get(kind, ((), 0.5))[1]
        if r["rest"]:
            margin = max(margin, REST_MARGIN)
        bad.update({"how": "worse", "was": was["worst"]} if was else {"how": "new"})
        if r["worst"] > max(was["worst"] if was else 0, floor) + margin:
            stops.append(bad)
        elif was is None:
            looks.append(bad)
        elif r["frames"] > was["frames"] * LONGER and r["frames"] >= was["frames"] + LONGER_BY:
            (stops if twice else looks).append({**bad, "how": "longer", "was_frames": was["frames"]})
    fell = [c["shove"] for c in new if c.get("shove")]
    if fell and len(fell) == len(new) and not any(s["stood"] for s in fell) and (alone or old and all(c.get("shove") and c["shove"]["stood"] for c in old)):
        stops.append({"case": case, "kind": "shove", "a": fell[0]["result"], "b": "", "worst": 1, "how": "alone" if alone else "new"})
    return stops, looks


def _one(job):
    """Measures one film (in a process of its own)."""
    path, rest, limits = job
    ms.T.update(limits)
    try:
        case = ms.Case(path)
        stance = ms.Case(rest) if rest and rest != path else case if rest else None
        r = ms.measure_case(case, stance)
        clip = clock.clip_of(str(case.head.get("move", ""))) if stance and stance is not case else None
        r["clock"] = clock.speed(case, stance, clip) if clip else None
        r["floor"] = len(case.ground) > 0
        r["geckolib"] = any(k[0] == "body" and k[1].startswith("geo/") for k in case.keys)
        return r, None
    except ms.BadDump as e:
        return None, str(e)


def read_films(folder, wanted, limits, jobs):
    """One filming of one version: {case: report}, {case: what the rig said}, errors. wanted: these cases, None for all."""
    folder = Path(folder)
    if not folder.is_dir():
        raise ms.BadDump(f"{folder}: no such folder")
    told = {}
    for t in folder.rglob("census.tsv"):
        for line in t.read_text(encoding="utf-8").splitlines():
            i, how, *_ = line.split("\t")
            told[i] = how
    todo, rests, errors, heads = [], {}, [], {}
    for p in ms.files_in(folder):
        name = re.sub(r"\.jsonl(\.gz)?$", "", p.name)
        try:
            h = heads[p] = ms._header(p)
        except ms.BadDump as e:
            errors.append((name, str(e)))
            continue
        if str(h.get("move", "")).lower().removeprefix("state.") in ms.REST_MOVES:
            rests.setdefault((h.get("body"), h.get("armour"), h.get("held")), p)
        if wanted is None or name in wanted or name.removesuffix(".shover") in wanted:
            todo.append((name, p))
    work = [(str(p), str(r) if (r := rests.get(tuple(heads[p].get(k) for k in ("body", "armour", "held")))) else None, limits) for _n, p in todo]
    cases = {}
    if jobs > 1 and len(work) > 1:
        with ProcessPoolExecutor(min(jobs, len(work))) as pool:
            got = list(pool.map(_one, work, chunksize=1))
    else:
        got = [_one(w) for w in work]
    for (name, _p), (r, e) in zip(todo, got):
        if e:
            errors.append((name, e))
        elif name in cases:
            errors.append((name, "there are two films of it in one folder"))
        else:
            cases[name] = r
    return {"cases": cases, "told": told, "errors": errors, "commits": {r["commit"] for r in cases.values() if r.get("commit")}, "folder": str(folder)}


def gate(plan, base, head, limits, stop_geckolib=False):
    """plan: touched.py's, or None to take every case of the new films. base, head: lists of read_films()."""
    if plan is None:
        ids = sorted(set().union(*(r["cases"] for r in head), *(r["cases"] for r in base)))
        todo = [{"id": i, "base": i} for i in ids if not i.endswith(".shover")]
    else:
        todo = plan["cases"]
    stops, looks, holes, unplayable = [], [], [], []
    passed = 0
    for side, runs in (("old", base), ("new", head)):
        for r in runs:
            holes += [f"{n}: the film of the {side} version can't be read: {e}" for n, e in r["errors"]]
    known = [set().union(*(r["commits"] for r in runs)) for runs in (base, head)]
    for side, got in zip(("old", "new"), known):
        if len(got) > 1:
            holes.append(f"the films of the {side} version are of {len(got)} different commits: " + ", ".join(sorted(c[:10] for c in got)))
    if known[0] & known[1]:
        holes.append(f"the old and the new films are of the same commit, {min(known[0] & known[1])[:10]}: nothing was compared")
    for side, got, want in (("old", known[0], (plan or {}).get("merge_base")), ("new", known[1], (plan or {}).get("head"))):
        if got and want and re.fullmatch(r"[0-9a-f]{40}", want) and want not in got:
            holes.append(f"the films of the {side} version are of {min(got)[:10]}, not of {want[:10]}")
    for side, runs in (("old", base), ("new", head)):
        for r in runs:  # a rig that runs clips too slowly makes slides, jumps and peaks that no player sees
            holes += clock.warnings({n: x.get("clock") for n, x in r["cases"].items()}, f"the films of the {side} version")
    for i in sorted(set().union(*(r["cases"] for r in head))):
        pace = [{x["speed"] for r in runs if (x := (r["cases"].get(i) or {}).get("clock"))} for runs in (base, head)]
        if all(pace) and min(abs(a - b) for a in pace[0] for b in pace[1]) > clock.OFF:
            holes.append(f"{i}: the two films run its clip at different speeds, {min(pace[0]):g} and {min(pace[1]):g} of the true one: they can't be compared")
    for c in todo:
        i, was = c["id"], c.get("base")
        why = lambda runs, n: next((r["told"][n] for r in runs if r["told"].get(n) not in (None, "played", "still")), None)
        gone_new = [r for r in head if i not in r["cases"]]
        gone_old = [r for r in base if was not in r["cases"]] if was else []
        if gone_new or gone_old:
            a, b = why(gone_new, i), why(gone_old, was)
            if a and not a.startswith("failed") and (was is None or a == b) and len(gone_new) == len(head) and (was is None or len(gone_old) == len(base)):
                unplayable.append(f"{i}: {a}")
                continue
            for side, gone, said, n in (("new", gone_new, a, i), ("old", gone_old, b, was)):
                if gone and not any(n == e for r in gone for e, _ in r["errors"]):
                    holes.append(f"{n}: no film of the {side} version" + (f", the rig says: {said}" if said else ", and the rig does not say why"))
            continue
        before = len(stops) + len(holes)
        for who in ("", ".shover"):
            new = [r["cases"][i + who] for r in head if i + who in r["cases"]]
            old = [r["cases"][was + who] for r in base if was + who in r["cases"]] if was else []
            if not new:
                if old:
                    holes.append(f"{i}{who}: no film of the new version, though the old one has it")
                continue
            if was and not old:
                holes.append(f"{was}{who}: no film of the old version")
                continue
            if any(x["frames"] < 3 for x in new + old):
                holes.append(f"{i}{who}: a film of under 3 frames")
                continue
            if any(not x.get("floor", True) for x in new + old):
                holes.append(f"{i}{who}: no floor in the film, so nothing about its feet was measured")
            s, l = judge(i + who, old, new, limits, alone=not was, stand_in=bool(was) and was != i)
            if not stop_geckolib and any(x.get("geckolib") for x in new):
                s, l = [], [{**b, "geckolib": True} for b in s] + l
            stops += s
            looks += l
            if old and max(x["frames"] for x in new) < min(x["frames"] for x in old) / 2:
                looks.append({"case": i + who, "text": f"{i}{who}: its film is {max(x['frames'] for x in new)} frames long, {min(x['frames'] for x in old)} before"})
        still = [r["told"].get(i) == "still" for r in head]
        if all(still) and not any(r["told"].get(was) == "still" for r in base):
            holes.append(f"{i}: it was filmed, but nothing of the body moved" + (", and it did before" if was == i else ""))
        passed += len(stops) + len(holes) == before
    if not todo and plan is None:
        holes.append("there are no films")
    never = (plan or {}).get("unchecked", [])
    skipped = {u.split(": ", 1)[0] for u in unplayable}
    fresh = [c["id"] for c in todo if c.get("how") == "new"]
    thin = []
    if len(unplayable) > UNCHECKED_MOST * len(todo):
        thin.append(f"{len(unplayable)} of {len(todo)} cases were not checked, more than a quarter")
    if (fresh or any(u.get("how") == "new" for u in never)) and not set(fresh) - skipped:
        thin.append("nothing that is new in this change was checked")
    elif never and not todo:
        thin.append("nothing this change touches can be filmed")
    return {"v": 1, "verdict": "stopped" if stops or holes else "not enough was checked" if thin else "passed", "thin": thin, "cases": len(todo), "passed": passed, "stops": stops, "holes": holes, "looks": looks, "unplayable": unplayable,
            "unchecked": never, "thresholds": limits}


def _each(found, most, per_case=4):
    """The worst few of each case, so that one bad body does not hide the others."""
    by = {}
    for b in sorted(found, key=lambda b: (b["case"], -b.get("worst", 0))):
        by.setdefault(b["case"], []).append(b)
    lines = []
    for n, (case, some) in enumerate(by.items()):
        if len(lines) >= most:
            return lines + [f"  and {len(by) - n} more cases, see the report"]
        lines += ["  " + (b.get("text") or say(b)) for b in some[:per_case]]
        if len(some) > per_case:
            lines.append(f"    and {len(some) - per_case} more in this case")
    return lines


def first_line(g):
    n, all_ = len(g["unplayable"]), g["cases"]
    left = f"{n} of {all_} cases were not checked" if n else ""
    touched = f"{len(g['unchecked'])} touched thing{'s' * (len(g['unchecked']) != 1)} can't be filmed at all" if g["unchecked"] else ""
    if g["verdict"] == "stopped":
        head = "STOPPED" + (f", and {left}" if left else "")
    elif g["verdict"] == "passed":
        head = "PASSED" + (f", but {left}" if left else f": {g['passed']} of {all_} cases, none with a new or clearly worse fault" if all_ else
                           ": the change touches no body that can be filmed, so nothing was compared")
    else:
        head = "NOT ENOUGH WAS CHECKED, so this is no pass: " + " and ".join(g["thin"])
    return head + (f"; {touched}" if touched else "") + "."


def report(g, most=60):
    lines = [first_line(g)]
    if g["stops"]:
        cases = {b["case"] for b in g["stops"]}
        lines.append(f"{len(g['stops'])} faults, new or clearly worse, in {len(cases)} cases:")
        lines += _each(g["stops"], most)
    if g["holes"]:
        lines.append(f"{len(g['holes'])} things that could not be judged. A missing film is not a pass:")
        lines += ["  " + h for h in g["holes"][:most]]
        if len(g["holes"]) > most:
            lines.append(f"  and {len(g['holes']) - most} more, see the report")
    if g["verdict"] != "passed" or g["unplayable"]:
        lines.append(f"{g['passed']} of {g['cases']} cases passed.")
    gecko = [b for b in g["looks"] if b.get("geckolib")]
    rest = [b for b in g["looks"] if not b.get("geckolib")]
    if gecko:
        lines.append(f"\nLOOK AT THIS, not stopped ({len(gecko)}): bodies drawn by GeckoLib, on which the measuring is not proven yet")
        lines += _each(gecko, 30)
    if rest:
        lines.append(f"\nWorth a look, not stopped ({len(rest)}): just over a limit, longer than before, or how a new model is built")
        lines += _each(rest, 20)
    for name, title in (("unplayable", "the rig has no way to play"), ("unchecked", "touched, and can't be filmed")):
        if g[name]:
            lines.append(f"\nNOT CHECKED, {title} ({len(g[name])})")
            lines += ["  " + (x if isinstance(x, str) else f"{x['thing']}: {x['why']}") for x in g[name][:20]]
            if len(g[name]) > 20:
                lines.append(f"  and {len(g[name]) - 20} more, see the report")
    return "\n".join(lines)


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--plan", help="touched.py's plan; without it every film is compared with the old one of the same name")
    ap.add_argument("--base", nargs="+", required=True, metavar="FOLDER", help="films of the old version, one folder for each time it was filmed")
    ap.add_argument("--head", nargs="+", required=True, metavar="FOLDER", help="films of the new version")
    ap.add_argument("--limits", choices=ms.LIMITS, default="checker")
    ap.add_argument("--jobs", type=int, default=2, help="films measured at once, about 200 MB each")
    ap.add_argument("--stop-geckolib", action="store_true", help="let faults of bodies drawn by GeckoLib stop a change too")
    ap.add_argument("--again", metavar="FILE", help="write the stopped cases' ids here, to film them a second time")
    ap.add_argument("--out", help="write the whole report here")
    a = ap.parse_args(argv)
    try:
        ms.use_limits(a.limits)
        limits = dict(ms.T)
        plan = json.loads(Path(a.plan).read_text(encoding="utf-8")) if a.plan else None
        if plan is not None and not isinstance(plan.get("cases"), list):
            raise ms.BadDump(f"{a.plan}: not a plan of touched.py")
        if plan is not None and not plan["cases"]:
            base = head = []
        else:
            ids = lambda key: {c[key] for c in plan["cases"] if c[key]} if plan else None
            base = [read_films(f, ids("base"), limits, a.jobs) for f in a.base]
            head = [read_films(f, ids("id"), limits, a.jobs) for f in a.head]
    except (ms.BadDump, OSError, ValueError, KeyError) as e:
        print(f"error: {e}", file=sys.stderr)
        return 2
    g = gate(plan, base, head, limits, a.stop_geckolib)
    print(report(g))
    if a.out:
        Path(a.out).write_text(json.dumps(g, indent=1), encoding="utf-8")
    if a.again:
        Path(a.again).write_text("".join(f"{i}\n" for i in sorted({b["case"].removesuffix(".shover") for b in g["stops"]})), encoding="utf-8")
    return {"passed": 0, "stopped": 1}.get(g["verdict"], 3)


if __name__ == "__main__":
    sys.exit(main())
