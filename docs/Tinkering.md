# Tinkering

The tools, tables, smeltery, foundry, slime islands, gadgets and books are Jaymo's Tinkering, a port of SlimeKnights'
Tinkers' Construct (MIT) and its own mod in `tinkering/`. What it changes from the original is in `tinkering/PORT.md`.
Powers used to have its own remake; the port took its place, and everything that is only ours sits on top of it, here in
Powers (`com.jaymospowers.tinkering`) and in Kingdoms.

## What Powers adds
| What | Where |
| --- | --- |
| Our metals and materials (silver steel, star metal, bog iron, null iron, glimmer, the far worlds' six, dragon bones, deep tooth) and the realm steels | `Tinkering`, `StarMetals`, `GreatParts`, `smithing/RealmSteels`; table in `tools/tinkering_metals.py` |
| Weapon heads for the Armory's, WeaponMod's and vanilla's weapons, and kit put together at the station | `WeaponParts`, `ToolBuilds`, `recipe/PackAssembly`, `recipe/PackCasting` |
| Forging: hearth, anvil, grades, quenching, blueprints, realm patterns | `smithing/`, [Smithing](Smithing.md) |
| The pike and the box crossbow | `PikeBrace`, `ranged/` |
| Crude stone tools with their lashing, in place of the game's stone and wooden ones | `CrudeTools`; the lashings are modifiers, drawn by `assets/tconstruct/tinkering/modifiers/sprites` |
| Melting everything made of metal | `smeltery/Melting`, `smeltery/PackMelting`, `data/*/tinkering_melting` |
| Kilns, coke, the blast furnace, ore washing | `kiln/`, `coke/`, `ore/` |
| Hot walls, hot things in the hand, kiln bricks that crack | `dangers/` (the smeltery's own dangers are the port's) |
| Our chapters in Tinkers' books | `client/tinkering/PackPages`, `assets/jaymospowers/book/tinkers/` |
| What Kingdoms' smiths do at a town smeltery | `smeltery/TownSmelting` (Kingdoms calls it by reflection) |

## Rules the pack keeps
- Iron, gold and stone gear is only made through Tinkers. Shears keep their recipe.
- Every metal melts except netherite. Ancient debris and its scrap melt, because manyullyn is alloyed with them.
- Tools take Tinkers' modifiers, not enchantments.
- The Smelter trade is needed for the smeltery and all that goes with it (Kingdoms' `TreeLocks`), unless a town's is hired.
- The Armory's and WeaponMod's weapons are forged and graded but take no modifiers and gain no levels.
- The first book is crafted, not handed out.

## Changing our materials
`tools/tinkering_metals.py` is the table. After a change run both, in this order; each writes its files whole:

    python3 -I tools/tinkering_data.py
    python3 -I tools/tinkering_art.py

## Names in code
`TinkerMaterial`, `PartType`, `ToolType` and `smeltery/Molten` are our code's short names for the port's materials, parts,
tools and fluids, and `ToolStats` builds and reads tools. Anything that needs the inside of the port goes through
`com.jaymostinkering.api`.
