---
status: stalled
task: cr-4-dodge-dash
branch: claude/cr-4-dodge-dash
with: 
pr: 
mods: Powers, Kingdoms (only the links to the old Dodge)
versions: 
started: 2026-12-25
owns:
  - src/main/java/com/jaymospowers/fight/Dodge.java
  - src/client/java/com/jaymospowers/client/fight/DodgeClient.java
  - src/client/java/com/jaymospowers/client/fight/EvadePose.java
  - src/gametest/java/com/jaymospowers/fight/DodgeTests.java
---
# cr-4: dodge and dash on the new fight core

**Task:** step 4 of the combat rebuild (Inbox/cr-4-dodge-dash.md): a dodge, a dash and a perfect dodge, each with its own
switch, that work because the blade misses the body that moved.

## Plan
- `fight/Dodge` with small hooks in `Swing`, `Guard` and `BladeSweep` (PR #4125 also edits `Swing`: keep them small).
- Old numbers, new wiring; hook back in what used the old `stamina/Dodge`.
- Game tests beside `SwingTests` and `GuardTests`. PR stays open for Andy; not merged.

## Notes
- 

## Done
- 2026-12-25 18:14 No sign of work for 30 min: marked stalled (whoever ran it stopped).
