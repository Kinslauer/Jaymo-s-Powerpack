# The server starts again: the lost castle map trade loads on 26.3
- **Fix**: the dedicated server stopped while loading registries ("Errors in registry minecraft:villager_trade ...
  cartographer/3/emerald_and_compass_lost_castle_map: No component with type: 'minecraft:map_color'"). 26.3 removed the
  `minecraft:map_color` component; explorer maps are now their own items. The cartographer's lost castle map trade now
  gives a `minecraft:woodland_mansion_map` (the same dark map colour the trade asked for) still named "Lost Castle Map".
- Data only. Checked against 26.3's own cartographer trades; not booted with the full pack here.
