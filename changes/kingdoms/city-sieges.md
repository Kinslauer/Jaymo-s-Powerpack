# city sieges - the wall, then the streets, then the keep
- **A front** (`CitySieges`): a war party besieging a city the world walled takes one stretch between two towers for its
  front: of those near the way it came, the one whose face stands least high over the land outside. It rallies before it
  and camps behind.
- **Engines batter the front** (`SiegeTrain`, `Bombardment`): every engine of the train throws at the front while the
  wall stands. Each shot that lands near it, and each keg the keg man sets under its foot, counts; after 18 the stretch has
  come down, a third at a time, to a gap one can walk through (`CityWallPlan.breach`).
- **The ditch filled** (`CityWallPlan.assault`): soldiers waiting before the front heap earth there, a column each: the
  ditch filled up out of any moat, and a ramp on over the bank where the land outside lies low.
- **The ram takes the gate** (`Sappers`, `CoveredRam`): the rammers take the covered ram (a log, for a poor realm) to the
  gate nearest the front, the portcullis first, then the doors behind it. Each comes down whole after 8 blows (doors 5) of
  the covered ram, or once a log has beaten through a block of it. A broken gate stands open (`CityGates.broken`).
- **Ladders and the great tower** (`Escalade`, `SiegeTower`): against a city wall any realm's party brings 4 ladders and
  stands them against the front; ladders now reach 18 rungs (walls up to 17 high). A great war's tower there is a great
  siege tower, 16 blocks high; where the wall's lower, those on top drop down onto it.
- **Wall, streets, keep** (`Sieges`, `WarParties`): the wall is the attackers' once the front is down, the gate is down,
  or 3 of them are up on the wall or inside it; those inside then throw the nearest gate open, and the next waves go in
  for the seat. The keep falls once 2 of them stand within 20 blocks of the seat. A walled city holds out 7 waves, not 5,
  and is sacked only once its keep has fallen: a party short of the keep after its last wave is beaten off. A realm
  walled with its own rings (`WalledTowns`) holds out 7 waves by the same rule (its wall is taken once 3 are inside it).
- A war party on the march stops at a city wall (not 16 blocks from the seat) and plants its banner there.
- Checked outside the game (`tools/city_walls/WallWalk.java`, 240 rings on four kinds of land, a siege on each side of
  each): every one of 918 fronts, once filled and breached, can be walked into from where the party rallies, with the
  gates shut. 37 of them (on steep hillsides) stand too tall for a ladder or the great tower; there the breach and the
  gate still serve, and the ladder men find nothing to climb.
- Built; not played. Not checked in game: soldiers' pathing into and through the breach, the covered ram's way down the
  gate passage to the doors, the great tower's look and its men dropping onto the wall, and how fast the front comes down.
  Breaches and broken gates stay as they are after the siege for now; the builders mending them come next.
