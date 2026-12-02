# Fire that roars: flames, embers, black smoke cores, campfire columns
Andy's smoke picks, wave 3 (the Physics Mod fire look, remade in our own code; the room smoke and burning bodies are Jaymo's Powers'):
- **Bigger, livelier flames** (BlazingFires): the fires within 32 blocks are found every half second (sections without fire skipped), and each tick, on a budget (40, a third in low-end mode), tongues of flame (Powers' flame_lick; vanilla's flame without Powers) leap up off them, leaning along the wind under the open sky.
- **Many more embers**: up to 12 a tick off burning blocks; a block that burns out (a beam gone, a tree fallen, a roof caved in) throws a gust of 12 embers and a burst of flame (5 gusts a scan). Embers now swirl in the updraft before the wind takes them (EmberParticle).
- **A dense, dark core**: one puff in three of a big blaze's plume budget is a small, nearly black core low over the flames, lit orange, rising slower and paling as it climbs (FireSmoke.core). A lone fire's smoke starts black at its foot. The high smog, the low bank and the ground smoke keep their heights and spread.
- **Campfires**: a lazy column of smoke that leans downwind under the open sky and thins out slowly; a signal fire's climbs faster and lasts longer.
- **Blazes** trail dark smoke and embers as they fly.
- **Smoke sickness** also counts Jaymo's Powers' room-filling fire smoke at your eyes (PowersCompat.fireGas), not thinned for being indoors; staying low still helps.
- Built; not played. The burning mangrove swamp is the lag test still to do.
