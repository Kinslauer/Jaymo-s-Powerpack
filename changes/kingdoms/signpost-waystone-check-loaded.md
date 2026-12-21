# A new village signpost doesn't load far-off land
- **Signpost's village posts no longer freeze the server while they pick where to point.** Before a sign points to a village, Signpost checks that village's waystone is still standing, and that loaded the stone's chunk however far away: 3.4 s on the Deck as a player rode into new land (2026-12-20). A waystone whose chunk isn't loaded is now taken to be still there, and Signpost checks it again once its chunk is loaded. Only a stone in loaded land is ever found gone, as before.
- Classes: `mixin/signpost/WaystoneCheckLoadedMixin` (Signpost's `WaystoneLibrary.checkEntity`).
- Built; not played.
