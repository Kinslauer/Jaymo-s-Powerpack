# Bodies that move like flesh: how it is filmed and measured

Everything is measured on what the game draws: the boxes that reach the renderer, after every mixin has changed the pose.
A preview is never the score.

## The pieces
- `census.py` writes `census.json`: the true list of bodies, armour, held weapons and moves, with its size.
- `FleshShots` (`src/gametest/java/com/jaymospowers/test/flesh/`) plays cases in a real client, films them from fixed cameras
  and dumps what was drawn. `.github/workflows/flesh-film.yml` runs it on GitHub, for master and for a branch alike.
- `measure.py` reads the dumps: clipping, sliding feet, jumps between poses, feet in the ground, shoves that ended standing.
- `tools/balance_sim/` checks the balance engine alone (`kitchen/.../ragdoll/balance/`, no Minecraft code).

## The dump (one gzipped JSON Lines file per case, `<case id>.jsonl.gz`)
First line, the case:
`{"v":1,"case":"id","body":"minecraft:vindicator","armour":"...","held":"...","move":"...","seed":1,"commit":"...","fps":20,"ground":[[x0,y0,z0,x1,y1,z1],...]}`
(`ground`: the solid block boxes near the body, world space, blocks.)
Then one line per drawn frame:
`{"f":0,"t":12.5,"state":"standing|staggering|limp|rising|down|dead","root":[x,y,z],"yaw":deg,"cubes":[...]}`
A cube: `{"p":"root/body/right_arm","l":"body|armour|held|cape|wing|other","k":"texture or layer name","n":0,"b":[x0,y0,z0,x1,y1,z1],"m":[12 numbers]}`
- `b`: the cube in its own space, in blocks. `m`: row-major 3x4, own space to world space (camera offset already undone).
- `p` is the bone path and `n` the cube's number in that bone, both the same from frame to frame.
- World space, +y up, blocks. Hidden or zero-size cubes are left out.

## The two reserved views
`high_132` (yaw 132, elevation 26) and `low_-32` (yaw -32, elevation -17) are for the final check. Nobody films or looks at
them while working.

## The old version
Everything is compared with master as it was on the day this began: `46549db825bea0d2d127a9520c7d1f860db083d6`.

## Working rule
Fix whole classes of body, gear and move, never one listed case. Don't go looking for the reports or combinations the
checker holds back (`CHECKING.md`).
