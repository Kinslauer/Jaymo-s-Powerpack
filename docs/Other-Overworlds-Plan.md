# Other Overworlds, the First Flame and the doors

Andy, 2026-12-29: "there should also be other alternate overworlds other than the wroth in here", sent with the Incursions
1.6.2 jar, and Starbound Flight to "supplement the rest of where the worlds come from and fill in our space travel gaps".
Their picks were saved the same day on the "Other Overworlds picks" page. Ideas come from those two mods; no name, texture,
model or code of Incursions is used here (`licenses/incursions/PERMISSION.md`). Marvel's things keep out: names of our own.

Words in quotes are Andy's notes on the page. "Placed" marks what a session settled, theirs to change.

## The rules
- **The same hills and rivers, gone another way.** Another Overworld is one more dimension with our seed.
- **You get there** when it falls on you, or by flying to its sun. "They also are within their own galaxies and multiverses
  so you can see them if you get there." The tears that lead to them are seen from the start.
- **You meet** another you who fits that world, and people you know with other lives.
- **Up to 12 more are rolled at random**, as in the mod: some amplified, some with huge biomes, some burnt.
- **"If one of you decide to live on another world, it should be possible they can collide in an incursion."** Two players
  whose homes are in different worlds can have those two fall on each other.

## The worlds
First: **the Hush** (people never came), **the Spared** (it lived through an incursion because somebody broke the other one)
and **the Quick** (a young blue sun burning itself out). Later: the Long Night, the Throned, the High Country, the Drowned.

## The doors
- **The Latchlight**, and "add the waydial too".
- It comes out at the very spot you're on, "wherever is closest on ground level, but in open air and on solid ground".
- It reaches anywhere you've stood. It opens at once, for 20 seconds, every five minutes. Anything goes through, both ways.
- You make one after sending a falling world home whole. "You can also steal the lights."
- "Arsenal users can learn to do this without the tool."

## The First Flame
- Kept in **the Candlehall**, a candle for every world. Everybody knows who holds it. It falls where you stood when you log off.
- **Keeps one world safe.** "Anyone with the patron portion and the same wreath the gatekeeper had before his quest ends,
  becomes the new gatekeeper, gaining all their power and motivations."
- **Calls a world down.** "This is what the gatekeeper did to pull 3 worlds together, which is the only way that can happen,
  always two otherwise naturally. Anyone with patron portion can choose whether to pull or repel incursions."
- Later: choosing what Pangaea is made of. Left out: lighting a lost world again.
- **The Snuffers** come for it once a night. They ask once. "Saying no will start a fight, and they won't stop until they get it
  back." Their snuffer, taken, removes small creatures outright.
- "The farwatch should be where the 'tva' like hq is": the Snuffers answer to the Farwatch.

## Space
Each world under its own sun, through its own tear. A docking port, a jetpack ("available through tinkerers"), a parachute,
two kinds of ground on the Pale Moon. Later: a station of your own.

## The rest
Their moon breaks up over you: build. A table that shows Pangaea: later. A charge that mends the ground: left out.

## In what order
1. **The doors and the Hush** (this PR).
2. Suns and tears: flying to the Hush and to the Wroth; a tear for each world after as it's built.
3. The Spared, with the other you.
4. The Candlehall, the First Flame, the Snuffers from the Farwatch, the new Gatekeeper.
5. The Quick.
6. Rolled worlds, and worlds that can fall on each other because somebody lives there.
7. Between them, the small ones: docking port, jetpack, parachute, moon ground, the breaking moon.
Then the four later worlds. Spark is asked for after the first world, before the second.

## 1. The doors and the Hush, as built
- `power/zfighter/others`: `Others` (the list, `/otherworld`), `HushLand`, `WorldDoors`, `WayOut`, `DoorThings`; client
  `WorldDoorsClient`, `WorldDoorScreen`; mixins `OthersBuiltMixin` (no structures) and `OthersLandMixin` (old trees). A door's
  two sides pass things by Arsenal's own standing portals (`ArsenalStanding.through`, `facing`, `near`).
- Kingdoms: `wild/Hush` keeps out what was ever a person; its deer trust you till one is hurt.
- **Placed:** a door always knows the Hush, since nobody was ever there to shut it, so it can be reached before step 2 is
  built. Doors don't go to the future, a falling world, the dark between worlds or a private room. An Arsenal learns it by
  going through three doors of their own. Riders and bosses don't pass.
- **Not stacked** with the Aether and the Nether, unlike the Overworld and the Wroth, to keep it cheap.
- **Costs** (reasoned, not measured): nothing while nobody is there and no door is open but a look at each player every five
  seconds. New land costs the server what new Overworld costs, less its structures, plus up to three big trees a chunk. A
  door asks for 25 chunks at each end while it stands. On screen, about 40 faces a door.
- **Not done:** the Latchlight in your hand lights nothing yet (LambDynamicLights); dungeons that are features and not
  structures may still turn up under the Hush.

## 2. Suns and tears, as built
- `power/zfighter/others/OtherSun`: a sun, its one world and the two ends of its tear for the Hush, the Wroth and the Spared, each in a stretch
  of deep space of its own. `FarShore.sun`, `toward` and `way` know them, so pods and the star map do too. Client `OtherSky`.
- The tears are marked from the start for anybody who can see marks out there. A world is on the star map once you've stood on it.
- **Placed:** each world is as big as home out there and you come down over the same part of it that you came in over, as at home. A pod landing
  by itself in the Wroth goes to its middle. The Spared still has pieces of the world that fell on it going round it.
