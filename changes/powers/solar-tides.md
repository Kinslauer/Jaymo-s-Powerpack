# The tide for everyone, and telling it
- **Fishing** (`docs/Solar-Day-Plan.md` T4): sea fish bite more while the tide runs, up to 1.3x at the middle of a
  spring tide's flood or ebb, and less at slack water (0.85x) (`FishWaters.tide`, `Species.activity`). Fish keep the
  world's own hours on the far worlds (`Solar.dayTime`). At a king tide a sea legend rises 1.5x as often
  (`FishLegends`).
- **Crab pots** in the sea fill up to 1.8x as fast on the flood (`CrabPotEntity`).
- **Flotsam washes up**: at the top of a spring high water, now and then something from the sea's odd catch (bottles,
  old gear, bits, finds, a remains' token with Kingdoms) is left on the sand or gravel at the water's edge near someone
  on a sea coast, at most once in two minutes each (`Flotsam.washUp`).
- **Drowned** rise out of the sea 1.5x as often on a high tide at night, 2.5x at a king tide (`DrownedTideMixin`,
  `Solar.drownedTide`).
- **The tidal stream**: within 16 blocks of land in the sea, the still water runs along the shore, one way on the flood
  and the other on the ebb, strongest mid-tide, nothing at slack water: half a river's push at most, on boats,
  swimmers, mobs and items (`TideStream`, from `Currents.carry`).
- **Telling the tide** (T5): Darktide's Flow chip has a tide mark down its left edge (the sea's height, a dot over it on
  the flood and under it on the ebb, gold at a king tide; `DarktideHud`). A fisherman's screen has the tide table:
  the next high water (hour, today or tomorrow), spring, neap or middling tides, and how many days to the next king
  tide (`FishermanScreen`, from `Solar.nextHighWater` and `Solar.nextKingTide`).
- Kingdoms reads the tide through `Solar.springTide`, `kingTide` and `moonNearness`.
- Built; tide table numbers checked in a small harness (high waters about 13,000 ticks apart, king tides from day 36).
  Not played, and no server or client run.
