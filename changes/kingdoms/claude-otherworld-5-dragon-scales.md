# dragon scale armour: ember, rime, venom and storm sets

- Andy's Otherworld pick if-gear (idea from Ice and Fire's dragon scale armour; none of its art or code used, ours is
  drawn by `tools/gen_dragon_scales.py`).
- **Scales**: a wild, grown dragon that is killed leaves 3 to 5 scales of its breath's family, with the bones and hide it
  already leaves (`WindDragon#leaveParts`). Tamed dragons, hatchlings and realm guards leave none. The families are the
  bones' own: **ember** (Notus, Ignivorus), **rime** (Boreas, Atroxiia), **venom** (Zephyrus, Varasuchus) and **storm**
  (Eurus, Aeolus, Aetherion, Stegonaut, Raevyx, and the wyvern, as its bones are).
- **Armour**: four sets of helmet, chestplate, leggings and boots (`DragonScales`), the diamond armour's numbers, mended
  with its family's scale (`<family>_dragon_scales` tags). Crafted at a crafting table in the vanilla shapes, 22 scales a
  set (the dragon bone tools are made at the Tinkering Part Builder, which has no armour). Ember scales and pieces do
  not burn in fire or lava ("Dragon hide does not burn").
- **Breath**: each piece worn turns 15% of its family's breath, and a full set turns it altogether, with the burning,
  chill, poison or shove that goes with it (`DragonScales.hurt`). Ember: `DragonBreath` and Ignivorus' fire pillars.
  Rime: `DragonFrost`. Venom: `DragonAcid`. Storm: `DragonStorm` (bolt and chain) and `DragonTremor`, and Raevyx's
  lightning (beam, rend, roar). Claws, bites and slams are not breath and are not turned.
- Weapons stay the dragon bone tools. Lang part `dragon-scales`.
- Built; not played. Not checked in game: the drops, the armour's look on a player, the breath resistance against a live
  dragon, the recipes at a crafting table.
