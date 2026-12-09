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

Ported for the Pillared bronze arms (Mythos track p1), into Jaymo's Powers:
- The Athenian shield's 3D 10-cube dished round shield geometry and texture (`models/item/athenian_shield.json`,
  `textures/item/athenian_shield.png`, with the painted front cleaned to hammered bronze in `tools/gen_bronze_arms.py`
  so `BronzeRoundShieldRenderer` can paint the bearer's realm sigil over it).
- The Dori spear's 3D model, texture, and GUI icon (`models/item/dori_spear.json`, `dori_spear_gui.json`,
  `textures/item/dori_spear.png`, `textures/item/spear_sprite.png`) for `bronze_leaf_spear`.
- The Xiphos short sword's 3D model and texture (`models/item/xifos_sword.json`, `textures/item/xifos_sword.png`) for
  `bronze_legion_sword`. The originals are kept in `tools/bbmodels/mythos-and-mortals/`.

Ported for the peak harpies (Mythos track k3), into Jaymo's Kingdoms:
- The harpy ("arpy") model and its 13 keyframed animations, rebuilt from `ArpyModel` and `ArpyAnimation` with `javap`
  by `tools/recover_mythos_models.py` into `client/mythos/geo/PeakHarpyGeometry.java` and
  `client/mythos/anim/PeakHarpyAnimations.java`.
- Its two skins (`textures/entity/arpy.png`, `arpy_armored.png`, now `textures/entity/mythos/peak_harpy.png` and
  `peak_harpy_armoured.png`), its spawn egg icon, and its nine sounds (`sounds/entity/arpy/`, now
  `sounds/mythos/peak_harpy/`).
- Its nest template (`structures/arpy_nests.nbt`, now `structure/peak_harpy_nest/nest.nbt`), with its stick blocks
  swapped for mangrove roots, its data markers swapped for placed harpies and chest loot tables, and its loot remapped
  to our items. Its default numbers (health, damage, snatch chance, carry height, nest guard extras) are kept.
The harpy's behaviour (flight, dives, snatching) is our own code; Mythos' classes were read only for their numbers.
