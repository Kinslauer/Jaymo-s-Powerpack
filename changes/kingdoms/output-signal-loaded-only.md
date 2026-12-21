# A vault or chest at the edge of new land doesn't freeze the server
- **A block that tells the blocks beside it its contents changed (a trial chamber's vault, a chest, a hopper) no longer makes the land next to it on the spot.** Vanilla means to pass over land that isn't there yet, but in this version its check is also true of land only queued to be made, so the server waited for it: 6.8 s on the Deck while a player joined a new world (2026-12-21). It now passes over land that isn't made and loaded.
- Classes: `mixin/OutputSignalLoadedMixin` (`Level.updateNeighbourForOutputSignal`).
- Built; not played.
