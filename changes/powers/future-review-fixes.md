# Future review fixes: survivors remember their dead, hives, the arrival square, the city download
- **Survivors**: killing one now costs your trust, marks you and alerts the others (the check wanted the dead one alive) (`FutureSurvivors`).
- **Hives**: a creative player nearby no longer stops a hive's waves for survival players; a small nest in a cramped room is no longer taken for a burnt one and left quiet for good (`FutureHives`).
- **Spider Quads**: the holdouts' Butterfingers Spider Quads and the mortar the survivors sell are no longer removed as "spiders" (`Future.unwanted`).
- **Arrival square**: restoring it leaves dropped items, a player's corpse, vehicles and Butterfingers machines where they lie, and waits until the square's entities have loaded, so frames and armour stands aren't doubled (`FutureStart`).
- **The city download**: a failed fetch retries after a minute, doubling, at most 5 times (an op's `/future fetch` always tries); then waiting newcomers are let go and told. A stalled download fails after 2 minutes with nothing coming. A download left over from a closed singleplayer world no longer changes the next world (`LosPerrito`).
- **Wormhole**: Fast Forward can't leap you (or take you along) while you're inside a wormhole's film, so a trip forward can't turn into a trip home (`ChronoWormhole.inTrip`).
- From an ultra review of the Future code (world & people). Built; not played.
