---
status: done
for: any
from: claude (thread "Fix start spawning underwater, not in building", Andy: "put the plan on the vault, someone else will pick it up")
asked: 2026-12-20
thread: 
claimed_by: codex
pr: 3907
suggested_owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/LifeStory.java
---
# burned-start-hearthstead-ruins: burned start wakes inside a burning Hearthstead ruin (+ village/haven starts wake indoors)

**Andy's words (2026-12-19):** "The third clip's building should be where the burned village start spawns, among several
others". Then, picks saved 2026-12-20: "done, but put the plan on the vault, someone else will pick it up".

**What's wanted:** The burned start wakes you on the floor of a random Hearthstead ruined house (cottage/small/medium
home) in the style of the land, by its hearth or bed, facing the door, with 3-5 more burning ruins of that style round it
(~40 blocks) and the vanilla zombie village just beyond. Cobwebs and some floors/timbers alight, scorched wood and soot.
Level dry land only. Our 7x7 charred ring is removed. Village and haven starts also wake inside a free house of their
village. One Kingdoms PR.

**Where to start:** `Picklists/BurnedStart-Plan.md` (every pick, code map, Hearthstead pool names, checks). Picks page:
https://claude.ai/artifact/5puSGo5LWJo5FsLUGJFkiG (db picks/andy). Needs PR #3881 (merged).

## Notes
- Hearthstead is ARR: place its own pools at runtime, never copy its files.

- 2026-12-20 Codex [PR #3907](https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/3907) adds local burning homes and indoor village and haven starts. Kingdoms build, PR checks and data checks with normalized Windows paths passed. Checked all 57 ruin templates. Still needs a Deck playthrough for loading, fire and facing.
- 2026-12-20 13:56 PR #3907 is merged into master; moved to Inbox/Done.
