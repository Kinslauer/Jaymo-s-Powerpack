# Bodies that move like flesh: how it is filmed and measured

Everything is measured on what the game draws: the boxes that reach the renderer, after every mixin has changed the pose.
A preview is never the score.

## The pieces
- `census.py` writes `census.json`: the true list of bodies, armour, held weapons and moves, with its size.
- `FleshShots` (`src/gametest/java/com/jaymospowers/test/flesh/`) plays cases in a real client, films them from fixed cameras
  and dumps what was drawn. `.github/workflows/flesh-film.yml` runs it on GitHub, for master and for a branch alike.
- `measure.py` reads the dumps: clipping, sliding feet, jumps between poses, feet in the ground, shoves that ended standing.
- `touched.py` picks the census cases a change can affect and says what it left out; `gate.py` compares films of them from
  before and after, and stops the change if a body clips, sinks, slides or jumps worse than it did. Not switched on yet.
  `python tools/flesh/touched.py --base origin/master --out plan.json`, then
  `python tools/flesh/gate.py --plan plan.json --base OLD_FILMS --head NEW_FILMS`.
  Exit codes: 0 passed, 1 stopped, 2 couldn't run, 3 not enough was checked (not a pass either). Faults on GeckoLib bodies are listed
  as "look at this" and don't stop, until the measurer is proven on them.
- In reports, the kind `built` is a part the model itself has inside another (a skull in its crest): listed at rest, never counted as visible.
- `tools/balance_sim/` checks the balance engine alone (`kitchen/.../ragdoll/balance/`, no Minecraft code).

## The dump (one gzipped JSON Lines file per case, `<case id>.jsonl.gz`)
First line, the case:
`{"v":1,"case":"id","body":"minecraft:vindicator","armour":"...","held":"...","move":"...","seed":1,"commit":"...","fps":20,"ground":[[x0,y0,z0,x1,y1,z1],...]}`
(`ground`: the solid block boxes near the body, world space, blocks.)
Then one line per drawn frame:
`{"f":0,"t":12.5,"state":"standing|staggering|airborne|limp|rising|down|dead","on_ground":true,"width":0.6,"height":1.95,"root":[x,y,z],"yaw":deg,"cubes":[...]}`
A cube: `{"p":"root/body/right_arm","l":"body|armour|held|cape|wing|other","k":"texture or layer name","n":0,"b":[x0,y0,z0,x1,y1,z1],"m":[12 numbers]}`
- `b`: the cube in its own space, in blocks. `m`: row-major 3x4, own space to world space (camera offset already undone).
- `p` is the bone path and `n` the cube's number in that bone, both the same from frame to frame.
- World space, +y up, blocks. Hidden or zero-size cubes are left out.

- `root` is the entity's position (its feet) at the moment drawn. `width` and `height` are its own bounding box, per frame because
  they change with the pose. `on_ground` can go true some frames before the drawn body lands.
- `"d":[x0,y0,z0,x1,y1,z1]` on a cube is the part of `b` whose texture shows (alpha 0.1 or more). It's left out where the
  texture can't be read, and a box with nothing showing isn't written at all.
- A limb bent at the knee or elbow is two boxes: the upper under its own path, the lower under that path + `/shin`, with the same
  `n`. The mitre at the joint is left square.
- Whoever shoves is in `<case>.shover.jsonl.gz`. A case filmed at 60 pictures a second also has `<case>.fine.jsonl.gz`.

## Asking for films
Only on a branch with `probe` in its name: push `tools/flesh/film-request.json`.
`{"old":"<full commit>","new":"<full commit or null>","cases":["a_*"],"cases_per_job":12,"census":{"ref":"<commit>","ids":["player.*"],"sample":100,"jobs":2,"sides":["old","new"]}}`
- `cases` are globs over `cases.json`, filmed and dumped. `census` cases are only dumped; `census.tsv` says what came of each:
  `played`, `still`, or why it couldn't be played.
- `vanilla_plus.*` moves run with Kitchen alone, everything else with Powers and Kingdoms.
- 100 census cases on one side take about 7 runner minutes. The client has no Sodium, EMF or TaCZ.

## The two reserved views
`high_132` (yaw 132, elevation 26) and `low_-32` (yaw -32, elevation -17) are for the final check. Nobody films or looks at
them while working.

## The old version
Everything is compared with master as it was on the day this began: `46549db825bea0d2d127a9520c7d1f860db083d6`.

## Working rule
Fix whole classes of body, gear and move, never one listed case. Don't go looking for the reports or combinations the
checker holds back (`CHECKING.md`).
