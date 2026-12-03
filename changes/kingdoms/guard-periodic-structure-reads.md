# Background structure checks skip land that isn't loaded
- A sweep for server-thread code that waits on far chunks (the Deck's watchdog crashes) found more background checks
  that loaded or even made a structure's start chunk: they now read only chunks made and loaded (`Loaded`). Fort
  captives and council keepers, caged allays, Illager Arena mobs, keeping-cell smiths, fortress haunts, witch huts,
  river wretches by wrecks, lone woods homes, bog lights, labyrinths, shaft miners, seats, kingdom storage, road tree
  felling and the court cordon. Where a check would otherwise be lost (caged allays, keeping cells), it tries again
  once the land is loaded; the others look again on their next round.
- New `Loaded.startsForStructure` and `Loaded.structureAt`: startsForStructure and getStructureAt over loaded chunks only.
- Built; not played.
