# Porting notes

Jaymo's Tinkering is a Fabric 26.3 port of Mantle (branch `1.21`, NeoForge 1.21.1) and, from stage 2, Tinkers'
Construct 3.12.1 (branch `1.20.1`), both MIT, by SlimeKnights. Mantle's code keeps its `slimeknights.mantle` package.
NeoForge classes Mantle uses are stood in for by small Fabric versions under `com.jaymostinkering.neo`, with the same
names and shapes so Mantle's code changes as little as possible.

## What changed from Mantle, and why

- `/mantle remove_data biome_modifier` is gone: Fabric has no NeoForge biome modifiers. `structure_set` stays.
- The `tag_filled` loot condition is registered with its own codec. Mantle registered it with `TagEmptyCondition`'s
  codec, which made `tag_filled` behave as `tag_empty`.
- Mantle's `SwingArmPacket` is gone: 26.3's `LivingEntity.swing` sends the swing to watchers without resetting the
  attack timer, which is all the packet did.
- Data generators are not ported. Their output (tags, blockstates, atlas) is copied in from Mantle's
  `src/generated/resources`.
- `PotionBucketItem` uses 26.3's consumable and `potion_duration_scale` components (2.5x) instead of its own drinking
  code. Lasting effects match Mantle; instant effects (healing, harming) are no longer 2.5x as strong.
