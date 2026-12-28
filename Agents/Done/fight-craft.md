---
status: done
task: 
branch: claude/fight-craft
with: 
pr: 4345
mods: Powers, Kingdoms
versions: 
started: 2026-12-28
owns:
  - src/main/java/com/jaymospowers/fight/BladeBind.java
  - src/main/java/com/jaymospowers/fight/Coaching.java
  - src/main/java/com/jaymospowers/fight/Drill.java
  - kingdoms/src/main/java/com/jaymoskingdoms/DrillBridge.java
  - kingdoms/src/main/java/com/jaymoskingdoms/TrainingPartners.java
  - kingdoms/src/main/java/com/jaymoskingdoms/forms/LessonLadder.java
---
# Ripostes, coaching, lessons and blade binds on the new fight

**Task:** Andy, 2026-12-28: "yes, build ripostes, coaching, lessons and blade binds". Master strikes stay out.

- Switches in `fight.properties`: `coaching`, `drill_lessons`, `blade_binds` (ripostes: the existing `riposte_chains`).
- Kingdoms talks to Powers only through `DrillBridge` for all of this.
- Partners train on the core with `armed_people` off (`ArmedHumanoids.always` asks `Drill.on`); drills, duels and Valor spars don't.
- Lesson steps are saved by their place in `LessonLadder.Step`: a new one goes last.
- Touches `AttackTells` as #4341 does (one line each): merge order doesn't matter.

## Notes
- 2026-12-28 06:12 PR #4345 is merged into master; moved to Agents/Done.
