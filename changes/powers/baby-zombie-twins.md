# Shoulder twins on zombies are always babies
- **Conjoined twins**: the twin riding a zombie's, husk's or drowned's shoulder now spawns as a baby, so it reads as a second small head instead of a grown zombie on top. `ConjoinedTwins.onNaturalSpawn` set the age only on ageable mobs, and zombies aren't ageable, so zombie twins came out grown; it now sets the zombie baby flag.
- Grown twins already in worlds shrink to babies the first time their carrier moves (`ConjoinedTwinZombieMixin`, server side).
- Built; not played.
