---
status: done
task: 
branch: claude/project-thread-pdsfqf
with: 
pr: 4645
mods: kingdoms, powers
versions: 
started: 2027-01-01
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/dragons
  - kingdoms/src/client/java/com/jaymoskingdoms/client/dragons
  - src/main/java/com/jaymospowers/power/web/DrakeBody.java
---
# claude-dragon-wings

**Task:** rework the wings of all the dragons, then look at every other winged creature and the players' wings.

## Plan
- Dragons: #4626, #4628 and #4634 merged.
- The other winged ones, from his approved page: #4640 (Kingdoms) and #4641 (Powers) merged.

## Notes
- Each dragon's poses were drawn outside the game with the mod's own classes. Nothing has been seen in the game.

## Done
- 2027-01-01 08:15 PR #4634 is merged into master; moved to Agents/Done.
- 2027-01-01 PRs #4640 and #4641 are merged. The bat horse (`BreedHorseModel`) wasn't on the page; Andy: "redo those", done in #4645 (merged).
- The Kingdoms test `a_volley_goes_off_at_once` failed once on #4641 and passed when run again. Its message showed the gunners and the golem 8 to 11 blocks apart where they start about 6, so something had moved them before they all fired. Cause not found.
