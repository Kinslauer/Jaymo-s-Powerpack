---
status: done
task: otherworld-5 Dragon scale armour (if-gear), Andy ticked 2026-12-05
branch: claude/otherworld-5-dragon-scales
with: otherworld-3 (found-gear affixes) running at the same time, no shared files
pr: 2803
mods: kingdoms
versions: 
started: 2026-12-05
owns:
  - kingdoms DragonScales (new class), its assets, recipes, tags, lang part, tools/gen_dragon_scales.py
  - dragons/WindDragon.java leaveParts (scale drop), breath hurt call sites in dragons/
  - changes/kingdoms/claude-otherworld-5-dragon-scales.md
---
# otherworld-5 Dragon scale armour

**Task:** four dragon scale armour sets by breath family (ember, rime, venom, storm), scales from slain wild dragons, diamond numbers, breath resistance, full set immune.

## Plan
- Follow WindDragon.leaveParts bone grouping; our own art by script; crafting-table recipes.

## Notes
- 

## Done
PR #2803 open, CI green. Four scale sets, scales from wild grown dragons, breath resistance 15% a piece and full set immune. Lore paragraph "Dragon scales (new)" added after "What the great ones leave". Not played.
- 2026-12-06 01:17 PR #2803 is merged into master; moved to Agents/Done.
