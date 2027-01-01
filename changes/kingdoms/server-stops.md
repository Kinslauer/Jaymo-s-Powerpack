# far fewer stops of the whole server for land that isn't made yet
- **Any mob choosing somewhere to walk** picks only land that is there. A Night Bleeder running for shade held the server still for
  seconds at a time.
- **Someone just carried to new land** is passed over by the checks that look at the ground round each player (the road's pace, sun and
  weather, tracks, townsfolk's remarks, wild things coming up) until that land is made.
- **People out of their own land**, the kind of land is worked out without making it.
- **Warrens, shallow graves and cellars** are dug only when all the land they reach is made; if not, that place keeps its chance for a
  later look.
- **New villages and towns** look at a site only once its land is made. A new kingdom's farm goes up at once if its land is there, else as
  soon as it is and nobody is near to see (after a restart its builders build it).
- **Villagers arriving with new land** get their people's height and build as soon as the land round them is there.
- Undertakers and frightened townsfolk pass over land that isn't made.
- `GoalUtilsMixin`, `Loaded.under`, `HomeLands`, `RoadPace`, `Haunts`, `VillageStyles`, `Construction.finishOnceMade`,
  `VillagerHeritage.body`, `Undertakers`, `Panics`. Game test in `UnmadeLandTests`.
- Type-checked only: not built with Gradle, game tests not run, not played. Still there: an explorer's map looked up while the world is
  loading the same building's pieces can hold the server (29 s once).
