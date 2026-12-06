---
status: running
task: drag-by-size-and-strength
branch: claude/drag-by-size-and-strength
with: 
pr: 
mods: powers, kingdoms, kitchen
versions: 
started: 2026-12-06
owns:
  - kitchen/src/main/java/com/jaymoskitchen/corpse/Hauling.java
  - kitchen/src/main/java/com/jaymoskitchen/corpse/CorpseEntity.java
  - src/main/java/com/jaymospowers/core/Carry.java
  - kingdoms/src/main/java/com/jaymoskingdoms/forms/Lasso.java
  - changes/kitchen/claude-drag-by-size-and-strength.md
  - changes/powers/claude-drag-by-size-and-strength.md
  - changes/kingdoms/claude-drag-by-size-and-strength.md
---
# Dragging anything larger than you slows you by your strength

**Task:** Make dragging slowness depend on the dragged body's size relative to the dragger's size (no bigger than you: little or no slowing; much bigger: more), with brawn/strength reducing it as now. Cover corpses, downed players, captives, and any live mob that can be dragged.

## Plan
- Inspect `Hauling.java`, `Carry.java`, `Downed.java`, `CaptiveLeads.java`, and any other dragging/hauling code across Powers, Kingdoms, and Kitchen.
- Implement size-ratio-based drag slowness reduced by brawn, with static final tuning constants.
- Build affected mods, run `python tools/pr_checks.py`, add change notes, open PR, and update vault status to `in-review`.

## Notes
- Claimed via T3 Code on 2026-12-06.

## Done
In progress.
