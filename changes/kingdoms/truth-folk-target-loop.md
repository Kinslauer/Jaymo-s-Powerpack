# Truth folk fighting each other no longer crash the server
- **Crash fix**: the Deck server died with a StackOverflowError when two villagers or townsfolk who follow a faith were
  at each other's throats. Asking whether one may strike the other (The Truth's "spare the innocent" rule) looked at
  the other's target through `Mob.getTarget()`, which in 26.3 checks that target with the other's own `canAttack`, and
  that asked the same rule back the other way, round and round.
- `Commandments.innocent` now reads the target unchecked (`getTargetUnchecked`). No other `canAttack` rule of ours
  reads a target.
- Built; not reproduced in game.
