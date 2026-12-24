# Porting notes

Jaymo's Tinkering is a Fabric 26.3 port of Mantle (branch `1.21`, NeoForge 1.21.1) and, from stage 2, Tinkers'
Construct 3.13.0 (KnightMiner's `1.21` branch, NeoForge 1.21.1, itself unfinished), both MIT, by SlimeKnights. Mantle's code keeps its `slimeknights.mantle` package.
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

## What changed from Tinkers' Construct, and why

Tinkers' code keeps its `slimeknights.tconstruct` package and its `tconstruct` namespace. Its `1.21` branch still had
calls from 1.20 in many files, so some parts were ported by what the code is for, not by renaming.

Blocks and world
- Congealed slime and slimesteel bounce through the block's `bounceRestitution`; the antigravity ceiling bounce
  mirrors it. `ControllerBlock` gives its path type through the block stand-in.
- Stained glass colours beacons through `BeaconBeamBlock` and a mixin, as NeoForge's beacon colour hook is gone.
- `AlloyerBlock` rechecks all its sides on a neighbour change.
- World generation is in its own section, "Slime world".
- Wall heads take their loot table by name. Charged creeper heads drop as a built item entity.
- A fuel's burn time is unknown on the client and reads as 200 there.

Recipes and data
- Nested ingredient JSON is always under `"match"` (26.3 ingredients are a string, list or tag, never a map).
- Shaped and shapeless material recipes use 26.3's common and book info fields.
- Material JSON conditions are read through `ICondition.CODEC`; the JSON listeners use Mantle's shared Gson.
- Armour trims: 26.3 patterns and materials no longer name their items. The template's pattern is read from the
  smithing trim recipes (sent to clients for this), the material from the item's `provides_trim_material` component.
  Anything listing these recipes on a client must call `ArmorTrimRecipe.getTemplatePatterns` first.
- Armour dyeing reads the `dye` component instead of NeoForge's dye tags.
- `FakeRegistryEntry` (a data generator helper that added stand-in entries for other mods) is gone: 26.3 registries
  can't be reopened.

Tools and combat
- A tool's display name is kept in the vanilla `item_name` component. Stat names no longer cover enchantments.
- Held armour modifiers use the ids `tconstruct:held_armor.<hand>`; armour modifier ids match vanilla's.
- The armour maths that undoes vanilla's reduction ignores armour effects from the attacker's weapon enchantments.
- Mining speed under water comes from the `submerged_mining_speed` attribute (0.2 when a mob lacks it).
- Arrows: infinity never applies to tool arrows; NeoForge's arrow nock and loose events are gone; punch knockback
  is kept on the arrow by a mixin (26.3 arrows only know the bow's enchantments). The enderference arrow path awards
  26.3's killed-by-arrow advancement trigger, which replaced the crossbow one.
- Shurikens pass portals and gateways through the game's own block effects after they move.
- A reflected fireball only needs its new heading: 26.3 fireballs speed up along the way they move.
- Drill and spin attacks hit with the held tool and the wielder's attack damage (26.3 wants both named).
- Shield disabling goes through the `blocks_attacks` component, so only items with that component can be knocked
  away. A tool gets the component as its stats are built, whenever it can block (shields, and the blocking modifier).
  How much, how wide and what goes past a shield (`bypasses_shield`) is still Tinkers' own logic. The component stays on
  a broken shield, which cannot be raised.
- Indestructible dropped tools stay by being marked invulnerable and winding their age back.
- Teleporting keeps the look direction and momentum through 26.3's relative movement flags.
- The sling's knockback ray uses the target's pick radius instead of a fixed 0.3 margin.
- Soul speed treats fences, walls and gates as reaching up into the block above (NeoForge asked the block).
- Fire modifiers light TNT through vanilla priming, so the TNT game rule and adventure mode can refuse it.
- With a chestplate interaction, sneaking only skips the block when the other hand holds something.
- The brush modifier hands the used tool to the brushed block as the brush.

Effects and loot
- Effect cures by item are named cures: milk, honey, or the item's id; a worn piece's effects are cured by
  `remove_<piece>`.
- Looting and fortune: the loot enchantment events carry what NeoForge's do (the mob and damage source, or the block,
  position, tool and breaker). The mob event is also posted with a level of 0 when nothing living made the kill, so
  bleeding kills still count. Severing reads its looting level through the same event.
- Tinkers' fluids never drown anything: 26.3 only drowns in the water tag, and `canDrownIn` is not asked.

## Data: generated, not hand-kept

Tinkers' data (recipes, tags, loot tables, advancements, materials, modifiers, tool definitions, fluid effects and the
rest) comes from Tinkers' own data providers, which live in the `datagen` source set and run on Fabric's data
generator: `gradlew runDatagen` (entry point `com.jaymostinkering.datagen.TinkeringDataGenerator`). The output is
`src/main/generated` and is committed; rerun the task after changing a provider.

