---
status: done
task: Frostborn troopers of the future as MCA villagers of the Frostborn race
branch: frostborn-troopers-mca
with: claude
pr: 2364
mods: powers, kingdoms
versions: 
started: 2026-11-28
owns:
  - src/main/java/com/jaymospowers/power/chrono/future/FutureTrooper*.java
  - src/main/java/com/jaymospowers/power/chrono/future/FutureMachines.java
  - src/main/java/com/jaymospowers/power/chrono/future/FutureRig.java
  - kingdoms/src/main/java/com/jaymoskingdoms/ZFighterFolk.java
  - kingdoms/src/main/java/com/jaymoskingdoms/McaBridge.java (trooper method only)
  - src/main/java/com/jaymospowers/power/chrono/future/FutureAndroid.java, FutureMech.java, FutureOmen.java, FutureFerals.java, Future.java
  - src/main/java/com/jaymospowers/rig/Rig.java (boltedOn)
  - src/main/java/com/jaymospowers/power/chrono/mixin/TrooperNoTurnMixin.java
---
# Frostborn troopers as MCA people

**Task:** Andy (clip "Frostborn zombie bug"): "this frostborn is a zombie instead of being an actual MCA frostborn from the future". Every trooper (squads, Rig pilots) is an MCA villager of the Frostborn heritage, keeping the Rig, palm blast, thruster fall, hostility, squad alert, three-sided war and Rig Salvage.

## Plan
- Kingdoms: ZFighterFolk.trooper spawns an MCA villager (hurtable, Frostborn, Powers drives it).
- Powers: FutureTroopers drives MCA troopers by tick; every trooper check goes through one predicate; old FutureTrooper stays as the body without MCA/Kingdoms.

## Notes
- No T3 (Codex/Gemini) tools in this session; Claude wrote it.

## Done
- PR 2364 (Auto-fix on). With MCA + Kingdoms every trooper (squads, Rig pilots) is an MCA Frostborn villager driven by FutureTroopers; without them the old FutureTrooper body. Not played; CI build only. Unseen in game: Rig on MCA body, fight pacing, Kitchen corpse bolts.
- Sealed Rig added: MCA infection kept at 0, Zombie.convertVillagerToZombieVillager refused for troopers. Lore.md (new) paragraph 'The troopers are people' for Andy.
- 2026-11-28 19:40 PR #2364 is merged into master; moved to Agents/Done.
