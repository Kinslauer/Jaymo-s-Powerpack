# minotaur halls and the minotaur's new fight (Mythos k5)
- **Minotaur halls**: Mythos & Mortals' arena, sunk 35 blocks under plains, sunflower plains, savannas and dripstone caves,
  about one every 750 blocks (`worldgen/structure/minotaur_hall`, made by `tools/port_minotaur_hall.py`). Kitchen marble,
  horseman banners, pots with bronze, tin, wine, olives and now and then a bridle or bronze arms. A hall minotaur is stood
  in each, once: killed, the hall stays empty.
- **Hall minotaur** (`beasts/HallMinotaur`): Mythos' model, skin and animations, Mythos' numbers (260 health, 10 armour,
  6 toughness, swing 13, overhead 20, shove 8, charge 20; overhead and charge go through half your armour). Its health bar
  shows to everyone within 32 blocks while it fights. Drops a bronze core and a golden bridle.
- **Both minotaurs** (the labyrinth one keeps its own numbers):
  - The first time they see a foe they roar: everyone within 16 blocks gets Slowness II for 2 s, and villagers who don't
    stand their ground run.
  - Close in they swing twice in a row, or now and then shove you back (8 damage).
  - The overhead is warned by a red glint in the eyes and a snort; a shield raised against it is knocked out of your
    hand to the ground (picked back up after 1 s).
  - A charge into a wall stuns them 3 s, taking half again damage meanwhile.
  - They hunt players, guards, soldiers and villagers, and have Mythos' eight minotaur sounds.
- The labyrinth minotaur's GeckoLib model has no roar, shove or daze animations: it shows its first swing for the shove
  and its calm idle while dazed.
- Built; not played.
