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

Ported for the bronze owls (Mythos track k6), into Jaymo's Kingdoms:
- The owl's model ("CopperOwlModel") and its 8 keyframed animations, rebuilt with `javap` by
  `tools/recover_mythos_models.py` into `client/mythos/geo/BronzeOwlGeometry.java` and `client/mythos/anim/BronzeOwlAnimations.java`.
- Its skin (`textures/entity/copper_owl.png`, now `textures/entity/mythos/bronze_owl.png`; `bronze_owl_eyes.png` is its eye
  pixels cut out of that skin by script, for the glow), its eleven sounds (`sounds/entity/owl/`, now `sounds/mythos/bronze_owl/`),
  and the bronze core, owl item and spawn egg icons (`bronze_core.png`, `copper_owl_item.png`, `owl_spawn_egg.png`).
- Its ruined temple (`structures/athenas_ruins.nbt`, now `structure/owl_temple/temple.nbt`), with Jaymo's Kitchen's marble,
  olive wood and amphorae for its own, our owl banner pattern for its, the statue block swapped for a sleeping owl, and its
  soldier markers left empty. Its loot is remapped to our items.
- Its numbers (health, damage, bronze heal, guard range, screech damage, reach and pause, sight time, pause and range) and the
  fittings' recipes (spyglass, amethyst and metal for the eye; echo shard and metal for the horn), in bronze for its copper.
The owl's behaviour (flight, fighting, the screech's shape, seeing through it) is our own code.

Ported for the wild pegasi (Mythos track k4), into Jaymo's Kingdoms:
- The pegasus model and its 12 keyframed animations, rebuilt from `PegasusModel` and `PegasusAnimation` with `javap` by
  `tools/recover_mythos_models.py` into `client/mythos/geo/PegasusGeometry.java` and
  `client/mythos/anim/PegasusAnimations.java`.
- Its skin and tack layers (`textures/entity/pegasus/pegasus.png`, `saddle_layer.png`, `bridle_layer.png` and the four
  armour layers, now `textures/entity/mythos/pegasus*.png`), its five sounds (`sounds/entity/pegasus/`, now
  `sounds/mythos/pegasus/`), its spawn egg icon, and Athena's Bridle's icon (now the golden bridle,
  `textures/item/golden_bridle.png`).
- Its default numbers (45 health, spawn biomes and weight, Y 100 and over, apple chance 0.15 stacking, golden apple
  bonds at once, 15 s to fit the bridle, bolting from upright players within 12 blocks, gone past 96 blocks).
The pegasus's behaviour (taming, bucking, bolting, flight and the Wind Surge) is our own code; Mythos' classes were read
only for their numbers.

Ported for the minotaurs (Mythos track k5), into Jaymo's Kingdoms:
- The minotaur model and its 14 keyframed animations, rebuilt from `MinotaurModel` and `MinotaurAnimation` with `javap`
  by `tools/recover_mythos_models.py` into `client/mythos/geo/HallMinotaurGeometry.java` and
  `client/mythos/anim/HallMinotaurAnimations.java`, for the hall minotaur.
- Its skin (`textures/entity/minotaur.png`, now `textures/entity/mythos/hall_minotaur.png`), its spawn egg icon, and its
  eight sounds (`sounds/entity/minotaur/`, now `sounds/mythos/minotaur/`), which both our minotaurs use.
- Its arena (`structures/minotaur_arena.nbt`, now `structure/minotaur_hall/hall.nbt`, by `tools/port_minotaur_hall.py`),
  with Jaymo's Kitchen's marble and amphorae for its own, our horseman banner pattern for its centaur, its minotaur marker
  swapped for a placed hall minotaur, and its pots given its chest loot remapped to our items. Its place (35 blocks under
  plains, sunflower plains, savannas and dripstone caves) is kept; it is half as common.
- Its default numbers for the hall minotaur (260 health, 10 armour, 6 toughness, 0.9 knockback resistance, swing 13,
  overhead 20, shove 8, charge 20, half of armour ignored by the overhead and charge, a 32-block boss bar) and its move
  timings (roar, shove, the 3 s daze after a wall).
The minotaurs' fighting (the roar, the combo, the overhead's tell and shield knock, the charge and daze) is our own code;
Mythos' classes were read only for their numbers.
