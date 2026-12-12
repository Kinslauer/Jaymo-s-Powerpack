---
status: done
task: Meteor impacts carve a crater and leave lasting burning ground (Andy's night-desert gif)
branch: meteor-burning-craters
with: Claude Code (side session)
pr: 2835 (merged 23036ca5)
mods: powers, kingdoms
versions:
started: 2026-12-06
owns:
  - src/main/java/com/jaymospowers/core/BurningGround.java
  - src/main/java/com/jaymospowers/core/SmoulderingGroundBlock.java
  - src/main/java/com/jaymospowers/power/gravity/GravityMeteorCrater.java
  - src/main/java/com/jaymospowers/power/gravity/GravityMeteor.java
  - src/main/java/com/jaymospowers/power/gravity/GravityMeteorSweep.java
  - src/main/java/com/jaymospowers/power/xenoform/FallingStars.java
  - src/main/java/com/jaymospowers/core/TerrainReturn.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Starfall.java
  - kingdoms/src/main/java/com/jaymoskingdoms/PowersCompat.java
---
# Meteor craters dug and left burning

**Task:** Andy wants meteor impacts to carve a real crater and leave burning ground that lasts (his gif: a night desert strewn with fires and smoke).

## Plan
- Smouldering Ground block (infiniburn, cools to blackstone in ~10 min on random ticks) + BurningGround.light helper (no fire near anything that catches).
- Gravity Meteor: bowl dug under the blasts, crater no longer mended; falling stars and Kingdoms Starfall light fires.

## Notes
- Andy picked Gravity Meteor, falling stars, Starfall; crater stays for good; ~10 minutes.

## Done
Merged as PR #2835. Gravity Meteor digs a bowl and its crater stays; falling stars and Starfall light smouldering ground that burns ~10 min. Builds pass; not played in game (bowl look, spread safety, cooling time, tick cost).
