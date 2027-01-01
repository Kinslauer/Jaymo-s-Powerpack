---
status: done
task: 
branch: claude/project-thread-ba5jv8
with: 
pr: 4633
mods: powers
versions: 
started: 2027-01-01
owns:
  - src/main/java/com/jaymospowers/core/finisher/scene
---
# Spider-Man 2 finishers

**Task:** new attacks based on two Spider-Man 2 videos, 38 picked by Andy on a picks page, in four PRs.

## Notes
- Two-body moves: `core/finisher/scene` (Scene = the keys, Stage = where it's laid), drawn by `client/finisher/ScenePose`. Preview without the game: `python3 tools/scene_preview.py OUT NAMES --frames 18`. Film: `SCENE_SHOTS=wild|suit|ambush|all` with `SceneShots`.
- Whose move: `BodyFinishers` (web, suit, arms), `Ambushes` (what a spot offers), `Wilds` (fliers, beasts, big ones), `Together` (two players), `core/wounds/MobScenes` (done to you).

## Done
- #4614 web finishers, #4621 stealth takedowns and surroundings, #4627 symbiote and Octo arms, #4633 two players, beasts, big foes, and done to you.
- Not played by Andy. Not tried: two real clients together, a giant, a vex, MCA villagers, GeckoLib foes, low-end mode.
- 2027-01-01 07:11 PR #4633 is merged into master; moved to Agents/Done.
