# Solmere, part 3 - they come to conquer
- **When** (`SolmereConquests`): ten days after anyone reaches the Dread tier (in a world already there, ten days after this
  update), then about every 40 days. They pick the strongest kingdom they don't hold. After you free one, they pick the kingdom you
  rule or like best. One freed or defended is let be for 80 days.
- **The ship** (`SolmereRaidShip`, drawn by `tools/airships/draw_prize.py`): a steam airship with a copper boiler, funnels and side
  screws. She hangs over the castle for three days with all six aboard and her ladders down, so she can be boarded and they can be
  fought there. The ruler writes to you for help; people look up and mutter.
- **The fight**: they come down, guards fight, walls break. It ends when the ruler kneels, or when you beat their warrior. If you rule
  the kingdom you are asked to kneel; killed or away, your council kneels for you. With no player there it always falls, and you hear
  of it as news.
- **A taken kingdom**: the warrior sits on the throne with two at the doors, four crew mind the ship, and a third of what it makes is
  theirs (daily goods, taxes, and what farmers, miners, gatherers and woodcutters bring in). The tribute lies in the ship's hold for
  whoever dares fetch it. It starts no wars, signs no treaties, and nobody attacks or raids it. They leave you be unless you strike
  one, board the ship, or walk up to the throne with a weapon in hand. Beat the one on the throne and they all leave.
- `/solmeri status | hurry | ship <kingdom> | free <kingdom>` for ops, to see it without waiting out the days.
- Game tests: a whole raid from ship to freeing, and which kingdom they choose. Not played in the full pack.
- **Sitting down** (`GroundSeats`): anyone who sat (rulers on thrones, folk round a fire or in a tavern) lost the seat under them
  within a tick, because the new seat was taken for one left over from a restart. They stay seated now.
