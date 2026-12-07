---
status: done
task: mythos-k2
branch: claude/mythos-k2
with: 
pr: 2872
mods: kingdoms
versions: 
started: 2026-12-06
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/GuardKit.java
  - kingdoms/src/main/java/com/jaymoskingdoms/ShieldSense.java
  - kingdoms/src/main/java/com/jaymoskingdoms/CreedTactics.java
  - kingdoms/src/main/java/com/jaymoskingdoms/MobShields.java
  - kingdoms/src/main/java/com/jaymoskingdoms/BandStyles.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/LivingEntityBlockMixin.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/MeleeAttackGoalMixin.java
  - changes/kingdoms/claude-mythos-k2.md
---
# mythos-k2: Bronze shield-walls and realm tactics

**Task:** Implement B1 and B2 in Kingdoms: GuardKit bronze panoply rows (copper + tin from stores, under iron; light crested set on plains realms, heavy set on savanna and desert realms), ShieldSense guard cycle (shield up, circle, commit) and guard break (sound + short opening), and distinct shield-wall tactics for all six realm creeds (Crown, Chivalry, Conquest, Faith, Coin, Old Blood).

## Plan
- Extend `GuardKit` to support two-material store costs (copper + tin, or bronze ingots) and add dyed `crested_bronze` (plains realms) and `heavy_bronze` (savanna and desert realms) rows below iron.
- Add guard cycle (shield up, circle, commit) and guard break (strain from blocked blows + shield-disabling hits, break sound, particles, short opening) to `ShieldSense`, wired into `MobShields`, `LivingEntityBlockMixin`, and `MeleeAttackGoalMixin`.
- Add `CreedTactics` for all six `GreatWars.Creed` habits (Crown line hold + advance call, Chivalry 1v1 step-out, Conquest aggressive press + pike pin, Faith shield lock round priest/banner, Coin crossbow screen behind shields, Old Blood ambush with shields down until charge), integrated with `BandStyles` and `ShieldSense`.
- Add the new Lore paragraph to `Lore.md` and change note `changes/kingdoms/claude-mythos-k2.md`.
- Build Kingdoms, run `tools/pr_checks.py`, and open PR against `master`.

## Notes
- Licences and credits for Mythos & Mortals (MIT) and Mercenaries & Artificers (MIT / CC0) are already present in `licenses/`.
- Checked `Live/Agents/`: no other running agent owns any of the files above.

## Done
PR #2872 opened against `master`.
- Added bronze panoply rows in `GuardKit` (copper + tin or bronze ingots from stores, under iron; dyed light `crested_bronze` on plains realms, dyed heavy `heavy_bronze` on savanna and desert realms).
- Added melee guard cycle (shield up, circle, commit) and guard break (sound, crit particles, short staggered opening) in `ShieldSense`, wired into `MobShields`, `LivingEntityBlockMixin`, and `MeleeAttackGoalMixin`.
- Added `CreedTactics` for all six realm creeds (Crown, Chivalry, Conquest, Faith, Coin, Old Blood), wired into `BandStyles` and `ShieldSense`.
- Added `(new)` Lore entry to `Lore.md` and change note `changes/kingdoms/claude-mythos-k2.md`.
- Built Kingdoms (`./gradlew.bat build --no-daemon`) and passed `python tools/pr_checks.py`. Not played in-game.
- 2026-12-06 21:16 PR #2872 is merged into master; moved to Agents/Done.
