---
status: done
pr: 4354
task: The other eight sigil wreaths, their powers, ranks and interplay (plan step 2)
branch: claude/eight-wreaths
mods: powers, kingdoms
started: 2026-12-28
owns:
  - docs/Farwatch-Wreaths-Plan.md
  - src/main/java/com/jaymospowers/wreaths/
  - src/client/java/com/jaymospowers/client/wreaths/
---
# The other eight wreaths

Each wreath is a `WreathKit`; `SigilWreaths.cast` runs them all. Outside `wreaths/` it touches `Bonds.clinging`, `ZFighterRiteSkyMixin` and `LightTintMixin`
(The Long Dark), and Kingdoms' `ForbiddenArts`, `ItemBonds` and `RelicCurses`.

578 game tests pass. Not seen in game. Waiting on Andy: his word to merge, and the lore paragraph "The nine wreaths".

## Notes
- 2026-12-28 23:52 PR #4354 is merged into master; moved to Agents/Done.