- Mantle's bottle, bowl and potion transfers are generated too. Mantle's tags stay hand-kept in
  `src/main/resources/data`; the four that Tinkers adds to (`mantle:gauges/attached`, `hides_gauge_amount`, `soup`,
  the `replaceable` menu tag) are in `src/datagen/resources/tag_seeds` instead and the tag provider starts those tags
  from the seed, since one jar can hold only one file per tag.
- Left out: Tinkers' mock recipes and the melting-recipe dump command config (development helpers); the piggyback
  pack's recipe and advancement (the pack is not part of this port).
- A tag that does not exist is a load error in 26.3 (it was an empty ingredient before), and recipes are a registry,
  so one bad recipe stops the server from starting. So: `c:storage_blocks/amethyst` and `c:storage_blocks/quartz`
  (Forge tags that the common tags on Fabric lack) are defined here with the vanilla blocks in them; the loot
  modifiers for other mods' ores carry a load condition on their nugget tag (`neoforge:conditions` in the loot
  modifier file, read by our loot modifier manager); loot table injections for other mods use
  `fabric:load_conditions`.
- Tag ingredients made in code hold Mantle's lazy tag set (tags are bound after everything else loads). A mixin on
  `HolderSetCodec` writes any holder set that names a tag as that tag; without it they were written as empty lists.
- Nothing that loads from data may build an `ItemStack`: item components are bound after recipes and reload
  listeners have run. Loaders keep an `ItemStackTemplate` and make the stack on use (`ItemStackLoadable.*_TEMPLATE*`,
  the fluid container ingredient, removal recipe leftovers, the edible, infinity and block item provider modules,
  the cure effect, station layout icons); the castable lookup reads an output's item without making its stack.
- Data that names registry entries (advancements, tool definitions, fluid effects, mob equipment, station layouts) is
  written and read with registry access. `RegistryOwners` (datagen only) makes holders and tag sets for entries the
  run does not create, such as the instrument tag, by reading a registry's owner from one of its entries by reflection.
- Armour trim templates are listed item by item (there is no template tag); `LOGS_THAT_BURN`, `DYEABLE` and
  `TRIM_TEMPLATES` tag entries are gone with their tags; compost chances are item components
  (`tconstruct:compostable/chance_35` and `chance_40`); loot counts are whole-number ranges.
- The five slime island advancements cannot be earned until the islands exist: an advancement naming a missing
  structure fails to load. `AdvancementsProvider.SLIME_ISLANDS` turns the real criterion on in the slime island stage.
- Fixed on the way (wrong in the 1.21 branch too): the silica glass block tag copied the pane tag; `HasComponentPredicate`
  registered its registry instead of its loader; the projectile loot enchantment module named the wrong hook; both
  material repair modules read their JSON nested under a key they are not written under; modifier redirects looked
  for their target in the previous reload's modifiers; the modifier repair recipe asked for a recipe id that no
  longer reaches recipes; the melting fuel and incremental recipe checks compared against the wrong empty value;
  the attribute module failed on a missing name; registry aliases were added before their targets existed.
- Known and harmless: at start vanilla warns that eleven material recipes "can't be placed due to empty ingredients"
  (their ingredients are worked out from materials, which the recipe book cannot place); "No key layers in MapLike"
  is vanilla reading the default `generator-settings`.

## Client and assets

Assets: converted, not hand-kept
- `python3 tools/convert_assets.py <Tinkers' Construct source> <vanilla assets>` writes `assets/tconstruct` from
  Tinkers' own resources and `src/generated` assets (about 16,900 files). It rewrites models, item definitions and
  block states each run; rerun it after pulling new upstream assets. Hand-kept beside it: Mantle's flat item parents
  (`mantle:item/default`, `default_tool`, `bucket_drip`), the block atlas additions (`fluid/`, `gui/modifiers/`,
  `gui/tinker_pattern/`) and the key category name.
