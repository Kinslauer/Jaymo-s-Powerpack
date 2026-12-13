# grab logging - a mob picked up already limp, or one that can't go limp in the hands
- **Nothing changes in play.** `MobRagdolls.grip` now logs a `[grab]` line when the grapple picks up a mob that was
  already ragdolling on the ground, and once per mob when it can't go limp in the hands (so it's held upright), with why.
- Built by the PR checks; not played.
