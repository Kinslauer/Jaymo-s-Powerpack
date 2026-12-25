---
status: in-review
task: ck-5-places
branch: gemini/ck-5-places
with: 
pr: 4166 
mods: Kingdoms
versions: 
started: 2026-12-25
owns:
  - kingdoms/tools/gen_ck5_places.py
  - kingdoms/src/main/java/com/jaymoskingdoms/blossomland/BlossomPlaces.java
  - kingdoms/src/main/java/com/jaymoskingdoms/BlossomVillages.java
---
# ck-5: Mohknee fortresses, castles, war camps, village pieces, cemeteries and lone pagodas

**Task:** Convert theblackchimera's fortresses, Japanese castle, war camps, village markets/wells/pens/decors, cemeteries, and lone pagoda + bamboo patch to Java `.nbt` and place them across Mohknee.

## Plan
- Convert all ck-5 `.mcstructure` files to Java `.nbt` via `tools/mcstructure_to_nbt.py` and `kingdoms/tools/gen_ck5_places.py` (no raw Bedrock files committed; skip villagers, iron golem, training dummy, steel scrap/molten steel, damage numbers).
- Place clan forts (crimson/ebon seats), outlaw castle, high castle (`japanese_castle`), war camps (`japanese_camp`), ruined cemetery, and lone pagoda (+ bamboo patches) on Mohknee via `jaymoskingdoms:ready_steading` structures and structure sets.
- Add `BlossomPlaces` hooked into `BlossomVillages` to add his markets, wells, animal pens, decors, and clan cemeteries beside Blossom villages.
- Add `(new)` entries to `Lore.md`, build, run `pr_checks.py`, open stacked PR on top of ck-4.

## Notes
- 2026-12-25: Started on `gemini/ck-5-places` branched from `gemini/ck-4-land-blocks-animals` (PR #4164).

## Done
PR #4166 open (stacked on PR #4164). Players get 36 converted Mohknee structures: crimson & ebon clan forts, outlaw castle, high castle (`japanese_castle`), crimson & ebon war camps (`japanese_camp`), ruined cemeteries, lone pagodas with bamboo patches, plus markets, wells, fir-fenced animal pens, decors and clan cemeteries beside Blossom villages. Compiles cleanly and passes `pr_checks.py`; not yet played in-game.
