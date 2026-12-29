---
status: done
task: Find and fix the cause of two Kingdoms game tests that fail at random (honour duel, lone Tideborn)
branch: claude/random-tests
pr: 4369
mods: kingdoms
started: 2026-12-28
owns:
  - kingdoms/src/gametest/java/com/jaymoskingdoms/PeopleFightTests.java
  - kingdoms/src/gametest/java/com/jaymoskingdoms/seas/BloodScentTests.java
---
# Two random tests

- Duel: the opponent was called to tend somebody downed nearby and stopped striking (a game bug, `Downed.canHelp`). Fixed, with a test.
- Tideborn: a finished test's realm stood on, and `OffRoofs` moved the third one off its ground. Every batch now begins with nothing left of the one before (`EmptyBatchMixin`).
- Ten Parries: the veteran stepped in too close. Held to his ground.
- Andy, 2026-12-28: merge it once the checks pass.
- Still random, not fixed here: Cryo's snow freezes solid, cassowary rivals. The Gatekeeper's machines are #4368's.

## Notes
- 2026-12-28 21:01 PR #4369 is merged into master; moved to Agents/Done.
