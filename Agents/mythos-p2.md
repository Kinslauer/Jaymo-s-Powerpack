---
status: in-review
task: mythos-p2
branch: claude/mythos-p2-boxfed
with: 
pr: 2598
mods: powers
versions: 
started: 2026-12-02
owns:
  - src/main/java/com/jaymospowers/tinkering/ranged/BoxCrossbowItem.java
  - src/main/java/com/jaymospowers/tinkering/ranged/BoxCrossbow.java
  - src/main/java/com/jaymospowers/tinkering/ToolType.java
  - src/main/java/com/jaymospowers/tinkering/Tinkering.java
  - src/main/resources/assets/jaymospowers/items/tinker_box_crossbow.json
  - src/main/resources/assets/jaymospowers/lang/parts/tinkering.json
  - tools/pr_checks_allow.txt
  - changes/powers/mythos-p2-boxfed.md
---
# mythos-p2: Box-fed crossbow

**Task:** Box-fed crossbow (D2). A Tinkers repeating crossbow with a box magazine of 5 bolts. Real bolts, Tinkers bench.

## Plan
- New `ToolType.BOX_CROSSBOW` (same parts and stats as `CROSSBOW`)
- New `BoxCrossbowItem` (extends `CrossbowItem`, implements `TinkerTool`)
- New `BoxCrossbow` (holds the `BOX` data component)
- Registration in `Tinkering.init()`
- Item model (placeholder: reuses the Tinkers crossbow model)
- Lang keys, change note

## Notes
- Box holds 5 bolts; first goes into the string, rest into the box
- After each shot, the next bolt from the box feeds into the string automatically
- Hold-to-steady and armour-sundering heavy ball are follow-up tasks (noted in PR body)
- Model is a placeholder until a box-magazine visual is drawn

## Done
Box crossbow: a Tinkers repeating crossbow with a 5-bolt box magazine. Right-clicking an empty crossbow loads the box from the pack; each shot feeds the next bolt from the box.

Not tested in game: the box-feeding behaviour, the Tinkers bench build, and how it looks in hand and in the inventory. Build passes.
