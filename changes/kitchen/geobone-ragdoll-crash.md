# GeckoLib ragdolls no longer crash the game
- **Crash fixed** (Andy's crash 2026-12-02 19:54, `StackOverflowError` in `GeoBone.hashCode`): a GeckoLib body going limp (a grave-gnawer, hag, drowned and the like) could crash the game, because the straightening added for hunched bodies kept its bones in a `HashSet`, and GeckoLib's own `GeoBone.hashCode` hashes a bone's parent and children, which hash it back without end. `GeoStraighten.spine` now keeps them by identity.
- Built; not played.
