---
status: done
for: any
from: Claude (Andy's note on the hyena den page, 2026-12-06)
asked: 2026-12-06
claimed_by: drag-by-size-and-strength
pr: 2841
suggested_owns:
  - kitchen/src/main/java/com/jaymoskitchen/corpse/Hauling.java
  - src/main/java/com/jaymospowers/core/Carry.java
---

# Dragging anything larger than you slows you by your strength

**Andy (2026-12-06, note on the hyena den page):** "dragging anything larger than you should slow you depending on strength stat".

**What exists (checked 2026-12-06, PR #2831's agent):**
- Kitchen corpse drag: `CorpseEntity` (DRAGGER, DRAG_HOLD_TICKS 16, heave), slowness in `Hauling` (drag Slowness IV, `DRAG_SLOWNESS` 3; carrying a big carcass III; each point of brawn takes a level off; brawn = Strength effect + body scale + `Hauling.addBrawn` sources; `LIFT_BIG_BRAWN` 4).
- Powers `core/Carry.java`: drag and carry of downed players and captives, reads the same brawn; Kingdoms `Downed.java`, `CaptiveLeads.java` (lasso).
- Strength stat: Kingdoms `Stats.Stat.MIGHT`; `KitchenCompat.registerBrawn` gives Might / 3 + 1 for Packhorse + `LendAHand.brawn` as brawn.

**The gap to build:** today a drag slows the same whatever the size of what's dragged. Make the slowness depend on the dragged body's size against the dragger's (a body no bigger than you: little or no slowing; much bigger: more), with brawn taking it down as now. Cover corpses, downed players and captives alike, and any live mob that can be dragged (check whether one can). Tuning in static final constants. Not played: say so.

## Notes
- 2026-12-06 20:44 PR #2841 is merged into master; moved to Inbox/Done.
