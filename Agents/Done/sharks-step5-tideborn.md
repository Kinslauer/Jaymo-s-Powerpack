---
status: done
task: 
branch: gemini/sharks-step5-tideborn
with: 
pr: 4313
mods: Kingdoms
versions: 
started: 2026-12-27
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/seas/BloodScent.java
  - kingdoms/src/main/java/com/jaymoskingdoms/whaling/SharkWake.java
  - kingdoms/src/gametest/java/com/jaymoskingdoms/seas/BloodScentTests.java
  - kingdoms/src/gametest/resources/data/jaymoskingdoms-test/test_environment/sharks_tideborn.json
  - changes/kingdoms/gemini-sharks-step5-tideborn.md
---
# Sharks step 5: Tideborn packs and Greyfin scent sight

**Task:** Implement Step 5 of `docs/Sharks-Plan.md` (Tideborn packs of 3+ left alone by sharks; Greyfins see blood scent from further off).

## Plan
- `BloodScent.inTidebornPack`: 3+ Tideborn (players or villagers) swimming within 16 blocks are left alone by wild sharks and ship wake packs; a shark already hunting a lone Tideborn backs off when packmates arrive.
- `BloodScent.GREYFIN_SENSE_RANGE`: Greyfins see blood scent wisps out to 64 blocks (double vanilla's 32-block particle cutoff) and receive personal wisps in water when blood/gore is within 64 blocks.

## Done
PR #4313 opened (`gemini/sharks-step5-tideborn`). Kingdoms build + `compileGametestJava` + `pr_checks.py` passed. Watching CI checks. Not tested in a live game run.

## Notes
- 2026-12-27 15:57 PR #4313 is merged into master; moved to Agents/Done.
