---
status: in-review
task: double the safe fall height for players and every NPC/mob
branch: claude/double-safe-fall
with: 
pr: https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2371
mods: powers
versions: 
started: 2026-11-29
owns:
  - src/main/java/com/jaymospowers/core/SafeFall.java
  - changes/powers/double-safe-fall.md
---
# Double safe fall

**Task:** Andy: "can you double the distance in which players and npcs take fall damage? it's currently too punishing."

## Plan
- One transient modifier on `minecraft:safe_fall_distance` worth the entity's base (Powers `core/SafeFall`, ENTITY_LOAD), so every living entity's safe fall is 2x its base; perks stay on top unscaled.

## Notes
- Everything in the repo that predicts fall damage reads the attribute, so it follows. Pathing drop heights left alone.

## Done
Built in CI; not played.
