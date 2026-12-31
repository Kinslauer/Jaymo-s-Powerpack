# The server no longer stops to wait for land that isn't made yet
- **Ore veins** (`GroundChanges`): a chunk gets its new ore only once every chunk round it is there. Ore laid at the edge
  asked the block over the border about its shape, and the whole server waited while that land was made. The chunk gets
  the same ore on a later walk round you.
- **Wind** (`sailing/WindPush`): the look upwind for shelter now skips land still being made (it asked `hasChunksAt`, which
  is also true of land only on its way).
- **Tree spiders, bog lights, a captive's post, rooms and the Solmeri flight** (`wild/SpiderKinds`, `creatures/BogLights`,
  `Shackles`, `Rooms`, `SolmeriFlight`): each leaves land alone until it is made. A Solmeri at full speed no longer breaks
  blocks within 2 blocks of land that isn't there yet.
- These seven held the Deck's server up for over two minutes in all between Dec 27 and 31, up to 6 seconds at a time.
- Game tests: `UnmadeLandTests`. Built; not played.
