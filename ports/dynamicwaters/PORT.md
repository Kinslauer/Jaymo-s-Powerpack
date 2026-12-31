# Dynamic Waters, ported to 26.3 for Jaymo's Powers

**Dynamic Waters** is by **AdamNew** (https://github.com/AdamNewGames/dynamicwaters-public), licensed under the
**Mozilla Public License 2.0** (see `LICENSE`). This folder is a port of its `main` branch at commit `3e83b3a`
(Dynamic Waters 13.1.1, the Fabric 1.21.1 target of its Stonecutter build) to Minecraft 26.3 Fabric, made because there
is no official 26.3 build. It ships in Jaymo's Powers' free modpack with this credit. Under the MPL every file here
stays under the MPL and its source stays public in this repository.

Some files are adapted from other projects and keep their own licences inside this folder and inside the jar (the jar
carries `LICENSE`, `LICENSES/`, `THIRD_PARTY_NOTICES.md` and this file):
- **TerraFirmaCraft** (EUPL-1.2, `LICENSES/EUPL-1.2.txt`): `FastConcurrentCache` and the `river/` files listed in
  `THIRD_PARTY_NOTICES.md`.
- **Dynamic Waters Async Rivers** by erutobusiness (MIT): `async/MountainRegionStore`, `async/MountainRiverScheduler`.

Once AdamNew releases for 26.3, the pack switches to the official jar and this folder goes.

## Changes from the original

### Build
- Stonecutter resolved for Fabric 1.21.1 (its `//?` blocks kept as the Fabric 1.21.1 branch, the others dropped);
  the Forge and NeoForge platform code and data (`platform/forge`, `platform/neoforge`, `data/dynamicwaters/neoforge`,
  the 1.20.1 access widener and Forge `.cfg` files) left out.
- Plain Loom build like `ports/trmt`: Minecraft 26.3, Fabric Loader 0.19.5, Fabric API 0.162.0+26.3, Loom
  1.18-SNAPSHOT, Forge Config API Port 26.3.1 (the pack already ships it), Mod Menu compile-only; version
  `13.1.1-26.3-jaymo.3`; build output on E:\ on the home PC; Gradle wrapper from `ports/trmt`.
- `fabric.mod.json` written by hand (the original is generated): depends on `minecraft ~26.3`, `fabricloader >=0.19.5`,
  Fabric API and Forge Config API Port; its source link points here.
- Access widener: `accessWidener v2 official` (26.3 has no remapping), plus three lines that open the 26.3 material
  rule context (below). Mixin configs: `JAVA_25`, no refmap.
- Pack formats: resource 97, data 121.

### Code (26.3 API changes)
- Names: `ResourceLocation` → `Identifier`; `ChunkPos` is a record (`x()`, `z()`, `pack()`); `getMinBuildHeight` →
  `getMinY`, `getMaxBuildHeight` → `getMaxY() + 1`; registry lookups; `isClientSide()`; `getDeltaTracker()`;
  coloured terracotta from `Blocks.DYED_TERRACOTTA`; `LilyPadBlock`; `coldEnoughToSnow`/`warmEnoughToRain` take the sea
  level; `isSolidRender()` takes no arguments; `markPosForPostProcessing`.
- Registration: blocks, items and the ice floe get their id on their properties (`setId`); the flow wand has an item
  model definition in `assets/dynamicwaters/items/`.
- Saved flow zones (`FlowZones`) are a codec `SavedDataType`, with the same field names, so the saved file reads the
  same.
- Ice floes: `hurtServer`/`hurtClient`, `ValueInput`/`ValueOutput` saves, `snapTo`; the renderer fills a render
  state and submits its two ice plates through the 26.3 submit pipeline.
- Flow wand: `use` returns an `InteractionResult`, cooldowns go by stack, its chime is a sound packet to the one player,
  tooltips go through the 26.3 tooltip consumer.
- Spawning: river fish come from the biome's `NATURAL_MOB_SPAWNS` attribute (`WeightedList`).
- Climate and biomes: 26.3 has no `RandomState.sampler()` or `BiomeSource.getNoiseBiome(...)`; the new `ClimateAccess`
  keeps one climate sampler per world and asks the biome source's resolver. `MultiNoiseBiomeSourceMixin` now wraps the
  resolvers (`createResolver`, `createResolverForChunk`) with the same river and gorge biome rules.
- Density functions: 26.3 compiles density functions to samplers. `FractalRiverFunction`, `VanillaRiverFlow`,
  `BasinTile`, `CoarseHeightField` and `RandomStateMixin` sample through `DensitySampler`; the hand-made cell
  interpolation is gone because 26.3 interpolates exactly. `NoiseGeneratorSettingsMixin` builds the 8-field 26.3
  `NoiseRouter` (`chunkSurfaceLevel` replaces the old initial density) and caches it, since 26.3 asks for it every chunk.
- Terrain hooks (`NoiseChunkGeneratorMixin`): 26.3 builds noise, surface and carvers in one task. The river prefetch
  moved from `fillFromNoise` to `buildTerrain`, which also leaves the region and structure manager for the chunk; the
  river carving still runs at the head of `buildSurface` (it now gets the noise chunk handed in), and the save-heights
  and repair steps run around `generateCarvers` (one carving pass in 26.3 instead of air and liquid).
- Surface rules are material rules in 26.3: `SurfaceGround` opens `MaterialRuleContext` through the access widener
  instead of reflection; `SurfaceSystemAccessor` targets `MaterialSystem`.
- Carvers only mark a mask in 26.3: `WorldCarverMixin` lays the river protection over `applyCarvingMask` as a filter
  instead of stopping each carved block; `CanyonCarverMixin` takes the new `carve` signature.
- Features take `(level, generator, random, origin)`: `TreeFeatureMixin`, `SpringFeatureMixin`.
- Client: the river bubble is a `SingleQuadParticle`; flow zone outlines are drawn in `LevelRenderEvents.COLLECT_SUBMITS`;
  section redraws go through `levelExtractor`.
- GUI: every screen moved to 26.3's `GuiGraphicsExtractor` (text colours now carry alpha), new mouse events, selection
  list entries, `CycleButton` builders, `Blaze3D.openPath` for "open folder", and block swatches read 26.3 block
  models and tint sources.
- Panorama: 26.3 screens only pass the panorama's spin and the GUI renderer owns the one cube map, so
  `client/PanoramaMixin` keeps a second cube map with the river panorama and draws it in place of vanilla's on the
  Dynamic Waters config screen, and on the title and config screens when "custom main menu panorama" is on (as
  before). `TitleScreenMixin` is gone (PanoramaMixin does its job); `ConfigurationScreenMixin` hooks `extractBackground`.

- Fluid pushing: 26.3 moved the current out of `Entity.updateFluidHeightAndDoFluidPushing` into
  `EntityFluidInteraction.update`, so the per-entity push context is set there (`EntityFluidInteractionMixin`).
  `StructureMixin`, `BiomeSourceMixin` and `FlowingFluidMixin.isWaterHole` take the 26.3 signatures.
- **One Dimension** (in the pack; CustomChunks stacks the Overworld and the Nether into one level, each band with its
  own generator): new `compat/OneDimension` reads CustomChunks' bands by reflection. In a stacked world Dynamic Waters
  works its rivers out with the Overworld band's generator and random state, and only that band's generator carves
  rivers, lays river logs, keeps trees and springs out of rivers and protects rivers from carvers, so the Nether band
  under it gets none of that. CustomChunks builds a band's terrain with no region handed in, so the river hooks take the
  band's region from its structure manager (`StructureManagerAccessor`). Tested on a dedicated server with One
  Dimension 5.0.3 stacking the Overworld over the Nether: the Overworld band keeps its own heights (Y -64 to 319), its
  rivers are carved, the Nether band's generator never carves. Without CustomChunks nothing changes.

- **Joining no longer waits on river building**: on login, respawn and dimension change the server sent each nearby
  main-river region with `MainRivers.getRegion`, which builds it (or waits for a build already under way) on the
  server thread; on the Steam Deck that ran past the 60 s watchdog and the server shut down as a player joined. The
  sync now uses `MainRivers.getRegionAsync`: cached regions go out at once, the rest are built on the prefetch threads
  and sent from the server thread when ready (if the player is still on).
- **The server thread never builds a river region**: mob spawning (`SpawningEvents.riverSpawns` → `getRiverFlow` →
  `MainRivers.findNearest`) built missing regions on the server thread too, and the watchdog killed the Deck server
  the same way. `MainRivers.getRegion` called from "Server thread" now returns the cached region or, if it isn't built
  yet, no main rivers while it is built on the prefetch threads (`buildLater`). Chunk generation runs on worker threads,
  so the rivers carved into terrain are unchanged; only a moment of river spawns or river current right after a region
  first comes into reach can be missed.
- **Nor a basin tile**: tree growth (sapling ticks, bonemeal) reached `HydrologyManager.getWatershedRegion` with the
  cache off, which built a whole 1024-block `BasinTile` on the server thread or joined another thread's build. On
  "Server thread" it now returns an empty, uncached region and queues the tile on the watershed prefetch threads
  (`buildTileLater`); a tree placed before its tile is ready just doesn't see the watershed.
- **Height sampling caches per block**: `CoarseHeightField` read each column's ground height with
  `SamplerContext.EMPTY_UNCACHED`, so every step of the walk down a column worked the whole terrain out again, its
  y-independent parts (continents, erosion and the pack's own continent shapes) included. Each 16x16-cell block now
  reads through one caching context of its own thread (`surfaceAt` makes its own). The heights are the same (2,048
  columns checked against the old way, no difference), and a new world's first river region, which the spawn search
  waits for, went from about 9 minutes to under 1.5 on the cloud test host.
- **River current looked up less often per mob** (server tick cost, Deck spark profile 2026-12-11: the push was 0.9%
  of the server thread at sea, 0.7% of it `getRiverFlow`, since every fish and drowned at sea is in water):
  `LivingEntityMixin.pushMobsInRiver` keeps each mob's last flow and the block it was looked up in, and looks it up
  again only on entering water, on moving to another block (x, y or z) or every 4th tick (spread over mobs by entity
  id). The push itself still applies every tick. Players look it up every tick as before. Vehicles and items keep
  their every-tick lookup (their `getRiverFlow` share was too small to show in the profile). Not built or played yet.
- **No river spawns asked for on ocean spots**: `SpawningEvents.riverSpawns` ran `getRiverFlow` for every water spot
  the spawner tried (about 0.8% of the server thread at sea), although on the open sea it comes out zero (`lowlandFlow`
  returns zero through `isOceanAt`). It now returns before `getRiverFlow` where `isOceanAt` is true (ocean-tagged,
  blacklisted or "ocean"-named biome), so those spots keep the ocean's own mob list. Only change: where a mountain
  river mouth, a flow zone or a flow-override block lies in an ocean biome, ocean mobs spawn there instead of river
  ones. Not built or played yet.

- **Lakes slope down to lower land instead of standing as a wall of water**: a lake column whose neighbour stood more
  than the lake's lip (3) below its surface, or more than `LAKE_HOLD_DEPTH` (8) in an open hollow, got neither water
  nor a bank, so where that neighbour was in the next chunk the lake's water stood as a sheer wall over it (Andy's clip,
  2026-12-09, server world: a lake at y 82 on ground at y 74, x 1104-1119 z 208-223, beside a valley at y 73 on the
  chunk edges at x 1120 and z 224; read from his client's Bobby cache). Such land now gets a berm
  (`LakeHollows.bermTop`, a new branch after the lip wall in `HydrologyManager`): the lake's level beside its water, a
  block lower for each block out, up to `LAKE_BERM_REACH` (16). Lake water is judged with `lakeWaterAt` on
  `LakeHollows.groundAt`, as `besideWater` does, so both chunks at a lake's edge work out the same berm. New chunks
  only. Built; not played.

- **The loading screen's river progress no longer sticks at 75%**: a lowland region's share of "Dynamic Waters: N%" went
  to 75 while its rivers grew and was taken off only when the region was built (`RiverNetworkBuilder.generate`). A
  region is built from its own rivers and its eight neighbours' grown ones, and the neighbours are only built if a chunk
  needs them, so they stayed on the tracker at 75 and the screen read "75%" for as long as the world loaded (Deck,
  2026-12-06, new world: minutes, with no river work left). A region's share now ends when its growing does
  (`RiverNetworkBuilder.grow`), on success or failure. Display only; rivers unchanged. Built; not played.

- **Loaded land only**: the ice floe spawner and the running-water freeze check (`higherWaterBeside`) asked `hasChunkAt`,
  which in 26.3 is also true of a chunk only scheduled, so they read land the server thread then waited to have made.
  They ask `Loaded.made` (a chunk made and loaded, on the server's thread) instead.

- **Structures keep out of mountain rivers and lakes on fresh ground**: `StructureMixin` drops a structure that would
  stand in or beside a mountain river or lake, but `isNearMountainWater` and `isTooCloseToMountainWater` read only the
  watershed cache. A structure start is placed before any chunk near it has its terrain, so before the watershed
  prefetch has run, and on fresh ground the cache is empty: the check saw no water and let it through, and the river or
  lake was carved round it afterwards (Andy's clip, 2026-11-19: qraftyfied's tulip windmill standing in a mountain lake,
  its grass footprint and flowers drowned, its hay bales and bushes floating). Both checks now build the watershed
  regions they look at (`getWatershedRegion`, on the worker thread that places the start; on the server thread it still
  only reads, as before). Built; not played.

- **Gorges only in high ground, gentle banks in the lowlands**: Dynamic Waters set its lowland river heights as fixed
  Ys for vanilla's sea at 63: a river cut a gorge (sheer stepped rock walls) where its ground stood over Y 76, kept
  wide valley banks only under Y 80, sealed caves under ground over Y 90, and gave the river biome only under Y 80.
  The pack's higher sea (`HighSea`, 8 blocks up, the land lifted as much) put Y 76 only 5 blocks over the water, so
  nearly every lowland river through plains cut a ravine with a river at its foot (Andy's clip, 2026-11-26, "ravine
  river hybrids"). Those heights now move with the world's sea (`HydrologyManager.aboveSea`): a gorge starts 13
  blocks over the water as Dynamic Waters meant. And in open-gorge mode (the default) a lowland river's banks climb
  at most one block for every two out from the water, out to the gorge's reach (`BANK_GENTLE_RUN`), so low ground
  eases down to a river as a valley; the drainage routing's ground (`lowlandRouteGround`) takes the same slope.
  Mountain streams running through low ground (under the gorge height, not in a ravine, at a gorge rim or in a
  tunnel) get the same gentle banks (Andy, 2026-11-26, "yes soften": their 1:1 cuts were dressed as bare stone faces).
  Built; not played; new chunks only.

- **The river planner reads the ground, not the caves under it**: `CoarseHeightField` finds each column's ground by
  walking down the router's final density to the first solid block. Near the surface the overworld's final density is
  `min(sloped_cheese, 5 * caves/entrances)`, so over a cave entrance the walk fell through and read the cave's floor:
  on Andy's seed a meadow at Y 77 read as Y 19-42, a mountain stream was routed into that "hollow" and cut down to it,
  a sheer plain-stone slot with dripstone and a lava fall at the bottom (2026-11-26, the same "ravine river hybrids").
  The walk now reads `WiredRouter.withoutCaves(finalDensity)`: every density function the router takes from a
  `caves/` file stands in as solid rock. Built; not played; new chunks only.

- **Lakes read the real ground across a chunk border** (`CoarseHeightField.trueSurfaceAt`, `LakeHollows.groundAt`,
  `WiredRouter.Samplers.carved`): a chunk carving a lake knows its own ground, but works out its neighbours' columns
  from the noise. Since the planner reads the ground with its caves filled in (above), those columns read as solid where
  a cave had opened them: each chunk took the other's side for a bank, neither built one, and the lake ended in a
  straight wall of water on the chunk border (Andy, 2026-12-31, "our rivers are very buggy too"; in a server world 221
  of 225 open lake edges stood exactly on chunk borders). Lakes now read the ground with its caves. Of 1,500 columns, 157
  were read wrong before and 11 now; over 32 lakes, 235 open edges on chunk borders became 5. About 1.5 ms more for a
  chunk with a lake in it. New chunks only.
- **Rivers keep their water beside Flowing Fluids** (`RiverHold`, `RiverHoldFluidMixin`, `RiverHoldRandomTickMixin`,
  `RiverOpenedMixin`, ours): Flowing Fluids makes water finite and refills only seas, rivers and swamps at the sea's
  level, so streams and lakes above it ran out over their first step. The levels a chunk was carved to are worked out
  again (off the server thread, kept in memory), and water at or under them stays full. It pours over steps as vanilla's
  does, takes in water that lands on it, and fills up again where a bucket or a block is taken out of it. A solid block
  dug out of its bank lets out up to 128 blocks of ordinary finite water; the count starts again when the server does.
  Works on chunks made before it too: part-full river water fills as it ticks. Does nothing without Flowing Fluids.
- **Game tests** (`src/gametest`, `gradlew runGametest`): both of the above. Not played.
- **Bank guard** (`BankGuard`, `BankGuardMixin`, ours): wraps `wythers:stony_cliffs` (William Wyther's Overhauled
  Overworld) during decoration and puts back the top 6 blocks of low banks next to inland water (within 5 blocks, at most
  8 over it), which that feature read as cliffs and turned to bare stone. Gorges, mountain cliffs and coasts are untouched.
- **Column watch** (`ColumnWatch`, `/dynamicwaters watch|column`, ours): a test tool that notes each carving step (pool fill,
  hollow refill, cuts, fills, dressing, surface rules, repair pass, bank skin, boulders) for the columns in a box as
  their chunks generate, and reports bare-rock banks with the step that made them. `FeatureWatchMixin`/`StructureWatchMixin` also name each
  feature or structure that changes a watched grass/dirt top. Costs one check per column (or chunk) when off.
- **Left clicks in the shore editors**: 26.3 numbers mouse buttons from 1 (`InputConstants.MOUSE_BUTTON_LEFT` is 1,
  right is 3), so the block picker, riverbank palette and water plant set screens, which waited for button 0, never
  took a left click. They compare with `InputConstants.MOUSE_BUTTON_LEFT` now. Built; not played.

### Data
- Density functions in 26.3 form: `flat_cache`/`cache_2d`/`cache_once` → `cache`, `shifted_noise` → `noise`, binary
  `argument1`/`argument2` → `left`/`right`, unary `argument` → `input` (all built-in packs, compat packs included).
- Tag folders `blocks`/`fluids` → `block`/`fluid`; the flow wand recipe in 26.3 form; the river water blockstate uses
  vanilla's water model.

## Left out or changed, and why
- **Moderner Beta compat** (`ModernBetaChunkGeneratorMixin`) left out: Moderner Beta isn't in the pack and has no 26.3
  build, and its hooks were the old 1.21 signatures.
- **The config screen's panorama fade-in**: 26.3's panorama has no fade parameter, so it shows at once.
- **Compat packs for Tectonic, Larion, Lithosphere and Abridged** are converted to the 26.3 density function format
  but untested: none of those mods are in the pack, and the packs only load when their mod is there.
- The mod's own admin commands (`/dynamicwaters ...`, `/locateriverterrain`) are kept as they were; they are for
  operators, not players.
- **The title screen** (Jaymo's Powers, docs/LookAndFeel-Plan.md f2; Andy ruled 2026-12-06: the pack's own picture first,
  Last World Panorama's capture once a world has been left). The river cube map is now shipped as vanilla's panorama
  (`assets/minecraft/textures/gui/title/background/panorama_0-5.png`, moved from `assets/dynamicwaters/...`), so it is
  the title screen's background until Last World Panorama writes its capture over it. `PanoramaMixin`, which drew the
  river as a second cube map in place of vanilla's, is gone, and with it the river always behind this mod's settings
  screen: that screen now shows the game's panorama like the rest. `showMainMenuButton` defaults to off (no "D" button on
  the title screen). `customMainMenuPanorama` (now "Panorama Behind Settings Screens") defaults to off and only puts the
  panorama behind other mods' settings screens, as `ConfigurationScreenMixin` did. A config file already written keeps
  its old values.
