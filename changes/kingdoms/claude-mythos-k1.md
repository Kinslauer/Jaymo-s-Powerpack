# mythos-k1: Bronze panoplies

## What changed

Added two new armour sets to the Kingdoms armory: **crested bronze** (light) and **heavy bronze** (heavy), the Pillared folk's old-age panoplies.

- `kingdoms/src/main/java/com/jaymoskingdoms/Armory.java` — two new `ArmorMaterial`s and their registration
- `kingdoms/src/main/resources/assets/jaymoskingdoms/armory/crested_bronze.json` — 3D helm model (head only, crest taller)
- `kingdoms/src/main/resources/assets/jaymoskingdoms/armory/heavy_bronze.json` — 3D helm model (head only, crest taller)
- `kingdoms/src/main/resources/assets/jaymoskingdoms/equipment/crested_bronze.json` — vanilla-style layer asset
- `kingdoms/src/main/resources/assets/jaymoskingdoms/equipment/heavy_bronze.json` — vanilla-style layer asset
- `kingdoms/src/main/resources/assets/jaymoskingdoms/items/*.json` — item files for all 8 pieces
- `kingdoms/src/main/resources/assets/jaymoskingdoms/models/item/*.json` — item models for all 8 pieces
- `kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/armory/*.png` — armory textures (placeholder)
- `kingdoms/src/main/resources/assets/jaymoskingdoms/textures/entity/equipment/*.png` — worn layers (placeholder)
- `kingdoms/src/main/resources/assets/jaymoskingdoms/textures/item/*.png` — item icons (placeholder)
- `kingdoms/src/main/resources/data/jaymoskingdoms/recipe/*.json` — crafting recipes
- `kingdoms/src/main/resources/data/minecraft/tags/item/*.json` — armour slot tags
- `kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/bronze.json` — lang keys
- `tools/gen_bronze_assets.py` — asset generation script
- `tools/gen_bronze_textures.py` — texture generation script

## Not tested

- In-game appearance of the 3D helm models (placeholder geometry, not from Mythos)
- In-game balance of the new sets' durability and defence values
- Snatcher weight hook (deferred to k3)
- Banner patterns (deferred)
- NPC gear assignment (TombGuard, OldRuler) — depends on k2
