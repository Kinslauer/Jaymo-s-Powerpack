# Storm Titan

The Storm Titan's model, animations and textures (stage skins and glow masks) are from Celestial Ascent by lonitys
(https://www.curseforge.com/minecraft/mc-mods/celestial-ascent), treated as GNU GPL v3 as its CurseForge page says (its
gradle.properties and mods.toml carry the Forge template's "All Rights Reserved"); see storm_titan-LICENSE.txt and
kingdoms/src/main/resources/licenses/celestialascent/NOTICE.

There is no Blockbench project: Celestial Ascent builds the model, its animations and its stage skins with the Python
scripts in storm_titan/ (storm_titan.py with titanlib.py and anim_helpers.py; gen_stages.py darkens the stage skins and
draws their veins). They are copied as the source shipped them; their paths point into Celestial Ascent's own tree, so
they need their output folder changed before they run here. The game's files were taken from the source's built jar.
