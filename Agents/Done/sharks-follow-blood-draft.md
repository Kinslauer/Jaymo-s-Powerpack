---
status: done
task: 
branch: gemini/sharks-follow-blood
with: 
pr: 4292
mods: Kingdoms
versions: 
started: 2026-12-27
owns:
  - docs/Sharks-Plan.md
  - kingdoms/src/main/java/com/jaymoskingdoms/seas/BloodScent.java
  - kingdoms/src/main/java/com/jaymoskingdoms/whaling/Whaling.java
  - kingdoms/src/main/java/com/jaymoskingdoms/PowersCompat.java
  - kingdoms/src/main/java/com/jaymoskingdoms/KitchenCompat.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/LivingEntityHurtMixin.java
  - kingdoms/src/main/resources/data/jaymoskingdoms/tags/entity_type/sharks.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/tags/entity_type/shark_prey_low.json
  - kingdoms/src/main/resources/data/jaymoskingdoms/tags/entity_type/shark_prey_high.json
  - kingdoms/src/gametest/java/com/jaymoskingdoms/BloodScentTests.java
  - kingdoms/src/main/java/com/jaymoskingdoms/whaling/SharkWake.java
  - kingdoms/src/main/java/com/jaymoskingdoms/wild/SharkWays.java
  - changes/kingdoms/gemini-sharks-follow-blood.md
---
# Sharks that follow blood (steps 1-4)

**Task:** Implement Steps 1 to 3 of `docs/Sharks-Plan.md` with Andy's 2026-12-27 answers: blood scent wisps from wounds (not drowning) and severed limbs/viscera in water, prey ranks (never stepping down), neutral wild sharks, bite-and-retreat for sharks that don't already retreat, and chainmail bite-damage reduction (15% per piece).

## Plan
- `docs/Sharks-Plan.md` updated with Andy's answers.
- PR 1 (`gemini/sharks-follow-blood`): Steps 1-3 + limbs & viscera in water.

## Notes
- Lore paragraph "The red thread" added to Lore.md as (new).
- Angling 1.0.1 is CC0 (1.19.2). The version in the video isn't public: ideas only.
- Andy's Q4: only breeding as the later extra, designed to apply elsewhere too.

## Done
PR #4292 opened (`gemini/sharks-follow-blood`), Kingdoms build + `compileGametestJava` + `pr_checks.py` passed. Watching CI checks. Not tested in a live game run.

Review fixes pushed 2026-12-27 (215e8332de): seven faults fixed, `SharkWays`' hunt of the merely hurt gives way to scent, ship packs follow prey ranks (step 4), game tests added. Waiting on CI. Not tried in game.
- 2026-12-27 07:47 PR #4292 is merged into master; moved to Agents/Done.
