---
status: merged
task: avatar-addon-2
branch: claude/avatar-addon-2-port
with: t3-code
pr: 2981
mods: powers, kingdoms
versions: 
started: 2026-12-07
owns:
  - src/main/java/com/jaymospowers/core/fx/ElementalAvatarFx.java
  - src/main/java/com/jaymospowers/power/wind/WindPower.java
  - src/main/java/com/jaymospowers/power/wind/WindMoves.java
  - src/main/java/com/jaymospowers/power/wind/WindArtillery.java
  - src/main/java/com/jaymospowers/power/wind/WindGuidance.java
  - src/main/java/com/jaymospowers/power/wind/WindSpiritProjection.java
  - src/client/java/com/jaymospowers/client/fx/SpiritPlayerPass.java
  - src/main/java/com/jaymospowers/power/ember/FlameAvatar.java
  - src/main/java/com/jaymospowers/power/ember/AvatarMoves.java
  - src/main/java/com/jaymospowers/power/ember/FireKit.java
  - src/main/java/com/jaymospowers/power/ember/CombustionBeam.java
  - src/main/java/com/jaymospowers/power/ember/DragonBreath.java
  - src/main/java/com/jaymospowers/power/ember/FireBoosters.java
  - src/main/java/com/jaymospowers/power/ember/MagmaSurge.java
  - src/main/java/com/jaymospowers/power/xenoform/forms/Pyre.java
  - src/main/java/com/jaymospowers/power/darktide/DarktidePicks.java
  - src/main/java/com/jaymospowers/power/gravity/GravityPower.java
  - src/main/java/com/jaymospowers/power/gravity/GravityEarthMoves.java
  - src/main/java/com/jaymospowers/armory/Armory.java
  - src/main/java/com/jaymospowers/armory/ReturningBoomerangItem.java
  - src/main/java/com/jaymospowers/armory/ThrownWeapon.java
  - src/main/java/com/jaymospowers/combat/ClashFx.java
  - src/main/java/com/jaymospowers/JaymosPowers.java
  - src/main/resources/assets/jaymospowers/items/returning_boomerang.json
  - src/main/resources/assets/jaymospowers/lang/parts/wind.json
  - src/main/resources/assets/jaymospowers/lang/parts/ember.json
  - src/main/resources/assets/jaymospowers/lang/parts/gravity.json
  - src/main/resources/assets/jaymospowers/lang/parts/armory.json
  - src/main/resources/data/jaymospowers/recipe/returning_boomerang.json
  - changes/powers/claude-avatar-addon-2.md
  - kingdoms/src/main/java/com/jaymoskingdoms/AvatarFx.java
  - kingdoms/src/main/java/com/jaymoskingdoms/ElementArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/SevenArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/AirArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/FireArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/LightningArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/EarthArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/WildArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/GreenArts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/ProjectileGuidance.java
  - kingdoms/src/main/java/com/jaymoskingdoms/SeismicSense.java
  - kingdoms/src/main/java/com/jaymoskingdoms/HeritageKits.java
  - kingdoms/src/main/java/com/jaymoskingdoms/tinker/Mimic.java
  - kingdoms/src/main/java/com/jaymoskingdoms/tinker/MimicGadgets.java
  - kingdoms/src/main/java/com/jaymoskingdoms/JaymosKingdoms.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/DeepSense.java
  - kingdoms/src/main/resources/assets/jaymoskingdoms/lang/parts/avatar_elemental_arts.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/items/scroll_of_*.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/models/item/scroll_of_*.json
  - kingdoms/src/main/resources/assets/jaymoskingdoms/textures/item/scroll_of_*.png
  - changes/kingdoms/claude-avatar-addon-2.md
---
# Avatar Addon 2: Air, Fire/Lightning, Earth/Magma & Utility moves

**Task:** Implement `avatar-addon-2` from GlitchyTurtle's Avatar Addon (GPL-3.0): Air FX/Artillery/Guidance/Spirit Projection, Fire (no blue flame) & Lightning FX/Combustion/Dragon of the West/Fire Boosters (Flame Avatars only), Earth/Magma FX/Pebble Barrage/Earth Spikes/Seismic Sense (Stoneborn)/Metal Wire Hook (Tinkerer & Metal Sorcery, not Arsenal)/Magma Surge/Vine Grapple & Hook (Sylvan, Nature Sorcery, Druid), Returning Boomerang (Balkon models), and Block/Parry Indicator FX.

## Plan
- Add `ElementalAvatarFx` (Powers) and `AvatarFx` (Kingdoms) using typed `MagicFx` / `Fx` primitives only (strictly no blue flame).
- Implement Powers Air suite: `WindArtillery` (Artillery & ricochet Wall Shot), `WindGuidance` (passive arrow/thrown projectile curve for Wind), and `WindSpiritProjection` (random silent unlock after 5 in-game days at full mastery, leaves vulnerable body, translucent articulated player aura via `SpiritPlayerPass`).
- Implement Powers Fire & Lightning suite: `CombustionBeam`, `DragonBreath` (Dragon of the West), `FireBoosters` (Flame Avatars only), `MagmaSurge`, and Lightning FX upgrades for `DarktidePicks` trident lightning; wire Fire FX (no blue flame) into `FlameAvatar`, `AvatarMoves`, `FireKit`, and `Pyre`.
- Implement Powers Earth & Utility suite: `GravityEarthMoves` (Pebble Barrage using `dirt_block_small` 3D shards, Earth Spike Line & Big Spike), `ReturningBoomerangItem` (using Balkon's WeaponMod boomerang model `weaponmod:item/boomerang.iron` and curving return flight in `ThrownWeapon`), and Block/Parry Indicator FX in `ClashFx`.
- Implement Kingdoms suite: `AvatarFx`, Air/Fire/Lightning/Earth/Wild/Nature Sorcery spells (Combustion Beam, Lightning Burst/Sweep/Electroshock, Pebble Barrage, Earth Spike Line, Big Spike, Magma Surge, Metal Wire Hook, Vine Grapple/Hook), `ProjectileGuidance` (Archer & Air Sorcery), `SeismicSense` (Stoneborn active/sneak pulse outlining creatures & ores), Sylvan Vine Grapple/Hook, Druid Vine Hook/Grapple upgrade in `GreenArts`, and Tinkerer Metal Wire Hook gadget (`Mimic` / `MimicGadgets`).
- Build Powers and Kingdoms, run `python tools/pr_checks.py`, open PR.

## Notes
- Keeping all `AGENTS.md` and `.claude/rules/` requirements; no version numbers in code comments.
- Clean branch `claude/avatar-addon-2-port` from `origin/master` (has `avatar-addon-1` #2870 merged).

## Done
In progress.
- 2026-12-07 07:01 No sign of work for 30 min: marked stalled (whoever ran it stopped).
