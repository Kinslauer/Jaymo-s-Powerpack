---
status: done
task: flintlocks-on-tacz
branch: claude/flintlocks-on-tacz-1
with: 
pr: 2865
mods: powers, kingdoms
versions: 
started: 2026-12-06
owns:
  - tools/gen_tacz_flintlocks.py
  - tools/tacz_preview.py
  - src/main/resources/assets/jaymospowers/custom/jaymos_flintlocks/
  - src/main/resources/data/weaponmod/recipe/
  - src/main/resources/data/jaymospowers/recipe/flintlocks/
  - art/guns/tacz/
  - src/main/java/com/jaymospowers/armory/TaczGuns.java
  - src/main/java/com/jaymospowers/armory/TaczFlintlocks.java
  - src/main/java/com/jaymospowers/armory/GunBlast.java
  - src/main/java/com/jaymospowers/armory/OldGuns.java
  - src/main/java/com/jaymospowers/power/chrono/future/MuzzleFlash.java
  - src/client/java/com/jaymospowers/client/jei/TaczHiddenJei.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TaczGuns.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Muskets.java
  - kingdoms/src/main/java/com/jaymoskingdoms/EarlyGuns.java
  - changes/powers/claude-flintlocks-on-tacz-1.md
  - changes/kingdoms/claude-flintlocks-on-tacz-1.md
---
# Flintlocks on TaCZ, patch 1

**Task:** patch 1 of `flintlocks-on-tacz`: the framework, the gunpack and its generator, the musket and the blunderbuss
with a hammer-fall, spark and pan-flash fire animation, a full reload timed to sound, correct hands and positioning;
musketeers and WeaponMod's musket and blunderbuss swapped for the new guns.

## Plan
- Generator writes models, texture, sounds, animations (hands solved onto the gun), data; preview renderer checks them.
- Powers: export the gunpack again, show ours, replace WeaponMod's, GunBlast on our shots.
- Kingdoms: musketeers get the TaCZ musket.

## Notes
- TaCZ's default state machine and rifle defaults are used, no custom Lua or player animator (the October ones' faults).

## Done
Built; not played in game. Left for later patches: flintlock pistol and dual flintlocks, bayonet muskets, musketoon,
handgonne, arquebus, Void Armory flintlocks, Workshop/Marksman perks, Arsenal ammo rules, TaCZ Overhaul handling.
- 2026-12-06 19:56 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- 2026-12-06 20:59 PR #2865 is merged into master; moved to Agents/Done.
