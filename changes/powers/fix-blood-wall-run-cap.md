# fewer blood runs down walls
- **Blood streaking down walls**: every drop of a big spray that hit a wall, and every pool lying by a ledge, started its own run down the face, so a pit wall filled with dozens of streaks and looked like blood pouring through the ground (Andy's screenshot of 2026-12-12). Now one face of one block carries at most 3 runs at a time; past that a splat stays a splat and a pool at the edge pours no new run.
- `BloodWallMark.RUNS_PER_FACE`, `runsOn`, checked in `splat` and `edges`.
- Built by the PR checks; not played.
