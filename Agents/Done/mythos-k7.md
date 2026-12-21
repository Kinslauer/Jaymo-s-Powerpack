---
status: merged
task: mythos-k7
branch: claude/mythos-k7
with: 
pr: 2594
mods: kitchen
versions: 
started: 2026-12-02
owns:
  - kitchen/src/main/java/com/jaymoskitchen/mythos/
  - kitchen/src/main/java/com/jaymoskitchen/JaymosKitchen.java
  - kitchen/src/main/resources/assets/jaymoskitchen/models/
  - kitchen/src/main/resources/assets/jaymoskitchen/lang/en_us.json
  - changes/kitchen/mythos-k7.md
---
# mythos-k7: Olives, oil, amphora, marble, wine courage

**Task:** C1-C5 (Kitchen + Kingdoms placement). Olive tree and wood set; olives sealed in an amphora and fired to oil; oil marinates food and fuels lamps; marble family; wine gives boldness.

## Plan
- Kitchen items: olive, amphora (data component), olive oil, wine
- Kitchen blocks: marble family (5), olive tree set (4)
- Boldness MobEffect (10s marker)
- Biome features for olive saplings in plains/savanna
- Kingdoms placement: NOT IMPLEMENTED

## Notes
- 2026-12-02: Built Kitchen side only. Boldness is a marker effect (no knockback reduction). Amphora furnace recipe and oil marinate are stubs. No textures. Kingdoms placement not done.
- 2026-12-02 (round 2): All 6 review points addressed. Worldgen data files created; marble no longer ignites by lava; tree blocks are real (SaplingBlock, LeavesBlock, RotatedPillarBlock); oil marinates food (modifies FoodProperties); boldness gives Resistance I; furnace recipe for amphora→oil; blockstates, loot tables, recipes, and placeholder textures for all blocks and items. Pushed as 52f888f11a. CI checks not yet triggered on GitHub; set in-review once they pass.

## Done
Compiles; not tested in game yet. New Kitchen items: olive (food), amphora (holds 0-4 olives), olive oil (marinate stub), wine (boldness effect). Marble family: 5 blocks. Olive tree: log, planks, leaves, sapling. Kingdoms placement not implemented.
- 2026-12-09 00:10 Board cleanup (Claude, Andy: "clean the board up"): PR closed as superseded; the work merged as #2620 (Inbox task done); moved to Agents/Done.
