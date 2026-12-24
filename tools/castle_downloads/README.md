# Castles and towns cut from downloaded maps

How the builds in `kingdoms/src/main/resources/data/jaymoskingdoms/structure/download/` and `ports/superfort/` were cut out of
their maps (credits: `kingdoms/src/main/resources/MAP-BUILDS-CREDITS.md`, `ports/superfort/PORT.md`). Needs Python 3 with
`nbtlib numpy scipy pillow`. The maps are other people's files: unzip each into its own folder, run nothing from inside it,
and run Python with `-I`.

1. The map's blocks round the build, as in `../paleotech_steadings/README.md`: `cut3d.py`, then `built2.py`. Maps older
   than the game go through its upgrader first (`../paleotech_steadings/upgrade`). Each build's area name and corner
   are `area` and `origin` in its `builds/*.json`.
2. What hangs on the walls and stands in the rooms is in the map's `entities/` files. `upgrade/pick.py <entities folder>
   <raw> x0 z0 x1 z1` splits out the chunks round the build and `upgrade/UpEntities.java` (compiled as `Up.java` is there)
   brings them up to date, into the `chunk_entities` folder.
3. `cut_land.py builds/<name>.json`, run from the folder that holds `area/`, writes the tiles and `<name>.parts.json`: the
   `parts` list of the structure's json under `worldgen/structure/`. Its own notes say what the settings do.
4. `view.py <name> <out.png> <folder with render.py>` draws the cut to check by eye.

5. `place.py <volumes> <cuts> <name>...` brings a cut into the mod from its entry in `places.json`: tiles, beds, chests, windmills
   and the worldgen files (biome tag, template pools' json, structure and set). `stock.py` does the chests of the builds that
   came before it.

Settings worth knowing: `sea` leaves the sea to the world; `taper` slopes land the map never finished into it; `land` keeps a whole island; `blend` eases the edge to the
site's floor; `place` sets blocks by hand (the cathedral's altar and beds, the port's market stalls); `seat` marks the hall a
ruler takes; `entrance` marks the front of a pattern book's castle (Manzanares); `nether` turns water to lava and the ground
to the Nether's.

`cut_ships.py` cuts Solmere's three flying ships whole, with a helm and boarding ladders set on them, into
`download/solmere_ships/`.
