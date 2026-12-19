# YUNG's API, Better Dungeons, Better Ocean Monuments and Extras for 26.3 (Jaymo's Powers port)

Source: github.com/YUNG-GANG/YUNGs-Mods, branch `26.1.2` (commit `fa2cd2c`), by YUNGNICKYOUNG (YUNG-GANG).
Licence: LGPL-3.0-only (each mod's `LICENSE`, shipped in its jar as `LICENSE_<mod>`). This port stays under the LGPL;
its full source is this folder. Picked by Andy on 2026-12-19 for grander places to find ("Port the ones that fit now").

| Folder | Mod id | Version |
|---|---|---|
| `api` | yungsapi | 6.1.3+26.3.jaymo.1 |
| `betterdungeons` | betterdungeons | 6.1.1+26.3.jaymo.1 |
| `betteroceanmonuments` | betteroceanmonuments | 5.1.1+26.3.jaymo.1 |
| `yungsextras` | yungsextras | 6.1.0+26.3.jaymo.1 |

Each folder is the original's `Common` and `Fabric` code and resources merged into one Fabric project (Forge and
NeoForge parts dropped). The other YUNG's mods were left out because the pack has its own of the same thing:
mineshafts (Moog's, Dungeons and Taverns), strongholds, desert and jungle temples, witch huts (Dungeons and Taverns,
Epic), bridges (Moog's paths), the End island (Stellarity) and Nether fortresses (Kingdoms' fortress haunts and dragon
roosts, Dungeons and Taverns).

## What changed
- **Registration.** 26.3 registers structure processor, placement modifier, structure placement and feature types as
  their MapCodecs. New records in `yungsapi.api.autoregister` (`AutoRegisterStructureProcessorType`,
  `AutoRegisterPlacementModifierType`, `AutoRegisterStructurePlacementType`, `AutoRegisterFeatureType`) wrap the codec
  so `@AutoRegister` fields still say what they register; the Fabric type modules register `wrapper.codec()`.
- **Processors.** `StructureProcessor` is an interface with `codec()`. Every processor implements it and returns its
  module's codec; `processBlock`'s fourth argument is now the template-relative `BlockPos` (no processor used it).
  `StructureEntityProcessor` is an abstract class implementing it; the builder's anonymous processor uses
  `MapCodec.unit`.
- **Features (Extras).** `Feature` is an interface with `place(WorldGenLevel, ChunkGenerator, RandomSource, BlockPos)`
  and no config object: each feature is now constructed with its config (`MAP_CODEC.xmap(new, config)`), and its data
  moved from `worldgen/configured_feature` to `worldgen/feature` with the config fields inline beside `type`.
  `RngInitializerPlacement` implements the new `PlacementModifier.modify(..., Consumer<BlockPos>)`.
- **Placement.** `EnhancedRandomSpread` uses `AbstractSpreadingStructurePlacement.ExclusionZone`; its `codec()` returns
  the registered codec through a raw cast (26.3's `RandomSpreadStructurePlacement.codec()` is typed to itself).
- **Renamed 26.3 API:** `RegistryCodecs` (core.registries.codec), `CriterionTrigger` (advancements.triggers),
  `EntityTypes`/`BlockEntityTypes` constants, coloured blocks as `ColorCollection` (`Blocks.WOOL.red()`), copper as
  `weathering()`, ore tags as `BlockItemTags.X.block()`, `markPosForPostProcessing`, `StructurePiecesBuilder`,
  `JigsawBlockInfo.parse` and its `pos()`/`state()`, `EntitySpawnRequest`, `createUncachedResolver`,
  `getStartForStructure(structure, chunk)`, `ChunkGenerator.tryGenerateStructure`'s new arguments, the locate
  pack's `AbstractPackMetadataResources`, `EntityType`'s tag `immuneTo` and `trackDeltas`.
- **Mixins** re-targeted where 26.3 moved them: the magma, delta and vine blockers inject into the new
  `place(WorldGenLevel, ChunkGenerator, RandomSource, BlockPos)`; the basalt blocker into
  `SteppedColumnClusterFeature.canPlaceAt` (an instance method now); the pool weight mixin also names `lambda$static$0`.
- **Data.** Block states in processor lists are written `{"id", "properties"}` (was `Name`/`Properties`).
  Structure spawn overrides use `count` (an int provider) in place of `minCount`/`maxCount`. Loot tables use
  `modifier` (one, or a list) and `condition` in place of `functions` and `conditions`, with `type` in place of
  `function`; `set_components` potions became `set_potion`. Advancements' `player` condition is a single condition
  with the `minecraft:location` entity predicate. Better Ocean Monuments' map tag is now
  `minecraft:on_ocean_monument_maps` (was `on_ocean_explorer_maps`), so explorer maps and Kingdoms' rumours find it.
- `fabric.mod.json`: Fabric Loader 0.19.5, Minecraft ~26.3, Java 25, Cloth Config 26.3; sources link points here.

## Left out
- **Enhanced terrain adaptation and the aquifer override** (YUNG's API's `BeardifierMixin`, `NoiseChunkMixin`, their
  accessors and the `terrainadaptation/beardifier` and `aquiferoverride` code). 26.3 rewrote the beardifier and noise
  chunk as density samplers, and none of the three ported mods uses either (their structures set no
  `enhanced_terrain_adaptation`). The data types still parse; a structure that asks for an enhanced adaptation gets none.
  Vanilla `terrain_adaptation` works as before.
- **`registerBrewingRecipe` and `addCompostableItem`** in the Fabric auto-register helper throw if called: the 26.3
  APIs for them changed and none of the ported mods uses them.

## Not checked
- Built only; not seen in a world. The pack's game tests load all four jars, which checks the mixins apply and the
  worldgen data parses; how the dungeons and monuments sit beside the pack's other worldgen is not checked.
