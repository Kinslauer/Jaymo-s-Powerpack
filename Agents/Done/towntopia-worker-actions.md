---
status: done
task: towntopia-worker-actions
branch: claude/towntopia-worker-actions
with:
pr: 2868
mods: kingdoms
versions:
started: 2026-12-06
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/StockOrders.java
  - kingdoms/src/main/java/com/jaymoskingdoms/SupplyFetch.java
  - kingdoms/src/main/java/com/jaymoskingdoms/FarmerWash.java
  - kingdoms/src/main/java/com/jaymoskingdoms/StrayLeading.java
  - kingdoms/src/main/java/com/jaymoskingdoms/ArcherPractice.java
  - kingdoms/src/main/java/com/jaymoskingdoms/BarracksDrills.java
  - kingdoms/src/main/java/com/jaymoskingdoms/ClericRounds.java
  - kingdoms/src/main/java/com/jaymoskingdoms/DruidHandoff.java
  - kingdoms/src/main/java/com/jaymoskingdoms/MageLights.java
  - kingdoms/src/main/java/com/jaymoskingdoms/EnchanterOrders.java
  - kingdoms/src/main/java/com/jaymoskingdoms/SmithRecycling.java
  - kingdoms/src/main/java/com/jaymoskingdoms/BellRunner.java
  - kingdoms/src/main/java/com/jaymoskingdoms/KidnapRaids.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/FarmerDirtLook.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TownLedger.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TownWork.java
  - kingdoms/src/main/java/com/jaymoskingdoms/WorkScenes.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Workers.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Slaughter.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Farmers.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Raids.java
  - kingdoms/src/main/java/com/jaymoskingdoms/JaymosKingdoms.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/JaymosKingdomsClient.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/towntopia-worker-actions.json
  - changes/kingdoms/claude-towntopia-worker-actions.md
---
# TownTopia inspirations 3: Worker routines, storage stock orders, drills, magic rounds & kidnapper raids

**Task:** Implement all 13 picked TownTopia worker-action rows (`tt-farmer-wash`, `tt-lead-strays`, `tt-archer-practice`, `tt-guard-drills`, `tt-cleric-rounds`, `tt-druid-handoff`, `tt-mage-lights`, `tt-enchanter-orders`, `tt-smith-recycle`, `tt-stock-orders`, `tt-fetch-supplies`, `tt-bell-runner`, `tt-kidnap-raid`) as 100% original Kingdoms code, keeping standing stock orders inside existing town UIs (`TownLedger` / storehouse interaction).

## Plan
- Add `(new)` lore placement paragraph in `Lore.md` under `## Daily life`.
- Implement `StockOrders` (wired into `TownLedger`, storehouse sneak-use interaction, and `TownWork` batch priorities) and `SupplyFetch` (workers physically walking to storage for tools/arrows and pausing with a bubble when out).
- Implement `FarmerWash` + client `FarmerDirtLook` (visible dirt accumulation on farmers, washing at water cauldrons, muddying cauldrons until refilled by bucket).
- Implement `StrayLeading` + `Slaughter` lead-walking through fence gates (preserving the standing rule that animals inside houses/shops get shooed).
- Implement `ArcherPractice`, `BarracksDrills` (captain-led squad formation drills & day/night watch shifts), `ClericRounds` (peaceful rounds & post-raid shelter care), `DruidHandoff` (sapling replanting & mine shaft regrowth), `MageLights` (dusk temporary mana lights & daytime tower casting), `EnchanterOrders` (Knowledge Level 3 gated glowing trance & book orders in `WorkScenes`), and `SmithRecycling` (melting worn/surplus iron & bronze gear back into ingots at the forge).
- Implement `BellRunner` (guard/lookout physically sprinting to ring `AlarmBells` & triggering villager sheltering) and `KidnapRaids` (raider kidnap twist carrying off a villager with `CaptiveIdle` pose and rescue chase).
- Add lang part `towntopia-worker-actions.json`, change note `changes/kingdoms/claude-towntopia-worker-actions.md`, build Kingdoms, run `python tools/pr_checks.py`, and open PR against `master`.

## Notes
- TownTopia 0.1.5 is All Rights Reserved — 100% original Kingdoms code only.
- Branched cleanly from `origin/master`.

## Done
PR #2868 opened against `master`. Implemented all 13 picked TownTopia worker-action rows (`StockOrders`, `SupplyFetch`, `FarmerWash` + `FarmerDirtLook`, `StrayLeading` + `Slaughter`, `ArcherPractice`, `BarracksDrills`, `ClericRounds`, `DruidHandoff`, `MageLights`, `EnchanterOrders`, `SmithRecycling`, `BellRunner`, `KidnapRaids`) as 100% original Kingdoms code, kept standing stock orders inside existing town UIs (`TownLedger` + storehouse sneak-use), added `(new)` lore placement in `Lore.md`, built with `kingdoms/gradlew.bat build --no-daemon`, and passed `python tools/pr_checks.py`. Not tested in-game.
- 2026-12-06 21:16 PR #2868 is merged into master; moved to Agents/Done.
