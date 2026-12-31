---
type: plan
status: not started
page: https://claude.ai/artifact/7TkNvuEtphwMAPF7z6JgpD (db picks/answers)
created: 2026-12-31
tags: [plan, space]
---

# Uncharted space: the Blind Reach

Hand-over from the Claude thread that was going to build it. Andy, 2026-12-31: "put what you have on the vault, and i'll have someone else finish".
Task: [[uncharted-space-build]]. First draft of the list: [[Unknown-Regions pick-list]]. Written 2026-12-31 against master 2247aa7db (Powers 0.41.59).

Andy picked **16 of the 17** ideas on 2026-12-30. **Nothing is built and no code has been written.** Reason only. The one he left out is the outlaws' harbour, so don't build it.

![[Assets/uncharted-space-picks/hero.webp]]

## His answers

| Question | Answer |
|---|---|
| Where does all this go? | **A galaxy of its own, behind a storm.** "A fourth one, called the Blind Reach. Everything you tick below is in there, so finding the way in matters." |
| How do you get through the storm? | **Fly it by hand every time.** "The lanes keep moving and the autopilot's no use in there." |
| What is the still sea? | **Something else entirely.** "Older than the King, and nothing to do with him. It has no voice and nobody can bond with it." |

He left no notes.

## Rules the page promised him

- Ships and controls stay as they are, and wreath wearers can go everywhere a ship can.
- Things go on the star map once you've been near them, like the rest of space.
- The law out there stays as it is (`OuterLaw`).
- People and creatures are only there while a player is near, to spare the Deck.
- The still sea is pale because grey's taken: wild nanites and Perfection are both grey.
- Names and looks are our own. Nothing from Star Wars.
- No player commands and no chat text. Operators get a way to test each one.
- Andy reads any lore paragraph before it goes in. None has been written.
- Small steps, **the way in first**.

## Two things to settle while building

