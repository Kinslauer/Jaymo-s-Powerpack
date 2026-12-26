---
status: done
task: cr-4-dodge-dash
branch: claude/cr-4-dodge-dash
with: 
pr: 4163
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
- Likely conflicts with #4125 (cr-7): `Swing`, `FightModules`, `Guard`, `BladeSweep`, `SwingAnim`, `JaymosPowers`, `gen_fight_clips.py`, the game tests' `fabric.mod.json`. Second to merge brings master in.
- `XenoDash` left alone: its one caller was `combat/DashAttack.lunge`, gone. For cr-10.
- Local game tests need `kitchen/` built first (`gradlew jar` there); the Kitchen jar in `libs/` is too old and stops the server.
- One Kingdoms test failed locally, cause not proven: `SnowTownTests.theMidwinterFightPaysTheLastStanding`. See the PR's own Kingdoms job.

## Done
- PR #4163, open, not merged: Andy decides. Eight questions for Andy are at the end of its description.
- Powers game tests 210 of 210, ten of them new (`DodgeTests`).
- Not played, and first person not seen.
- 2026-12-25 19:37 PR #4163 is merged into master; moved to Agents/Done.
