---
status: done
task: The Reason teaser in the game, part 1 (the frozen field's opening and ending)
branch: claude/project-thread-hgxy4z
with: 
pr: 4035
mods: Kingdoms, Powers
versions: 
started: 2026-12-23
owns:
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/TeaserField.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/TeaserKnight.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/FilmHarnessLayer.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/films/FilmArrow.java
  - kingdoms/src/main/java/com/jaymoskingdoms/films/FilmFields.java
  - kingdoms/tools/bake_teaser_knight.py
  - kingdoms/tools/teaser_moves.py
---
# The Reason teaser in the game, part 1: the frozen field

**Task:** Andy (2026-12-23): "can you do an in game render for both now?". After The Long Defence (PR 4027), the teaser
in parts, each merged: first the frozen field's opening and ending (36 s), by command only, on the world's own land.

## Notes
- Andy's answers: Decisions.md 2026-12-23 ("Both films, drawn by the game" and the part-1 picks: both commands, about
  300 figures, the film's own actor bodies in the pack's harness, always a clear dawn).
- Built on PR 4027's branch head, so its PR opens once 4027 is merged. Until then the work is one local commit, saved
  as a patch in the project files (art-overhaul/reason-teaser/in-game/teaser-field-part1.patch.gz).
- Change notes: changes/kingdoms/teaser-frozen-field.md, changes/powers/teaser-frozen-field.md.

## Done
- `/kingdom film teaser` and `/kingdom film place teaser`. Played in a dev game in the cloud on flat and on normal
  land, in low-end mode (130 in the lines, 27 marching; 236 and 40 otherwise), and skipped from inside the stopped clock.
- Not tested: shader packs, a real graphics card, sound by ear, a second player, the full pack, a field with a hill
  at its far end, a field among trees.
- Found while testing on normal land, in the pack's own code (reported to the coordinator, not fixed here):
  `Crow.checkSpawn` reads biomes outside the region being generated (the game throws a ReportedException, not an
  IllegalStateException); `Beaver` has a tempt goal and no TEMPT_RANGE attribute.
- Next part (Kingdoms, eight shots): nine questions asked on a saved pick page
  (https://claude.ai/artifact/TZYqHHArE75AD5LSf41jHx). Nothing of it is built until Andy answers.
