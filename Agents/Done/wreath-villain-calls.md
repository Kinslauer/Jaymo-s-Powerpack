---
status: done
task: Wreaths step 4c, the four villains' wreaths call players once free, Eclipse's deep-dark call, and its rising in hardcore worlds
branch: claude/wreath-villain-calls
mods: powers
pr: 4383
started: 2026-12-29
owns:
  - src/main/java/com/jaymospowers/wreaths/
---
# The villains' wreaths call
- Andy said yes to starting on it (2026-12-29). Picks: `sys-deeds`, `sys-darkdeath`, `sys-hardcore` (docs/Farwatch-Wreaths-Plan.md).
- Touches `core/wounds/Mortality.decide` (one hook where heart crystals are) and `leftForDead`.
- Built and in review as #4383; full Powers tests pass. Not played, never tried in a real hardcore world. Merge needs Andy.

## Notes
- 2026-12-29 06:28 PR #4383 is merged into master; moved to Agents/Done.
