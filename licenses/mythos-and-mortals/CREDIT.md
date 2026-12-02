# Mythos & Mortals (Darkblade)

"Mythos & Mortals" 1.0.4 by Darkblade (Darkblade2017; Forge, Minecraft 1.20.1, CurseForge project 1671327), released
under the MIT licence on its CurseForge page (the full text is in `LICENSE` here). The jar's `mods.toml` says "All Rights
Reserved", which is the Forge template's default; the author's stated licence is MIT.

Jaymo's Powerpack ports models and textures from it under that licence. Only the jar's assets were read (and its model
classes with `javap`); the jar was never run. Our names and our looks only: none of its Greek city names are used.

Ported for the bronze panoplies (Mythos track k1), into Jaymo's Kingdoms:
- The Athenian and Spartan helmets' item models (`models/item/athenian_helmet.json`, `spartan_helmet.json`), used for
  the crested bronze helm and the heavy bronze cheek helm icons and rebuilt as their raised pieces on the body
  (`kingdoms/tools/gen_bronze_armory.py`).
- The two sets' armour textures (helmet, chestplate, leggings and sandals, and the worn `layer_1` and `layer_2`), with
  their crests and skirts split out into grey so they take dye. The originals are kept in
  `tools/bbmodels/mythos-and-mortals/`.

Not ported: the three banner patterns (owl, horse-man, legion chevron) are our own drawings
(`kingdoms/tools/gen_bronze_banners.py`).
