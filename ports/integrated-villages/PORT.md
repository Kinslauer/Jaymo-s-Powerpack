# Integrated Villages, ported to 26.3 for Jaymo's pack

**Original:** Integrated Villages 1.4.0, by CraisinLord.
**Licence:** All Rights Reserved. Andy supplied the mod with permission to port it. The original licence stays, the
port credits CraisinLord, and no wider redistribution right is implied.

**Built on:** Integrated API 1.10.1 for Fabric 26.3, also by CraisinLord. The pack ships it unchanged from Modrinth
(`integrated-api`, version `CWgjuYuN`). It provides every structure type, processor, placement and condition the
villages use, including the Create bearing processors, which do nothing without Create.

**Rebuild:**
1. `pip install nbtlib numpy`.
2. Run `python ports/integrated-villages/build_port.py`.
3. Check the output, then copy `build/integrated_villages-1.4.0+jaymo.26.3.jar` into `dist/`. The root build ships
   `dist/` (client and server mods, the tester pack, the profile), and `checkPackMods` checks it.

## What the port is

Integrated Villages is data on top of Integrated API. Its own code only does four things:
- merges "pool additions" into its pools;
- imports other mods' loot into its chests;
- turns vanilla villages off (a config option);
- adds a hint to `/locate`.

Only the pool merge matters, and the build script now does it once, so the port is **data only**. It has no code,
mixins or config.

The data comes from the **1.21.1 NeoForge build of the same release** (1.4.0, `upstream.jar`). Andy supplied the
1.20.1 Fabric jar, which has the same content in the older format. The game's data fixers bring the 1.21.1 templates
up to 26.3 when they load.

## Fixing compatibility with the pack

Almost every building is made partly of blocks from **Create, Supplementaries, Quark, Farmer's Delight** and
smaller mods. The pack has none of these mods. Left as they are, those blocks would be air, so the houses would
have holes. `build_port.py` turns each one into a vanilla 26.3 block. `block-mapping.tsv` lists every modded block,
what it became, and how many were placed (110,132 blocks in total).

**Block rules:**
- **Copycat steps and panels:** they become slabs, trapdoors or carpets of their own material. Steps become the
  material's slab. Panels become a trapdoor for wood, copper or iron materials, a carpet for wool, a pane for glass,
  and otherwise a slab or the full block.
- **Blocks that hold another block:** Supplementaries timber frames and braces, and rope knots, become the block
  they hold.
- **Create's stones:** they map by colour to vanilla families, keeping their stairs, slab and wall shapes:

  | Create stone | Vanilla family |
  |---|---|
  | limestone | sandstone |
  | scoria | blackstone |
  | asurine | prismarine |
  | crimsite | red nether bricks |
  | ochrum | red sandstone |
  | veridium | mossy stone |
  | dripstone | mud bricks |
  | calcite | diorite |
  | the rest | their vanilla namesakes |

- **Create's parts and machines:**
  - Casings, gearboxes and bearings become polished andesite or cut copper.
  - Windows become glass.
  - Seats become wool slabs, sails wool, and pipes copper chains along their run.
  - Tanks become copper grates, basins cauldrons, and ladders, bars and scaffolding their vanilla versions.
- **Supplementaries:**
  - Daub becomes calcite and ash bricks become blackstone bricks.
  - Item shelves become 26.3 shelves and urns decorated pots.
  - Sconces become torches and candle holders candles.
  - Flower boxes become trapdoors on walls.
  - Notice boards become spruce planks.
- **Quark:**
  - Shingles become granite or other stone by colour.
  - Hedges become leaves and posts fences.
  - Paper walls become glass panes and thatch hay or yellow wool.
  - Vertical slabs become full blocks.
- **Left out (2,704 blocks, 2.5%):** table clutter and machines with no vanilla look-alike. These are book piles,
  goblets, jars, cages, statues, placards, cogs, water wheels, chutes and similar.

**Keeping what the blocks held:**
- Containers keep their contents and loot. Modded chests, sacks and cabinets that had loot tables or items become
  barrels or chests with the same loot.
- Pedestals become decorated pots holding their item.
- Shelves keep their items.

**Other modded content:**
- **Modded items:**
  - In loot tables they become a vanilla equivalent, for example experience nugget to bottle o' enchanting, flour to
    wheat and zinc to iron.
  - Where there is none, they're left out.
  - Loot pools that had nothing left are removed.
- **Modded entities** are left out: Guard Villagers guards, an Iron's Spellbooks priest, Quark glass frames and
  Create glue.
- **Inside vanilla entities and block entities**, modded attributes, effects and items are removed.

**Processors:**
- An Integrated API block-replace processor whose *input* is a modded block is dropped. Its input reads as a
  registered block, so it would stop the whole list loading, and those inputs no longer appear in the templates.
- Processors that swap vanilla blocks for other mods' blocks stay. Integrated API skips them when that mod isn't
  there, and their "otherwise" blocks still apply.
- Workstation lists keep only the vanilla workstations.

**Quark-only village:** the Minka village needed Quark only for its blocks, so it now generates like the others.

**Bugs fixed from the original:**
- A tavern market stall's pool was saved as `market_stall_ballooon_bottom`, so the bottom of the balloon stall never
  generated. The pool is now published under the name the stall asks for.
- A swamp shop pointed at a villager pool that doesn't exist. It now points at the swamp village's own pool.

**Kingdoms:** every Integrated village is tagged `minecraft:village`, so Jaymo's Kingdoms' shared village pool
(`SharedPools`) draws them at village spots with every other mod's villages. They are ordinary villages allied to
the nearest kingdom, keeping the Epic-only kingdom rule. Integrated Villages' own setting that turns vanilla villages
off is not ported.

**The airship village** doesn't generate (its biome tag is emptied). Andy wanted its ships flying over the Cloud Sea
(2026-12-07), so Jaymo's Kingdoms' `SkyFleets` lays its ships out there from these templates: its four great ships
moored as the village's hub, its four smaller ones flying round it.

## Checked, and not checked

**Checked:**
- The build script itself checks that:
  - every pool, template, processor list and loot table the data names exists;
  - every stand-in is a real 26.3 block or item;
  - no modded block is left unmapped.
- A separate scan of the built jar found no other mod's id anywhere in its 780 templates.
- `checkPackMods` passes with Integrated API and this jar in the pack.

**Not checked:** no game or server was run (the repo rule). These things need checking in a world:
- whether Integrated API 1.10.1 reads this data;
- whether its mixins (beardifier, jigsaw limits, structure pools) agree with Lithostitched and Kingdoms;
- how the vanilla stand-ins look.

Not every vanilla id the 1.21.1 data uses was checked against 26.3; the game's data fixers rename old ones (`chain` is
`iron_chain` now) when the templates load. Existing chunks are unchanged.
