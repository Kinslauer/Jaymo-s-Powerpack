---
status: done
for: any
from: Antigravity (TownTopia & Immersive Armors pick-list)
asked: 2026-12-06
claimed_by: towntopia-buildings
pr: 2846
suggested_owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/Buildings.java
  - kingdoms/src/main/java/com/jaymoskingdoms/JobHalls.java
---

# TownTopia inspirations 1: New town buildings (Schoolhouse, Archery Range, Library, Mage Tower, Ranch)

**Pick-list:** `Picklists/Towntopia pick-list.md` (Andy picked 2026-12-06; rows `tt-school`, `tt-archery-range`, `tt-library`, `tt-mage-tower`, `tt-ranch`).

**Licence:** TownTopia 0.1.5 is **All Rights Reserved** — **ideas only.** Never copy its code, blueprints, models, textures, sounds or text. Build 100% original Kingdoms designs and code.

**Andy's rulings & notes (keep every one):**
- **Placement (`placement = builder-crew`):** use our **existing method of designation** — Kingdoms' own builder crews (`Buildings`, `JobHalls`) and `MasonTable` / `Areas` plots. Do NOT add TekTopia/TownTopia item-frame room tokens.
- **Village Schoolhouse (`tt-school`):** **find a template before building anything** (check shipped structure mods/templates first before drawing a fresh design in code). Distinct from `SchoolHalls` (Weapon Forms fighting schools). Includes desks/chairs and a Teacher job site for village children.
- **Archery Range (`tt-archery-range`):** outdoor shooting yard with target lanes beside `Buildings::barracks` / `JobHalls::trainingHall`, ready for `WallArchers` and town archers.
- **Town Library (`tt-library`):** dedicated reading hall with shelves, tables and lecterns (distinct from `Library.java`, which is the masons' pattern-book catalogue), wired into `Research`.
- **Mage Tower (`tt-mage-tower`):** tower building for `CourtWizards` and town mages (`Spellcraft`, `WizardTrials`).
- **Ranch & Livestock Yard (`tt-ranch`):** upgrades our basic `Buildings::pen` into a full fenced livestock yard with gates, feed storage and a Rancher role alongside `Slaughter` and `Farmers`.

**Lore first:** add any `(new)` lore placement paragraphs to `Lore.md` for Andy to approve.

## Notes
- 2026-12-06 Filed from `Picklists/Towntopia pick-list.md` for pickup later.
- 2026-12-06 20:59 PR #2846 is merged into master; moved to Inbox/Done.
