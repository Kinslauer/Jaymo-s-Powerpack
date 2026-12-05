# Stop NPCs from tracking underground or out-of-sight targets indefinitely
- Fixed MCA guards and other humanoid NPCs locking onto underground or out-of-line-of-sight enemies and pacing over the same block forever:
  - `Comrades.stand` now clears `WALK_TARGET` and MCA's cached `NEAREST_GUARD_ENEMY` (`McaBridge`/`McaCompat.clearGuardEnemy`) so `StartAttacking` doesn't immediately re-lock a dropped target.
  - `Senses.WatchGoal` only records `track.seen` when `hasLineOfSight` is true, drops never-seen targets quickly without walking to their unseen spot, and drops stalled unreachable targets after 6 seconds on a 10-second ignore cooldown (`Senses.ignored`, cleared if struck; checked in `McaGuardFoesMixin`, `Comrades`, `AlarmBells`, `Frights`, and `Followers`).
  - Removed blind 6-block line-of-sight bypasses in `Comrades.candidates` and `Followers.sendAt`, required line of sight in `AlarmBells.nearestFoe` and `Frights.nearestMenace`, and excluded deep underground cave monsters from town-alarm scans (`AlarmBells.aboveGround`, `Frights.dangerAt`).
- Built (`compileJava`, `compileClientJava`); not played in-game.
