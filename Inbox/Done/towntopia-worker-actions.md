---
status: done
for: any
from: Antigravity (TownTopia & Immersive Armors pick-list)
asked: 2026-12-06
claimed_by: towntopia-worker-actions
pr: 2868
suggested_owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/WorkScenes.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TownWork.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Slaughter.java
---

# TownTopia inspirations 3: Worker routines, storage stock orders, drills, magic rounds & kidnapper raids

**Pick-list:** `Picklists/Towntopia pick-list.md` (Andy picked 2026-12-06; rows `tt-farmer-wash`, `tt-lead-strays`, `tt-archer-practice`, `tt-guard-drills`, `tt-cleric-rounds`, `tt-druid-handoff`, `tt-mage-lights`, `tt-enchanter-orders`, `tt-smith-recycle`, `tt-stock-orders`, `tt-fetch-supplies`, `tt-bell-runner`, `tt-kidnap-raid`).

**Licence:** TownTopia 0.1.5 is **All Rights Reserved** — **ideas only.** Never copy its code, models, animations, textures, sounds or text.

**Andy's rulings & notes (keep every one):**
- **UI (`ui-home = existing-ui`):** standing stock orders ("always keep 16 bread", etc.) live inside our existing town UIs (`TownLedger` / storehouse interaction), not a separate new screen.
- **Farmers getting muddy & washing (`tt-farmer-wash`):** farmers accumulate visible dirt over a shift and wash at water cauldrons (muddying the cauldron until refilled by bucket).
- **Leading stray animals on a real lead (`tt-lead-strays`):** Ranchers and `Slaughter` butchers attach a real lead to walk stray/chosen livestock through gates (keeping the standing rule that animals inside houses/shops still get shooed).
- **Archers practicing & recovering arrows (`tt-archer-practice`):** off-duty `WallArchers` / town archers shoot volleys at the Archery Range and walk downrange to recover arrows.
- **Barracks squad drills & day/night shifts (`tt-guard-drills`):** extend `GuardDrills` to guard-to-guard barracks formation drills under a captain and explicit day/night watch shifts.
- **Cleric daily rounds & shelter care (`tt-cleric-rounds`):** extend `ClericHeals` / `TownTrades` healers with peaceful rounds checking bruised villagers and tending sheltered folk during/after raids.
- **Druid & Miner handoff (`tt-druid-handoff`):** a town druid replants saplings around woodcutters' clearings and steps into dug-out `Mines` / `ShaftMiners` shafts to slowly regrow stone/ore veins while the miner waits.
- **Town Mage dusk lights (`tt-mage-lights`):** `CourtWizards` / town mages walk out at dusk to place temporary mana lights in dark spots and practice casting at their tower by day.
- **Enchanter trance & book orders (`tt-enchanter-orders`):** visible glowing trance work scene in `WorkScenes` fulfilling book orders from `Storage` (respecting Knowledge Level 3 enchanting unlock).
- **Blacksmith gear recycling (`tt-smith-recycle`):** extend `WorkScenes` / `SmithMending` to melt worn-out or surplus iron/bronze gear back into ingots at the forge.
- **Storage stock orders & tool fetching (`tt-stock-orders`, `tt-fetch-supplies`):** target-stock minimums on `Storage` / `Storehouse` guiding `TownWork`, and `Workers` physically walking to storage to fetch fresh tools/supplies (pausing with a thought bubble if out).
- **Lookout bell runner & kidnapper raids (`tt-bell-runner`, `tt-kidnap-raid`):** a guard/lookout physically sprints to ring `AlarmBells` on spotting hostiles while folk shelter (`McaShelterMixin`), plus a kidnapper raid twist that tries to carry off a villager using our existing `CaptivePose` / `Bearers` carry mechanics.

**Lore first:** add any `(new)` lore placement paragraphs to `Lore.md` for Andy to approve.

## Notes
- 2026-12-06 Filed from `Picklists/Towntopia pick-list.md` for pickup later. Best built after or alongside `towntopia-buildings`.
- 2026-12-06 21:16 PR #2868 is merged into master; moved to Inbox/Done.
