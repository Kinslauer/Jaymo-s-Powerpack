---
status: done
task: blastfx-3
branch: claude/zen-tesla-uigimg
with: 
pr: 2421
mods: kingdoms
versions: 
started: 2026-11-30
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/BlastWave.java
  - kingdoms/src/main/java/com/jaymoskingdoms/sailing/Bombardment.java
  - kingdoms/src/main/java/com/jaymoskingdoms/sailing/ImpactFx.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/fifth/ExplosionRingMixin.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/inhabitants/Concussed.java
---
# Blast effects 3: bodies and ground

**Task:** patch 3 of Picklists/BlastFx-Plan.md (w-lift, w-concussion, w-thrown).

## Notes
- No Powers change: TerrainReturn never covered cannon craters.
- Pre-existing gap flagged on the PR: cannon craters aren't noted in BlastMend/Craters; only thrown blocks are.
- 2026-11-30 05:32 PR #2421 is merged into master; moved to Agents/Done.
