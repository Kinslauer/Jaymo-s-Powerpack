# Written starts and the small structures stand at last (their blocks were read as air)
- **"Brought in from the dark" wakes you in the hut again**: the Last Lantern and the way-hut were saved in the old
  block-state form (`Name`/`Properties`) under 26.3's DataVersion 5023, which the game doesn't upgrade, so every block
  read as air. The start dug a hut-shaped hole (on Andy's frozen lake, a hole in the ice) and woke you in the water.
  Both builds now name their blocks `id`/`properties`, so the room, cellar, cot, chest and marks are there and you wake by the cot.
- **The same fix for all 16 small structures** (`smalls/`): the four cairns, three cave gardens, farm, mine, stable, hanging
  tree, hollow oak, spruce lookout, the wayside inn and both wicked barns had never stood either. They appear in land
  made from now on (and wayside inns raised from now on).
- **A written start keeps off frozen lakes and the sea**: a site whose ground is ice, or is wet anywhere down to the
  build's bottom layer (its cellar), is passed over (`WrittenStarts.dryUnder`).
- **You never wake in water or a wall in one**: if the wake spot isn't dry standing room, the nearest that is inside
  the build is used, with a log line (`WrittenStarts.wakeSpot`).
- `tools/small_structures.py` writes `id`/`properties` now, and `tools/check_data_refs.py` (PR checks) fails any
  structure template at DataVersion 5006+ that still uses `Name`.
- Built; not played. Checked against 26.3's own `NbtUtils.readBlockState` (reads `id`, else air).
