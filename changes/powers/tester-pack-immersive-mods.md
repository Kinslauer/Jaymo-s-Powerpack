# the auto-updating Prism pack gets Immersive Aircraft and Immersive Machinery
- **Joining works again from Prism**: both mods were on the Deck's server but missing from the auto-updating pack, so joining failed with "Received 76 registry entries that are unknown to this client".
- `packwizList` and `profileMods` (`build.gradle`) didn't depend on `buildImmersiveAircraft` and `buildImmersiveMachinery`: on a clean checkout the jars weren't there yet, and an empty file tree is no error.