- Every item has a 26.3 item definition. NeoForge model loaders became item model types: `tconstruct:tool`,
  `tconstruct:material`, `tconstruct:overrides` (model overrides, each with its own tool settings),
  `mantle:item_layer`, `mantle:fluid_container`, `mantle:retextured`; keyed models became `minecraft:select` on a
  component; composite blocks became `minecraft:composite` items and multipart block states.
- Flat item models without a `layer0` use Mantle's parents, as vanilla's `item/generated` names `layer0` as its
  particle. Model `colors` became `light_emission` elements (glow) and recoloured textures under
  `textures/block/tinted` (tint); a root `transform` is applied to the elements.
- Tinkers' display contexts no longer exist as their own contexts: melter, table and casting basin read as `none`,
  casting table, fluid cannon and thrown as `fixed`. A tool model keeps its thrown transform in a `thrown` setting
  and applies it when the model is drawn for a projectile.
- Left for later stages, and logged or blank until then: armour on the body, the slimeskull model (one "Unknown
  Modifier Model loader tconstruct:slimeskull" error at start), fancy item frames, books, trims and the part texture
  generator (stage 5).
- Not carried over: the per-pixel layer mask (`ItemLayerPixels`), texture validation at load, fluid container
  component overrides and the ray tracer helper. The fluid container and retextured models were written for 26.3
  rather than converted; NeoForge's bucket mask is not used.

Client code
- Server packets reach the client through Fabric's client play networking (`PayloadRegistrar.hookUpClient`), the
  client's block entity lookup (`SafeClientAccess.client`) and packet sender are installed at client start. Without
  these, tools drew as "Missing tool data" and table screens crashed on open; stage 1 shipped without them.
- Minecraft numbers the left mouse button 1 and the right 3. Screens read mouse events through
  `MouseButtons` (0 left, 1 right, 2 middle), never the event's own number.
- The tinker station's cover and slot backs are drawn see-through through a tinted draw, as shader colour is gone.
- Recipe caches are told to reload when the server's tags reach the client.
- Tint sources need an alpha: the chest's default dye colour is opaque; modifier crystals take their modifier's
  colour through the `tconstruct:modifier_crystal` tint source.

Found in play and fixed (wrong in the 1.21 branch too unless noted)
- `ModifierEntries.createUnchecked` never kept an entry, so every modifier list read back empty from the network and
  from a save: tools lost their added modifiers on the client and on reload.
- `ModifierSlots` did not compare by value, so no two modified tools were ever the same stack.
- A part or anvil without a material had its rarity component removed, which marks the stack as changed; it now
  takes the item's own rarity back.
- Tag conditions on recipes, advancements and loot tables that Minecraft loads itself saw no tags on the first
  load (ours: they load before any reload listener is handed the registries), so every tag-guarded recipe was
  dropped, the plain planks and logs material recipes among them. `NeoForgeConditions` now reads the tags the tag
  loader just read.
- Equipment slot arrays are sized by the number of slots (26.3 has eight; six crashed the server on join).
- The melting fuel lookups compared an empty fluid set by identity, which failed for a set read from the network and
  dropped players on join.
- Creative tabs threw on a stack added twice (pattern, signs, arrow cast, repeated material variants); tabs now add
  each stack once.
- Smaller fixes made while porting the models: the tool model's ammo setting reads `component`, the compound
  modifier model's cache key, and the trident's display.

Checked in a cloud client (software rendering, no sound): the part builder makes a part and shows material stats;
the tinker station builds a tool from parts and its layout buttons work; the anvil adds haste; the tool mines, wears
and drops the block; the modifier worktable removes a modifier and returns the sponge; the tinkers chest stores a
tool; the crafting station crafts and shows its items on the table; all seven creative tabs open. Not checked: sound,
thrown tools, bows, armour, and anything on a real graphics card.

## Smeltery and foundry

Drawing
- Block entity renderers are split in 26.3: they copy what they need into a render state, then submit it. Every
  smeltery renderer was rewritten that way. The cast item fading in goes through `CastingItemFade`.
- Block models with their own logic (tank, fluid texture, material block, connected textures) are Fabric custom block
  state models under `library/client/model/block`, `library/client/model/tools` and `mantle/client/model/connected`;
  their items are item model types of the same names. The gui-only model is part of the tank item type.
- `convert_assets.py` converts all of these loaders, and writes block states after models because a connected model's
  faces are named in both. Recoloured glass joins through texture names worked out from the face's tint slot.
- Melter and casting blocks show tools small through the `small_tools` item tag, as before.

Behaviour that differs from Tinkers'
- Block entities hear `onLoad` at the start of the next block entity tick, on both sides, as NeoForge does. Calling it
  while the chunk was still loading froze the server when a saved tank looked for its controller.
- Recipe caches that hold registry entries are rebuilt on each data load and never read before the tags are bound.
- Milk is Tinkers' own `tconstruct:milk` fluid (NeoForge supplied one): it can't be placed, fills the vanilla bucket and
  is in `c:milk`. A bucket of blazing blood burns for 30,000 ticks, through a context int provider file.
- A basin with no cast used to refuse every pour: recipe lookup skips an input whose item slots are all empty, so
  `CastingRecipeInput` now counts as filled while it holds fluid. A cast that was cooling when the world saved
  finishes after loading (the recipe's name was saved unreadably). Channels are unpowered by default, so one placed
  by a command or structure keeps its spout.

Our dangers (`com.jaymostinkering.dangers`)
- `HotWalls`: while fuel burns, leaning on any block of the structure burns for half a heart a second. The
  `HotWalls.SPARED` event lets gear spare its wearer.
- `SmelteryDangers`: rain into an open top burns the fuel three times as fast. A thunderstorm puts the fire out for as
  long as it lasts and cracks one brick. Each melt has a 1 in 400 chance to crack a brick. Each cracked brick has a 1
  in 40 chance a second to leak a nugget's worth of metal.
- `CrackedBricks`: seared bricks turn into Tinkers' cracked seared bricks. A hammer (`jaymostinkering:brick_hammers`)
  in one hand and grout in the other mends one for one grout.
- Endermen in a smeltery cannot teleport out while they cook.
- Different from the old remake: a storm costs the fuel already burning, not the tank's lava. Scorched bricks have no
  cracked kind in Tinkers', so the foundry burns and drowns in rain but does not crack.

Checked by game tests: forming, melting, alloying, faucet casts, channels into a basin, a cast saved while cooling,
foundry byproducts, skeleton milk, the blazing blood furnace, and each danger. Checked in a cloud client (software
rendering, no sound): the smeltery, foundry, melter, alloyer and duct screens, pouring and casting, joined glass and
panes, tanks and gauges, a wall burn, rain, a storm, and mending a brick. Not seen in the client, only tested: the leak's
particles and the held enderman. Not checked: sound and anything on a real graphics card.

## Slime world

World generation
- 26.3 has no configured features: trees, ores and geodes are `Feature` records in `worldgen/feature`, made by
  `WorldgenProvider`. The enderbark tree grower picks the small and tall tree 3:17, as before.
- Biome additions are code (`com.jaymostinkering.world.WorldAdditions`), as Fabric has no biome modifier files.
- Sky slimes have a spawn weight of 10 in the Overworld, not 100. They only stand on slimy ground, so nearly every pick
  was a lost spawn, and other monsters thinned out. Islands have their own spawn lists and are not affected.
- Island templates are upgraded to 26.3 when the data is generated (`StructureRepalleter`), so nothing is upgraded while
  a world is made.

Rarer, and out of the way (Andy's pick)
- The four kinds of spot are 42, 50, 21 and 35 chunks apart (sea, sky, lava, End). Tinkers' has 30, 35, 15 and 25, so
  there are about half as many.
- `Solitude`: no island within 12 chunks of a structure in `#jaymostinkering:settlements`, which is
  `#minecraft:village` (so towns other mods tag as villages count) and Kingdoms' castles, cities, manors, steadings
  and cathedrals. It asks each structure whether it would really stand there. Vanilla's exclusion zone takes a single
  structure set and counts unused spots too.
- Overworld sky islands start no higher than 165, under the clouds at 192 that veil the Aether, and need 40 blocks of air
  below them. Over high mountains there is none.
- An island in the sea needs open sea at its middle and at two of four places near its edge. Tinkers' put most lava
  islands inside the netherrack. In a 400x400 chunk Nether, 58 of 187 spots pass.
- Clay islands grow short grass; Tinkers' asked for the block of grass, which stood on itself.

Drawing
- The terracube keeps the old magma cube texture layout through its own model layer. Slimes wear helmets, heads and
  blocks through `SlimeArmorLayer`, on vanilla's equipment renderer.
- Tinkers' nine mob heads are placed, worn and shown as items through vanilla's skull renderer (two small mixins); item
  definitions name them `tconstruct:<head>`.
- Slimy plants are tinted by position in the world and by a fixed colour as items. The three spawn eggs are our own
  pictures (`tools/gen_spawn_eggs.py`), as 26.3 no longer tints one egg.

Checked by game tests: each sapling grows, each island builds from a real Overworld or Nether plan with its ground and
trees, no island near a village or over the clouds in 800x800 chunks (67 islands, 11 spots refused for a village), lava
islands in open lava, geodes and ore, which biomes got what, and slimes keeping to slimy ground. Checked in a cloud
client: every kind of island in a normal world, slimes and terracubes spawning at night, helmets, heads and eggs. Not
checked: the distance to Kingdoms' castles in play (this mod's dev world has no Kingdoms), and the pack's stacked worlds.

## Gear and gadgets

Armour on the body
- 26.3 draws armour from an `equippable` asset with fixed layers. Tinkers' armour goes through Fabric's `ArmorRenderer`
  instead (`TinkerArmorRenderer`): one body shape per slot (`ArmorShapes`), drawn once for each layer of
  `tinkering/armor_models/*.json`, so materials, dye, trims and glow stay data driven.
- Babies: 26.3 gives them a body and armour pictures of their own. Tinkers' pictures only fit the adult shape, so
  `ArmorShapes` shrinks that onto the baby body.
- Slimeskulls (`SlimeskullArmorRenderer`) draw the real head of the creature under the slime, in all 16 kinds. They
  also show on slimes and terracubes.
- Slime wings glide: `canGlideUsing` and the glide tick ask the chestplate (stage 2's mixin). They hide a cape, like
  the elytra.

Tools in hand
- NeoForge's item client extensions are gone. `ToolHandTransforms` and five client mixins do what they did: the drawn
  bow, crossbow, thrown and blocking poses in first and third person, the helmet charge bar beside the crosshair and
  effects that a player should not see.
- Banners on shields: `ShieldBannerModifierSpriteSource` is a 26.3 sprite source, listed in the item atlas. The two
  banner patterns newer than Tinkers' art (flow and guster) are drawn by `tools/gen_shield_patterns.py`.
- Item layers: a pixel edge shared by two layers is only drawn by the top one. Both used to be drawn and showed in
  stripes, as on a crossbow's string and limb. `ItemLayerPixels` also mixed up its rows when two sizes of picture met.

Gadgets
- `FancyItemFrameRenderer` stands beside vanilla's frame renderer, which only turns in eighths and only knows its own two
  models. The frame models are loaded through Fabric's model loading API.
- An item frame that was made invisible holds its item against the wall, as 26.3's do.

Checked by game tests: shields block from the front only, by the right amount, not against magic and not when broken;
slime wings; flinging with a staff; every frame turns as it should, opens what is behind it (clear) and drops itself;
every armour stand's shape, hiding and drops; punji sticks; every slime cake. Checked in a cloud client: plate,
traveler's and slime armour on stands, a player, a skeleton and babies, trims, wings in flight, shields raised and with a
banner, bow, crossbow and staff in hand, every frame with an item and a map by day and night, every armour stand. Not
checked: capes under wings (the test account has none), fancy frames in glowing outlines.

## Metals, books and JEI

Metals (ours, not in Tinkers' 1.21 branch)
- Ardite (Nether ore, rarer than cobalt, its large veins under the roof), alumite (an alloy of iron, clay and obsidian,
  since nobody mines aluminum here) and steel made by pouring blazing blood over iron. The ideas are from older Tinkers';
  numbers, recipes and traits are our own, and no code or art of Tinkers' Antique is used. `tools/gen_metal_textures.py`
  draws the pictures from Tinkers' own cobalt
  and steel (MIT).
- Part pictures for a material come from Tinkers' own generator, ported as the client command
  `/tconstruct generate part_textures all|missing [<mod id>|<material>]`. It writes a resource pack; the two new
  metals' part pictures were made with it.

Odds and ends
- Slime potions and the fluid bottles are 26.3 brewing recipe JSON. The wandering trader's ancient tool offer is added in
  code (`WanderingTraderMixin`). Tinkers' heads are in the `skulls` item tag, which is what makes a creeper shaped
  firework star.

Books
- `BookScreen` makes its own font object for `minecraft:uniform`, the font every Tinkers' book is set in.
- Pages list exact stacks, since an ingredient can no longer hold one with its own components.
- Mantle's command that exports a book as pictures is left out. Only the English pages are kept: Tinkers' nine other
  languages describe an older version, and would miss our pages.
- Our pages cover the smeltery's dangers and mending, ardite, alumite, blazing-blood steel and the ores.

JEI (`plugin/jei`, only loaded when JEI is there, through the `jei_mod_plugin` entry point)
- JEI on Fabric counts fluids in droplets; `JeiFluids` turns Tinkers' millibuckets into them and back.
- The client is not sent how long a solid fuel burns, so `ClientFuel` reads the game's own data, as JEI's furnace page
  does. A fuel whose time comes from a data pack is shown without one.
- Each kind of modifier slot shows a small picture where Tinkers' drew a creative slot item through NeoForge.
- Mantle's optional tab for filling and emptying items is left out. Tinkers' never turns it on.
- Tinkers' content keeps its `tconstruct` namespace, so `JeiModNameMixin`, `jade.modName.tconstruct` and `ModList` give
  this mod's name for it.
- Faults of the 1.21 branch fixed on the way: a modifier whose later level is a range had no page; the pages of one
  recycling or repair recipe shared an ID, and so a bookmark; modifier pictures that are item textures were missing, in
  the worktable too; and amounts of molten metal read in mB instead of ingots, as the branch's fluid unit lists were in
  an older format.
- Glass has no melting page: the only part it makes is the arrow head, which cannot be cast. The log says so once.

Checked by game tests: the metals, their ores, alloys and pouring; brewing; the trader; every recipe with several pages;
fluid units. Checked in a cloud client: every page of all six books; each of the 15 kinds of JEI page, the button that
fills in a recipe at the crafting station and tinker station, and looking up the fluid in a melter. Not checked: JEI at
the part builder and tool inventories, and the config options that show more variants in JEI.

## Found playing in the pack

- The melter's and smeltery's JEI fuel pages read burn times out of the world the player joined. Building vanilla's own
  registries for it threw once per fluid in a pack that adds biomes, and held the join for half a minute.
- Every fluid type with a `fluid_texture` file is drawn with it, also when nothing registered client extensions for it:
  venom (Tinkers' never registers it) and fluids added by data drew as the missing texture in buckets and tanks.
- JEI's own anvil page no longer offers to merge two of one tool; `CombineRepairMixin` already stopped the anvil itself.

## In the pack

Jaymo's Powers' remake of Tinkers' is gone; Powers and Kingdoms build on this mod (`docs/Tinkering.md` in the pack's repo
lists what they add). What the pack does differently from this mod on its own, all of it from Powers' side:
- Netherite does not melt: its melting recipes and the molten netherite alloy are dropped as recipes load. Ancient debris
  still melts, for manyullyn.
- Metal things no recipe of Tinkers' covers melt by `jaymospowers:pack_melting`, worked out from recipes and lists.
- Tools have no levels and take no enchantments; only Tinkers' modifiers (Andy's pick). The Armory's forged weapons used to
  take the remake's modifiers and levels, and now take neither.
- `shouldSpawnWithTinkersBook` is off by default: the first book is crafted. A book handed to every new player clashed with
  the pack's own starts.
- Powers' gloves and its fire-proof players are spared by `HotWalls.SPARED`.
- Two more hooks in `com.jaymostinkering.api`: `TinkerEvents` (what may go in a station, what a cast leaves, what comes out)
  and `TinkerShots` (what a bow and an arrow are made of, for Powers' archery).
- Use on Tinkers' own fishing rod draws the cast back and throws on release, as the pack's other rods do; sneak + use turns the
  drag. Fishing from another tool, the attack key or armour casts at once, as Tinkers' does.
  A metal limb makes it a sea rod (the remake asked for a metal hook, but Tinkers' hooks are arrow heads, mostly stones), and
  a limb and hook that both take the heat fish lava.
- Buckets of anything molten burn bare hands, like lava buckets.
- Silver steel sits a little under steel, as it did in the remake, whose steel was much stronger than Tinkers' is.
- What comes from falling stars and dragons is in `exclude_from_loot`, so ancient tools aren't made of it.
- Vanilla's copper gear, copper golem statues, and copper horse and all nautilus armour melt here too. Tinkers' 1.21 branch
  is older than they are.

## Still to do

- The dedicated server starts and loads all data, so the common mixins and access-widener lines apply. Client mixins
  apply in the cloud client; of what needs a player, only what "Checked in a cloud client" lists has been tried. The
  entity interaction stand-in assumes Fabric hands over the click position in world space.
