# Void Sovereign

The Void Sovereign's model, animations and textures (stage skins and glow masks) are from Celestial Ascent by lonitys
(https://www.curseforge.com/minecraft/mc-mods/celestial-ascent), treated as GNU GPL v3 as its CurseForge page says (its
gradle.properties and mods.toml carry the Forge template's "All Rights Reserved"); see void_sovereign-LICENSE.txt and
kingdoms/src/main/resources/licenses/celestialascent/NOTICE.

There is no Blockbench project: Celestial Ascent builds the model, its animations and its stage skins with the Python
scripts in void_sovereign/ (void_sovereign.py with void_sovereign_mats.py, using sentinel_construct/'s bosslib.py, rig.py, bossfx.py and gen_stages.py). They are copied as the source shipped them; their paths point into Celestial Ascent's own tree, so
they need their output folder changed before they run here. The game's files were taken from the source's built jar.

The void wraith's skin (textures/entity/void_wraith.png, drawn on the vex's body) is the source's own, taken from its built jar.
The Sovereign's island (data/jaymoskingdoms/structure/void_island/island.nbt) is ours, written by
kingdoms/tools/celestial_bosses_port.py in the source's abyssal stone and void essence ore.
