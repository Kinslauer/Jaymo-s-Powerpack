# Sentinel Construct

The Sentinel Construct's model, animations and textures (stage skins and glow masks) are from Celestial Ascent by lonitys
(https://www.curseforge.com/minecraft/mc-mods/celestial-ascent), treated as GNU GPL v3 as its CurseForge page says (its
gradle.properties and mods.toml carry the Forge template's "All Rights Reserved"); see sentinel_construct-LICENSE.txt and
kingdoms/src/main/resources/licenses/celestialascent/NOTICE.

There is no Blockbench project: Celestial Ascent builds the model, its animations and its stage skins with the Python
scripts in sentinel_construct/ (sentinel_construct.py with bosslib.py, rig.py, bossfx.py, empire_mats.py and anim_helpers.py, which uses storm_titan/titanlib.py; geo_preview.py draws its previews; gen_stages.py, with common.py, darkens the stage skins and draws their veins). They are copied as the source shipped them; their paths point into Celestial Ascent's own tree, so
they need their output folder changed before they run here. The game's files were taken from the source's built jar.
