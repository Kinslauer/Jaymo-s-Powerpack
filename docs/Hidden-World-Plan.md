# Plan: Solmere, the hidden world

The Solmeri's homeland is Silveran666's Fantasy Universe map (used with their permission: `docs/PackPage-Credits.md`). Three
pull requests: the world, its people, their coming to ours.

## What Andy asked for (2026-12-23)
- "the npcs in the fantasy universe are all empowered, and it can be one of the planets", "like invincible's vilturmites".
- **The place.** The whole map is the homeland, where you land. "the sea is articifical carved by a group of the Solmeri for
  safety and concealment"; past that ring of sea, big wild islands with our own beasts, tougher than at home. The ground
  pulls 1.5 times home's. The tower of light, the mountain port and the statue harbour stand only there.
- **Finding it.** By star chart; or flying deep space without one, by looking hard enough. By pod or by flight.
- **The people.** All in one uniform (an art agent draws it). Ordinary ones have 200 health, warriors 400, the ruler 1,500 with a
  boss bar. All fly, hit very hard and shrug off blows. Somebody thrown through a wall breaks it, everywhere. They look down on
  the weak, test the strong, and "really dont like visitors, as they want to keep the place a secret".
- **Crossing them.** Hitting one, stealing, entering the great castle uninvited, or staying over a day without leave. Leave is won
  by beating one warrior in a fair duel. Children fly, and can't be fought or hurt.
- **The throne.** Beat the ruler in single combat: they obey, conquests stop, the kingdoms they hold are yours to free or keep,
  and three warriors fight beside you when called. Challengers come, and you can lose it.
- **Their ships** sail between the homeland's cities with crews. Players ride along but don't steer. No heritage for now.
- **Their coming.** First at the Dread tier: a ship appears over a kingdom. Then a kingdom about every 40 days, one at a time, with
  no limit on how many they hold, also when no player is near (heard as news); a player's own kingdom at any time. A taken
  one's ruler kneels and stays, a Solmeri sits over them, it pays tribute, their ship hangs over the castle and its people are
  quietly afraid. It is freed only by beating the one on the seat.

## Lore
**The Ones Who Left** (Andy picked it 2026-12-23; the carved sea is his own note, its wording for Andy to approve). In the old age, when the raiders and the orcs came over the Overworld, one city had the strongest fighters of all. The old peoples sent to it for help. By the time the riders reached its gates, the city was empty. Its people had gone up into the sky with everything they owned, and they left the rest to burn. They found a heavier world a long way off and built their towns there the way they remembered them. Its ground made them strong, generation after generation, until a blow that would break a wall did not make them blink. They call it **Solmere**, and themselves the **Solmeri**. They teach their children that the ones left behind were weak and that weakness is catching. They do not teach them that anyone asked for help. That is why no stranger may learn where they are. The sea round their homeland is no true sea. A band of the Solmeri carved it out of the rock by hand, all the way round, and let the water in, so that nothing could walk to them and anyone looking down would see only one more island.

## 1. The world (this pull request)
- `power/zfighter/solmere/`: `Solmere` (where it is in the sky, who knows of it, when it can be entered), `SolmereMap` (fetches the
  104 MB map from Silveran666's CurseForge page once a world needs it), `SolmereRegions` (makes its chunks fit).
- `tools/gen_solmere.py` writes the land round it: the ring of sea out to 1,500 blocks from the middle, the islands from 2,100.
- Kingdoms: `MapBuilds` (`set`, placement `fixed`) stands the tower of light on its own island at 200, -1304; `wild/SolmereBeasts`.
- Game tests: `SolmereTests`.

## 2. The people
Bodies and fighting, daily life in the cities, how visitors are taken, the duel, the ruler and the throne, ships over the cities,
walls that break. Needs the uniform and the planet's own picture in the sky from an art agent.

## 3. Their coming
The ship, the conquest, the one on the taken seat, tribute, freeing a kingdom, talk and rumours, and the way to a star chart.

## Clashes and risks
1. Kingdoms' `Factions` live only in the Overworld. The Solmeri get one faction record with no land, used as overlord.
2. Kingdoms already fall to tyrants for 3 days (`ZFighterSiegeBeats.HOLD_TICKS`). A lasting conquest is new, and must not
   overlap a tyrant's hold.
3. Strong flying villagers cost server time: only those near a player think; the rest are asleep or not spawned.
4. The planet is one more world to load. Nothing in it runs while nobody is there.
