# Superfort: the Greco-Roman castle and its town

Original: **Greco-Roman Castle** by **superyahoomama**, CurseForge project 507387, file 3397700:
https://www.curseforge.com/minecraft/worlds/greco-roman-castle. Licence GPL-3.0, so it ships as a jar of its own under that
licence (`src/LICENSE_superfort`), with its sources here, and not inside Jaymo's Kingdoms.

The jar is data only: structure files, and where they stand. The structure and placement types they use
(`jaymoskingdoms:map_build`, `jaymoskingdoms:quarter`) and the people who live in them are Jaymo's Kingdoms'
(`MapBuilds`, `HighCitadels`), so it needs that mod.

## What's in it

- `superfort:hill_castle`: the white castle on its hill, a rare ready-made capital in hills and mountains.
- `superfort:hill_town_nw`, `_ne`, `_sw`, `_se`: the wide town below it, whole. The game lets a building reach only so far
  from where it starts, so the town is four structures that always generate side by side; each quarter sits on its own
  ground height.

## What changed from the map

- Cut out with the skin of the land it stands on and eased into the ground round it (`tools/castle_downloads`,
  `builds/greek_castle.json` and `greek_town.json`), and brought up to the game's current format.
- Chests, barrels and furnaces emptied, signs wiped. Blocks of iron, gold, diamond and emerald, ores, beacons, shulker
  boxes, spawners, TNT, command blocks and portals swapped for plain blocks or taken out.
- Villagers put by every second bed in the town.

## Rebuild

`python3 ports/superfort/build_port.py` packs `src/` into `dist/`. To cut the buildings again, follow
`tools/castle_downloads/README.md` and copy the tiles into `src/data/superfort/structure/`.
