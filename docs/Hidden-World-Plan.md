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
**The Ones Who Left** (Andy picked it 2026-12-23; the carved sea is his own note; the whole paragraph approved by him 2026-12-23). In the old age, when the raiders and the orcs came over the Overworld, one city had the strongest fighters of all. The old peoples sent to it for help. By the time the riders reached its gates, the city was empty. Its people had gone up into the sky with everything they owned, and they left the rest to burn. They found a heavier world a long way off and built their towns there the way they remembered them. Its ground made them strong, generation after generation, until a blow that would break a wall did not make them blink. They call it **Solmere**, and themselves the **Solmeri**. They teach their children that the ones left behind were weak and that weakness is catching. They do not teach them that anyone asked for help. That is why no stranger may learn where they are. The sea round their homeland is no true sea. A band of the Solmeri carved it out of the rock by hand, all the way round, and let the water in, so that nothing could walk to them and anyone looking down would see only one more island.

Three more paragraphs, approved 2026-12-24 (Gravitas, the island-born, the blood that stayed), are at the end of
`docs/Solmeri-Heritage-Plan.md`; the quests are in `docs/Solmeri-Quests-Plan.md`.

## 1. The world
- `power/zfighter/solmere/`: `Solmere` (where it is in the sky, who knows of it, when it can be entered), `SolmereMap` (fetches the
  104 MB map from Silveran666's CurseForge page once a world needs it), `SolmereRegions` (makes its chunks fit).
- `tools/gen_solmere.py` writes the land round it: the ring of sea out to 1,500 blocks from the middle, the islands from 2,100.
- Kingdoms: `MapBuilds` (`set`, placement `fixed`) stands the tower of light on its own island at 200, -1304; `wild/SolmereBeasts`.
- Game tests: `SolmereTests`.

## 2. The people
Andy's answers (2026-12-23), as built:
- **Blows.** Ordinary ones, warriors and the ruler hit twice, three times and four and a half times as hard as a tyrant. "they are
  actually z fighters, but they dont train ki, so only a few throw blasts": only warriors and the ruler do. (Andy, 2026-12-24: now none of
  them do, theirs being a blood that never takes a power; see `docs/Solmeri-Heritage-Plan.md`, "Never a power".)
- **The killed are not replaced**; a child may be born to an empty home ("they can still reproduce"). Claude's numbers: one birth about
  every 10 days in the whole homeland, grown after 20.
- **Anger** lasts until the visitor leaves Solmere or dies. They are told to go on arrival and again near the end of their day, and
  attacked when it is up. A new day begins after three days away. Taking gold, diamond or iron blocks out of the walls or things out
  of chests is stealing, if one of them is near enough to see.
- **The duel.** Any warrior, asked in talk: they go to open ground, count to three, and yield at a fifth of their health. The visitor
  loses at a fifth of theirs and may ask again a day later. Anyone else hurting the warrior, or leaving the ground, loses it, and
  helpers are attacked. Winning lets them stay, enter the castle and speak to the ruler, and ends the sneering.
- **The throne.** The ruler is asked in the hall after a won duel, or fought uninvited with every guard joining in. Beaten, the ruler
  kneels, lives on in the castle and serves. Losing is death, and a week's wait. About every 10 days a challenger gives a day's
  notice, then comes wherever the holder is; losing costs the throne and the three warriors, until that one is beaten.
- **Called.** Any goat horn brings three warriors out of the sky until it is blown again; one killed is replaced after three days.
- **Ships** (`SolmereShips`, Kingdoms). The map's two small ships and its great white-sailed one, round the round town, great castle,
  desert town, white city and harbour, three minutes at each. The ones moored in the map stay there as scenery. A captain killed
  leaves a ship adrift, and a new crew comes after three days (Claude's number).
- **Code.** Powers `power/zfighter/solmere/` (`Solmeri`, `SolmereVisitors`, `SolmereDuel`, `SolmereThrone`, `SolmereTalk`) and
  `WallBreak`; Kingdoms `ZFighterFolk#solmeri`, `SolmereShips`; `tools/castle_downloads/cut_ships.py`. Game tests: `SolmeriTests`.

- **The scouts** (Andy, 2026-12-25: "Solmeri have a chance to roll a wakeup, where they are found by solmeri scouts, and flown back to
  the planet if they so choose. with a letterboxed cutscene"). His answers: one fall in eight for the born blood, in the Overworld and
  on the far worlds; a short talk, then yes or no; over a shoulder, a 45-second film through the real worlds; set down in the city,
  and one way. Powers `SolmereScouts`, `ScoutFlight`, client `HomeFlightClient`; Kingdoms `SolmeriScouts` and its three scenes. Settled
  while building: only someone left for dead, not merely knocked out; found in the open by where they fell; a minute with no answer is a
  no; logging out on the way ends in the city.

## 3. Their coming
Built 2026-12-24 to Andy's answers: Kingdoms' `SolmereConquests` (when, over whom, the fight, holding, tribute, freeing) and
`SolmereRaidShip` (the steam airship); Powers' `SolmereCampaign` (their bodies and talk, the one who warns) and `SolmereLetter`
(what became of the quest's letter).
- First ship ten days after anyone reaches Dread, then every 40 days (80, and three soldiers for six, once the letter was read aloud).
- The ship hangs three days with the whole party of six aboard. Then they come down; it ends when the ruler kneels or their warrior
  is beaten. With no player near it always falls.
- Held: the warrior on the throne, two at the doors, four crew aboard, a third of all it makes, no wars or treaties.
- Beaten on the throne, they leave, that kingdom is let be for 80 days, and the next ship is for the kingdom that player cares about.

## Clashes and risks
1. Kingdoms' `Factions` live only in the Overworld. The Solmeri have no faction record: what they hold is a book of their own (`SolmereConquests.State`).
2. Kingdoms already fall to tyrants for 3 days (`ZFighterSiegeBeats.HOLD_TICKS`). A lasting conquest is new, and must not
   overlap a tyrant's hold.
3. Strong flying villagers cost server time: only those near a player think; the rest are asleep or not spawned.
4. The planet is one more world to load. Nothing in it runs while nobody is there.
