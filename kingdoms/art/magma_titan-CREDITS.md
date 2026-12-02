# Magma Titan

The Magma Titan's model, animations and textures (stage skins and glow masks), its sigil, its core and its shrine altar
are from Celestial Ascent by lonitys (https://www.curseforge.com/minecraft/mc-mods/celestial-ascent), treated as GNU GPL
v3 as its CurseForge page says (its gradle.properties and mods.toml carry the Forge template's "All Rights Reserved");
see magma_titan-LICENSE.txt and kingdoms/src/main/resources/licenses/celestialascent/NOTICE.

There is no Blockbench project: Celestial Ascent builds the model, its animations and its stage skins with Python
scripts. magma_titan/magma_titan.py is the Magma Titan's, copied as the source shipped it; it needs titanlib.py and
anim_helpers.py from storm_titan/ beside it (gen_stages.py there darkens the stage skins and draws their veins), and its
paths point into Celestial Ascent's own tree, so they need their output folder changed before it runs here. The game's
files were taken from the source's built jar. The spawn egg is ours, made the way the other spawn eggs are.
