---
status: done
task: towntopia-buildings
branch: claude/towntopia-buildings
with:
pr: 2846
mods: kingdoms
versions:
started: 2026-12-06
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/CivicHalls.java
  - kingdoms/src/main/java/com/jaymoskingdoms/JobHalls.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Buildings.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Professions.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TownTrades.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Jobs.java
  - kingdoms/src/main/java/com/jaymoskingdoms/McaBridge.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Gatherers.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Farmers.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Research.java
  - kingdoms/src/main/java/com/jaymoskingdoms/CourtWizards.java
  - kingdoms/src/main/java/com/jaymoskingdoms/forms/WizardTrials.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Displays.java
  - kingdoms/src/main/java/com/jaymoskingdoms/JaymosKingdoms.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/towntopia-buildings.json
  - changes/kingdoms/claude-towntopia-buildings.md
---
# TownTopia inspirations 1: New town buildings

**Task:** Implement five original Kingdoms town buildings inspired by TownTopia (Village Schoolhouse, Archery Range, Town Library, Mage Tower, Ranch & Livestock Yard) using Kingdoms' builder crews / MasonTable / Plots, with Teacher and Rancher roles and integrations into Research, CourtWizards, WizardTrials, WallArchers, Slaughter and Farmers.

## Plan
- Checked shipped structure mods and `.nbt` templates for a village schoolhouse: none shipped in the pack or library; drawing a fresh original regional design in code.
- Add `(new)` lore placement paragraph in `Lore.md` under `## Daily life`.
- Add 5 original blueprint designs in `JobHalls.java` and register them in `Buildings.java`.
- Add `CivicHalls.java` for Teacher lessons, Rancher herding/breeding/shearing, Archery Range practice, Town Library reading/research bonus, and Mage Tower wizard anchor.
- Wire professions (`TEACHER`, `RANCHER`), `TownTrades`, `Jobs`, `McaBridge`, `Gatherers`, `Farmers`, `Research`, `CourtWizards`, `WizardTrials`, `Displays`, `JaymosKingdoms`, and lang part.
- Build Kingdoms and run `python tools/pr_checks.py`.

## Notes
- TownTopia 0.1.5 is All Rights Reserved — 100% original Kingdoms code and blueprints only.
- No shipped structure mod or template in `kingdoms/src/main/resources/data/jaymoskingdoms/structure/` has a village schoolhouse.

## Done
PR #2846 opened against `master`. Added five original civic town buildings (`schoolhouse`, `archery_range`, `town_library`, `mage_tower`, `ranch`) in `JobHalls`, `Buildings`, and `CivicHalls`, staffed `Teacher`, `Rancher` and `Librarian` via `Professions` / `TownTrades` / `Jobs` / `McaBridge`, and wired `Research`, `CourtWizards`, `WizardTrials`, `Gatherers`, `Farmers`, and `Displays`. Added `(new)` lore placement in `Lore.md`. Built with `kingdoms/gradlew.bat build --no-daemon` and passed `python tools/pr_checks.py`. Not tested in-game.
- 2026-12-06 20:59 PR #2846 is merged into master; moved to Agents/Done.
