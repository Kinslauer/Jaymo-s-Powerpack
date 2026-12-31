---
type: picklist
source: Gemini's five reference jars (OneDrive Desktop, Reference Mods): Sunken Metropolis, Siege Vanguard, Puddles & Floods, Ascendant, Feudal Chronicles
url: https://github.com/PigCart/puddles-floods · https://www.curseforge.com/minecraft/mc-mods/the-ascension
licence: Puddles & Floods MIT (pigcart) · Sunken Metropolis All Rights Reserved (a Forge mod rebuilt, author unknown) · Siege Vanguard "Personal Local Use" (someone else's mod rebuilt, author unknown) · Ascendant All Rights Reserved (a rebuild of The Ascension) · Feudal Chronicles All Rights Reserved (Tanner Staheli; music and voices from commercial games) · verdict: Puddles & Floods port, the rest ideas only
status: waiting-for-picks
created: 2026-12-31
tags: [inbox, picklist, reference-mods]
---

**Pick on the page, not here:** https://claude.ai/artifact/NsoovfMVKMhoDNJAmQ4k6W (claude.ai, opens on a phone). This file is the source draft.

# Gemini's reference mods pick-list

Gemini built these five jars for 26.3 Fabric, but four of them are rebuilds of other people's mods, so their licence is the original author's, not Gemini's. **Only Puddles & Floods (MIT) can be ported.** Every other row is an idea we'd build ourselves, with our own art and sound. Left out on purpose: Ascendant's powers that copy famous characters (Gojo, Wolverine, Hulk, Iron Man, Spider-Man) or repeat ours, Feudal Chronicles' music, voices and repaint of vanilla, and Sunken Metropolis' own structure files (Structure Gel blocks, 10-19 MB a piece). Things Reason already has are listed at the end.

## Questions

### How do we bring in Puddles & Floods? ^pf-how
It's MIT, so either way works. Its water code touches the same place as our Dynamic Waters port.
- (*) **Our own 26.3 build in `ports/puddleflood/`** ^pf-port
  Like `ports/dynamicwaters`: we fix it for 26.3 and Dynamic Waters, and ship it with pigcart's licence and credit.
- ( ) **Ship pigcart's jar as it is** ^pf-jar
  Only if it runs on 26.3 beside Dynamic Waters (the jar is built for 26.2, not tried).

### Where does the drowned city stand? ^sm-where
The lore puts old towers and cars only in Mosslorn, the future a Chrono leaps to.
- (*) **Mosslorn's drowned bay, beside the Strand** ^sm-mosslorn
  Fits the lore as it is: the city's south edge under the sea.
- ( ) **Overworld coasts too** ^sm-overworld
  Needs a new lore placement for why old-world towers stand in our seas.

## Puddles & Floods (MIT: a port)

- [ ] **Rain leaves puddles that dry up after** `M` ^pf-puddles
  Puddles form on the ground in rain, splash and make their own step sounds, and dry when it stops.
  For us: the port above. We only have blood puddles now.
  Notes:

- [ ] **Rivers flood their banks in rain** `M` ^pf-floods
  River water rises over its banks in a storm and goes back down after.
  For us: part of the same port; needs testing with Dynamic Waters' rivers.
  Notes:

## Sunken Metropolis (ideas only)

- [ ] **A drowned edge of the city** `L` ^sm-city
  Half-sunk towers, a parking garage and a power plant under the sea, roofs you can stand on.
  For us: our own pieces in Kingdoms' structures, built with the Mosslorn palette.
  Notes:

- [ ] **Small wrecks along the shore** `S` ^sm-wrecks
  Cars, shipping containers and tents scattered on the sea floor and beach.
  For us: small pieces in the same jigsaw pool, cheap to place.
  Notes:

- [ ] **A sunken warship** `M` ^sm-warship
  A grey warship wreck on the bay floor with salvage inside.
  For us: one landmark piece, a dive to reach its hold.
  Notes:

- [ ] **A ferris wheel standing out of the water** `S` ^sm-wheel
  Seen from far off over the bay, a landmark that says "a fair was here".
  For us: goes with the Strand's pier fair.
  Notes:

## Siege Vanguard (ideas only)

- [ ] **A storm-caster among the raiders** `M` ^sv-caster
  A raider caster who charges a lightning orb, then fires a beam, with a warning you can see first.
  For us: a new raider in Kingdoms, drawn with GeckoLib.
  Notes:

- [ ] **A drill that breaks up through the floor** `M` ^sv-drill
  In a siege, a digging machine comes up inside the walls and lets attackers through.
  For us: a machine for the sappers we already have (`Sappers`, `SiegeScars`).
  Notes:

## Ascendant (ideas only)

- [ ] **Trade powers with another player** `M` ^as-trade
  Two players near each other both accept, and swap powers.
  For us: on Powers' own power handling; not yet checked against how powers are given out.
  Notes:

- [ ] **Pick a power from a few choices** `M` ^as-deal
  You're dealt a few powers and choose one, or let it roll.
  For us: not yet checked against how powers are given out now.
  Notes:

- [ ] **A relic belt with gem slots** `M` ^as-belt
  Relics worn on a belt, each holding a gem for health, power, regen or stamina.
  For us: on our baubles and relics; not checked whether any already take gems.
  Notes:

- [ ] **A plant power** `L` ^as-plant
  Vines that grab and pull, a cradle of roots, a field of flowers that heals.
  For us: a whole new power; we have none built on plants.
  Notes:

- [ ] **An earth power** `L` ^as-earth
  Throw rocks, split the ground in a line, raise a stone suit you ride.
  For us: a whole new power.
  Notes:

## Feudal Chronicles (ideas only, for Mohknee)

- [ ] **Sea dogs** `M` ^fc-seadogs
  Hounds of the sea that run in packs over the shallows round the sunken palace.
  For us: a new Blossom-land creature in `blossomland/`.
  Notes:

- [ ] **Sea wives** `M` ^fc-seawives
  Women seen on the rocks at night who lure fishers into the water.
  For us: a new night thing, beside the River Child and the Black Swell.
  Notes:

- [ ] **A mermaid whose flesh is said to give long life** `M` ^fc-mermaid
  A rare fish-woman of Mohknee's coasts; the folk tale says eating it stops ageing.
  For us: a creature and a tale; needs Andy's word on what eating it does.
  Notes:

- [ ] **A one-eyed monk who walks the roads at night** `S` ^fc-monk
  A huge one-eyed monk that looms over travellers after dark.
  For us: one more of `NightThings`.
  Notes:

- [ ] **Hungry ghosts** `M` ^fc-hungry
  Starved spirits that come where people went hungry, and eat what's left out.
  For us: a night thing tied to famine, not battlefields (the Unburied has those).
  Notes:

- [ ] **A giant centipede boss** `L` ^fc-centipede
  A many-jointed centipede as long as a hall, that coils round its prey.
  For us: a great foe with posture (`BossPosture`), in many pieces like the Nethermaw.
  Notes:

- [ ] **A sea serpent of Mohknee's waters** `L` ^fc-serpent
  A serpent that coils round a ship and drips oil on its deck.
  For us: a great foe at sea, beside the Black Swell.
  Notes:

- [ ] **A monkey god of the mountain** `M` ^fc-monkeygod
  The snow monkeys' great elder, that rules their troops.
  For us: a great foe or a keeper the snow monkeys follow.
  Notes:

- [ ] **Ginkgo forests and autumn woods** `M` ^fc-autumn
  Golden ginkgo groves and red-and-orange autumn versions of Mohknee's woods.
  For us: new trees and woods in the Blossom lands.
  Notes:

- [ ] **Crystal caves** `M` ^fc-crystal
  Caves of glowing crystal under the mountains.
  For us: a cave biome for Mohknee.
  Notes:

- [ ] **Chest furniture in each wood** `S` ^fc-tansu
  Stepped wooden chests that open, in every Mohknee wood.
  For us: on `BlossomFurnishings`.
  Notes:

## Already ours

- Clockwork guard: the Clockwork Golem.
- Raid bomber airship: the Raid Bomber, for falling worlds.
- Small airship skiff: the sky folk's ferries and the cloud skiff.
- Hit-stop and screen shake on big blows: `HitStop` and `ScreenShake`.
- Rewind: Chrono's Rewind.
- A gravity well with a planet: Gravity's planet hopping.
- Boss warnings before they hit: the champions' moves.
- Water and storm powers: Darktide (water and darkness), and Kingdoms' Storm Elemental.
- Sea monk in the storm: the Black Swell.
- Snow woman: the Snow Widow.
- Oni brute: the Pyre Keeper.
- Demon bear: the Great Bear.
- Spider lilies: the Spider Lily Vale.
- Hot springs: `HotSprings`.
- Crows: the hanging tree's crows and the field crows.
- Shinobi, smoke bombs and kunai: the crimson gang, smoke bombs and seeking blades.
- Clan samurai and their patrols: the Akane and the Sumi, and `ClanPatrols`.
- Ronin: `RoadRonin`.
- A masterless lord in a castle: the Masterless Lord.
- Posture and parry: `BossPosture`, `FighterPosture`, `MobParry`.
- Tatami and onsen: through Psithurism.
- Siege engines: the whole siege set.
