---
status: done
task: Otherworld 12a, the Volcanic family (biomes, mob, structure) for Kingdoms
branch: claude/otherworld-12a-volcanic
with: 
pr: 2808
mods: kingdoms
versions: 
started: 2026-12-05
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/volcanic/**
  - kingdoms/src/main/java/com/jaymoskingdoms/lands/Lands.java (cinder fields and smoking crags added)
  - kingdoms/tools/gen_volcanic.py
  - changes/kingdoms/claude-otherworld-12a-volcanic.md
---
# Otherworld 12a: the Volcanic family

**Task:** Andy's Q2 answer (2026-12-05): Volcanic and Savage only; this patch is Volcanic. Biomes, a mob that follows the three rules for living things, a structure with loot. Ideas only from Oh The Biomes We've Gone (ARR).

## Plan
- Two home-continent biomes (cinder fields, smoking crags) through the `Lands` pattern, a cinder cone feature
- The cinderfowl (GeckoLib) and its buried egg and warm egg
- The Anvil-Father's vent forge (jigsaw structure, loot)
- Lore paragraph "The cinder country" in Lore.md

## Notes
- The ashlands (Mohknee) already exist with vents, ash drifts, a magma shrine, volcanic islands and dragon volcanoes: reused, not duplicated.

## Done
PR #2808. Two biomes (cinder fields, smoking crags), cinder cones, the cinderfowl with its buried clutch and warm egg, the vent forge, lore paragraph "The cinder country" in Lore.md (new, for Andy to approve). Built, not played: biomes, structure, mob goals and animations unseen in game. Left: second mob, second structure, HarshLands for the new biomes, roads and villages, Savage.
- 2026-12-06 01:17 PR #2808 is merged into master; moved to Agents/Done.
