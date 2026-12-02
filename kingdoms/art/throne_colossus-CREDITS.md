# Throne Colossus

The Throne Colossus is Celestial Ascent's Ender Colossus, renamed (our paladin already has a Colossus). Its model,
animations and textures (stage skins and glow masks) are from Celestial Ascent by lonitys
(https://www.curseforge.com/minecraft/mc-mods/celestial-ascent), treated as GNU GPL v3 as its CurseForge page says (its
gradle.properties and mods.toml carry the Forge template's "All Rights Reserved"); see throne_colossus-LICENSE.txt and
kingdoms/src/main/resources/licenses/celestialascent/NOTICE.

There is no Blockbench project: Celestial Ascent builds the model, its animations and its stage skins with the Python
scripts in throne_colossus/ (ender_colossus.py, using sentinel_construct/'s bosslib.py, rig.py, bossfx.py, empire_mats.py and gen_stages.py). They are copied as the source shipped them; their paths point into Celestial Ascent's own tree, so
they need their output folder changed before they run here. The game's files were taken from the source's built jar.

The Ruined Capital's template (data/jaymoskingdoms/structure/ruined_capital/capital.nbt) is the source's own empire/ruined_capital.nbt,
which its make_capital.py (copied here in throne_colossus/) built; kingdoms/tools/celestial_bosses_port.py renames its blocks.
