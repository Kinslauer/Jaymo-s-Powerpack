# PaleoTech homesteads cutter

How the ready-made homesteads in `kingdoms/src/main/resources/data/jaymoskingdoms/structure/ready_steadings/` were cut
from PaleoTech's maps (credits and changes in `kingdoms/src/main/resources/PALEOTECH-HOMESTEADS-CREDITS.md`). Needs
Python 3 with `nbtlib numpy scipy pillow`; reads the maps' chunks with `../fall_hall/anvil.py`.

    # 1. each map's blocks round its build (unzip the map first; old maps keep their chunks in region/)
    python3 cut3d.py "<Rustic Farm>"   area/rustic -1090 30 440 -930 110 605
    python3 cut3d.py "<Blooming Breeze>" area/breeze -5 40 -135 135 175 92
    python3 cut3d.py "<Mountain Mill>" area/mill -75 40 -155 130 165 55
    python3 cut3d.py "<Forgotten Manor>" area/manor -160 40 -180 -20 120 -50
    python3 cut3d.py "<Chichen Itza>" area/chichen -460 55 -760 300 150 -80
    python3 cut3d.py "<Acropolis (Java)>" area/acropolis -180 50 -140 240 180 200
    python3 cut3d.py "<Steampunk Isle>" area/steampunk 20 30 20 190 160 185
    # 2. which blocks were built (badlands terracotta, snow and flowers count as grown)
    python3 built2.py area/rustic   # and breeze, mill, chichen
    # 3. the build alone as a structure file, then its household by the beds
    python3 cut.py ranch.json && python3 add_folk.py ranch.json   # and windmill_hill, windmill_slope, mountain_mill
    python3 cut.py fen_manor.json                                 # the haunted manor: no household
    python3 cut.py city_pyramid.json   # and city_warriors, city_ballcourt, city_hamlet: the old jungle city's buildings
    python3 cut.py high_citadel.json   # the high citadel: the whole hill (whole_box), its rock as a skin (shell), no air
    python3 cut.py steel_works.json    # the steel works: the factory and its glasshouse from its hilltop floor up

Each `.json` gives the build's box, its plinth (`bottom`), its floor, what to keep (`keep_ents`: the ranch's horses and
camels; `keep_trees`: the mill's own trees, trunks built of walls and fences) and its household (`folk`). A hill's cut
takes every column of its box (`whole_box`), keeps of the land's own ground only its top few blocks (`shell`, filled
under in the game by `ReadySteadings`' `underfill`), leaves air out (`no_air`) and leaves out buildings the box would
halve (`erase`). The files keep
the map's own data version: the game brings their blocks up to date when it reads them.

tiao04's The Kingdom (credits in `kingdoms/src/main/resources/TIAO04-CROWN-CASTLE-CREDITS.md`) is a 1.9-era map with
numbered blocks, which `anvil.py` can't read. Its chunks are first brought up to date with the game's own upgrader
(`upgrade/`: the classpath from the root project, then each chunk through the game's data fixer):

    python3 upgrade/split.py "<The Kingdom>/region" /tmp/up/raw            # one .nbt per chunk
    JAVA_HOME=/opt/jdk25 sh ./gradlew -q -I tools/paleotech_steadings/upgrade/printcp.gradle printCp   # from the repo root: /tmp/cp.txt
    /opt/jdk25/bin/javac -cp "$(cat /tmp/cp.txt)" -d /tmp/up upgrade/Up.java
    /opt/jdk25/bin/java -cp "/tmp/up:$(cat /tmp/cp.txt)" Up /tmp/up/raw /tmp/up/up
    python3 upgrade/join.py /tmp/up/up "<upgraded map>/region"            # copy its level.dat beside region/
    python3 cut3d.py "<upgraded map>" area/kingdom 10 40 30 160 140 225 && python3 built2.py area/kingdom
    python3 cut.py crown_castle.json && python3 cut.py crown_town.json      # the castle and its town, two pieces side by side

Its cut swaps blocks: `swap` (a name, or a whole state, for another; the moat's lava as water, the gateways out),
`swap_in` (boxes with their own swap: the hall's fire trough kept as lava, the spring above the moat's flowing lava
left as open air) and `props` (the End portal frames' eyes out).

Powers' Maw takes the Nuclear Hideout's service station as Lost Cities pieces instead of a structure file (Lost Cities
builds the Maw and can't place structure files):

    python3 cut3d.py "<Nuclear Hideout>" area/nuclear -40 30 60 110 140 230
    python3 lc_parts.py roadside_station.json   # the station as a 5x5-chunk multibuilding + the Maw's roadside district

`lc_parts.py` writes 16x16 parts six blocks high a floor, each with its own palette, the buildings and the
multibuilding, then the district's city style and its place in the Maw's world style. Re-run it after
`tools/pomkot_maw_port.py`, which writes the Maw's world style afresh. Credits in
`src/main/resources/licenses/paleotech/CREDITS.md`.

Powers' Frostborn den (the Chrono future) is the Fortress map's rooms under its crystal dome, made over as a cave in ice:

    python3 cut3d.py "<Fortress>" area/fortress 20 -64 -70 150 200 40
    python3 ice_den.py frost_den.json   # writes src/main/resources/data/jaymospowers/structure/frost_den.nbt

It prints the shaft's column and floor; `FrostDens`' SHAFT_X, SHAFT_Z and SHAFT_STAND must match them.

Powers' Strand (the Chrono future) is the Seaside Plaza map's whole seafront, cut in three pieces (a structure's
pieces only reach eight chunks from its start):

    python3 cut3d.py "<PaleoTech Plaza>" area/plaza -270 30 -40 400 160 250
    python3 built2.py area/plaza
    python3 cut.py strand_0.json && python3 cut.py strand_1.json && python3 cut.py strand_2.json

`north` keeps, north of its line, only the build's own footprint in its boxes (the hall; the shops' backs), so the
jungle hill behind is left to the world; `sign_text`, `unlit` and `frame_strip` wipe signs, put out campfires and empty
frames. `FutureStrand`'s PART_X, PART_W, HEIGHT and DEPTH must match the pieces' boxes.
