---
branch: claude/incursion-stripped
pr: 4403
status: done
updated: 2026-12-29
---

# Incursions Step 9: The stripped world

Implements Step 9 of `Picklists/Incursions-SecretWars-Plan.md` (row `^iw-stripped`):
- Added `Incursion.Kind.STRIPPED` (1 in 5 non-Wroth incursions in `Comings`, plus `/incursion start <world> stripped`).
- Added 5th planet disc in `tools/gen_falling_world.py` -> `falling_world.png`, updated 5-cell UVs in `FallingWorldClient` and clamp in `WorldsBurst`.
- Added stripped terrain & gutted city (`cityZ = -Landing.APART`) in `FallingWorldFeature` and `FallingCity`, plus the raiders' camp at `(dx=0, dz=-1)` with dark tents, soul campfire, lookout scaffold, and salvage chests with a spyglass.
- Updated `Landing`: silent streets until the camp is found (`site.shown() != 0`), three powered raider captains (`CAMP_STANDS`, `falling_world.raider.0..5`, spotted barks), iron-chestplate armoured raiders (`Landing.soldier`).
- Updated `Raids` (slightly tighter raid cadence from a stripped world), `Endings` (dedicated stripped pushed/broken messages, no innocent karma penalty, no stars out, no survivor grudge), and Kingdoms `SkyTalk` (`people.stripped.0..2`).
- Added game test `IncursionTests#aStrippedWorldHasACampItsOwnCrewAndCostsNoInnocentKarma`.

## Notes
- 2026-12-29 20:28 PR #4403 is merged into master; moved to Agents/Done.
