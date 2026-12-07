---
status: stalled
task: avatar-addon-2
branch: claude/avatar-addon-2
with: gemini
pr: 
mods: powers, kingdoms
versions: 
started: 2026-12-06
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
  - src/main/java/com/jaymospowers/power/ember/EmberFireball.java
  - src/main/java/com/jaymospowers/power/ember/CombustionBeam.java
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
  - kingdoms/src/main/java/com/jaymoskingdoms/AvatarFx.java
  - kingdoms/src/main/java/com/jaymoskingdoms/ElementArts.java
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
---
# Avatar Addon 2: Air, Fire/Lightning, Earth/Magma & Utility moves

**Task:** Implement `avatar-addon-2` from GlitchyTurtle's Avatar Addon (GPL-3.0): Air FX/Artillery/Guidance/Spirit Projection, Fire (no blue flame) & Lightning FX/Combustion/Dragon of the West/Fire Boosters (Flame Avatars only), Earth/Magma FX/Pebble Barrage/Earth Spikes/Seismic Sense (Stoneborn)/Metal Wire Hook (Tinkerer & Metal Sorcery, not Arsenal)/Magma Surge/Vine Grapple & Hook (Sylvan, Nature Sorcery, Druid), Returning Boomerang (Balkon models), and Block/Parry Indicator FX.

## Plan
- Add `ElementalAvatarFx` (Powers) and `AvatarFx` (Kingdoms) using typed `MagicFx` / `Fx` primitives only (no blue flame).
- Implement Wind Air FX, Air Artillery & Wall Shot, Projectile Guidance (Wind, Archer, Air Sorcery), and Wind Spirit Projection (random unlock after 5 full-mastery days, no warning; `SpiritPlayerPass`).
- Implement Fire/Lightning FX, Lightning moves, Combustion Beam, Dragon of the West, and Fire Boosters / Fire Jump (Flame Avatars only).
- Implement Earth/Magma FX, Pebble Barrage & Earth Spikes (Gravity & Earth Sorcery), Seismic Sense (Stoneborn), Metal Wire Hook (Tinkerer & Metal Sorcery, not Arsenal), Magma Surge, Vine Grapple & Hook (Sylvan, Nature Sorcery, Druid).
- Implement Returning Boomerang (Balkon models) in Armory and Block/Parry Indicator FX in `ClashFx`.
- Build Powers and Kingdoms, run `python tools/pr_checks.py`, open PR.

## Notes
- Keeping all `AGENTS.md` and `.claude/rules/` requirements; no version numbers in code comments.

## Done
In progress.
- 2026-12-06 21:47 No sign of work for 30 min: marked stalled (whoever ran it stopped).
