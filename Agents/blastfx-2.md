---
status: done
task: blastfx-2
branch: claude/zen-tesla-uigimg
with: 
pr: 2416
mods: kingdoms
versions: 
started: 2026-11-30
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/sailing/ImpactFx.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/ImpactFxClient.java
  - kingdoms/src/main/java/com/jaymoskingdoms/sailing/Bombardment.java
  - kingdoms/src/main/java/com/jaymoskingdoms/sailing/ShipShot.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Cannonball.java
  - kingdoms/src/main/java/com/jaymoskingdoms/SiegeStone.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/sailing/UnderwaterBlastMixin.java
---
# Blast effects 2: water, shot looks and fire

**Task:** patch 2 of Picklists/BlastFx-Plan.md (fx-water, fx-grape-chain, fx-embers, w-underwater).

## Notes
- Cloud session; JDK 25 fetched per tools/cloud-agent/agents/powerpack-builder.md.

## Done
Merged as #2416 (2026-11-30). Water splash column and ring, grape kicks, chain splinters, shell embers, smaller craters under water. Vanilla underwater explosions left as vanilla (Andy). Not played.
