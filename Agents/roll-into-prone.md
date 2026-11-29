---
status: done
task: roll into prone easing (MGSV reference)
branch: claude/roll-into-prone
with: 
pr: 2367
mods: powers
versions: 
started: 2026-11-28
owns:
  - src/client/java/com/jaymospowers/client/ProneTransition.java
  - src/client/java/com/jaymospowers/client/stamina/DodgeClient.java
  - src/main/java/com/jaymospowers/stamina/Dodge.java
  - src/client/java/com/jaymospowers/client/mixin/StanceInputMixin.java
---
# Roll into prone

**Task:** Andy: "Fix the easing from roll into prone", MGSV prone animations as the reference. Andy picked "A": held through the whole roll, it goes straight on into prone.

## Done
- Held through the long roll: prone at the roll's end with a push along its way (Dodge.PRONE_SLIDE_SPEED 0.2). The crouch stop and PRONE_HOLD_TICKS are gone.
- ProneTransition slide (10 ticks), for anyone going prone within 3 ticks of a roll: short dip, pitch over in one go, arms thrown forward to catch then plant, legs trail and settle last. First-person eye follows it.
- Not changed: the roll still opens out of its tuck before the slide; a leap's dive is unchanged.
- Built in CI only; not played.
- Merged as PR #2367 (c31172b30f).
