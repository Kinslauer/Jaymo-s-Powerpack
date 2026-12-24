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
