# A grabbed mob stays in your hands
- **A mob grabbed while standing no longer vanishes.** Its limp body thought it had just moved all the way from the middle of the
  world, and was thrown that far again a tick later (`ragdoll.MobRagdolls`).
- **A teleport onto a body no longer flings it.** Someone teleported beside a limp body counted as running into it at the speed of
  the whole jump. More than 8 blocks in a tick is no longer a kick (`ragdoll.LevelRagdollWorld`).
- Built and game tests; not played.
