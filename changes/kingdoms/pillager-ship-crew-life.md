# the pillager ship has her guns and crew, and every crew lives aboard
- **Towns and Towers' pillager ship is armed**: the first four mock cannon on each side become real ship's cannon with
  powder and round shot behind them, their ports open (`TownsTowersShips.guns`). Her pillagers are a camp of their own once
  the Borderlands open, at least 11 hands with those she came with, and she puts to sea as a rover like Moog's long ship
  (`SeaSites.PILLAGER_SHIP`, `IllagerSites`, `PillagerShips`). The log now says why a ship couldn't put to sea.
- **Life aboard every crewed ship** (`ShipLife`): the captain keeps the wheel and gunners their guns; a lookout at the bow
  calls ships and land with their bearing; hands haul at the masts when she sets sail or comes about. Off duty they lean on
  the rail, sit, swab, mend and talk in pairs (48 talks: the voyage, the weather, a fight, food). They eat together at
  breakfast and supper, and sleep below at night but for a watch of two. A fight ends all of it at once.
- **The same at anchor** (`MooredLife`): the illagers on a pillager ship that hasn't sailed do as much on their own feet.
- **Crews use the whole ship**: stairs, ladders, cabins, the hold and decks under her sails can be walked, and a gunner
  stands beside the powder barrel behind his gun (`Fleet.stations`, `Deck`), so long ships' guns are served.
- **Seen on them** (`DeckPose`, `DeckStance`): poses for each job, and illagers aboard stand and stride instead of sitting
  as if mounted, with Fresh Animations too. That pack keeps its own illager arms, so there their jobs show by what they
  hold, how they lean, sit or lie, and their swings.
- Lines are in `lang/parts/ship-life.json`. Game tests: `ShipLifeTests`, `DeckTests`. Built; not played.
