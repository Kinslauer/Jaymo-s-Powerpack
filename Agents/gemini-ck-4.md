---
status: in-review
task: ck-4-land-blocks-animals
branch: gemini/ck-4-land-blocks-animals
with: 
pr: 4164
mods: Kingdoms
versions: 
started: 2026-12-25
owns:
  - tools/mcstructure_to_nbt.py
  - kingdoms/tools/gen_ck4_assets.py
  - kingdoms/src/main/java/com/jaymoskingdoms/blossomland/BlossomWilds.java
  - kingdoms/src/main/java/com/jaymoskingdoms/blossomland/BlossomAnimals.java
  - kingdoms/src/main/java/com/jaymoskingdoms/blossomland/GreatBear.java
  - kingdoms/src/main/java/com/jaymoskingdoms/blossomland/DarkBambooBlock.java
  - kingdoms/src/main/java/com/jaymoskingdoms/blossomland/BlossomTemplateFeature.java
  - kingdoms/src/main/java/com/jaymoskingdoms/lands/Lands.java
  - kingdoms/src/main/java/com/jaymoskingdoms/seas/Mohknee.java
  - kingdoms/src/main/java/com/jaymoskingdoms/equestrian/Breed.java
  - kingdoms/src/main/java/com/jaymoskingdoms/equestrian/Equestrian.java
  - kingdoms/src/main/java/com/jaymoskingdoms/equestrian/BreedGifts.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/equestrian/HorseLooks.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/inhabitants/InhabitantsClient.java
---
# ck-4: Mohknee's five new lands, blocks, features, great bear and war horse

**Task:** Port theblackchimera's five biomes (under our own names), fir wood set, dark bamboo, pampas grass, trees/bushes/rocks/fallen logs, great bear + cubs + bear meat, and war horse breed onto Mohknee.

## Plan
- Write `tools/mcstructure_to_nbt.py` and convert ck-4's 28 natural `.mcstructure` templates to Java `.nbt`.
- Add fir wood set (10 blocks), dark bamboo, pampas grass, tall pampas grass, and raw/cooked bear meat with his textures.
- Add the five Mohknee biomes (`banner_meadows`, `plume_plains`, `high_fir_woods`, `rimeleaf_woods`, `spider_lily_vale`) in `Lands.java` + worldgen JSONs + `Mohknee.colour`.
- Add `GreatBear` (BlossomAnimal + GeoEntity, mother + cubs, three rules) and `Breed.CLAN_CHARGER` (war horse breed on Mohknee with coats and Rider gift).
- Add `(new)` entries to `Lore.md`, build, run `pr_checks.py`, open PR.

## Notes
- 2026-12-25: Started on `gemini/ck-4-land-blocks-animals` from `origin/master`.

## Done
PR #4164 open. Players get five new Mohknee wilds (Banner Meadows, Plume Plains, High Fir Woods, Rimeleaf Woods, Spider-Lily Vale), 27 converted natural features, the Fir wood set, Dark Bamboo, Pampas Grass & Tall Pampas Grass, the Great Bear with cubs and bear meat, and the Blossom Charger warhorse breed. Compiles cleanly and passes `pr_checks.py`; not yet played in-game.
