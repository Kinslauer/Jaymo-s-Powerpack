#!/usr/bin/env python3
"""Turns film-request.json into the jobs of flesh-film.yml: which versions to build, and which cases each job films.
"old" is a commit; "new" a pushed branch, tag or commit, or null for old alone. "cases" are ids of cases.json (globs).
"census" also plays cases of tools/flesh/census.json, only dumped: {"ref": where that file is, "ids": globs (default all),
"geo": true for five of every GeckoLib body instead (its model at rest, idle, walking, a blow, limp; "also": ids beside them),
"sample": this many of them, drawn from every kind of move with a fixed seed (default all), "each": {glob: this many more of it},
"make": {move: bodies} besides, whether or not the reduced set has them: that move by each of these living bodies, bare ("living" for all of them, or a
shape or a kind of model: "person", "GeckoLib"; "!GeckoLib" for all but those), "only": of all those just these ids (globs), "jobs": for each side, "sides": default ["old"]}.
"time": {"rounds": 3, "machines": 2} times twenty fighters, old against new in turn on each of so many machines; "cases" may then be []."""
import collections
import fnmatch
import json
import os
import pathlib
import random
import subprocess

here = pathlib.Path(__file__).resolve().parent
request = json.loads((here / "film-request.json").read_text(encoding="utf-8"))
cases = json.loads((here / "cases.json").read_text(encoding="utf-8"))
census = request.get("census")


def gh(*args):
    return subprocess.run(["gh", "api", *args], capture_output=True, text=True, encoding="utf-8")


def commit(ref):
    return gh(f"repos/{os.environ['GITHUB_REPOSITORY']}/commits/{ref.replace('/', '%2F')}")


def worn(look):
    """What the rig needs of a worn look besides its name: the looks it's made of, and its file."""
    return {**({"worn_of": look["of"]} if "of" in look else {}), "worn_source": look.get("source", "")}


