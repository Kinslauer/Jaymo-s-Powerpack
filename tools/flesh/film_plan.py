#!/usr/bin/env python3
"""Turns film-request.json into the jobs of flesh-film.yml: which versions to build, and which cases each job films.
"old" is a commit; "new" a pushed branch, tag or commit, or null for old alone."""
import fnmatch
import json
import os
import pathlib
import subprocess

here = pathlib.Path(__file__).resolve().parent
request = json.loads((here / "film-request.json").read_text(encoding="utf-8"))
cases = json.loads((here / "cases.json").read_text(encoding="utf-8"))
wanted = [c for c in cases if any(fnmatch.fnmatch(c["id"], w) for w in request["cases"])]
if not wanted:
    raise SystemExit("No case matches " + str(request["cases"]))
refs = []
for side in ("old", "new"):
    ref = request.get(side)
    if not ref:
        continue
    # the commit it stands at now, so every job films the same one
    found = subprocess.run(["gh", "api", f"repos/{os.environ['GITHUB_REPOSITORY']}/commits/{ref.replace('/', '%2F')}"], capture_output=True, text=True)
    if found.returncode:
        if side == "old":
            raise SystemExit(f"No {ref}: {found.stderr}")
        # a branch not pushed yet: the old side is still worth filming
        print(f"::warning::Nothing pushed as {ref}, so only old is filmed: {found.stderr.strip()}")
        continue
    sha = json.loads(found.stdout)["sha"]
    refs.append({"side": side, "ref": ref, "sha": sha})
each = request.get("cases_per_job", 4)
films = []
for ref in refs:
    for mods in sorted({c["mods"] for c in wanted}):
        ids = [c["id"] for c in wanted if c["mods"] == mods]
        for i in range(0, len(ids), each):
            films.append({**ref, "mods": mods, "part": i // each, "ids": ",".join(ids[i:i + each])})
builds = {r["sha"]: r for r in refs}.values()
with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as out:
    out.write("builds=" + json.dumps({"include": list(builds)}) + "\n")
    out.write("films=" + json.dumps({"include": films}) + "\n")
print(json.dumps(films, indent=1))
