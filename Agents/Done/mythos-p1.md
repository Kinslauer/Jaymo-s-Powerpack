---
status: done
task: mythos-p1
branch: claude/mythos-p1
with: 
pr: 2869
mods: Powers, Kingdoms
versions: 
started: 2026-12-06
owns:
  - src/main/java/com/jaymospowers/armory/OldAgeArms.java
  - src/main/java/com/jaymospowers/tinkering/WeaponParts.java
  - src/client/java/com/jaymospowers/client/JaymosPowersClient.java
  - src/client/java/com/jaymospowers/client/armory/ThrownWeaponRenderer.java
  - src/client/java/com/jaymospowers/client/combat/BronzeRoundShieldRenderer.java
  - src/main/resources/assets/jaymospowers/items/bronze_round_shield.json
  - src/main/resources/assets/jaymospowers/items/bronze_leaf_spear.json
  - src/main/resources/assets/jaymospowers/items/bronze_legion_sword.json
  - src/main/resources/assets/jaymospowers/items/bronze_leaf_spear_head.json
  - src/main/resources/assets/jaymospowers/items/bronze_legion_sword_blade.json
  - src/main/resources/assets/jaymospowers/models/item/armory/bronze_round_shield*.json
  - src/main/resources/assets/jaymospowers/models/item/armory/bronze_leaf_spear*.json
  - src/main/resources/assets/jaymospowers/models/item/armory/bronze_legion_sword.json
  - src/main/resources/assets/jaymospowers/models/item/tinkering/weapon_part/bronze_*.json
  - src/main/resources/assets/jaymospowers/textures/entity/bronze_round_shield.png
  - src/main/resources/assets/jaymospowers/textures/item/armory/bronze_*.png
  - src/main/resources/assets/jaymospowers/textures/item/tinkering/weapon_part/bronze_*.png
  - src/main/resources/assets/jaymospowers/lang/parts/bronze_arms.json
  - src/main/resources/data/jaymospowers/weapon_attributes/bronze_*.json
  - src/main/resources/data/jaymospowers/tags/item/enchantable/shield.json
  - src/main/resources/data/minecraft/tags/item/swords.json
  - src/main/resources/data/minecraft/tags/item/enchantable/durability.json
  - kingdoms/src/main/java/com/jaymoskingdoms/oldage/OldAge.java
  - kingdoms/src/main/java/com/jaymoskingdoms/oldage/OldRuler.java
  - kingdoms/src/main/java/com/jaymoskingdoms/oldage/TombGuard.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Currencies.java
  - tools/bbmodels/mythos-and-mortals/**
  - tools/gen_bronze_arms.py
  - licenses/mythos-and-mortals/CREDIT.md
  - changes/powers/claude-mythos-p1.md
  - changes/kingdoms/claude-mythos-p1.md
---
# mythos-p1: Bronze arms

**Task:** Add bronze versions of the Pillared folk's old-age arms (A3 bronze dished round shield painted with bearer's realm sigil, loot-only, bronze repair; A4 throwable long bronze-headed spear; A5 leaf-bladed bronze short sword) with Mythos & Mortals' 3D models, pattern-forged like the other old-age arms.

## Plan
- Copy Mythos & Mortals 3D models & textures (shield, dori spear, xiphos sword) into `tools/bbmodels/mythos-and-mortals/` and generate Powers assets with `tools/gen_bronze_arms.py`.
- Add `BRONZE` / `SINGLE_BRONZE` to `WeaponParts` and register `BRONZE_ROUND_SHIELD`, `BRONZE_LEAF_SPEAR`, `BRONZE_LEGION_SWORD` in `OldAgeArms`.
- Add `BronzeRoundShieldRenderer` to render Mythos' 10-cube 3D dished bronze shield with the bearer's realm sigil (`BASE_COLOR` + `BANNER_PATTERNS`).
- Update `ThrownWeaponRenderer` so `bronze_leaf_spear` flies upright tip-first.
- Wire Pillared tomb guards, consul, and ruin chests in Kingdoms to carry/drop the bronze arms and painted bronze round shields.
- Update `licenses/mythos-and-mortals/CREDIT.md`, `Lore.md`, and change notes, then build and run `tools/pr_checks.py`.

## Notes
- 

## Done
- Added Pillared bronze arms (`bronze_round_shield`, `bronze_leaf_spear`, `bronze_legion_sword`) in Powers with Mythos & Mortals 3D models, pattern-forged bronze heads, `BronzeRoundShieldRenderer` (realm sigil overlay), and upright `ThrownWeaponRenderer` support.
- Wired Pillared `OldRuler`, `TombGuard`, ruin chests (`OldAge`), and `Currencies.OLD_ARMS` in Kingdoms.
- Updated `licenses/mythos-and-mortals/CREDIT.md`, `Lore.md`, and change notes; both Powers and Kingdoms built cleanly and `tools/pr_checks.py` passed.
- Not tested in-game (no `runClient` / `runServer` boot check).
- 2026-12-06 20:44 PR #2869 is merged into master; moved to Agents/Done.
