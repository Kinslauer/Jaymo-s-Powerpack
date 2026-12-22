---
status: stalled
task: Build all 14 KenshiCraft-inspired clean-room NPC & frontier interactions (Andy's picks 2026-12-21)
branch: claude/kenshi-npc-interactions
with: 
pr: 
mods: kingdoms
versions: 
started: 2026-12-21
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/RoadParleys.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Manhunters.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TavernLife.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Frontierfolk.java
  - kingdoms/src/main/java/com/jaymoskingdoms/OutpostRule.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Adventurers.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Camps.java
  - kingdoms/src/main/java/com/jaymoskingdoms/JaymosKingdoms.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/frontier_encounters.json
  - tools/check_lang_keys.py
  - docs/ai-bundle/references/Reference-Notes.md
  - changes/kingdoms/kenshi-npc-interactions.md
---
# Frontier & road NPC interactions

**Task:** Build all 14 ticked rows from `Picklists/KenshiCraft pick-list.md` as clean-room original 26.3 Kingdoms/MCA systems (`kc-clean`, `kc-hail-first` via `Menus.ask` / `AskHails`, `kc-regional`).

## Plan
- `RoadParleys`: road bandit shakedowns & starving-raider demands (`kc-highway-shakedown`), gatehouse checkpoints & bribes (`kc-gate-check`), Purist & Faith-creed road patrol stops (`kc-purist-patrols`).
- `Manhunters`: roving bounty hunters who hail and shoulder-carry downed fugitives to the cells (`kc-bounty-hunters`), border mancatchers & live overland capture marches with ransom/slip/ambush (`kc-mancatchers`).
- `TavernLife`: unique tavern specialists with stories & signing conditions (`kc-unique-drifters`), tavern heckles, rounds & bare-handed brawl truce (`kc-tavern-brawls`), fixed-day mercenary bodyguard & home-guard contracts (`kc-merc-contracts`), companion road banter (`kc-companion-banter`).
- `Frontierfolk`: passing patrol triage & player bandage gratitude (`kc-field-triage`), shopkeeper closing-time warnings, thief bans & regular bulk haggling (`kc-shopkeepers`), tax collectors, faith inspectors & camp tribute envoys at player homes (`kc-base-visitors`).
- `OutpostRule`: camp/town conquest & garrisoning with leader-fall world shifts (`kc-city-takeover`), standing work orders for hired `Company` folk at player homes/havens (`kc-work-orders`).

## Notes
- Zero code, assets or licensed names from KenshiCraft (`META-INF/NOTICE-AUTHOR.txt` honoured).

## Done
Pending build.
- 2026-12-22 01:25 No sign of work for 30 min: marked stalled (whoever ran it stopped).
