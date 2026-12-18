# no copy of you left lying when struck while left for dead
- Andy (2026-12-18, clip at an Acolyte's): "my body was cloned when i respawned". He was left for dead (sure wake 1 of 2), the
  Acolyte kept hitting his body, and the hit that ran his health out again was turned away without a word (no health given
  back), so `Downed#limbo` caught him at none and killed him straight, without asking `Mortality`. That was a real death:
  his Kitchen corpse fell with everything he carried, the death message went out, and he got back up as himself beside it.
- Now every player death `Downed#limbo` catches is rolled by `Mortality` (not only a last blow, as since the 2026-12-17
  give-up fix): one already lying on their way to waking wakes on as before (`Mortality#stillWaking`, no new black), anyone
  else is left for dead or dies for good as any death is. Only a final death (or `death_by_cause` off) leaves a body.
- Which save turned the hit away without giving health back isn't in the server log; this closes the hole whatever it was.
- Built; not played.
