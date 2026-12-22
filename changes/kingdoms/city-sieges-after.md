# city sieges - posterns and sallies, breaches mended, battering a wall is a crime
- **Posterns** (`CityWallPlan`, `CityWalls`): between each two gates of a city wall, the tower nearest midway gets a small
  door out through its outer face at its ground floor, and a plank footbridge straight out over the ditch (over a moat's
  water) that steps a block at a time down or up to the land past the bank. A tower whose bridge would run into a lake or
  not meet the land within 24 blocks gets none, and the next tower along is tried. The door is barred with planks
  (`CityGates`) and opened only for a sally.
- **Sallies** (`CitySallies`): while a walled city is besieged and its wall still stands, every two to four minutes (the first within a minute or so) the
  besiegers' engine nearest a postern, if it's within 48 blocks of the bridge's end, draws a sally: up to 3 of the city's
  fighting folk from near that postern go out over the bridge, set the engine alight and hack at it until it's wrecked
  (8 blows), then come back in and the postern is barred again. They turn back after 80 seconds out, or if the wall falls.
- **Builders mend the breaches** (`CityMending`): when a siege of a walled city ends, what it broke there, the earth heaped
  in the ditch and a gate the ram broke go into the realm's books (kept over a restart; a broken gate stays open till
  hung again). By day up to 3 of its builders dig the earth out, then lay the wall back from the bottom up from a
  scaffold they raise against its inner face, then hang the gate again; the scaffold comes down when they're done. Each
  block of masonry takes a wall stone from the realm's stores (timber takes a plank). An NPC realm's masons quarry what
  its stores lack; a player's realm's builders wait for stone. Until it's mended, the breach is a way in. Whatever no
  builder has come to after 3 days is put right as its land loads, where no player is within 48 blocks.
- **Battering a wall is a crime** (`WallCrimes`, `Theft.Crime.WALLS`): a shot from your engine (or one your company works)
  or a blow of your ram that lands on a realm's wall or land while you're not at war with it is a crime against it, cried
  "They're breaking the wall!": its guards come for you and your standing drops. Seen by its people near you or on the
  wall within 32 blocks, and found out later if nobody saw. Counted once per 10 seconds per realm.
- **Shut against an enemy** (`CityGates`): while a player at war with the realm is within 48 blocks of its wall (or
  inside it), its gates stay shut and nobody is let through by night: they have to get through the wall to take the seat,
  as before by banner. A city taken this way keeps its wall, and its builders mend it.
- Checked outside the game (`tools/city_walls/WallWalk.java`, seeds 1-60 on four kinds of land): all 706 posterns lead out
  over their bridges to the land, and with every gate shut and every postern barred the town is closed in. Built; not
  played. Not checked in game: the sally's way out through the tower and over the bridge, the builders' climb and pace,
  and how often a crime is cried at a long engine shot.
