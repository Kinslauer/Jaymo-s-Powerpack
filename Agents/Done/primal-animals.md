---
status: done
task: Primal's eagles, deer and other behaviours
branch: claude/project-thread-lmx201
with: 
pr: 4040
mods: kingdoms, kitchen, powers
versions: 
started: 2026-12-23
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/primal/
  - kingdoms/src/client/java/com/jaymoskingdoms/client/primal/
  - kingdoms/src/main/java/com/jaymoskingdoms/ShyDeer.java
  - kingdoms/src/main/java/com/jaymoskingdoms/wild/BearWays.java
  - kingdoms/src/main/java/com/jaymoskingdoms/wild/LionPride.java
  - kingdoms/src/main/java/com/jaymoskingdoms/wild/SnakeWays.java
  - kingdoms/src/main/java/com/jaymoskingdoms/wild/SharkWays.java
  - kingdoms/src/main/java/com/jaymoskingdoms/wild/WalrusWays.java
  - kingdoms/src/main/java/com/jaymoskingdoms/wild/Postures.java
---
# Primal animals

**Task:** Andy: "can we get these eagles and deer / other behaviors?" (Primal, MIT). All 26 rows, five patches.

## Plan
- `docs/Primal-Plan.md`

## Notes
- Patch 1 is the deer.
- Patch 2 is the harpy and Philippine eagles. `EagleMind` flies any `Mob` through an `EagleBody`.
- Patch 3 gives it to Cube's and Alex's eagles (`EagleGuest`, two mixins). `HuntWays` and `FishEaters` send them on errands
  through `EagleMind.send` and leave a `busy` one alone. A raised bald eagle gets Alex's own goals back; `PrimalEagles.mind`
  is null for it. Raising, the leg band and orders are `EagleBond` and `EagleKeep`.
- Patch 4 is `wild/BearWays`, `LionPride`, `SnakeWays`, `SharkWays`, `WalrusWays`, on the tags `nature/honey_eaters`, `lions`,
  `snakes`, `sharks` and `walruses`. `Postures` holds any mob in a pose and `client/wild/PostureDraw` turns its whole drawn body.
- `OffRoofs` moves any walker spawned on a tree or a roof: chicks with a nest are let be (`EagleNests.nestling`).
- Patch 5 is the cassowary (`PrimalCassowary`) and the log snake (`PrimalSnake`). `HeapedNest` is the block under both kinds of
  nest. A snake in a log or round a neck is kept as its saved tag (`LogSnake.stow`, `unstow`); hollow logs are points of
  interest, which `ShyDeer` doesn't take for people's places.
- Merged 2026-12-24 (PR #4040), every game test green, not played yet. The three lore paragraphs are approved (Andy, 2026-12-24).
- 2026-12-24 01:57 PR #4040 is merged into master; moved to Agents/Done.
