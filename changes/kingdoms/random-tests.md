# a duellist minds the duel, and tests that failed now and then
- **A duel no longer stalls when someone lies downed nearby.** Whoever you fought (an honour duel, a drill, a lesson or a spar)
  could be called over to tend them, and stopped striking while the bout went on. They mind the bout now, and somebody else
  goes (`Downed`, `ValorFolk`).
- Tests: every batch begins with nothing left of the one before, realms, players or anyone else (`EmptyBatchMixin`,
  `Leftovers.everything`); the veteran of Ten Parries keeps to his ground.
- Tested in game tests (`aDuellistIsNotCalledToTheDowned`); not played.