- **Three picks were pitched on worlds that already exist**, though the first answer says everything goes in the Blind Reach: the crystal cave ("I'd put the cave under" Shardholm), the ship part from Ommer, and the nest ("I'd put it on Hivemere"). The page showed him both, so *suggested:* keep those three where their rows say and put the other 13 in the Reach. Ask Andy if it matters to the build.
- **Star charts.** [Sky-watchers picks](https://claude.ai/artifact/8Eswu1rgZsFyiaZbT5MB5w) has hermits selling a rough chart too. Andy was told: hermits' charts cover worlds you can already reach, and the wardens' charts cover the galaxy behind the storm. That build is handed over too: [[SkyWatchers-Plan]], card [[sky-watchers-4-rough-charts]].

## The picks

The words in **bold** are what Andy ticked, word for word from the page. "Start at" is a pointer from reading the code, and "Suggested" is Claude's idea that Andy hasn't seen. All `outer/`, `pod/` and `galaxy/` classes are in Powers under `power/zfighter/`.

### 1. Getting in

**The storm** `M` ^ur-barrier
**A wall of cloud and lightning round the whole galaxy. Fly in blind and it batters your hull and shuts the autopilot off.** With his answer: by hand, every time, through lanes that move.
![[Assets/uncharted-space-picks/s-barrier.webp]]
- Start at: `galaxy/Galaxy` (add the fourth new one; `EDGE`, `HALF` and `across` are how you cross between galaxies), client `sky/GalaxySky`, `pod/PodSpace` (autopilot, hull), `pod/SpaceSolo` for wreath flyers.
- Suggested: moving lanes worked out from the game's time alone, as `outer/OuterWeather` does, so both players see the same ones with nothing sent.
- Watch: galaxies must sit at least 34 degrees apart on every sky (see the comment on `Galaxy#map`), and a tear mustn't lead round the storm.

**A fort made of stars** `M` ^ur-redoubt
**Seven suns so close together that there's no night. Old guns on the rocks still shoot at anything that moves. Behind them are a station, its stores and two empty worlds nobody's claimed.**
![[Assets/uncharted-space-picks/s-redoubt.webp]]
- Start at: `pod/SpacePlaces` (places that stay put), `pod/SpaceStops` (stations of real blocks), `outer/OuterWorld` for the two worlds. A galaxy has one sun today, so seven need work in `Galaxy`, `FarShore#sun` and the sky.

**The station that talks** `M` ^ur-bolt-holes
**A dead station calls your ship by name and opens its doors. There's nobody aboard. It wants company, but first it wants to know what you're like.**
![[Assets/uncharted-space-picks/s-station.webp]]
- Start at: `pod/SpaceStops`, `pod/SpaceDecks` (air and weight aboard), `outer/OuterMinds` (Ommer's talk, kept on the player, is the nearest thing to it).

### 2. Worlds

**The world that pulls ships down** `L` ^ur-shipwreck-world
**Warm islands with wrecks all over the beaches. A tower brings down anything that flies near, yours too. The people there fight with weapons they only half understand. Shut the tower off to leave.**
![[Assets/uncharted-space-picks/s-wrecks.webp]]
- Start at: `outer/OuterWorld`, `OuterKind`, `OddLand`, `OuterRuins` (it already lays crashed hulls), `OuterPeople` and `OuterTowns`, `pod/ShipDamage`.

**The cave that picks your crystal** `M` ^ur-crystal-world
**One person at a time. It shows you something, you deal with it, and a crystal comes loose for you. Set it in a blade, a staff or a tool.** Now: Shardholm already has crystals as tall as towers, so the cave goes under it.
![[Assets/uncharted-space-picks/s-crystal.webp]]
- Start at: `OuterWorld.SHARDHOLM`, `OddLand`.

**A ship part that Ommer grew** `M` ^ur-living-world
**Land a damaged ship on Ommer and it grows you a part that mends itself. Hurt it badly enough and it moves away, and you have to find it again.**
![[Assets/uncharted-space-picks/s-ommer.webp]]
- Start at: `outer/OuterMinds` (how sore you've left it is already kept), `pod/PodParts`, `pod/PodPart`, `pod/ShipDamage`.
- Watch: worlds hang where they are by a fixed angle and distance, so moving Ommer needs a saved place of its own.

**The people who make people** `L` ^ur-storm-cloners
**A city on stilts in a storm that never stops. They'll mend what nobody else can, or grow you a guard with your own face. It costs a lot, and they always keep a copy.**
![[Assets/uncharted-space-picks/s-cloners.webp]]
- Start at: `wreaths/WreathEcho` (a copy of a player already exists), `outer/OuterPeople`, `OuterTowns`, `OuterWeather`.

**The factory that drinks a sun** `L` ^ur-star-forge
**It hangs over a star and never stops building raider ships. Fight through its furnace halls and blow the core.** Unlike Perfection, nothing in there is alive.
![[Assets/uncharted-space-picks/s-sunforge.webp]]
- Start at: `pod/SpaceStops`, `pod/RaidShips`, `ZFighterRaiders`. **Star Forge is already a place** (the band smith), so it needs another name.

**Where they tried the weapons out** `L` ^ur-dyson
**A made world, flat as a table and full of craters. The war machines are still standing where they were switched off. One of them isn't off.** The Works, on the Far Shore, is the closest thing there is.
![[Assets/uncharted-space-picks/s-proving.webp]]
- Start at: `farshore/ShoreWorld` and `ShoreLand` for how the Works is laid, `outer/OddLand`.

### 3. Who's out there

**The still sea** `L` ^ur-grey-ooze
**A dead world under something pale as milk, with a ring of ships it's kept. Sometimes it gets into a town. The people are only a bit too polite, until it comes out of them. There's a price on every one you burn out.** With his answer: older than the King, no tie to him, no voice, and nobody can bond with it.
![[Assets/uncharted-space-picks/s-ooze.webp]]
- Start at: `outer/OuterWorld`, `OuterTowns`. `web/Taken` shows how somebody is held and let go, but copy the idea and don't tie it to the Reef.

**The wardens under the ice** `L` ^ur-ascendancy
**Cities under a frozen world. They never strike first and they don't like visitors. They sell charts, and they pay well for the horrors you've dealt with.**
![[Assets/uncharted-space-picks/s-wardens.webp]]
- Start at: `outer/OuterPeople`, `OuterTowns`, `OuterFolkTalk`, `Outer#KNOWN` (what a chart would add to).

**A nest that wants you to stay** `M` ^ur-joiners
**Breathe near it for long and you start to hear it. The swarm lets you be and you see what it sees, but you'll catch yourself working for it. Townsfolk go, and don't come home until somebody cures them.** Goes on Hivemere, which is all honeycomb already.
![[Assets/uncharted-space-picks/s-nest.webp]]
- Start at: `OuterWorld.HIVEMERE`, `outer/OuterBeast`, `OuterAir`.

**Raiders with prisoners on the hull** `M` ^ur-shield-slavers
**They hang people in glass bubbles along the side so nobody will shoot. Get in close and cut them loose, or board her. Shoot anyway, and it counts as a crime if anybody lives to tell.**
![[Assets/uncharted-space-picks/s-slavers.webp]]
- Start at: `pod/RaidShips`, `pod/SpaceLine` (stepping out on a line), `outer/OuterLaw` (crimes and who saw them).

**Very small liars** `S` ^ur-croaks-leeches
**A giant knight blocks your way. He's made of light, and the one making him is a snail about the size of your fist. Hit it, or look with a scouter.**
![[Assets/uncharted-space-picks/s-liars.webp]]
- Start at: `outer/OuterBeast`, `OuterLife`. The smallest of the lot.

**Ships that run on souls** `L` ^ur-entechment
**Raiders whose drones each have somebody trapped inside. You can hear them. Crack one open and they go free. The captains won't fight once you've broken the shrine they carry.**
![[Assets/uncharted-space-picks/s-souls.webp]]
- Start at: `pod/OutlawShips`, `pod/SpaceField`, `outer/OuterTroubles`.

**Giants and knives** `M` ^ur-satellite-war
**Giants who sail space like pirates want a city of crystal and wire. The knife-fighters who live there won't give it up. Pick a side, or get them to stop when something worse turns up.**
![[Assets/uncharted-space-picks/s-war.webp]]
- Start at: `outer/OuterPeople`, `OuterTowns`, `OuterTroubles`.

## Suggested order

1. The galaxy and the storm, with two or three plain worlds in it, so there's somewhere to arrive.
2. The small liars, then the fort and the talking station.
3. Ommer's part, the crystal cave and the nest: worlds that already exist.
4. The peoples: wardens, still sea, cloners, giants and knives.
5. The big set pieces: the wreck world, the slavers, the soul ships, the proving ground and the sun factory.

## Rules in the code to keep

- `OuterWorld` and `OuterPeople`: **never reorder**, only add at the end. A world's stretch of the level, and what players have found, go by its number.
- All uncharted worlds share one level, `outer_worlds`, 100,000 blocks apart.
- Courses: 500 on go to a galaxy, 1000 to 1999 to one of these worlds, 2000 on to trouble.
- Op tests live under `/uncharted` (`go`, `find`, `weather`, `ship`, `trouble`, `beast`, `mind`). Add one for each new thing.
- What's there now is in `docs/Space-Joined-Plan.md`, `docs/Space-Travel-Plan.md` and `docs/Far-Shore-Plan.md`. Put the new build in a plan of its own beside them.

## Building it from the cloud

Learned on the Reef half:

- Fabric's maven is blocked in cloud sessions, so there's no local compile there and CI is the compiler. A `javac` pass with Minecraft missing still finds your own mistakes. On the PC, `gradlew build` works as usual.
- Kingdoms' game test job can hang for hours at shutdown and never report. If it runs well past 10 minutes, cancel it and run it again.
- Maven Central answers 429 in CI now and then. One re-run clears it.
- Wait for the Release commit on master between two merges for the same mod.
- Kingdoms' game tests have to be listed in its test `fabric.mod.json`. Plain game tests have no added worlds; a test that needs one goes in `src/stackedGametest`.
- The incursion build ("Two worlds, one Pangaea") was merging into the same mods on Dec 31. Check the open PRs first.
