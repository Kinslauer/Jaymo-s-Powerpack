---
status: merged
task: mythos-k1
branch: claude/mythos-k1
with: 
pr: 2593
mods: kingdom
versions: 
started: 2026-12-02
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/Armory.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/armory/crested_bronze.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/armory/heavy_bronze.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/equipment/crested_bronze.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/equipment/heavy_bronze.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/items/crested_bronze_*.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/items/heavy_bronze_*.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/models/item/crested_bronze_*.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/models/item/heavy_bronze_*.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/textures/
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/bronze.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/recipe/crested_bronze_*.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/recipe/heavy_bronze_*.json
  - kingdoms/src/main/resources/data/minecraft/tags/item/head_armor.json
  - kingdoms/src/main/resources/data/minecraft/tags/item/chest_armor.json
  - kingdoms/src/main/resources/data/minecraft/tags/item/leg_armor.json
  - kingdoms/src/main/resources/data/minecraft/tags/item/foot_armor.json
  - tools/gen_bronze_assets.py
  - tools/gen_bronze_textures.py
  - tools/add_bronze_tags.py
  - changes/kingdoms/claude-mythos-k1.md
---
# mythos-k1: Bronze panoplies

**Task:** Add two new armour sets to the Kingdoms armory: crested bronze (light) and heavy bronze (heavy), the Pillared folk's old-age panoplies.

## Plan
- Two new ArmorMaterials in Armory.java (CRESTED_BRONZE, HEAVY_BRONZE)
- 3D helm models (armory/*.json, head only with crest)
- Vanilla-style worn layers (equipment/*.json)
- Item files, models, textures, recipes, tags, lang keys
- Change note

## Notes
- Textures are placeholders (to be replaced with Mythos-derived art)
- 3D helm models are basic geometry (not from Mythos source)
- Snatcher weight hook deferred to k3
- Banner patterns deferred
- NPC gear assignment (TombGuard, OldRuler) depends on k2

## Done
Two new armour sets in the Kingdoms armory: crested bronze (light, for the line) and heavy bronze (heavy, for the consul and his guard). Each has 4 pieces with 3D raised helm pieces over vanilla-style worn layers.

Not tested in game: 3D model appearance (placeholder geometry), balance values, snatcher weight hook (k3), banner patterns, NPC gear assignment (k2).
- 2026-12-09 00:10 Board cleanup (Claude, Andy: "clean the board up"): PR closed as superseded; the work merged as #2621 (Inbox task done); moved to Agents/Done.
