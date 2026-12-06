# Integrated Villages ported to 26.3

- **Integrated Villages** by CraisinLord (1.4.0, All Rights Reserved, ported with permission) is now in the pack. It adds thirteen kinds of village:
  - taverns
  - pirate docks
  - mediterranean and oasis towns
  - mossy mounds
  - mangrove stilt villages
  - swamp villages
  - log cabins
  - marketsteads
  - kutcha villages
  - a clockwork town
  - Minka villages
  - airships with their clouds
- **Shared village pool:** they are tagged as villages, so Kingdoms' shared village pool draws them at village spots with every other mod's villages. They stay ordinary villages, allied to the nearest kingdom.
- **Vanilla blocks:** the originals are built from Create, Supplementaries and Quark blocks the pack doesn't have. The port (`ports/integrated-villages`, data only) rebuilds every building in vanilla blocks:
  - copycats become slabs, trapdoors or carpets of their material;
  - Create stones become vanilla stones of the same colour;
  - shelves become 26.3 shelves, urns decorated pots, and sconces torches.

  Clutter with no vanilla look-alike (2.5% of the blocks) is left out. Loot keeps its chests, and modded loot items become vanilla ones. `block-mapping.tsv` lists every swap.
- **New library:** Integrated API 1.10.1 for 26.3 (Modrinth, unchanged), which the villages are built on.
- **Original bugs fixed:** the tavern's balloon stall now builds its bottom, and a swamp shop's villager pool link works.
- **Testing:** the build script and a separate scan found no modded id left. `checkPackMods` and the full build pass. **Not played:** no game or server was run, so how the swaps look and whether Integrated API's mixins agree with the pack's worldgen mods is unchecked.
