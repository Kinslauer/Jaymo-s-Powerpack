# The testers' Prism pack gets Immersive Aircraft and Immersive Machinery
- **Joining works again from Prism**: both ports were on the Deck's server but missing from the auto-updating tester
  pack, so joining failed with "Received 76 registry entries that are unknown to this client".
- `packwizList` and `profileMods` (`build.gradle`) didn't depend on `buildImmersiveAircraft` and
  `buildImmersiveMachinery`. On CI's clean checkout the jars weren't there yet, and an empty file tree is no error, so
  the pack was published without them.
- Not played.
