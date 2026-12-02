# Nebula Leviathan

The Nebula Leviathan's model, animations and textures (stage skins and glow masks) are from Celestial Ascent by lonitys
(https://www.curseforge.com/minecraft/mc-mods/celestial-ascent), treated as GNU GPL v3 as its CurseForge page says (its
gradle.properties and mods.toml carry the Forge template's "All Rights Reserved"); see nebula_leviathan-LICENSE.txt and
kingdoms/src/main/resources/licenses/celestialascent/NOTICE.

There is no Blockbench project: Celestial Ascent builds the model, its animations and its stage skins with the Python
scripts in nebula_leviathan/ (nebula_leviathan.py with nebula_leviathan_mats.py and nebula_leviathan_view.py, using sentinel_construct/'s bosslib.py, rig.py and gen_stages.py). They are copied as the source shipped them; their paths point into Celestial Ascent's own tree, so
they need their output folder changed before they run here. The game's files were taken from the source's built jar.
