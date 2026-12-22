# realm walls - every NPC kingdom and fief walls itself; walled cities fill in, then ring out
- **NPC realms wall themselves** (`WalledTowns`): the rings player realms raise as they grow now go up round every NPC
  kingdom and fief too, an arc at a time and only while no player is near. A kingdom's wall is stone; a fief's is stone if
  its kingdom is prosperous or better, else a log palisade in the land's wood. The first ring goes up as soon as the realm's
  seat is loaded; later rings as it grows (the same folk and buildings a player realm needs). NPC masons quarry their own
  stone: nothing is taken from their stores. Their builders build only inside the newest ring, as a player realm's do.
- **Walled cities fill in first** (`WalledTowns.plannable`, `Planner`): a castle town or big Epic town the world ringed with
  a city wall (`CityWalls`) builds only inside it. Once its builders find no room left there, it raises its first ring
  outside the city wall and ditch (up to 176 blocks out, `REALM_MOST_RINGED`), and the city wall stays as its inner wall.
  No gates are cut in the city wall for it; its own gates stand.
- Built; not played. Not checked in game: NPC rings going up round towns that already stand (arcs skip anything built,
  so a crowded town's ring can have gaps), and how soon a walled city counts as full.
