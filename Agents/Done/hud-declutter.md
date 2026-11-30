---
status: done
task: hud-declutter
branch: claude/hud-declutter
with: 
pr: 2433
mods: powers, kingdoms, kitchen
versions: 
started: 2026-11-30
owns:
  - src/client/java/com/jaymospowers/client/hud/HudZones.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/SensesClient.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/hud/SkillMeter.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/spirits/ReaperClient.java
  - kitchen/src/client/java/com/jaymoskitchen/client/climate/ClimateHud.java
---
# HUD declutter

**Task:** move the detection eye to the top middle, fade the Toll line in and out, hide the thermometer while comfortable.

## Notes
- New HudZones zone TOP; the same edit in all three copies. Not played.
- Grew to one stamina bar, poise pips, visible enemy blocks and a cure for drowned lungs. PR 2433.
- 2026-11-30 11:29 PR #2433 is merged into master; moved to Agents/Done.
