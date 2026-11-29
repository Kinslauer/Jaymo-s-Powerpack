---
status: done
task: sneak-click-choice-box
branch: sneak-click-choice-box
with:
pr: 2369
mods: [powers]
versions:
started: 2026-11-28
owns:
  - src/main/java/com/jaymospowers/core/BlockChoice.java
  - src/client/java/com/jaymospowers/client/BlockChoiceScreen.java
  - src/main/java/com/jaymospowers/core/CarryOnCompat.java
  - src/main/java/com/jaymospowers/mixin/carryon/CarryOnPickupMixin.java
  - src/main/resources/data/jaymospowers/tags/block/carry_on_no_lift.json
  - docs/carry.md
---

# Sneak-click choice box: "Use (bake)" / "Lift"

**Task:** Andy: "maybe a context box for blocks like these, with use (and the specific in parentheses, for example a
furnace would say "Use(bake)") lift". 2026-11-28: "finish it here" (built by Claude after Codex, Gemini and the bots
were out or cancelled).

## Done
- Box on every block Carry On could lift: Use (verb), Open door on CfB ovens, Lift. Carry On lifts only from the box.
- Cooking blocks back out of carry_on_no_lift. Built in CI; not played.

Merged 2026-11-29 as PR 2369 (CI green). Not played.
