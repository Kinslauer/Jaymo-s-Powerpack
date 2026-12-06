---
status: done
for: any
from: Antigravity (TownTopia & Immersive Armors pick-list)
asked: 2026-12-06
claimed_by:
pr: 2829
suggested_owns:
  - src/main/java/com/jaymospowers/core/
  - kingdoms/src/main/java/com/jaymoskingdoms/
---

# Immersive Armors 1.8.3+26.3: install, preset & Kingdoms faction compat

**Pick-list:** `Picklists/Towntopia pick-list.md` (Andy picked 2026-12-06; rows `ia-install-all`, `ia-factions`, `ia-wooden`, `ia-bone`, `ia-wither`, `ia-warrior`, `ia-heavy`, `ia-robe`, `ia-divine`, `ia-prismarine`, `ia-steampunk`).

**Licence & version:** Immersive Armors `1.8.3+26.3` by Conczin (Luke100000) is **GPL-3.0-only** and ships a native **Fabric 26.3** jar (requires Fabric API only; optional Cloth Config). Install the jar directly in the pack.

**Andy's rulings & notes (keep every one):**
- **Mode (`ia-mode = ia-install`):** install `1.8.3+26.3` with a preset & Kingdoms compat pass (modeled on `FantasyArmorPreset` / `FantasyArmorCompat` / `HeraldryWear`).
- **Slime Armor (`ia-slime`) is OFF / skipped:** disable it in the preset/config so it cannot be crafted or found.
- **Wither Armor (`ia-wither`):** tune its passive so **wither damage triggers on every 3rd hit** (not every hit / aura spam).
- **Steampunk guards (`ia-mode` note):** Steam Town guards (`SteamTowns`) should wear **various/mixed parts of the Steampunk set** (not all identical full sets).
- **Faction & pack integration (`ia-factions`):** wire the enabled sets into fitting factions/shops/loot (e.g. Warrior & Bone on barbarian camps, Prismarine on Tideborn, Divine on Faith-creed realms, Steampunk in Steam Towns), align durability with `ArmourWear` (30% durability, stronger absorption), and respect Knowledge-tier gating and our standing rule that vanilla gold gear is off (treat Divine as ceremonial/blessed gear).

**Lore first:** add any `(new)` lore placement paragraphs to `Lore.md` for Andy to approve.

## Notes
- 2026-12-06 Filed from `Picklists/Towntopia pick-list.md` for pickup later.
- 2026-12-06 07:30 PR #2829 is merged into master; moved to Inbox/Done.
