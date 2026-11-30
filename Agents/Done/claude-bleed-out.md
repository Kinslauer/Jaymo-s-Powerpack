---
status: done
task: bleed-out-coma, bleed-out-npc-items
branch: claude/bleed-out-coma, claude/bleed-out-npc-items
with:
pr: 2422, 2423
mods: powers, kingdoms
versions:
started: 2026-11-30
owns:
  - src/main/java/com/jaymospowers/core/wounds/BleedComa.java (new), Downed.java, DownedStruggle.java, Resting.java
  - src/main/java/com/jaymospowers/JaymosPowers.java (one attachment holder), lang/parts/wounds.json
  - kingdoms/src/main/java/com/jaymoskingdoms/FaintWakers.java, KitchenCompat.java, Approaches.java (NOT_FOOD shared)
  - kingdoms lang part faint_handing.json (new)
---
# Bleed-out brink and coma; NPCs hand over food and water

**Task:** Andy (2026-11-23): bleeding out is a death; brought back from the brink, a coma until fed, watered and put
to bed. Split: villagers who help a fainted player hand over real items and lend (and ask back) waterskins.

## Done
- PR #2422 (Powers): `BleedComa`. Brink of 60 s after running dry; revive + every cut bound → coma; else death by
  bleeding through Mortality. Coma: food/drink used on the body (remainders back to the giver), carrier + bed lays
  them in, fed + watered + in bed → hold sneak 3 s to wake. Bed/fire dry rules folded in.
- PR #2423 (Kingdoms): FaintWakers hand a bottle/food from their pack; waterskin lent, asked back at 20 s or on
  walking off, returned by using it on them; "nothing on me" lines.
- Both built locally (gradlew build) and pass pr_checks. Not played.

## Notes
- 2026-11-30 05:32 PR #2422 is merged into master; moved to Agents/Done.
