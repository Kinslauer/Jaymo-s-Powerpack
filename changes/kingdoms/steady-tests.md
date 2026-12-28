# steadier tests, the first smeltery's mould, crews that jam
- **Town smelteries**: the first casting table laid after each start of the game got no ingot cast (`TownSmelteries.Reach`
  hadn't looked Powers' calls up yet). It has one now. The same slip in `ItemBonds` gave one wrong answer after a start.
- **Ships' crews**: hands who jam against each other on a ladder or a step give up after some 5 to 10 seconds, one after
  another, not after 30 (`ShipLife`).
- **Game tests**: the ones that failed now and then no longer hang on the hour, on who stands in the next plot, on a
  villager's build, or on a zombie that happened to rise with a coffin's lid. Each run starts in a new world.
- Built; not played.
