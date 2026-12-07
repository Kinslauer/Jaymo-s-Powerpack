---
status: done
task: look-wake-at-night-and-start-wait
branch: claude/look-wake-at-night-and-start-wait
with: 
pr: 2844
mods: kingdoms
versions: 
started: 2026-12-06
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/StoryBegin.java
  - kingdoms/src/main/java/com/jaymoskingdoms/StoryGround.java
  - kingdoms/src/main/java/com/jaymoskingdoms/LifeStory.java
  - kingdoms/src/main/java/com/jaymoskingdoms/WrittenStarts.java
  - kingdoms/src/main/java/com/jaymoskingdoms/FarmhandWake.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/StoryHoldScreen.java
  - changes/kingdoms/claude-look-wake-at-night-and-start-wait.md
---
# Waking at night, and the start never giving up

**Task:** Keep new players from waking at night after character creation and slow start loading, and stop the start-loading pipeline and hold screen from giving up prematurely instead of waiting as long as finding the chosen start takes.

## Plan
- Pause the Overworld clock while every online player is still in character creation, start loading, or waiting on Begin Journey (`StoryBegin`), and when a player begins their journey with nobody else out in the world, advance dusk/night to morning daylight.
- Remove automatic timeouts in `StoryGround` for chosen starts (`ahead`, `harbour`, `milestone`, `citadelWhenLoaded`, and while village land is still loading in `foundInVillage`).
- Fix `WrittenStarts` chunk requesting (request all missing chunks across the build's margin box) and let `LifeStory` try multiple spots for `Start.WRITTEN` before giving up.
- Keep `StoryHoldScreen` from timing out while chunks around the player have not yet arrived on the client, and keep `FarmhandWake` from expiring while waiting behind the hold screen.

## Notes
- 2026-12-06: Claimed and checked active agent notes; no file ownership conflicts.

## Done
- New players wake in daylight (Overworld clock paused while all online players are in creation/loading/Begin Journey, and dusk/night advanced to morning on Begin Journey when nobody else is out in the world).
- Start loading (`StoryGround`, `StoryHoldScreen`, `FarmhandWake`, `WrittenStarts`, `LifeStory`) waits as long as finding and generating the chosen start takes instead of timing out early.
- Verified with `kingdoms/gradlew.bat build --no-daemon` and `python tools/pr_checks.py` (7 changed files). Not played in-game.
- PR: https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2844
- 2026-12-06 21:09 PR #2844 is merged into master; moved to Agents/Done.