def census_cases():
    """The census's reduced set (census.py: case_ids) as cases the rig plays (FleshCensus)."""
    got = gh("-H", "Accept: application/vnd.github.raw", f"repos/{os.environ['GITHUB_REPOSITORY']}/contents/tools/flesh/census.json?ref={census['ref']}")
    if got.returncode:
        raise SystemExit(f"No census at {census['ref']}: {got.stderr}")
    data = json.loads(got.stdout)
    parts = data["reduced_parts"]
    found = {}
    for rows in data["reduced"].values():
        for row in rows.split():
            b, w, h, m = (parts[k][int(x)] for k, x in zip("bwhm", row.split(",")))
            found["__".join((b, w, h, m))] = (b, w, h, m)
    if census.get("geo"):
        return geo_cases(data, found)
    ids = sorted(i for i in found if any(fnmatch.fnmatch(i, g) for g in census.get("ids", ["*"])))
    if census.get("sample"):
        # a few of every kind of move, then whatever comes
        rng = random.Random(7)
        rng.shuffle(ids)
        kinds = collections.defaultdict(list)
        for i in ids:
            kinds[found[i][3].split(".")[0]].append(i)
        most = census["sample"]
        few = [i for kind in sorted(kinds) for i in kinds[kind][:max(1, most // (2 * len(kinds)))]]
        ids = sorted((few + [i for i in ids if i not in set(few)])[:most])
    for glob, count in census.get("each", {}).items():
        these = sorted(fnmatch.filter(found, glob))
        random.Random(glob).shuffle(these)
        ids = sorted({*ids, *these[:count]})
    if census.get("make"):
        made = made_cases(data["bodies"], census["make"])
        found = {**found, **made}
        ids = sorted({*ids, *made})
    if census.get("only"):
        ids = [i for i in ids if any(fnmatch.fnmatch(i, g) for g in census["only"])]
    # (one body's cases together)
    return rig_cases(data, found, ids)


# (animals of mods the build leaves out: tools/flesh/rig/build.gradle, "wild")
WILD = {"alexsmobs", "naturalist", "cubeanimals", "reanimal", "friendsandfoes", "bearminimum", "mutantmonsters", "alexscaves"}
BLOW = ["attack", "melee", "bite", "slam", "swipe", "strike", "claw", "punch", "smash", "stomp", "slash", "swing", "cast", "shoot", "charge"]


def made_cases(bodies, make):
    made = {}
    for move, who in make.items():
        for key, body in bodies.items():
            if not body.get("living") or body.get("model") == "nothing drawn":
                continue
            if who == "living" or (who.lstrip("!") in (body.get("shape"), body.get("model"))) != who.startswith("!"):
                made[f"{key}__none__none__{move}"] = (key, "none", "none", move)
    return made


def geo_cases(data, found):
    """A GeckoLib body's "rest" (no clip at all) comes first: measure.py takes that one for its pose at rest."""
    clips = collections.defaultdict(list)
    for b, w, h, m in found.values():
        if m.startswith("geo.") and not b.startswith("player."):
            clips[b].append(m)
    some, ids = {}, []
    for body in sorted(clips):
        blow = next((m for word in BLOW for m in sorted(clips[body]) if word in m.split(".", 2)[-1] and "idle" not in m), None)
        for move in ["rest", "state.idle", "state.walking", *([blow] if blow else []), "fall.limp"]:
            some[f"{body}__none__none__{move}"] = (body, "none", "none", move)
    ids = [*some, *(i for i in found if any(fnmatch.fnmatch(i, g) for g in census.get("also", [])))]
    return rig_cases(data, {**found, **some}, ids)


def rig_cases(data, found, ids):
    def source(move):
        return data["move_files"][data["moves"][move]["from"]] if move in data["moves"] else ""
    return [{"id": i, "census": True, "body": {"key": found[i][0], "id": data["bodies"][found[i][0]].get("id", "")}, "worn": found[i][1], "held": found[i][2],
             **worn(data["worn"].get(found[i][1], {})),
             # (Kitchen alone, or everything)
             "mods": "kitchen" if found[i][3].startswith("vanilla_plus.") else "wild" if found[i][0].split(".")[0] in WILD else "all",
             "move": {"key": found[i][3], "from": source(found[i][3])}} for i in ids]


wanted = [c for c in cases if any(fnmatch.fnmatch(c["id"], w) for w in request["cases"])]
counted = census_cases() if census else []
sides = census.get("sides", ["old"]) if census else []
timed = request.get("time")
if not wanted and not counted and not timed:
    raise SystemExit("No such case")
refs = []
for side in ("old", "new"):
    ref = request.get(side)
    if not ref:
        continue
    # the commit it stands at now, so every job films the same one
    found = commit(ref)
    if found.returncode:
        if side == "old":
            raise SystemExit(f"No {ref}: {found.stderr}")
        # a branch not pushed yet: the old side is still worth filming
        print(f"::warning::Nothing pushed as {ref}, so only old is filmed: {found.stderr.strip()}")
        continue
    sha = json.loads(found.stdout)["sha"]
    refs.append({"side": side, "ref": ref, "sha": sha, "kingdoms": side in sides or any(c["mods"] in ("all", "wild") for c in wanted)})
plan = pathlib.Path("plan")
plan.mkdir(exist_ok=True)
films = []


def job(ref, mods, part, some, counts=False):
    name = f"{ref['side']}-{'census-' if counts else ''}{mods}-{part}.json"
    (plan / name).write_text(json.dumps(some), encoding="utf-8")
    films.append({**ref, "mods": mods, "part": part, "cases": name, "census": counts})


for ref in refs:
    if ref["side"] in sides:
        # dealt out like cards, so that every job has as much of each body as the next
        jobs = max(1, min(census.get("jobs", 8), 8))
        plain = [c for c in counted if c["mods"] == "kitchen"]
        full = [c for c in counted if c["mods"] == "all"]
        beasts = [c for c in counted if c["mods"] == "wild"]
        # (Kitchen alone is a game of its own, and by far the fewer)
        hands = max(1, jobs - bool(plain and jobs > 1) - bool(beasts and jobs > 2))
        if census.get("geo"):
            bodies = sorted({c["body"]["key"] for c in full})
            for n in range(hands):
                job(ref, "all", n, [c for c in full if c["body"]["key"] in bodies[n::hands]], True)
        else:
            for n in range(min(hands, len(full))):
                job(ref, "all", n, full[n::hands], True)
        if plain:
            job(ref, "kitchen", 0, plain, True)
        if beasts:
            job(ref, "wild", 0, beasts, True)
    each = request.get("cases_per_job", 4)
    for mods in sorted({c["mods"] for c in wanted}):
        mine = [c for c in wanted if c["mods"] == mods]
        for i in range(0, len(mine), each):
            job(ref, mods, i // each, mine[i:i + each])
if timed and len(refs) < 2:
    raise SystemExit("Timing needs both an old and a new")
builds = {r["sha"]: r for r in refs}.values()
with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as out:
    out.write("builds=" + json.dumps({"include": list(builds)}) + "\n")
    out.write("times=" + json.dumps({"include": [{"machine": m, "rounds": timed.get("rounds", 3), **{r["side"]: r["sha"] for r in refs}} for m in range(timed.get("machines", 2))] if timed else []}) + "\n")
    out.write("films=" + json.dumps({"include": films}) + "\n")
print(json.dumps(films, indent=1))
