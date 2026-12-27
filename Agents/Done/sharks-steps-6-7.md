---
status: done
task: 
branch: gemini/sharks-step6-species
with: codex (PR #4318 for step 8)
pr: 4319
mods: Powers, Kingdoms
versions: 
started: 2026-12-27
owns:
  - src/main/java/com/jaymospowers/fishing/Species.java
  - src/main/java/com/jaymospowers/fishing/SpeciesSizes.java
  - src/main/java/com/jaymospowers/fishing/FishSpecies.java
  - src/main/java/com/jaymospowers/fishing/WildFish.java
  - src/main/java/com/jaymospowers/fishing/SharkPupBucketItem.java
  - src/client/java/com/jaymospowers/client/fishing/FishShapes.java
  - src/gametest/java/com/jaymospowers/fishing/SharkSpeciesTests.java
  - kingdoms/src/main/resources/data/jaymoskingdoms/tags/entity_type/sharks.json
  - changes/powers/gemini-sharks-step6-species.md
  - changes/kingdoms/gemini-sharks-step6-species.md
---
# Sharks steps 6 & 7: new species, biting, and bucketed pups

**Task:** Implement Steps 6 & 7 of `docs/Sharks-Plan.md` (Porbeagle, Oceanic Whitetip, Tiger Shark, biting, and bucketed growing pups), split with Codex implementing Step 8 (reusable data-driven breeding) in PR #4318.

## Done
PR #4319 opened (`gemini/sharks-step6-species`), Powers build + `compileGametestJava` + `pr_checks.py` passed. Watching CI on #4319 and #4318. Not tested in a live game run.

Reviewed and fixed 2026-12-27 (2eed0c0d1c): only big sharks fight back, scent passes pups, breeding through the shared rules (#4318, merged), art from the generator, pup bucket is a real fish bucket, real bite/breeding tests. Waiting on CI. Not played.

## Notes
- 2026-12-27 16:31 PR #4319 is merged into master; moved to Agents/Done.
