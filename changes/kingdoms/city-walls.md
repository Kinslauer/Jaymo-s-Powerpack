# city walls - capitals ringed with a stone wall when the world is made
- **City walls** (`CityWalls`, `CityWallPlan`, `ChunkGeneratorCityWallsMixin`): every castle town (seat compound) and every big
  Epic town now gets a ring wall when its chunks are generated. Small Epic towns stay open (a ring would have to be about 96 blocks across on
  average, or it is not built). The ring follows the town's edge, 8 blocks out from the outermost buildings, smoothed so it bends
  gently.
- The wall is 12 high above its own foot, 4-5 thick, with a crenellated wall walk lit by lanterns and a covered gallery inside
  it with arrow slits and torches. Towers 16 high stand every ~24 blocks with a stair inside, doors to the town, the wall walk
  and the gallery. Hatches with ladders drop from the walk into the gallery midway between towers.
- 2, 3 or 4 gatehouses by the town's size, on the compass sides facing best (dry, level): a passage with a raised portcullis,
  hanging lanterns, a guard room above with murder holes (closed trapdoors), a roofed parapet, and stairwells up to the walk
  and the gallery. A causeway crosses the ditch.
- Outside the wall a dry ditch, or a moat (berm, water, bank) where the ring passes near a lake, river or the sea.
- Stone by the land (the same palettes as our other builds), weathered with mossy and cracked blocks; poor towns mix in cobble
  and get timber parapets on their towers, rich ones get hoardings. Wealth is guessed from the town's size; castle towns
  are richer.
- Town buildings the ring would cut or that sit beyond the 8-chunk structure reach are left out of the town.
- The wall is hidden from everything that reads a town's buildings, so courts, homes and builders never treat it as a house.
  The old arc-by-arc wall building (`WalledTowns`) and the enclosure plan skip a town that already has a ring.
- King's Roads (`Roads`) now leave and enter a ringed town through the gate facing the other end.
- `tools/city_walls/WallWalk.java`: lays rings round made-up towns on hills, a slope, steep hills and a lake, places every block
  and walks it like a player; 100 rings, every tower roof and floor, all wall walk and gallery, and the land outside every gate
  reached.
- Built; not played. Not checked in game: the look, the mixin at world gen, and the time it adds to chunk generation.
