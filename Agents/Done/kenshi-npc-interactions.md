---
status: done
task: Build all 14 KenshiCraft-inspired clean-room NPC & frontier interactions (Andy's picks 2026-12-21)
branch: claude/kenshi-npc-interactions
with: 
pr: 3964
mods: kingdoms
versions: 
started: 2026-12-21
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/Captors.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Parleys.java
  - kingdoms/src/main/java/com/jaymoskingdoms/RoadParleys.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Manhunters.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TavernLife.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Frontierfolk.java
  - kingdoms/src/main/java/com/jaymoskingdoms/OutpostRule.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Adventurers.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Camps.java
  - kingdoms/src/main/java/com/jaymoskingdoms/JaymosKingdoms.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/frontier_encounters.json
  - kingdoms/src/main/java/com/jaymoskingdoms/Retaliation.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Crowns.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Captures.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Bounties.java
  - kingdoms/src/main/java/com/jaymoskingdoms/FrontierCast.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Comrades.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Loans.java
  - kingdoms/src/main/java/com/jaymoskingdoms/McaBridge.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Outlaws.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Pickpocket.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Placed.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Uniforms.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/mca/McaGuardFoesMixin.java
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
[PR #3964](https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/3964) adds the 14 selected encounters and settlement systems. Road challenges start with a hail, town conquest uses the existing crown rules, and hired company work orders are opt-in. Change note in changes/kingdoms/kenshi-npc-interactions.md.

All three builds, PR checks, language coverage, packaging and animation checks passed locally. The Windows data checker reported the same 210 findings with master inputs, zero using forward-slash paths. No client, server or performance profile run. Check live hails, captive rescues, contracts, garrisons and worker priorities in play.

Review fixes, 2026-12-22 (Andy: fix all nine). Raiders, hunters, envoys, garrisons and hired blades fight as MCA guards and walk off when done (`FrontierCast`). Ambushed catchers leave the captive down while they fight. Defying tax or faith envoys means wanted for a day plus a charge. Workers reap only the owner's or unowned crops. A bribe to hunters lasts four days, kept across restarts. Garrisons look for foes every second. Pickpocketing beats the haggle menu. Tavern specialists appear only in taverns and keep their own gear. Kingdoms build, PR, language and animation checks pass. Fights not yet seen in game.
- 2026-12-22 02:57 PR #3964 is merged into master; moved to Agents/Done.
