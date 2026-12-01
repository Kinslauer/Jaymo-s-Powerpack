---
status: done
task: Clip bugs (2026-11-30): NPC pathing, talk wheel/strikes/facing, captives near home, red GeckoLib corpses
branch: claude/clip-bugs-talk-path-captive
with: Claude Code (stopped at its 5-hour limit), finished by Antigravity
pr: https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2436
mods: kingdoms, kitchen
versions: 
started: 2026-11-30
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/WayClear.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Captives.java
  - kingdoms/src/main/java/com/jaymoskingdoms/Unstick.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/DialogueCinematic.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/mca/TalkMouseMixin.java
  - kitchen/src/client/java/com/jaymoskitchen/client/corpse/CorpseRenderer.java
---
# Clip bugs: talk, pathing, captives, corpses

**Task:** Andy's three clips from 2026-11-30: NPCs can't path home (should break or place blocks), the talk wheel doesn't come back, clicking to continue hits the villager, the player looks the wrong way in talks, a captive is held right next to his own king, and the new mobs' corpses are tinted red.

## Done
- Talks: the wheel comes back after each reply. Clicks can't strike until the talk is closed. Your body faces them and the mouse turns your head (up to 40° across, 25° up or down).
- Captives: nobody is chained on a settlement's ground or taken from one within 200 blocks. Anyone already held on settlement ground is freed (stolen rulers, haven children and cellar captives stay held).
- Pathing: villagers going home or to work, and folk out of a fight, break a wall up to 2 thick, set a step, or lay a plank where their path stops short. Blocks taken from buildings are put back. Shelter is only picked where they can walk to.
- Corpses: GeckoLib mobs' corpses keep their own colours.
- Kingdoms and Kitchen build, and pr_checks passes. Not played in game.

## Notes
- 2026-11-30 21:04 PR #2436 is merged into master; moved to Agents/Done.
