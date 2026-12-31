# The server no longer stops to wait for land that isn't made yet
- **Ore veins** (`GroundChanges`): a chunk gets its new ore only once every chunk round it is there. Ore laid at the edge
  asked the block over the border about its shape, and the whole server waited while that land was made. The chunk gets
  the same ore on a later walk round you.
- **Every mob's paths** (`mixin/PathNavigationMixin`): a new path that runs into land still being made no longer reads the
  blocks there. Tree spiders climbing to a perch did it most; a mob on the wing hunting did too.
- **Wind** (`sailing/WindPush`): sleepers and anyone by land still being made are passed over before the "in water?" look,
  which read a sleeper's bed. The look upwind for shelter skips such land too.
- **Quicksand and trap noticing, a captive's post, tree spiders, bog lights** (`creatures/BogLights`, `FeatsBody`,
  `Shackles`, `wild/SpiderKinds`): each leaves land alone until it is made.
- **Solmeri flight** (`SolmeriFlight`): at full speed it no longer breaks blocks within 2 blocks of land that isn't there yet.
- These held the Deck's server up for about two minutes in all between Dec 27 and 31, up to 6 seconds at a time.
- Game tests: `UnmadeLandTests`. Not played.