- Block entities save through 26.3's `ValueInput`/`ValueOutput`: `MantleBlockEntity.saveSynced(ValueOutput)`,
  `InventoryBlockEntity.writeInventory/readInventory` (vanilla's `ContainerHelper` layout, same `Items` list).
- `IRetexturedBlockEntity` no longer falls back to NeoForge's per block entity data (Fabric has none):
  `getTextureName` and `updateTexture` are abstract. Mantle's own `DefaultRetexturedBlockEntity` already stored its
  texture itself.
- Model data: `DefaultRetexturedBlockEntity` hands its `ModelData` to models through Fabric's `getRenderData()`.
- Block tooltips: 26.3 dropped `Block.appendHoverText`; blocks implement `IBlockTooltip` and `ItemTooltipMixin`
  calls it for their block items.
- Fluid textures: 26.3 Fabric bakes a fixed `FluidModel.Unbaked` per fluid, so `FluidTextureManager` reads Mantle's
  data-driven fluid textures when a resource reload starts (`prepareSharedState`) and re-registers each fluid's model
  before the bake (`ClientFluidHooks.refreshWorldModels`). NeoForge's `IClientFluidTypeExtensions` is stood in for under
  `com.jaymostinkering.neo.client.extensions.common`; fluids without one read their textures from the baked model.
- Fluid fog and the in-fluid screen overlay: a `FogEnvironment` added first to `FogRenderer`'s list and
  `ScreenEffectRendererMixin` call the fluid's extension. `FluidTexture.FogShape` is Mantle's own small enum now
  (26.3 dropped blaze3d's `FogShape`); it is read from the JSON, and any shape now just caps the fog distances.
- Inverted fluids in the world use their `_inverted` flowing texture but vanilla's flow direction.
- Model loaders (`slimeknights.mantle.client.model`, but `TextureColorHelper` and `util/ModelHelper`) stay out of the
  build until stage 2, which ports them on 26.3's model system with the tables and blocks that use them.
  `TextureMapManager` is not registered until then.
- Extra hearts: `ExtraHeartRenderHandler` replaces the vanilla health and armour HUD elements through Fabric's
  `HudElementRegistry` and draws vanilla's when it is off. The armour bar is placed over the rows it draws.
- Bucket item models: 26.3 needs `assets/mantle/items/*.json` for the stew, honey and potion buckets; the potion bucket
  takes its colour from the `minecraft:potion` tint. Sign wood types are dropped (26.3 signs are data driven).
- Book commands: `/mantle book open` stays. `export_images` and `export_html` are dropped: they rendered pages off
  screen, which 26.3's renderer has no simple way to do.
- Client commands run on Fabric's client command API (`ClientCommands`, `FabricClientCommandSource`).
- `MantleShaders` and its full-bright translucent render type are removed; `MantleRenderTypes` holds the two
  no-cull entity types Mantle still uses.
- `InventoryBlockEntityRenderer` works in 26.3's extract/submit steps with its own render state, and always renders
  off screen (26.3's `shouldRenderOffScreen` takes no block entity to ask).
- Mantle's attributes (knockback multiplier, looting and fortune boosts, experience multiplier, equipment drop chance)
  are added to every entity type through Fabric's `FabricDefaultAttributeRegistry.MODIFY`, which runs once every mod
  has registered its entities, so other mods' mobs get them too.
- NeoForge events Fabric has no callback for are posted by mixins: knockback (`LivingEntityEventsMixin`, around
  `knockback`, before knockback resistance as NeoForge does), death drops (every item a death drops is held back by
  `DropCapture` and `ServerLevelDropCaptureMixin`, passed to `LivingDropsEvent`, then added), death experience, a block
  broken by something (`BlockDropsMixin`: its items and experience pass through `BlockDropsEvent`), equipment drop
  chances (`MobEquipmentDropMixin`) and the loot tables' fortune and looting levels (`BlockEnchantedLootMixin`,
  `EntityEnchantedLootMixin`). Unlike NeoForge, an equipment slot set never to drop (chance 0) is not asked about, so
  a drop chance boost can't make gear drop that a mod keeps from dropping.
- Data reloads: 26.3 binds the tags of its built-in registries (items, blocks, fluids) and the items' components only
  after every data listener has run. `TagLoaderMixin` keeps each reload's loaded tags (`PendingTagContents`) so
  Mantle's tag conditions see them, and `ItemOutput` makes its stack when first used rather than while loading.
  Still to do in stage 2, when Tinkers' data uses them: `ItemStackLoadable` and `FluidContainerIngredient`'s display
  and container stacks are still made while loading.
- Data files: ingredients in Mantle's fluid transfers use 26.3's form (`"input": "minecraft:sponge"`, not
  `{"item": ...}`).
- `MantleCommand.requiresDebugInfoOrOp` counts a source in no level (which 26.3 uses when it marks which commands need
  permission) as needing the permission, instead of crashing as a player joins.
- Custom ingredient types are handed to Fabric's `CustomIngredientSerializer` as they are registered, so recipes can
  use them.
- Recipes: 26.3 keeps recipes on the server only. `RecipeLookup` finds them on either side (the client sees the
  recipes whose serializers Mantle's register asks Fabric to synchronize); a fallback crafting recipe finds no
  alternatives on a client level. 26.3's `RecipeSerializer` is a record of two codecs, so `LoadableRecipeSerializer`
  and `SimpleRecipeSerializer` build one. Recipes have no result getter, so `ICommonRecipe` keeps Mantle's own for
  JEI and books, and `/mantle remove recipes` reads results through it.
- Ingredients: `LazyTagSet` looks its tag up on each use, as 26.3 replaces tag sets on every reload and a set made
  before tags load can't be read. NeoForge's `SizedIngredient` keeps its ingredient under `"ingredient"` (26.3
  ingredients have no map form).
- Registration: spawn egg colours are unused (26.3 spawn eggs are drawn from their item model); block entity types
  take no data fixer type; `EventBusSubscriber` classes are registered by hand (`Subscribers.register`), as Fabric has
  no class scanning.
- Fuel is 26.3's `cooking_fuel` component (`Fuel`); crafting remainders come from 26.3's remainder template
  (`CraftingRemainder`). Fluid blocks of a mob effect no longer clear the effect's cures: 26.3 has no cures.
- `TranslationHelper.getDescriptionId` reads the key back out of the item's name: 26.3 dropped
  `ItemStack.getDescriptionId()`.
- Item stacks can't be made before items are bound, so `ContentSmelting` makes its default fuel list when a page
  first shows it, not when the class loads (which crashed the client at start-up).
- Book structures are upgraded with the game's structure data fixer before they load, as 26.3's own structure loading
  does; older files name their blocks in a form 26.3 no longer reads and showed nothing.
- Mantle's test book (`assets/mantle/books/test`, opened with `/mantle book open mantle:test`) ships as Mantle's does.
