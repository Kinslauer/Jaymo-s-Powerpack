# four dragons' poses the right way round
- **Notus and Boreas stand on four feet again.** On the ground they had been rearing straight up on their tails with their wings crossed over their heads. Standing, walking, sitting, crashed, landing, biting and sweeping now look as they were drawn: level, neck up, wings folded over the back. Their wingbeat is unchanged, and the tail streams out a little straighter in a glide.
- **Aetherion** flies with its neck stretched ahead instead of bent up and back, and folds its wings back along its sides on the ground.
- **Zephyrus** no longer stands with its folded wings straight up like boards, and holds its head, legs and tail as its old model did.
- Cause: these poses were written with turns the Java way round, and Blockbench and GeckoLib turn a part's x and y the other way. `gen_fire_dragon_geo.py`, `gen_zephyrus_geo.py` and `gen_aetherion_geo.py` now turn them round as they write them, and the animation files are written again. `tools/bbmodel_bake.py --blockbench-keys` previews a model the way GeckoLib plays it.
- Aetherion's sitting and crashed poses last 2 seconds a loop instead of one frame, so a slow screen holds them (Notus, Boreas and Zephyrus had this already).
- Checked against GeckoLib 5.5.7's own code and in offline renders; not played. Zephyrus's folded wings still sink into the ground, as its old model's did.
