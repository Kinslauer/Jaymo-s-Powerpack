# Server starts again: Soulslike ore drops and Starlight recipes load
- **The server starts again** (it stopped at "Failed to load registries" on these after #3519 and the Starlight parts).
- Moonstone and verglas ores (and their deepslate kinds) drop in 26.3's loot shape, as vanilla's diamond ore: the
  silk-touch `condition` names `minecraft:tool/can_silk_touch`, fortune and explosion decay are `modifier`s.
  `tools/gen_soulslike.py` writes that shape now, so a regenerate keeps it.
- `c:ingots/deepsilver` (deepsilver ingot) and `c:gems/glacite` (glacite shard), as Eternal Starlight tags them:
  the deepsilver bucket, cauldron, shears, shield and tripwire hook and the reinforced ice can be crafted.
- Torreya tiles have no crafting recipe for now: upstream makes them from amaramber ingots, which the port doesn't
  have yet (they come from raw amaramber). The stairs, slab and wall still craft from tiles.
- Built; the Deck start is the in-game check.
