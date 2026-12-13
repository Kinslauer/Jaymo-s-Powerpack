---
paths:
  - "kingdoms/src/main/resources/data/jaymoskingdoms/structure/**"
  - "kingdoms/src/main/resources/data/jaymoskingdoms/worldgen/**"
  - "kingdoms/src/main/resources/data/jaymoskingdoms/moogs_paths/**"
  - "kingdoms/src/main/resources/data/jaymoskingdoms/tags/worldgen/**"
  - "src/main/resources/data/jaymospowers/structure/**"
  - "src/main/resources/data/jaymospowers/worldgen/**"
  - "tools/small_structures.py"
  - "tools/*structures*.py"
  - "kingdoms/src/main/java/com/jaymoskingdoms/**/*Structure*.java"
  - "kingdoms/src/main/java/com/jaymoskingdoms/CountryRoads*.java"
---
# Building places (structures, roads, worldgen)

The long version, with lighting, materials and the rest, is `docs/Craft-Guide.md`.

- **Story first.** Before placing blocks, write in the structure's Java class or Lore.md who built it, what happened
  there and who is there now. Then show it with blocks and props, never signs or chat (no discovery text, ruling).
- **One point of interest per space** (throne, altar, forge, boss arena). Lead the eye to it: paths, pillar rows,
  braziers, a river or road pointing at it. It is the brightest or most contrasting thing in view.
- **Palette:** three to five related blocks per build, one region or culture's palette kept everywhere it appears.
  Mix related blocks on big floors and walls so one block doesn't tile across them. Wear is blocks (mossy, cracked,
  coarse dirt at doorways, oxidised copper), not new textures.
- **Silhouette and scale:** a landmark reads by its outline from far off and through fog. Put human-sized things
  (doors, stairs, beds, fences) beside big ones so size reads.
- **Light on purpose:** only real sources (lanterns, torches, campfires, braziers, windows, magma), warm where people
  live, cold for the uncanny. Light decides spawns: check the interior for dark pockets you didn't mean.
- **Clutter tells what happened** and is blocks where it can be; armour stands, item frames and display entities are
  entities, each drawn and saved.
- **Water** flows and drains (Flowing Fluids): a fountain or moat needs a source that keeps it full.
- **Fit the biome:** the `has_structure` biome tag picks where it spawns; the build uses that biome's blocks and plants.
- **Variants, not copies:** one design in a generator (`tools/small_structures.py`) or jigsaw pool, several variants.
- **Roads join the networks** we have: Moog's Paths (with our `moogs_paths` data), Country Roads and King's Roads
  (`CountryRoadsLink`). Don't start another road system.
- **Cost:** a structure is built once, but its block entities (chests, spawners, furnaces, signs) and entities stay.
  Use as few as the story needs; prefer plain blocks over block entities for decoration.
