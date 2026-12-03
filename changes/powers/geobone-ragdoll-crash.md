# GeckoLib body going down no longer crashes the game
- **Crash fixed** (Andy's crash 2026-12-02 19:54, `StackOverflowError` in `GeoBone.hashCode`): the game crashed as soon as a GeckoLib body (a grave-gnawer, hag, drowned and the like) was laid downed, because the straightening added for hunched bodies kept its bones in a `HashSet`, and GeckoLib's own `GeoBone.hashCode` hashes a bone's parent and children, which hash it back without end. `GeoStraighten.spine` now keeps them by identity, as `Dismembered` already did.
- Built; not played.
