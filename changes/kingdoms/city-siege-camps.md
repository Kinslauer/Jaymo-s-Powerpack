# siege camps before walled cities
- **A band besieges a city** (`SiegeCamps`): now and then (a 3% chance at each minute's camp check, so about every half
  hour of play near one) a band of road bandits pitches a siege camp before a walled city that a player is within 224
  blocks of, out of their sight: its palisade, punji stakes and tents, 37 to 43 blocks out from the wall with its gate
  toward it, on wild ground only (never over fields, roads, fences or houses, and clear of the ditch and bank). One siege
  camp per city at a time, and only while no war party is besieging it.
- **Its engines**: inside the palisade, on the wall's side, two mangonels worked by two of its bandits each. They throw at
  the city's guards and archers or a player in reach, else at the stretch of wall walk before them, all day. Engines
  aren't saved, so whenever the camp is loaded and nobody is within 48 blocks of an engine's spot, one it has lost is put
  back, while it has the bandits to work it. A crewman who falls is replaced from the camp.
- **Breaking it up**: kill its chief (the camp's cleared) and the siege is over. Its engines are left standing unmanned for
  anyone to take, and what its stones broke of the wall goes into the city's books for its builders to mend, as after a
  war's siege (`CityMending`).
- **Choosing a side**: for the city, wreck the engines or take the camp. With the band: a siege camp spares outlaws as a
  barbarian camp does (`Barbarians.sparingCamp`), and one it spares can take over one of its engines (`SiegeTakeover`)
  to shell the wall themselves. That's still a crime against the city if you're not at war with it.
- **A war party's camp** (`Sieges.begin`): a war party besieging a walled city now pitches its camp too: a campfire, three
  tents in its realm's colour (wool over a fence pole) beside and behind it, and a line of punji stakes before it toward
  the wall with a way through the middle. Nothing is levelled or knocked down to fit it. It is struck when the siege
  ends. If the server restarts mid-siege, that camp is left standing.
- Built; not played. Not checked in game: whether the bandits stay at their engines under the city's archers, how often
  the stones reach the wall walk from 30 blocks out, and how the camp looks on steep ground.
